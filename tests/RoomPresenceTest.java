import es.cinemazero.core.SharedRoom;
import java.nio.file.Files;
import java.nio.file.Path;

/** Presence notices must be real arrivals, not one notice per heartbeat. */
public final class RoomPresenceTest {
    static int checks;
    static void eq(boolean actual,String message){
        checks++;
        if(!actual)throw new AssertionError(message);
    }
    public static void main(String[] args)throws Exception {
        Path source=Files.createTempFile("cinema-presence-", ".mp4");
        try{
            Files.write(source,new byte[]{1,2,3,4});
            SharedRoom room=new SharedRoom("Sala de prueba",source.toFile(),null);
            String guest="guestSara1234567";
            room.heartbeat(guest,"loading","Sara",false,"device=browser");
            String first=room.social.snapshot().json;
            eq(first.contains("\"kind\":\"join\""),"first guest produces an arrival");
            eq(first.contains("\"name\":\"Sara\""),"arrival identifies chosen name");
            long revision=room.social.snapshot().revision;
            SharedRoom.Snapshot cached=room.snapshot();
            room.heartbeat(guest,"loading","Sara",false,"device=browser");
            eq(room.snapshot().participantsJson==cached.participantsJson,
                "unchanged heartbeat reuses visible presence JSON");
            SharedRoom.Snapshot ready=room.heartbeat(guest,"ready","Sara",false,"device=browser");
            eq(ready.ready==1&&ready.playingClients==0&&ready.participantsJson!=cached.participantsJson,
                "changed state invalidates cached presence and counts");
            room.heartbeat(guest,"ready","Sara",false,"device=browser");
            room.heartbeat(guest,"playing","Sara",false,"device=browser");
            eq(room.social.snapshot().revision==revision,
               "repeated heartbeats never flood the conversation");
            room.heartbeat("ownerHome123456","ready","Anfitrión",true,"device=remote");
            eq(room.social.snapshot().revision==revision,
               "the owner remote is not presented as a new spectator");
            room.kickParticipant(guest);
            eq(!room.snapshot().participantsJson.contains(guest)&&room.snapshot().connected==1,
                "kick invalidates participant cache");
            eq(room.social.snapshot().json.contains("\"kind\":\"leave\""),
               "disconnected guest is reported");
            long afterLeave=room.social.snapshot().revision;
            room.snapshot();
            eq(room.social.snapshot().revision==afterLeave,
               "a kicked device does not emit duplicate departures");
            room.heartbeat("guestNora1234567","ready","Nora",false,"device=browser");
            eq(room.social.snapshot().json.contains("\"name\":\"Nora\""),
               "later named participant is visible");
            room.social.clear();
            eq(room.social.snapshot().json.contains("\"events\":[]"),
               "host can clear all chat and activity notices");
            SharedRoom transactional=new SharedRoom("Presence transaction",source.toFile(),null);
            String alice="cz_session="+transactional.access.join(transactional.access.pin,"alice");
            String bob="cz_session="+transactional.access.join(transactional.access.pin,"bob");
            String identity="transactional_guest_01";
            long socialBefore=transactional.snapshot().socialRevision;
            try{
                transactional.authenticatedHeartbeat(alice,identity,"invalid","Alice",false,"device=browser");
                throw new AssertionError("invalid state accepted");
            }catch(IllegalArgumentException expected){checks++;}
            eq(!transactional.access.hasParticipant(identity),"failed heartbeat must not reserve identity");
            eq(transactional.snapshot().connected==0&&transactional.snapshot().socialRevision==socialBefore,
                "failed heartbeat must not publish presence");
            transactional.authenticatedHeartbeat(bob,identity,"ready","Bob",false,"device=browser");
            eq(transactional.snapshot().connected==1,"another valid session can claim unused identity");
            for(int i=1;i<32;i++)
                transactional.heartbeat("capacity_guest_"+i,"ready","Guest",false);
            String overflow="transaction_overflow";
            try{
                transactional.authenticatedHeartbeat(alice,overflow,"ready","Alice",false,"device=browser");
                throw new AssertionError("capacity exceeded");
            }catch(IllegalArgumentException expected){checks++;}
            eq(!transactional.access.hasParticipant(overflow)&&transactional.snapshot().connected==32,
                "capacity rejection leaves no partial access binding");
        }finally{Files.deleteIfExists(source);}
        System.out.println("PASS RoomPresenceTest: "+checks+" checks");
    }
}
