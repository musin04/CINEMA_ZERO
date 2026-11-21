package es.cinemazero.core;

import java.security.MessageDigest;
import java.security.SecureRandom;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/** Private LAN room: separate invite PIN, owner secret and short-lived session cookies. */
public final class RoomAccess {
    private static final SecureRandom RANDOM=new SecureRandom();
    private static final long TTL=3*60*60*1000L;
    private static final long ATTEMPT_WINDOW=60_000L;
    private final Map<String,Long> sessions=new LinkedHashMap<>();
    private final Map<String,Failures> failedByAddress=new HashMap<>();
    public final String pin;
    public final String ownerSecret;
    private static final class Failures{int count;long resetAt;Failures(long now){resetAt=now+ATTEMPT_WINDOW;}}
    public RoomAccess(){
        pin=String.format(java.util.Locale.US,"%06d",RANDOM.nextInt(1_000_000));
        ownerSecret=randomHex(32);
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
        sessions.entrySet().removeIf(item->item.getValue()<now);
        failedByAddress.entrySet().removeIf(item->item.getValue().resetAt<now);
    }
    /** PIN is *additional* to the 160-bit room URL token, never a replacement. */
    public synchronized String join(String candidate,String address){
        long now=System.currentTimeMillis();prune(now);
        if(address==null)address="?";
        if(address.length()>70)address=address.substring(0,70);
        Failures failures=failedByAddress.get(address);
        if(failures!=null&&failures.count>=6)throw new SecurityException("Demasiados intentos");
        if(!equalConstantTime(pin,candidate)){
            if(failures==null){
                if(failedByAddress.size()>=64)failedByAddress.clear();
                failures=new Failures(now);failedByAddress.put(address,failures);
            }
            failures.count++;
            throw new SecurityException("Código incorrecto");
        }
        failedByAddress.remove(address);
        if(sessions.size()>=64)throw new SecurityException("Sala llena");
        String session=randomHex(24);
        sessions.put(session,now+TTL);
        return session;
    }
    public synchronized boolean authenticated(String rawCookie){
        if(rawCookie==null||rawCookie.length()>2048)return false;
        long now=System.currentTimeMillis();prune(now);
        for(String part:rawCookie.split(";")){
            String value=part.trim();
            if(value.startsWith("cz_session=")){
                String id=value.substring("cz_session=".length());
                Long expires=sessions.get(id);
                if(expires==null||expires<=now)return false;
                sessions.put(id,now+TTL);
                return true;
            }
        }
        return false;
    }
    public boolean isOwner(String candidate){
        return equalConstantTime(ownerSecret,candidate);
    }
}
