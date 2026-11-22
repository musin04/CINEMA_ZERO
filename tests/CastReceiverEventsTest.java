import es.cinemazero.core.CastReceiverEvents;

public final class CastReceiverEventsTest {
    private static int count;
    private static void check(boolean condition,String label){
        count++;if(!condition)throw new AssertionError(label);
    }
    public static void main(String[] args){
        CastReceiverEvents detector=new CastReceiverEvents();
        long t=100000;
        check(detector.sample("cast:1:1",4,true,false,10000,"playing",10000,t,0)==null,
            "initial receiver observation is not a command");
        check(detector.sample("cast:1:1",4,true,false,11000,"playing",11000,t+1000,0)==null,
            "normal playback is not interpreted as seeking");
        CastReceiverEvents.Event pause=detector.sample("cast:1:1",4,true,false,12000,
            "paused",11000,t+2000,0);
        check(pause!=null&&"pause".equals(pause.action)&&pause.revision==4,
            "physical Cast pause updates the room");
        check(detector.sample("cast:1:1",4,true,false,13000,"paused",11000,t+3000,0)==null,
            "pending physical event cannot repeat");
        detector.reset();
        detector.sample("cast:1:1",5,false,false,11000,"paused",11000,t+4000,0);
        CastReceiverEvents.Event play=detector.sample("cast:1:1",5,false,false,11000,
            "playing",12000,t+5000,0);
        check(play!=null&&"play".equals(play.action),"physical Cast play updates the room");
        detector.reset();
        detector.sample("cast:1:1",6,true,false,10000,"playing",10000,t+6000,0);
        check(detector.sample("cast:1:1",7,true,false,12000,"paused",10000,t+7000,0)==null,
            "newer room revision wins over remote pause");
        detector.reset();
        detector.sample("cast:1:1",8,true,false,10000,"playing",10000,t+8000,0);
        check(detector.sample("cast:1:1",8,true,false,10000,"paused",10000,t+9000,t+12500)==null,
            "sender's pause/seek corrections are not echoed");
        detector.reset();
        detector.sample("cast:1:1",9,true,false,10000,"playing",10000,t+10000,0);
        CastReceiverEvents.Event seek=detector.sample("cast:1:1",9,true,false,11000,
            "playing",42500,t+11000,0);
        check(seek!=null&&"seek".equals(seek.action)&&seek.positionMs==42500,
            "real Cast seek is detected from receiver playhead jump");
        detector.reset();
        detector.sample("cast:1:1",10,true,false,10000,"playing",10000,t+12000,0);
        check(detector.sample("cast:1:1",10,true,false,20000,"playing",20000,t+22000,0)==null,
            "long sampling gaps cannot generate seeks");
        detector.reset();
        detector.sample("cast:1:1",11,true,false,10000,"playing",10000,t+23000,0);
        check(detector.sample("cast:2:2",11,true,false,12000,"paused",10000,t+24000,0)==null,
            "new Cast session or source cannot leak old observations");
        detector.reset();
        detector.sample("cast:1:1",12,true,true,10000,"playing",10000,t+25000,0);
        check(detector.sample("cast:1:1",12,true,true,11000,"paused",10000,t+26000,0)==null,
            "ended room must not receive Cast physical controls");
        System.out.println("PASS CastReceiverEventsTest: "+count+" assertions");
    }
}
