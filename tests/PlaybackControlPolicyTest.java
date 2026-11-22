import es.cinemazero.core.PlaybackControlPolicy;

public final class PlaybackControlPolicyTest {
    private static void verify(PlaybackControlPolicy.Action wanted, boolean loggedIn,
                               boolean source, boolean guests, boolean playing,
                               boolean web, boolean local){
        PlaybackControlPolicy.Action actual=PlaybackControlPolicy.forTvPlay(
            loggedIn,source,guests,playing,web,local);
        if(wanted!=actual)throw new AssertionError("Expected "+wanted+" but got "+actual);
    }
    public static void main(String[] args) {
        var JOIN=PlaybackControlPolicy.Action.JOIN_FIRST;
        var CONTROL=PlaybackControlPolicy.Action.CONTROL_ROOM;
        var LOCAL=PlaybackControlPolicy.Action.RESUME_LOCAL;
        var WEB=PlaybackControlPolicy.Action.FOCUS_WEB;
        var OWNER=PlaybackControlPolicy.Action.OWNER_REQUIRED;
        var WAIT=PlaybackControlPolicy.Action.WAIT_FOR_VIDEO;

        verify(JOIN,false,false,false,false,false,false);
        verify(JOIN,true,false,true,true,false,true);
        verify(JOIN,false,true,true,true,false,true);
        verify(CONTROL,true,true,true,false,false,true);
        verify(CONTROL,true,true,true,true,false,true);
        verify(CONTROL,true,true,true,true,true,false);
        verify(OWNER,true,true,false,false,false,true);
        verify(OWNER,true,true,false,false,true,true);
        verify(LOCAL,true,true,false,true,false,true);
        verify(WEB,true,true,false,true,true,false);
        verify(WAIT,true,true,false,true,false,false);
        System.out.println("PlaybackControlPolicyTest PASS: TV controls stay actionable without escalating guests");
    }
}
