package es.cinemazero.core;

import java.security.MessageDigest;
import java.security.SecureRandom;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/** Private LAN room: separate invite PIN, owner secret and short-lived session cookies. */
public final class RoomAccess {
    private static final SecureRandom RANDOM=new SecureRandom();
    private static final long TTL=3*60*60*1000L;
    private static final long ATTEMPT_WINDOW=60_000L;
    private final Map<String,Long> sessions=new LinkedHashMap<>();
    private final Map<String,String> participantSessions=new HashMap<>();
    private final Map<String,String> sessionAddresses=new HashMap<>();
    private final Map<String,Long> blockedAddresses=new HashMap<>();
    private long blockedOverflowUntil=Long.MIN_VALUE;
    private final Map<String,java.util.LinkedHashSet<String>> livePeers=new HashMap<>();
    private final Map<String,Failures> failedByAddress=new HashMap<>();
    private final java.util.function.LongSupplier elapsedMillis;
    public final String pin;
    public final String ownerSecret;
    private static final class Failures{int count;long resetAt;Failures(long now){resetAt=now+ATTEMPT_WINDOW;}}
    public RoomAccess(){this(null,null);}
    /** Restore only application-owned private credentials after Android restarts the room service. */
    public RoomAccess(String previousPin,String previousOwnerSecret){
        this(previousPin,previousOwnerSecret,()->System.nanoTime()/1_000_000L);
    }
    /** Injectable monotonic clock for deterministic expiry and retry simulations. */
    public RoomAccess(String previousPin,String previousOwnerSecret,
                      java.util.function.LongSupplier elapsedMillis){
        this.elapsedMillis=java.util.Objects.requireNonNull(elapsedMillis);
        if(previousPin==null&&previousOwnerSecret==null){
            pin=String.format(java.util.Locale.US,"%06d",RANDOM.nextInt(1_000_000));
            ownerSecret=randomHex(32);
        }else{
            if(previousPin==null||!previousPin.matches("[0-9]{6}")||
                previousOwnerSecret==null||!previousOwnerSecret.matches("[0-9a-f]{64}"))
                throw new IllegalArgumentException("Credenciales de sala no válidas");
            pin=previousPin;
            ownerSecret=previousOwnerSecret;
        }
    }
    private static String randomHex(int bytes){
        byte[] b=new byte[bytes];RANDOM.nextBytes(b);
        StringBuilder s=new StringBuilder(bytes*2);
        for(byte x:b)s.append(String.format(java.util.Locale.US,"%02x",x&255));
        return s.toString();
    }
    private static boolean equalConstantTime(String expected,String actual){
        return actual!=null&&MessageDigest.isEqual(
            expected.getBytes(StandardCharsets.UTF_8),actual.getBytes(StandardCharsets.UTF_8));
    }
    private void prune(long now){
        sessions.entrySet().removeIf(item->item.getValue()<=now);
        participantSessions.values().removeIf(token->!sessions.containsKey(token));
        livePeers.keySet().removeIf(token->!sessions.containsKey(token));
        failedByAddress.entrySet().removeIf(item->item.getValue().resetAt<=now);
        sessionAddresses.keySet().removeIf(id->!sessions.containsKey(id));
        blockedAddresses.entrySet().removeIf(item->item.getValue()<=now);
    }
    /** PIN is *additional* to the 160-bit room URL token, never a replacement. */
    public synchronized String join(String candidate,String address){
        return join(candidate,address,null);
    }
    /**
     * A browser reload must keep its existing authenticated session. Otherwise
     * the stable participant ID stays bound to an old cookie, and presence/LIVE
     * fail even though the user just entered the correct PIN.
     */
    public synchronized String join(String candidate,String address,String existingCookie){
        long now=elapsedMillis.getAsLong();prune(now);
        if(address==null)address="?";
        if(address.length()>70)address=address.substring(0,70);
        if(blockedAddresses.containsKey(address))throw new SecurityException("Invitado expulsado temporalmente");
        Failures failures=failedByAddress.get(address);
        if(failures!=null&&failures.count>=6)throw new SecurityException("Demasiados intentos");
        String existing=sessionToken(existingCookie);
        boolean known=existing!=null&&address.equals(sessionAddresses.get(existing));
        if(now<blockedOverflowUntil&&!known)throw new SecurityException("Invitado expulsado temporalmente");
        // Fail closed for untracked addresses while the bounded throttle is full.
        // Already authenticated clients can still renew their own session.
        if(failures==null&&failedByAddress.size()>=64&&!known)
            throw new SecurityException("Demasiados intentos");
        if(!equalConstantTime(pin,candidate)){
            if(failures==null){
                // Saturation must never forgive failures already accumulated by another address.
                if(failedByAddress.size()>=64)throw new SecurityException("Demasiados intentos");
                failures=new Failures(now);failedByAddress.put(address,failures);
            }
            failures.count++;
            throw new SecurityException("Código incorrecto");
        }
        failedByAddress.remove(address);
        if(known){
            sessions.put(existing,now+TTL);
            return existing;
        }
        if(sessions.size()>=64)throw new SecurityException("Sala llena");
        String session=randomHex(24);
        sessions.put(session,now+TTL);
        sessionAddresses.put(session,address);
        return session;
    }
    private String sessionToken(String rawCookie){
        if(rawCookie==null||rawCookie.length()>2048)return null;
        String token=null;
        for(String part:rawCookie.split(";")){
            String value=part.trim();
            if(value.startsWith("cz_session=")){
                if(token!=null)return null; // ambiguous cookies are never authenticated
                token=value.substring("cz_session=".length());
            }
        }
        Long expiry=token==null?null:sessions.get(token);
        return expiry!=null&&expiry>elapsedMillis.getAsLong()?token:null;
    }
    /** A guest cannot impersonate another participant ID using a different PIN session. */
    public synchronized void bindPresence(String rawCookie,String client){
        if(client==null||!client.matches("[A-Za-z0-9_-]{12,64}"))
            throw new SecurityException("Participante inválido");
        prune(elapsedMillis.getAsLong());
        String token=sessionToken(rawCookie);
        if(token==null)throw new SecurityException("Sesión expirada");
        String previous=participantSessions.get(client);
        if(previous!=null&&!previous.equals(token))
            throw new SecurityException("Identidad de participante ya vinculada");
        if(previous==null&&participantSessions.size()>=160)
            throw new SecurityException("Demasiados participantes");
        participantSessions.put(client,token);
    }
    /** Bind a new receiver while recycling the oldest slot owned by this SAME PIN session.
     * Other participants' receivers remain protected and cannot be displaced here. */
    public synchronized String bindLivePeer(String rawCookie,String liveId){
        if(liveId==null||!liveId.matches("[A-Za-z0-9_-]{16,64}"))
            throw new SecurityException("LIVE ID inválido");
        prune(elapsedMillis.getAsLong());
        String token=sessionToken(rawCookie);
        if(token==null)throw new SecurityException("Sesión expirada");
        // A guessed peer ID must never let a second PIN session steal a stream.
        for(Map.Entry<String,java.util.LinkedHashSet<String>> entry:livePeers.entrySet()){
            if(!entry.getKey().equals(token)&&entry.getValue().contains(liveId))
                throw new SecurityException("Este receptor LIVE pertenece a otra sesión");
        }
        java.util.LinkedHashSet<String> peers=livePeers.computeIfAbsent(token,
            ignored->new java.util.LinkedHashSet<>());
        String replaced=null;
        if(peers.size()>=4&&!peers.contains(liveId)){
            replaced=peers.iterator().next();
            peers.remove(replaced);
        }
        peers.add(liveId);
        return replaced;
    }
    /** Every ICE, answer poll and leave action must match the PIN session owning this peer. */
    public synchronized void requireLivePeer(String rawCookie,String liveId){
        prune(elapsedMillis.getAsLong());
        String token=sessionToken(rawCookie);
        java.util.Set<String> owned=token==null?null:livePeers.get(token);
        if(owned==null||!owned.contains(liveId))
            throw new SecurityException("Este receptor LIVE no pertenece a tu sesión");
    }
    public synchronized void removeLivePeer(String rawCookie,String liveId){
        String token=sessionToken(rawCookie);
        if(token==null)return;
        java.util.Set<String> peers=livePeers.get(token);
        if(peers!=null){peers.remove(liveId);if(peers.isEmpty())livePeers.remove(token);}
    }
    /** MediaProjection stopped: no old receiver ID may occupy a new LIVE session. */
    public synchronized void clearLivePeers(){
        livePeers.clear();
    }
    /** Invalidate a participant's current PIN cookie and every LIVE peer bound to it. */
    public synchronized java.util.Set<String> revokeParticipant(String client){
        long now=elapsedMillis.getAsLong();prune(now);
        String token=participantSessions.remove(client);
        if(token==null)return java.util.Collections.emptySet();
        sessions.remove(token);
        String address=sessionAddresses.remove(token);
        if(address!=null){
            long until=now+10*60*1000L;
            if(blockedAddresses.size()<64||blockedAddresses.containsKey(address))blockedAddresses.put(address,until);
            else blockedOverflowUntil=Math.max(blockedOverflowUntil,until);
        }
        participantSessions.values().removeIf(value->token.equals(value));
        java.util.Set<String> peers=livePeers.remove(token);
        return peers==null?java.util.Collections.emptySet():
            new java.util.LinkedHashSet<>(peers);
    }
    /**
     * Social messages are bound to the actual authenticated session, not a client-
     * supplied identity. Returns a server-only key for per-session rate limiting.
     */
    public synchronized String requireParticipant(String rawCookie,String id){
        if(id==null||!id.matches("[A-Za-z0-9_-]{12,64}"))
            throw new SecurityException("Identidad inválida");
        prune(elapsedMillis.getAsLong());
        String token=sessionToken(rawCookie);
        if(token==null||!token.equals(participantSessions.get(id)))
            throw new SecurityException("Primero conecta tu dispositivo a la sala");
        return token;
    }
    public synchronized boolean hasParticipant(String id){
        prune(elapsedMillis.getAsLong());
        return participantSessions.containsKey(id);
    }
    public synchronized boolean authenticated(String rawCookie){
        if(rawCookie==null||rawCookie.length()>2048)return false;
        long now=elapsedMillis.getAsLong();prune(now);
        String id=sessionToken(rawCookie);
        if(id==null)return false;
        sessions.put(id,now+TTL);
        return true;
    }
    public boolean isOwner(String candidate){
        return equalConstantTime(ownerSecret,candidate);
    }
}
