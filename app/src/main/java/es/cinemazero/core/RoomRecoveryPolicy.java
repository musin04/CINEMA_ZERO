package es.cinemazero.core;

/**
 * Bounded recovery after Android kills the app process. A broken foreground
 * service must not cause an endless OS restart / "App keeps stopping" loop.
 * All timestamps use SystemClock.elapsedRealtime (same boot).
 */
public final class RoomRecoveryPolicy {
    public static final int MAX_ATTEMPTS=3;
    public static final long WINDOW_MS=90_000L;
    private RoomRecoveryPolicy(){}

    public static boolean resetWindow(long now,long started){
        return started<=0||now<started||now-started>WINDOW_MS;
    }
    public static boolean canTry(long now,long started,int attempts){
        return resetWindow(now,started)||attempts<MAX_ATTEMPTS;
    }
    public static int nextAttempt(long now,long started,int attempts){
        return resetWindow(now,started)?1:Math.max(0,attempts)+1;
    }
}
