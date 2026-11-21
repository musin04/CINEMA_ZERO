import es.cinemazero.core.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Real loopback socket checks: guest DASH authentication, signed URL gating and source epoch. */
public final class DashHttpTest {
    static int checks;
    static void ok(boolean condition,String label){checks++;if(!condition)throw new AssertionError(label);}
    static HttpURLConnection req(String url,String cookie,String method)throws IOException{
        HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
        c.setConnectTimeout(2000);c.setReadTimeout(3000);c.setRequestMethod(method);
        if(cookie!=null)c.setRequestProperty("Cookie",cookie);
        return c;
    }
    public static void main(String[] args)throws Exception{
        SharedRoom room=new SharedRoom("DASH NEXUS",null,"https://cdn.example.com/movie.mpd");
        try(RoomHttpServer server=new RoomHttpServer(room,0,"<html>__ROOM_FORMAT__</html>")){
            server.setDashPlayer(new byte[]{65,66,67});
            server.start();
            String base="http://127.0.0.1:"+server.port();
            String authBase=base+"/dash/"+room.token;
            HttpURLConnection anonymous=req(authBase+"/master.mpd",null,"GET");
            ok(anonymous.getResponseCode()==401,"DASH requires authenticated PIN cookie");
            anonymous.disconnect();
            String session=room.access.join(room.access.pin,"127.0.0.1");
            String cookie="cz_session="+session;
            HttpURLConnection js=req(base+"/vendor/dash.min.js",cookie,"GET");
            ok(js.getResponseCode()==200,"offline DASH.js served behind room cookie");
            ok(Arrays.equals(js.getInputStream().readAllBytes(),new byte[]{65,66,67}),
                "DASH.js integrity on LAN transport");
            js.disconnect();
            HttpURLConnection denied=req(authBase+"/item/bad.sig/a.m4s",cookie,"GET");
            ok(denied.getResponseCode()==403,"invalid signed segment rejected before remote fetch");
            denied.disconnect();
            HttpURLConnection stale=req(authBase+"/master.mpd?source=99999",cookie,"GET");
            ok(stale.getResponseCode()==410,"stale MPD request never fetches another source");
            stale.disconnect();
            room.queueCommand("add","https://cdn.example.com/second.mp4","Second",0);
            room.queueCommand("next",null,null,0);
            HttpURLConnection nowInvalid=req(authBase+"/master.mpd",cookie,"GET");
            ok(nowInvalid.getResponseCode()==404,"old DASH endpoint disappears on source switch");
            nowInvalid.disconnect();
            HttpURLConnection other=req(base+"/api/state/"+room.token,cookie,"GET");
            ok(other.getResponseCode()==200,"existing room and queue remain functional");
            other.disconnect();
        }
        System.out.println("PASS DashHttpTest: "+checks+" checks");
    }
}
