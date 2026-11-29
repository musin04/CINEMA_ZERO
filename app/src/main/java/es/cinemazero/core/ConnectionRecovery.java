package es.cinemazero.core;

/** Small deterministic LAN recovery rules. No sockets or credentials stored. */
public final class ConnectionRecovery {
    private ConnectionRecovery(){}
    /** Exponential, capped retry; never hammer the host every UI frame. */
    public static long delayMs(int failures) {
        if(failures<=0)return 0L;
        return Math.min(12000L, 1000L << Math.min(4,failures-1));
    }
    /** A missing room is permanent; never rotate a valid invitation on a temporary outage. */
    public static boolean remoteRoomMissing(int status){return status==404||status==410;}
    public static boolean retryRemoteCreation(int status,int failures){
        return failures<3&&(status==0||status==429||status>=500&&status<=599);
    }
    public static long remoteDelayMs(int status,int failures){
        return status==429?60_000L:delayMs(failures);
    }
    /** Fail over to the *same* private room only, never a discovered stranger. */
    public static boolean canSwitchHost(String prior,String candidate,String activeToken,String remoteToken){
        return candidate!=null && !candidate.equals(prior) &&
            TvRoomLink.privateIpv4(candidate) && activeToken!=null &&
            activeToken.equals(remoteToken) && activeToken.matches("[0-9a-f]{40}");
    }
}
