import es.cinemazero.core.RoomHttpServer;
import es.cinemazero.core.SharedRoom;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.regex.*;

public final class CastAdaptiveHttpTest {
    private static int assertions;
    private static void check(boolean yes,String message){
        assertions++;if(!yes)throw new AssertionError(message);
    }
    private static final class Reply {
        final int code;final String text,cookie,cors;
        Reply(int code,String text,String cookie,String cors){
            this.code=code;this.text=text;this.cookie=cookie;this.cors=cors;
        }
    }
    private static Reply request(String base,String path,String method,String data,
                                 String cookie,String owner)throws Exception{
        HttpURLConnection c=(HttpURLConnection)new URL(base+path).openConnection();
        c.setRequestMethod(method);c.setConnectTimeout(2000);c.setReadTimeout(2000);
        if(cookie!=null)c.setRequestProperty("Cookie",cookie);
        if(owner!=null)c.setRequestProperty("X-Cinema-Owner",owner);
        if(data!=null){
            byte[] bytes=data.getBytes(StandardCharsets.UTF_8);
            c.setDoOutput(true);c.setFixedLengthStreamingMode(bytes.length);
            c.setRequestProperty("Content-Type","application/x-www-form-urlencoded");
            c.setRequestProperty("X-Cinema-Control","1");
            try(OutputStream out=c.getOutputStream()){out.write(bytes);}
        }
        int status=c.getResponseCode();
        String setCookie=c.getHeaderField("Set-Cookie");
        String cors=c.getHeaderField("Access-Control-Allow-Origin");
        InputStream input=status<400?c.getInputStream():c.getErrorStream();
        String content=input==null?"":new String(input.readAllBytes(),StandardCharsets.UTF_8);
        c.disconnect();
        return new Reply(status,content,setCookie==null?"":setCookie.split(";")[0],cors);
    }
    private static String path(String response){
        Matcher match=Pattern.compile("\"path\":\"([^\"]+)\"").matcher(response);
        if(!match.find())throw new AssertionError("grant lacks path");
        return match.group(1);
    }
    private static void test(String format)throws Exception{
        SharedRoom room=new SharedRoom("Adaptive",
            null,"https://media.example.org/video/master."+(format.equals("hls")?"m3u8":"mpd"));
        try(RoomHttpServer server=new RoomHttpServer(room,0,"<html></html>")){
            server.start();
            String base="http://127.0.0.1:"+server.port();
            Reply owner=request(base,"/api/join/"+room.token,"POST",
                "code="+room.access.pin,null,room.access.ownerSecret);
            check(owner.code==200,"owner joined");
            Reply issue=request(base,"/api/cast/"+room.token,"POST","action=issue",
                owner.cookie,room.access.ownerSecret);
            check(issue.code==200,"host may issue adaptive "+format+" Cast ticket");
            check(issue.text.contains("\"format\":\""+format+"\""),"ticket format matches "+format);
            String master=path(issue.text);
            Reply cors=request(base,master,"OPTIONS",null,null,null);
            check(cors.code==204&&"*".equals(cors.cors),"valid adaptive master preflight");
            String prefix="/cast/"+room.token+"/";
            String bearer=master.substring(master.indexOf("ticket=")+7).split("&")[0];
            String child=prefix+bearer+"/"+room.currentSource().id+"/"+format+"/item/forged.sig";
            check(request(base,child,"GET",null,null,null).code==403,
                "unknown signed adaptive "+format+" segment rejected");
            check(request(base,master.replaceFirst("ticket=[A-Za-z0-9_-]+","ticket=forged"),
                "GET",null,null,null).code==403,"forged adaptive bearer rejected");
            check(request(base,child.replace("/"+bearer+"/","/forged/"),
                "OPTIONS",null,null,null).code==403,"forged segment preflight rejected");
        }
    }
    public static void main(String[] args)throws Exception {
        test("hls");test("dash");
        System.out.println("PASS CastAdaptiveHttpTest: "+assertions+" assertions");
    }
}
