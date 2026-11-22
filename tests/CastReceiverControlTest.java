import es.cinemazero.core.SharedRoom;
import es.cinemazero.core.RoomHttpServer;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.UUID;

/** Regressions for server-side CAS: PIN guest, stale clock, stale source. */
public final class CastReceiverControlTest {
    private static int checks;
    private static void check(boolean ok,String why){
        checks++;if(!ok)throw new AssertionError(why);
    }
    private static final class Reply {
        final int status;
        final String body,cookie;
        Reply(int status,String body,String cookie){this.status=status;this.body=body;this.cookie=cookie;}
    }
    private static Reply post(String base,String path,String body,String cookie,String owner)throws Exception {
        HttpURLConnection c=(HttpURLConnection)new URL(base+path).openConnection();
        c.setRequestMethod("POST");c.setConnectTimeout(2500);c.setReadTimeout(3500);
        c.setRequestProperty("X-Cinema-Control","1");
        c.setRequestProperty("Content-Type","application/x-www-form-urlencoded");
        if(cookie!=null)c.setRequestProperty("Cookie",cookie);
        if(owner!=null)c.setRequestProperty("X-Cinema-Owner",owner);
        byte[] bytes=body.getBytes(StandardCharsets.UTF_8);
        c.setDoOutput(true);c.setFixedLengthStreamingMode(bytes.length);
        try(OutputStream out=c.getOutputStream()){out.write(bytes);}
        int code=c.getResponseCode();
        InputStream input=code<400?c.getInputStream():c.getErrorStream();
        String text=input==null?"":new String(input.readAllBytes(),StandardCharsets.UTF_8);
        String setCookie=c.getHeaderField("Set-Cookie");c.disconnect();
        return new Reply(code,text,setCookie==null?"":setCookie.split(";")[0]);
    }
    private static String physical(String action,long revision,long source,long epoch){
        return "action="+action+"&time=34&castRevision="+revision+
            "&castSource="+source+"&castEpoch="+epoch+
            "&commandId="+UUID.randomUUID().toString().replace("-","");
    }
    public static void main(String[] args)throws Exception {
        Path file=Files.createTempFile("cinema-receiver-control-", ".mp4");
        Files.write(file,new byte[]{1,2,3});
        try {
            SharedRoom room=new SharedRoom("Cast control",file.toFile(),null);
            try(RoomHttpServer server=new RoomHttpServer(room,0,"<html></html>")){
                server.start();
                String base="http://127.0.0.1:"+server.port();
                String path="/api/control/"+room.token;
                String join="/api/join/"+room.token;
                Reply guest=post(base,join,"code="+room.access.pin,null,null);
                Reply owner=post(base,join,"code="+room.access.pin,null,room.access.ownerSecret);
                check(guest.status==200&&owner.status==200,"sessions join");
                long rev=room.snapshot().revision,src=room.currentSource().id,epoch=room.queue.epoch();
                check(post(base,path,physical("play",rev,src,epoch),guest.cookie,null).status==403,
                    "PIN guest cannot forge protected physical Cast actions");
                check(post(base,path,"action=play&time=0&castRevision="+rev,
                    owner.cookie,room.access.ownerSecret).status==400,
                    "incomplete Cast guard rejected");
                check(post(base,path,physical("play",rev+3,src,epoch),
                    owner.cookie,room.access.ownerSecret).status==409,
                    "future clock revision rejected");
                check(post(base,path,physical("play",rev,src+1,epoch),
                    owner.cookie,room.access.ownerSecret).status==409,
                    "wrong source id rejected");
                check(post(base,path,physical("play",rev,src,epoch+1),
                    owner.cookie,room.access.ownerSecret).status==409,
                    "wrong source epoch rejected");
                check(post(base,path,physical("play",rev,src,epoch),
                    owner.cookie,room.access.ownerSecret).status==200,
                    "fresh physical Cast play accepted");
                check(room.snapshot().playing,"room entered playing state");
                check(post(base,path,physical("pause",rev,src,epoch),
                    owner.cookie,room.access.ownerSecret).status==409,
                    "old receiver command cannot cancel newer room command");
                rev=room.snapshot().revision;
                check(post(base,path,physical("seek",rev,src,epoch),
                    owner.cookie,room.access.ownerSecret).status==200,
                    "physical seek accepted");
                check(room.snapshot().position>=33,"physical seek updated clock");
                rev=room.snapshot().revision;
                check(post(base,path,physical("pause",rev,src,epoch),
                    owner.cookie,room.access.ownerSecret).status==200,
                    "physical pause accepted");
                check(!room.snapshot().playing,"room paused");
                check(post(base,path,physical("end",room.snapshot().revision,src,epoch),
                    owner.cookie,room.access.ownerSecret).status==400,
                    "physical Cast event cannot spoof end/auto-next");
                check(post(base,path,"action=play&time=0",owner.cookie,
                    room.access.ownerSecret).status==200,"prior room control API preserved");
                long oldEpoch=epoch;
                room.queueCommand("add","https://cdn.example.com/other.mp4","Other",0);
                room.queueCommand("next",null,null,0);
                check(post(base,path,physical("pause",room.snapshot().revision,src,oldEpoch),
                    owner.cookie,room.access.ownerSecret).status==409,
                    "stale previous movie cannot overwrite newly selected one");
            }
        }finally{Files.deleteIfExists(file);}
        System.out.println("PASS CastReceiverControlTest: "+checks+" checks");
    }
}
