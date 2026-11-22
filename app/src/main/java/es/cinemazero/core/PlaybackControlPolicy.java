package es.cinemazero.core;

/**
 * Guest playback must never escalate room permissions. The TV may resume its
 * OWN decoder only when the host's shared room is already playing.
 */
public final class PlaybackControlPolicy {
    private PlaybackControlPolicy(){}
    public enum Action { JOIN_FIRST, CONTROL_ROOM, RESUME_LOCAL, FOCUS_WEB, OWNER_REQUIRED, WAIT_FOR_VIDEO }

    public static Action forTvPlay(boolean authenticated, boolean sourceAvailable,
                                   boolean guestControlsAllowed, boolean roomPlaying,
                                   boolean webReceiver, boolean localMediaReady) {
        if(!authenticated||!sourceAvailable)return Action.JOIN_FIRST;
        if(guestControlsAllowed)return Action.CONTROL_ROOM;
        if(!roomPlaying)return Action.OWNER_REQUIRED;
        if(webReceiver)return Action.FOCUS_WEB;
        return localMediaReady?Action.RESUME_LOCAL:Action.WAIT_FOR_VIDEO;
    }
}
