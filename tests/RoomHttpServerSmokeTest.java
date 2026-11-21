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
            play.setRequestProperty("X-Cinema-Control","1");
            try(OutputStream out=play.getOutputStream()){out.write(action);}
            eq(play.getResponseCode()==200,"command 200");play.disconnect();
            HttpURLConnection forged=connect(base+"/api/control/"+room.token,"POST");
            forged.setDoOutput(true);
            forged.setFixedLengthStreamingMode(action.length);
            try(OutputStream out=forged.getOutputStream()){out.write(action);}
            eq(forged.getResponseCode()==403,"cross-site form cannot change playback");forged.disconnect();
            // HttpURLConnection may strip Origin: send a genuine raw HTTP request.
            try (Socket foreign = new Socket("127.0.0.1", server.port())) {
                foreign.setSoTimeout(3000);
                String request="POST /api/control/"+room.token+" HTTP/1.1\r\n"
                  +"Host: 127.0.0.1:"+server.port()+"\r\n"
                  +"Origin: https://attacker.invalid\r\n"
                  +"X-Cinema-Control: 1\r\n"
                  +"Content-Length: "+action.length+"\r\nConnection: close\r\n\r\n"
                  +new String(action, StandardCharsets.UTF_8);
                foreign.getOutputStream().write(request.getBytes(StandardCharsets.UTF_8));
                String firstLine=new BufferedReader(new InputStreamReader(foreign.getInputStream(),StandardCharsets.UTF_8)).readLine();
                eq(firstLine!=null&&firstLine.startsWith("HTTP/1.1 403"),"foreign origin rejected");
            }
            HttpURLConnection head=connect(base+"/media/"+room.token,"HEAD");
            eq(head.getResponseCode()==200,"head media 200");
            eq("2048".equals(head.getHeaderField("Content-Length")),"head length");head.disconnect();
            HttpURLConnection multirange=connect(base+"/media/"+room.token,"GET");
            multirange.setRequestProperty("Range","bytes=0-1,3-4");
            eq(multirange.getResponseCode()==416,"multirange rejected");multirange.disconnect();
            HttpURLConnection zero=connect(base+"/media/"+room.token,"GET");
            zero.setRequestProperty("Range","bytes=0-0");
            eq(zero.getResponseCode()==206,"one-byte range");
            eq(zero.getInputStream().readAllBytes().length==1,"one-byte data");zero.disconnect();
            Thread.sleep(200);
            HttpURLConnection state=connect(base+"/api/state/"+room.token,"GET");
            String json=new String(state.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            eq(json.contains("\"playing\":true"),"playing state");
            eq(json.contains("\"revision\":1"),"revision");state.disconnect();
            // Reproducing state is measured by actual device heartbeats, never
            // inferred from a server Play command alone.
            byte[] heartbeat="id=androidGuest001&status=playing".getBytes(StandardCharsets.UTF_8);
            HttpURLConnection presence=connect(base+"/api/presence/"+room.token,"POST");
            presence.setDoOutput(true);presence.setFixedLengthStreamingMode(heartbeat.length);
            presence.setRequestProperty("X-Cinema-Control","1");
            try(OutputStream out=presence.getOutputStream()){out.write(heartbeat);}
            eq(presence.getResponseCode()==200,"client heartbeat accepted");
            String presenceJson=new String(presence.getInputStream().readAllBytes(),StandardCharsets.UTF_8);
            eq(presenceJson.contains("\"connected\":1"),"one connected device");
            eq(presenceJson.contains("\"playingClients\":1"),"one genuinely playing device");
            presence.disconnect();
            byte[] blocked="id=anotherGuest001&status=blocked".getBytes(StandardCharsets.UTF_8);
            HttpURLConnection blockedPresence=connect(base+"/api/presence/"+room.token,"POST");
            blockedPresence.setDoOutput(true);blockedPresence.setFixedLengthStreamingMode(blocked.length);
            blockedPresence.setRequestProperty("X-Cinema-Control","1");
            try(OutputStream out=blockedPresence.getOutputStream()){out.write(blocked);}
            eq(blockedPresence.getResponseCode()==200,"blocked client heartbeat accepted");
            String mixed=new String(blockedPresence.getInputStream().readAllBytes(),StandardCharsets.UTF_8);
            eq(mixed.contains("\"connected\":2"),"two connected devices");
            eq(mixed.contains("\"playingClients\":1"),"do not falsely claim 2/2 playing");
            eq(mixed.contains("\"blocked\":1"),"blocked browser visible to users");
            blockedPresence.disconnect();
            HttpURLConnection badPresence=connect(base+"/api/presence/"+room.token,"POST");
            badPresence.setDoOutput(true);badPresence.setFixedLengthStreamingMode(blocked.length);
            try(OutputStream out=badPresence.getOutputStream()){out.write(blocked);}
            eq(badPresence.getResponseCode()==403,"unauthorized heartbeat rejected");
            badPresence.disconnect();
            // The room's clock is authoritative. A late phone cannot rewind
            // everyone with its own stale media time on Play or Pause.
            room.command("seek", 40);
            double starting=room.command("play",0).position;
            eq(starting>=40&&starting<41,"Play uses shared position, not stale local zero");
            Thread.sleep(100);
            double ongoing=room.command("play",0).position;
            eq(ongoing>=starting,"second Play cannot reset room");
            double paused=room.command("pause",0).position;
            eq(paused>=40,"stale local Pause cannot reset room");
            double resumed=room.command("play",0).position;
            eq(resumed>=40,"resume keeps authoritative playhead");
            System.out.println("PASS: LAN media ranges, CSRF/origin, real client presence and authoritative shared clock");
        } finally {Files.deleteIfExists(temp);}
    }
}
