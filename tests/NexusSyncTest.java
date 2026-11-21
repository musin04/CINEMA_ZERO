import es.cinemazero.core.*;
import java.io.File;
import java.nio.file.*;

/** NEXUS: protocol-level replay protection and honest receiver capabilities. */
public final class NexusSyncTest {
    private static int count;
    private static void ok(boolean value,String label){count++;if(!value)throw new AssertionError(label);}
    private static void rejects(Runnable op,String label){
        boolean failed=false;try{op.run();}catch(IllegalArgumentException expected){failed=true;}
        ok(failed,label);
    }
    public static void main(String[] args)throws Exception{
        Path tmp=Files.createTempFile("nexus-sync-", ".mp4");
        try{
            Files.write(tmp,new byte[]{1,2,3,4});
            SharedRoom room=new SharedRoom("Nexus",tmp.toFile(),null);
            String id="command_1234567890ABCDE";
            SharedRoom.Snapshot first=room.command("seek",15,-1,id);
            ok(first.position>=15&&first.position<15.1,"first seek changes authoritative clock");
            SharedRoom.Snapshot retried=room.command("seek",85,-1,id);
            ok(retried.revision==first.revision,"duplicate request ID has no second effect");
            ok(retried.position<16,"duplicate seek cannot move playback again");
            String replay="command_1234567890ABCDE2";
            SharedRoom.Snapshot playing=room.command("replay",0,-1,replay);
            ok(playing.playing&&playing.position<1,"replay starts once");
            Thread.sleep(20);
            SharedRoom.Snapshot dupe=room.command("replay",0,-1,replay);
            ok(dupe.revision==playing.revision,"replay retry never restarts room");
            ok(dupe.position>0,"clock continues despite replay retry");
            rejects(()->room.command("play",0,-1,"bad"),"invalid command ID rejected");
            room.heartbeat("browserclient123456","ready","Móvil",
                false,"mp4=probably,webm=maybe,hls=js,dash=no");
            room.heartbeat("tvclient1234567890","playing","TV",
                false,"engine=media3,mp4=probe,mkv=probe,dash=probe");
            String participants=room.snapshot().toJson();
            ok(participants.contains("mp4=probably"),"browser capability visible to host");
            ok(participants.contains("engine=media3"),"native capability visible to host");
            ok(!participants.contains("\"capabilities\":null"),"no fabricated capability values");
            rejects(()->room.heartbeat("invalidid12345","ready","?",false,
                "url=https://evil.example/a?x=y"),"untrusted capability string rejected");
            String s=String.format("https://127.0.0.1/evil.mpd");
            boolean blocked=false;
            try{HlsRelay.validateUri(s);}catch(java.io.IOException expected){blocked=true;}
            ok(blocked,"loopback SSRF rejected at URL validation");
            blocked=false;
            try{HlsRelay.validateUri("https://192.168.1.45/video.mkv");}
            catch(java.io.IOException expected){blocked=true;}
            ok(blocked,"private Wi-Fi SSRF rejected at validation");
            blocked=false;
            try{HlsRelay.validateUri("https://cdn.example/playlist.m3u8");}
            catch(java.io.IOException wrong){blocked=true;}
            ok(!blocked,"public HTTPS source remains accepted");
            System.out.println("PASS NexusSyncTest: "+count+" checks");
        }finally{Files.deleteIfExists(tmp);}
    }
}
