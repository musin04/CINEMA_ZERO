package es.cinemazero.core;

/**
 * Detects physical Google Cast remote changes without confusing buffering,
 * the room's own commands, or the sender's drift corrections with user input.
 * Android-free state machine so regressions are exercisable in JVM CI.
 */
public final class CastReceiverEvents {
    public static final class Event {
        public final String action;
        public final long revision,positionMs;
        private Event(String action,long revision,long positionMs){
            this.action=action;this.revision=revision;this.positionMs=positionMs;
        }
    }
    private String key="",transport="";
    private long revision=-1,at=-1,position=-1;
    private boolean pending=false;

    public synchronized void reset(){
        key="";transport="";revision=-1;at=-1;position=-1;pending=false;
    }

    /**
     * A physical play/pause is a transition between known states; a physical
     * seek is a >6.5s jump relative to the receiver's previous playhead,
     * not merely drift relative to other viewers. Sampling gaps, buffering,
     * server revisions and sender control windows never produce events.
     */
    public synchronized Event sample(String sourceKey,long roomRevision,boolean roomPlaying,
                                     boolean ended,long roomPositionMs,String receiverState,
                                     long receiverPositionMs,long now,long senderSuppressedUntil){
        if(sourceKey==null||sourceKey.isEmpty()||roomRevision<0||now<0||
           (!"playing".equals(receiverState)&&!"paused".equals(receiverState))){
            reset();return null;
        }
        boolean fresh=sourceKey.equals(key)&&revision==roomRevision&&
            at>=0&&now>at&&now-at<=5000;
        Event event=null;
        if(fresh&&!pending&&!ended&&now>=senderSuppressedUntil){
            String action=null;
            if("playing".equals(transport)&&"paused".equals(receiverState)&&roomPlaying)
                action="pause";
            else if("paused".equals(transport)&&"playing".equals(receiverState)&&!roomPlaying)
                action="play";
            else if(transport.equals(receiverState)&&receiverPositionMs>=0&&position>=0){
                long predicted=position+("playing".equals(transport)?now-at:0);
                if(Math.abs(receiverPositionMs-predicted)>6500&&
                   Math.abs(receiverPositionMs-roomPositionMs)>5500)
                    action="seek";
            }
            if(action!=null){
                long time="seek".equals(action)?Math.max(0,Math.min(86400000,receiverPositionMs)):0;
                event=new Event(action,roomRevision,time);
                pending=true;
            }
        }
        key=sourceKey;revision=roomRevision;transport=receiverState;
        position=receiverPositionMs;at=now;
        return event;
    }
}
