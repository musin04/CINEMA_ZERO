import es.cinemazero.core.RoomHttpServer;
import es.cinemazero.core.SharedRoom;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Functional and authorization regression for phone remote / TV / tablet handoff. */
public final class EcosystemHandoffTest {
    static int checked=0;
    static void check(boolean ok,String reason){checked++;if(!ok)throw new AssertionError(reason);}
    static final class Reply {
        final int status;final String body,cookie;
        Reply(int status,String body,String cookie){this.status=status;this.body=body;this.cookie=cookie;}
    }
    static Reply post(String base,String path,String form,String cookie,String owner)throws Exception{
        HttpURLConnection c=(HttpURLConnection)new URL(base+path).openConnection();
        c.setConnectTimeout(3000);c.setReadTimeout(3500);c.setInstanceFollowRedirects(false);
        c.setDoOutput(true);c.setRequestMethod("POST");
        c.setRequestProperty("Content-Type","application/x-www-form-urlencoded");
        c.setRequestProperty("X-Cinema-Control","1");
        if(cookie!=null)c.setRequestProperty("Cookie",cookie);
        if(owner!=null)c.setRequestProperty("X-Cinema-Owner",owner);
        byte[] bytes=form.getBytes(StandardCharsets.UTF_8);
        c.setFixedLengthStreamingMode(bytes.length);
        try(OutputStream out=c.getOutputStream()){out.write(bytes);}
        int status=c.getResponseCode();
        String setCookie=c.getHeaderField("Set-Cookie");
        InputStream in=status<400?c.getInputStream():c.getErrorStream();
        String data=in==null?"":new String(in.readAllBytes(),StandardCharsets.UTF_8);
        c.disconnect();
        return new Reply(status,data,setCookie==null?"":setCookie.split(";")[0]);
    }
    static Reply get(String base,String path,String cookie)throws Exception{
        HttpURLConnection c=(HttpURLConnection)new URL(base+path).openConnection();
        c.setConnectTimeout(3000);c.setReadTimeout(3500);
        if(cookie!=null)c.setRequestProperty("Cookie",cookie);
        int status=c.getResponseCode();
        InputStream in=status<400?c.getInputStream():c.getErrorStream();
        String body=in==null?"":new String(in.readAllBytes(),StandardCharsets.UTF_8);
        c.disconnect();
        return new Reply(status,body,"");
    }
    public static void main(String[] args)throws Exception{
        Path media=Files.createTempFile("cinema-ecosystem-", ".mp4");
        try{
            Files.write(media,new byte[]{1,2,3,4});
            SharedRoom room=new SharedRoom("Continuidad",media.toFile(),null);
            final String tv="tvAndroidDevice12345",tablet="tabletSidecar12345",
                phone="remoteHostPhone12345",browser="browserViewer12345";
            room.heartbeat(tv,"ready","Salón",false,"engine=media3,device=tv,mp4=probe");
            room.heartbeat(tablet,"ready","Tablet",false,"mp4=yes,device=tablet");
            room.heartbeat(phone,"ready","Mando",true,"engine=android,device=remote");
            room.heartbeat(browser,"ready","Navegador",false,"mp4=yes,device=browser");
            check(room.snapshot().connected==4,"roles share the same session");
            room.command("seek",118,-1,"ownerSeekCommand12345");
            room.command("play",0,-1,"ownerPlayCommand12345");
            SharedRoom.Snapshot before=room.snapshot();
            check(before.playing&&before.position>=118,"room has the authoritative playhead");
            check(before.primaryDisplayId.isEmpty()&&before.deviceRevision==0,
                "no TV is selected by default");
            for(String rejected:new String[]{tablet,phone,browser,"missingTvMember123"}){
                boolean denied=false;
                try{room.selectPrimaryDisplay(rejected);}
                catch(IllegalArgumentException ok){denied=true;}
                check(denied,"cannot mark a non-TV as main screen: "+rejected);
            }
            SharedRoom.Snapshot handoff=room.selectPrimaryDisplay(tv);
            check(handoff.primaryDisplayId.equals(tv),"real connected TV selected");
            check(handoff.deviceRevision==1,"TV selection triggers independent device revision");
            check(handoff.revision==before.revision&&
                handoff.sourceEpoch==before.sourceEpoch&&handoff.queueIndex==before.queueIndex,
                "handoff cannot reset playback source, queue or revision");
            check(handoff.playing&&Math.abs(handoff.position-before.position)<2,
                "handoff maintains uninterrupted master playback time");
            check(handoff.toJson().contains("\"primaryDisplayId\":\""+tv+"\""),
                "TV ID provided in state JSON to tablet and TV");
            check(room.selectPrimaryDisplay(tv).deviceRevision==1,
                "selecting same TV does not cause a broadcast loop");
            try(RoomHttpServer server=new RoomHttpServer(room,0,"<html>__ROOM_TITLE__</html>")){
                server.start();
                String base="http://127.0.0.1:"+server.port();
                String route="/api/display/"+room.token;
                String select="action=select&id="+tv;
                check(post(base,route,select,null,null).status==401,
                    "a logged-out device cannot assign TV");
                Reply guestLogin=post(base,"/api/join/"+room.token,
                    "code="+room.access.pin,null,null);
                check(guestLogin.status==200,"tablet logs in with private PIN");
                Reply hostLogin=post(base,"/api/join/"+room.token,
                    "code="+room.access.pin,null,room.access.ownerSecret);
                check(hostLogin.status==200,"host joins and gets own cookie");
                check(post(base,route,select,guestLogin.cookie,null).status==403,
                    "PIN guest cannot switch main screen");
                check(post(base,route,select,hostLogin.cookie,null).status==403,
                    "owner header is required even with owner PIN cookie");
                check(post(base,route,"action=delete&id="+tv,hostLogin.cookie,
                    room.access.ownerSecret).status==400,
                    "invalid display verb rejected");
                check(post(base,route,"action=select&id="+tablet,hostLogin.cookie,
                    room.access.ownerSecret).status==400,
                    "owner cannot accidentally designate a tablet as TV");
                check(post(base,route,"action=select&id=missingTvMember123",hostLogin.cookie,
                    room.access.ownerSecret).status==400,
                    "owner cannot target a disconnected TV");
                check(post(base,route,"action=select&id=",hostLogin.cookie,
                    room.access.ownerSecret).status==200,
                    "owner can deselect presentation screen");
                Reply selected=post(base,route,select,hostLogin.cookie,room.access.ownerSecret);
                check(selected.status==200&&selected.body.contains("\"primaryDisplayId\":\""+tv+"\""),
                    "native remote can select TV through real authenticated HTTP");
                Reply state=get(base,"/api/state/"+room.token,guestLogin.cookie);
                check(state.status==200&&state.body.contains("\"primaryDisplayId\":\""+tv+"\""),
                    "tablet guest can observe TV handoff without obtaining owner rights");
                check(!state.body.contains(room.access.ownerSecret),
                    "owner secret never appears in room state");
                // Guest controls enabled still must never authorize display selection.
                room.setGuestControls(true,true);
                check(post(base,route,select,guestLogin.cookie,null).status==403,
                    "playback permission does not grant device management privileges");
                try(Socket remote=new Socket("127.0.0.1",server.port())){
                    remote.setSoTimeout(3500);
                    String request="POST "+route+" HTTP/1.1\r\n"+
                        "Host: 127.0.0.1:"+server.port()+"\r\n"+
                        "Origin: https://attacker.invalid\r\n"+
                        "X-Cinema-Control: 1\r\n"+
                        "X-Cinema-Owner: "+room.access.ownerSecret+"\r\n"+
                        "Cookie: "+hostLogin.cookie+"\r\n"+
                        "Content-Length: "+select.length()+"\r\nConnection: close\r\n\r\n"+select;
                    remote.getOutputStream().write(request.getBytes(StandardCharsets.US_ASCII));
                    String first=new BufferedReader(new InputStreamReader(remote.getInputStream(),
                        StandardCharsets.US_ASCII)).readLine();
                    check(first!=null&&first.startsWith("HTTP/1.1 403"),
                        "cross-origin owner control is rejected");
                }
            }
            SharedRoom.Snapshot removed=room.kickParticipant(tv);
            check(removed.primaryDisplayId.isEmpty()&&removed.deviceRevision>1,
                "kicked TV loses primary status immediately");
            check(removed.playing&&removed.position>=118,
                "loss of TV does not stop other devices' playback clock");
        }finally{Files.deleteIfExists(media);}
        System.out.println("PASS EcosystemHandoffTest: "+checked+" assertions");
    }
}
