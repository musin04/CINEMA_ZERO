import es.cinemazero.core.SharedRoom;
import es.cinemazero.core.RoomHttpServer;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

/** Run on the desktop with only a JDK (no Android SDK needed). */
public class RoomHttpServerSmokeTest {
    static void eq(boolean value, String what) { if (!value) throw new AssertionError(what); }
    static HttpURLConnection connect(String url, String method) throws Exception {
        HttpURLConnection conn=(HttpURLConnection)new URL(url).openConnection();
        conn.setRequestMethod(method); conn.setConnectTimeout(3000); conn.setReadTimeout(5000);
        return conn;
    }
    public static void main(String[] args) throws Exception {
        Path temp=Files.createTempFile("cinema-zero-test", ".mp4");
        byte[] payload=new byte[2048];
        for(int i=0;i<payload.length;i++)payload[i]=(byte)(i%251);
        Files.write(temp,payload);
        SharedRoom room=new SharedRoom("Test room",temp.toFile(),null);
        String html="<html><title>__ROOM_TITLE__</title><p>__ROOM_TOKEN__</p></html>";
        try(RoomHttpServer server=new RoomHttpServer(room,0,html)) {
            server.start();
            String base="http://127.0.0.1:"+server.port();
            HttpURLConnection noToken=connect(base+"/room/invalid","GET");
            eq(noToken.getResponseCode()==404,"token protection"); noToken.disconnect();
            HttpURLConnection roomHtml=connect(base+server.path(),"GET");
            eq(roomHtml.getResponseCode()==200,"room html 200");
            String contents=new String(roomHtml.getInputStream().readAllBytes(),StandardCharsets.UTF_8);
            eq(contents.contains("Test room")&&contents.contains(room.token),"html template expansion");roomHtml.disconnect();
            HttpURLConnection full=connect(base+"/media/"+room.token,"GET");
            eq(full.getResponseCode()==200,"full video 200");
            eq(java.util.Arrays.equals(full.getInputStream().readAllBytes(),payload),"full file matches");full.disconnect();
            HttpURLConnection part=connect(base+"/media/"+room.token,"GET");
            part.setRequestProperty("Range","bytes=500-1099");
            eq(part.getResponseCode()==206,"byte-range 206");
            eq(part.getHeaderField("Content-Range").equals("bytes 500-1099/2048"),"range header");
            eq(java.util.Arrays.equals(part.getInputStream().readAllBytes(),java.util.Arrays.copyOfRange(payload,500,1100)),"range content");part.disconnect();
            HttpURLConnection suffix=connect(base+"/media/"+room.token,"GET");
            suffix.setRequestProperty("Range","bytes=-15");
            eq(suffix.getResponseCode()==206,"suffix range 206");
            eq(suffix.getInputStream().readAllBytes().length==15,"suffix length");suffix.disconnect();
            HttpURLConnection invalid=connect(base+"/media/"+room.token,"GET");
            invalid.setRequestProperty("Range","bytes=999999-");
            eq(invalid.getResponseCode()==416,"invalid range 416");invalid.disconnect();
            HttpURLConnection play=connect(base+"/api/control/"+room.token,"POST");
            play.setDoOutput(true);
            byte[] action="action=play&time=6".getBytes(StandardCharsets.UTF_8);
            play.setFixedLengthStreamingMode(action.length);
            play.setRequestProperty("Content-Type","application/x-www-form-urlencoded");
            try(OutputStream out=play.getOutputStream()){out.write(action);}
            eq(play.getResponseCode()==200,"command 200");play.disconnect();
            Thread.sleep(200);
            HttpURLConnection state=connect(base+"/api/state/"+room.token,"GET");
            String json=new String(state.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            eq(json.contains("\"playing\":true"),"playing state");
            eq(json.contains("\"revision\":1"),"revision");state.disconnect();
            System.out.println("PASS: unauth 404, HTML, full MP4, ranges 206/416, synchronized state");
        } finally {Files.deleteIfExists(temp);}
    }
}
