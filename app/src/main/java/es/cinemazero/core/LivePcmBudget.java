package es.cinemazero.core;

/** PCM16 mono 48 kHz: limit outstanding bytes to 200ms, including the next frame. */
public final class LivePcmBudget {
    private LivePcmBudget(){}
    public static final long MAX_BYTES=19_200L;
    public static boolean canEnqueue(long buffered,int nextBytes){
        return buffered>=0&&buffered<=MAX_BYTES&&nextBytes>0&&nextBytes<=4096&&
            (nextBytes&1)==0&&nextBytes<=MAX_BYTES-buffered;
    }
}
