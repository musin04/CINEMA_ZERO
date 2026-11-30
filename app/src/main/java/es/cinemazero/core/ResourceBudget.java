package es.cinemazero.core;

/** Local bounded controller: user profile is a ceiling, never a target to exceed. */
public final class ResourceBudget {
    public static final class Decision {
        public final int tier,fps,bitrate;
        private Decision(int tier,int fps,int bitrate){this.tier=tier;this.fps=fps;this.bitrate=bitrate;}
    }
    private final int maxFps,maxBitrate;
    private int tier,healthy;
    public ResourceBudget(int maxFps,int maxBitrate){
        if(maxFps<1||maxBitrate<1)throw new IllegalArgumentException("Invalid resource ceiling");
        this.maxFps=maxFps;this.maxBitrate=maxBitrate;
    }
    /** Android thermal status 0..6, -1 unknown. Battery percentage -1 unknown. */
    public synchronized Decision sample(int thermal,int battery,boolean powerSave,boolean lowMemory,int viewers){
        int requested=0;
        if(thermal>=2||powerSave||battery>=0&&battery<=20||viewers>=3)requested=1;
        if(thermal>=3||lowMemory||battery>=0&&battery<=8)requested=2;
        if(thermal>=4)requested=3;
        if(requested>tier){tier=requested;healthy=0;}
        else if(requested<tier){
            // Missing system telemetry alone must not unlock a previously reduced budget.
            if(thermal<0&&battery<0){healthy=0;return current(viewers);}
            if(++healthy>=6){tier--;healthy=0;}
        }else healthy=0;
        return current(viewers);
    }
    /** Single-viewer ceiling; use current(viewers) for a live fan-out. */
    public synchronized Decision current(){return current(1);}
    public synchronized Decision current(int viewers){
        int[] fpsPercent={100,80,60,40},bitPercent={100,75,50,30};
        int ceiling=Math.max(1,(int)((long)maxBitrate*bitPercent[tier]/100));
        // Bound total configured video sender bitrate to two tier-adjusted streams.
        // This is a target, not a measured network/energy or TURN billing cap.
        int perViewer=(int)Math.max(1L,Math.min((long)ceiling,2L*ceiling/Math.max(1,viewers)));
        return new Decision(tier,Math.max(1,(int)((long)maxFps*fpsPercent[tier]/100)),perViewer);
    }
}
