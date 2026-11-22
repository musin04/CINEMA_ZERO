package es.cinemazero.core;

/** Small deterministic LAN recovery rules. No sockets or credentials stored. */
public final class ConnectionRecovery {
    private ConnectionRecovery(){}
    /** Exponential, capped retry; never hammer the host every UI frame. */
    public static long delayMs(int failures) {
        if(failures<=0)return 0L;
        return Math.min(12000L, 1000L << Math.min(4,failures-1));
    }
    /** Fail over to the *same* private room only, never a discovered stranger. */
    public static boolean canSwitchHost(String prior,String candidate,String activeToken,String remoteToken){
        return candidate!=null && !candidate.equals(prior) &&
            TvRoomLink.privateIpv4(candidate) && activeToken!=null &&
            activeToken.equals(remoteToken) && activeToken.matches("[0-9a-f]{40}");
    }
}
