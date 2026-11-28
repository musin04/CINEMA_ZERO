package es.cinemazero.core;

import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Temporary bearer capability for an external Google Cast receiver.
 * A Chromecast cannot send the private PIN session cookie of the room.
 * No credential is embedded in shared room state or mDNS advertisements.
 */
public final class CastTickets {
    public static final long TTL_MS=4*60*60*1000L;
    private final SecureRandom rng=new SecureRandom();
    private byte[] secret;
    private long itemId=-1,sourceEpoch=-1,deadline=0;
    private boolean closed=false;

    public static final class Ticket {
        public final String bearer;
        public final long sourceId,epoch,expiresAt;
        private Ticket(String bearer,long sourceId,long epoch,long expiresAt){
            this.bearer=bearer;this.sourceId=sourceId;this.epoch=epoch;
            this.expiresAt=expiresAt;
        }
        /** Relative URI only; sender reconstructs a trusted LAN host. */
        public String path(String roomToken){
            return "/cast/"+roomToken+"?ticket="+bearer+"&source="+sourceId;
        }
    }
    public synchronized Ticket issue(long sourceId,long epoch,long now){
        if(closed||sourceId<=0||epoch<=0||now<0)
            throw new IllegalArgumentException("Ticket Cast no disponible");
        byte[] bytes=new byte[32];
        rng.nextBytes(bytes);
        // Issuing a new ticket immediately revokes the previous one.
        if(secret!=null)java.util.Arrays.fill(secret,(byte)0);
        secret=bytes;itemId=sourceId;sourceEpoch=epoch;
        deadline=now+TTL_MS;
        if(deadline<now)deadline=Long.MAX_VALUE;
        return new Ticket(Base64.getUrlEncoder().withoutPadding().encodeToString(bytes),
            sourceId,epoch,deadline);
    }
    public synchronized boolean valid(String supplied,long sourceId,long epoch,long now){
        if(closed||secret==null||now<0||now>=deadline||sourceId!=itemId||epoch!=sourceEpoch||
            supplied==null||!supplied.matches("[A-Za-z0-9_-]{43}"))return false;
        byte[] bytes;
        try{bytes=Base64.getUrlDecoder().decode(supplied);}
        catch(IllegalArgumentException invalid){return false;}
        if(!Base64.getUrlEncoder().withoutPadding().encodeToString(bytes).equals(supplied))return false;
        return MessageDigest.isEqual(secret,bytes);
    }
    public synchronized void revoke(){
        if(secret!=null)java.util.Arrays.fill(secret,(byte)0);
        secret=null;deadline=0;itemId=-1;sourceEpoch=-1;
    }
    public synchronized void close(){revoke();closed=true;}
}
