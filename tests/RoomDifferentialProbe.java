import es.cinemazero.core.SharedRoom;
import java.io.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicLong;

/** Line protocol for the independent JS model. Never mirrors expected transitions. */
public final class RoomDifferentialProbe {
    static final String TAG="differential_tag_01";
    static final String ADDRESS="127.0.0.1";
    public static void main(String[] args)throws Exception{
        Path file=Files.createTempFile("cinema-differential-",".mp4");
        try{
            Files.write(file,new byte[]{1,2,3,4});
            BufferedReader input=new BufferedReader(new InputStreamReader(System.in,StandardCharsets.UTF_8));
            String line;
            while((line=input.readLine())!=null){
                AtomicLong clock=new AtomicLong(1);
                SharedRoom room=new SharedRoom("Differential",file.toFile(),null,null,null,null,clock::get);
                room.queueCommand("add","https://cdn.example.com/second.mp4","Second",0);
                room.queueCommand("add","https://cdn.example.com/third.mp4","Third",0);
                long captured=-1;
                String cookie=null;
                StringBuilder output=new StringBuilder();
                for(String action:line.split(",")){
                    SharedRoom.Snapshot before=room.snapshot();
                    boolean denied=false;
                    switch(action){
                        case "capture-end":captured=before.revision;break;
                        case "deliver-end":room.command("end",10,captured);break;
                        case "next":case "previous":case "auto-on":case "auto-off":
                            room.queueCommand(action,null,null,0);break;
                        case "grant":case "revoke":room.setGuestControls(action.equals("grant"),true);break;
                        case "join":cookie="cz_session="+room.access.join(room.access.pin,ADDRESS,cookie);break;
                        case "expire":clock.addAndGet(10_800_000L);break;
                        case "guest-play":
                            try{room.authorizedCommand(false,cookie,"play",0,-1,null);}
                            catch(SecurityException expected){denied=true;}
                            break;
                        case "tag-play":case "tag-replay":
                            room.command(action.substring(4),0,-1,TAG);break;
                        case "play":case "pause":case "seek":case "replay":
                            room.command(action,10);break;
                        default:throw new IllegalArgumentException("Unknown probe action: "+action);
                    }
                    SharedRoom.Snapshot after=room.snapshot();
                    if(!Double.isFinite(after.position)||after.position<0||after.playing&&after.ended)
                        throw new AssertionError("Invalid concrete snapshot: "+line);
                    boolean guest=room.access.authenticated(cookie);
                    int pending=captured<0?0:captured==after.revision?1:2;
                    if(output.length()>0)output.append(';');
                    output.append(after.ended?"E":after.playing?"R":"P").append(',')
                        .append(after.queueIndex).append(',').append(after.autoNext?1:0).append(',')
                        .append(pending).append(',').append(guest?1:0).append(',')
                        .append(after.guestControls?1:0).append(',')
                        .append(after.revision-before.revision).append(',')
                        .append(after.sourceEpoch-before.sourceEpoch).append(',')
                        .append(after.queueRevision-before.queueRevision).append(',')
                        .append(room.currentSource().id).append(',').append(denied?1:0);
                }
                System.out.println(output);
            }
        }finally{Files.deleteIfExists(file);}
    }
}
