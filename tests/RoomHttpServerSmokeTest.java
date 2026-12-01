import es.cinemazero.core.SharedRoom;
import es.cinemazero.core.RoomHttpServer;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

/** Run on the desktop with only a JDK (no Android SDK needed). */
public class RoomHttpServerSmokeTest {
    private static String cookie="",owner="";
    static void eq(boolean value, String what) { if (!value) throw new AssertionError(what); }
    static HttpURLConnection connect(String url, String method) throws Exception {
        HttpURLConnection conn=(HttpURLConnection)new URL(url).openConnection();
        conn.setRequestMethod(method); conn.setConnectTimeout(3000); conn.setReadTimeout(5000);
        if(!cookie.isEmpty())conn.setRequestProperty("Cookie",cookie);
        if(!owner.isEmpty())conn.setRequestProperty("X-Cinema-Owner",owner);
        return conn;
    }
    static int rawStatus(int port,String request)throws Exception{
        try(Socket socket=new Socket("127.0.0.1",port)){
            socket.setSoTimeout(3000);
            socket.getOutputStream().write(request.getBytes(StandardCharsets.UTF_8));
            socket.getOutputStream().flush();
            socket.shutdownOutput();
            BufferedReader reader=new BufferedReader(new InputStreamReader(socket.getInputStream(),StandardCharsets.US_ASCII));
            String first=reader.readLine();
            if(first==null)return -1;
            return Integer.parseInt(first.split(" ")[1]);
        }
    }
    static void delayedRejectedPost(int port,String target,String headers,int status)throws Exception{
        byte[] body="action=play".getBytes(StandardCharsets.US_ASCII);
        try(Socket socket=new Socket("127.0.0.1",port)){
            socket.setSoTimeout(3000);socket.setTcpNoDelay(true);
            String request="POST "+target+" HTTP/1.1\r\nHost: 127.0.0.1:"+port+"\r\n"+
                headers+"Content-Length: "+body.length+"\r\nConnection: close\r\n\r\n";
            OutputStream out=socket.getOutputStream();
            out.write(request.getBytes(StandardCharsets.US_ASCII));out.flush();
            BufferedReader reader=new BufferedReader(new InputStreamReader(socket.getInputStream(),StandardCharsets.UTF_8));
            String line=reader.readLine();
            eq(line!=null&&line.startsWith("HTTP/1.1 "+status+" "),"early rejection does not wait for body");
            out.write(body);out.flush();socket.shutdownOutput();
            int contentLength=-1;
            while((line=reader.readLine())!=null&&!line.isEmpty()){
                if(line.toLowerCase(java.util.Locale.ROOT).startsWith("content-length:"))
                    contentLength=Integer.parseInt(line.substring(15).trim());
            }
            StringBuilder reply=new StringBuilder();int ch;
            while((ch=reader.read())!=-1)reply.append((char)ch);
            eq(contentLength>=0&&reply.toString().getBytes(StandardCharsets.UTF_8).length==contentLength,
                "complete rejection response without TCP reset");
        }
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
                        delayedRejectedPost(server.port(),"/api/control/"+room.token,"X-Cinema-Control: 1\r\n",401);
            HttpURLConnection noToken=connect(base+"/room/invalid","GET");
            eq(noToken.getResponseCode()==404,"token protection"); noToken.disconnect();
            HttpURLConnection roomHtml=connect(base+server.path(),"GET");
            eq(roomHtml.getResponseCode()==200,"room html 200");
            String contents=new String(roomHtml.getInputStream().readAllBytes(),StandardCharsets.UTF_8);
            eq(contents.contains("Test room")&&contents.contains(room.token),"html template expansion");roomHtml.disconnect();
            HttpURLConnection unauth=connect(base+"/media/"+room.token,"GET");
            eq(unauth.getResponseCode()==401,"private media denies unauthenticated browsers");unauth.disconnect();
            byte[] incorrect="code=badbad".getBytes(StandardCharsets.UTF_8);
            HttpURLConnection wrong=connect(base+"/api/join/"+room.token,"POST");
            wrong.setDoOutput(true);wrong.setFixedLengthStreamingMode(incorrect.length);
            wrong.setRequestProperty("X-Cinema-Control","1");
            try(OutputStream out=wrong.getOutputStream()){out.write(incorrect);}
            eq(wrong.getResponseCode()==403,"wrong room PIN rejected");
            wrong.disconnect();
            byte[] joinForm=("code="+room.access.pin).getBytes(StandardCharsets.UTF_8);
            HttpURLConnection join=connect(base+"/api/join/"+room.token,"POST");
            join.setDoOutput(true);join.setFixedLengthStreamingMode(joinForm.length);
            join.setRequestProperty("X-Cinema-Control","1");
            join.setRequestProperty("X-Cinema-Owner",room.access.ownerSecret);
            try(OutputStream out=join.getOutputStream()){out.write(joinForm);}
            eq(join.getResponseCode()==200,"PIN login works");
            cookie=join.getHeaderField("Set-Cookie").split(";")[0];
            owner=room.access.ownerSecret;
            String target="/api/control/"+room.token;
            long rejectedRevision=room.snapshot().revision;
            delayedRejectedPost(server.port(),target,"Cookie: "+cookie+"\r\nX-Cinema-Owner: "+owner+"\r\n",403);
            eq(room.snapshot().revision==rejectedRevision,"rejected delayed body cannot mutate room");
            String prefix="POST "+target+" HTTP/1.1\r\nHost: 127.0.0.1:"+server.port()+"\r\n"+
                "Cookie: "+cookie+"\r\nX-Cinema-Owner: "+owner+"\r\nX-Cinema-Control: 1\r\n";
            String form="action=play";
            long initialRevision=room.snapshot().revision;
            String[] malformedHeaders={
                "Content-Length: 11\r\nContent-Length: 11\r\n",
                "Content-Length: 11\r\nTransfer-Encoding: chunked\r\n",
                "Content-Length : 11\r\n",
                "Content-Length: 11\r\nBrokenHeader\r\n",
                "Content-Length: 11\r\nCookie: "+cookie+"\r\n"
            };
            for(String malformed:malformedHeaders){
                eq(rawStatus(server.port(),prefix+malformed+"\r\n"+form)==400,
                    "ambiguous HTTP framing rejected");
                eq(room.snapshot().revision==initialRevision,"invalid headers cannot mutate room");
            }
            String[] badForms={"action=play&action=pause","action=play&%61ction=pause",
                "action=%","action=%GG","=play","action=play&&time=0","action=play&"};
            for(String bad:badForms){
                eq(rawStatus(server.port(),prefix+"Content-Length: "+bad.getBytes(StandardCharsets.UTF_8).length+
                    "\r\n\r\n"+bad)==400,"invalid form rejected: "+bad);
                eq(room.snapshot().revision==initialRevision,"invalid form cannot mutate room");
            }
            eq(rawStatus(server.port(),"GET /room/"+room.token+" HTTP/1.1\r\nHost: localhost\r\n")==400,
                "EOF before header terminator cannot dispatch request");
            String login=new String(join.getInputStream().readAllBytes(),StandardCharsets.UTF_8);
            eq(login.contains("\"owner\":true"),"owner identified by server");
            join.disconnect();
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
                  +"X-Cinema-Owner: "+owner+"\r\n"
                  +"Cookie: "+cookie+"\r\n"
                  +"Content-Length: "+action.length+"\r\nConnection: close\r\n\r\n"
                  +new String(action, StandardCharsets.UTF_8);
                foreign.getOutputStream().write(request.getBytes(StandardCharsets.UTF_8));
                String firstLine=new BufferedReader(new InputStreamReader(foreign.getInputStream(),StandardCharsets.UTF_8)).readLine();
                eq(firstLine!=null&&firstLine.startsWith("HTTP/1.1 403"),"foreign origin rejected");
            }
            // Even with the correct PIN, a guest cannot mutate controls by default.
            owner="";
            HttpURLConnection unauthorizedControl=connect(base+"/api/control/"+room.token,"POST");
            unauthorizedControl.setDoOutput(true);
            unauthorizedControl.setFixedLengthStreamingMode(action.length);
            unauthorizedControl.setRequestProperty("X-Cinema-Control","1");
            try(OutputStream out=unauthorizedControl.getOutputStream()){out.write(action);}
            eq(unauthorizedControl.getResponseCode()==403,"guest control rejected without host permission");
            unauthorizedControl.disconnect();
            byte[] enable="allow=true".getBytes(StandardCharsets.UTF_8);
            HttpURLConnection guestPermission=connect(base+"/api/permissions/"+room.token,"POST");
            guestPermission.setDoOutput(true);
            guestPermission.setFixedLengthStreamingMode(enable.length);
            guestPermission.setRequestProperty("X-Cinema-Control","1");
            try(OutputStream out=guestPermission.getOutputStream()){out.write(enable);}
            eq(guestPermission.getResponseCode()==403,"guest cannot enable own control");
            guestPermission.disconnect();
            owner=room.access.ownerSecret;
            HttpURLConnection hostPermission=connect(base+"/api/permissions/"+room.token,"POST");
            hostPermission.setDoOutput(true);
            hostPermission.setFixedLengthStreamingMode(enable.length);
            hostPermission.setRequestProperty("X-Cinema-Control","1");
            try(OutputStream out=hostPermission.getOutputStream()){out.write(enable);}
            eq(hostPermission.getResponseCode()==200,"host can permit guest controls");
            hostPermission.disconnect();
            eq(room.snapshot().guestControls,"permission is saved in room state");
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
            // End of video / Short must stop the room clock exactly once.
            room.command("seek", 8);
            SharedRoom.Snapshot beforeEnd=room.command("play",0);
            SharedRoom.Snapshot ended=room.command("end",10,beforeEnd.revision);
            eq(!ended.playing&&ended.ended,"video ending is terminal and stopped");
            eq(Math.abs(ended.position-10)<0.001,"ended clock clamped at actual duration");
            long endingRevision=ended.revision;
            Thread.sleep(120);
            eq(Math.abs(room.snapshot().position-10)<0.001,"room clock does not advance after end");
            eq(room.command("end",10,beforeEnd.revision).revision==endingRevision,"duplicate end is idempotent");
            eq(room.command("play",0).ended,"stale play cannot restart an ended room");
            SharedRoom.Snapshot replay=room.command("replay",0);
            eq(replay.playing&&!replay.ended,"explicit replay reopens room");
            eq(replay.position>=0&&replay.position<1,"explicit replay starts at zero");
            SharedRoom.Snapshot stale=room.command("end",10,beforeEnd.revision);
            eq(stale.playing&&!stale.ended,"delayed END does not stop intentional replay");
            SharedRoom.Snapshot afterSeek=room.command("seek",3);
            eq(!afterSeek.ended,"manual seek clears terminal state");
            SharedRoom.Snapshot endedAgain=room.command("end",10,afterSeek.revision);
            eq(endedAgain.ended&&!endedAgain.playing,"end after seek is applied once");
            // HTTP route must carry the expected revision and return ended=true.
            room.command("replay",0);
            long revision=room.snapshot().revision;
            byte[] endAction=("action=end&time=11&revision="+revision).getBytes(StandardCharsets.UTF_8);
            HttpURLConnection finish=connect(base+"/api/control/"+room.token,"POST");
            finish.setDoOutput(true);
            finish.setFixedLengthStreamingMode(endAction.length);
            finish.setRequestProperty("X-Cinema-Control","1");
            try(OutputStream out=finish.getOutputStream()){out.write(endAction);}
            eq(finish.getResponseCode()==200,"HTTP end control accepted");
            String endedJson=new String(finish.getInputStream().readAllBytes(),StandardCharsets.UTF_8);
            eq(endedJson.contains("\"ended\":true")&&endedJson.contains("\"playing\":false"),
               "HTTP clients observe terminal state");
            finish.disconnect();
            // Playlist API is owner-only, independent of guest playback permissions.
            byte[] queued=("action=add&title=Un+Short&url="+
                java.net.URLEncoder.encode("https://www.youtube.com/shorts/M7lc1UVf-VE","UTF-8"))
                .getBytes(StandardCharsets.UTF_8);
            HttpURLConnection addQueue=connect(base+"/api/queue/"+room.token,"POST");
            addQueue.setDoOutput(true);addQueue.setFixedLengthStreamingMode(queued.length);
            addQueue.setRequestProperty("X-Cinema-Control","1");
            try(OutputStream out=addQueue.getOutputStream()){out.write(queued);}
            eq(addQueue.getResponseCode()==200,"host adds YouTube to queue");
            String queueJson=new String(addQueue.getInputStream().readAllBytes(),StandardCharsets.UTF_8);
            eq(queueJson.contains("\"format\":\"youtube\""),"queue advertises official YouTube");
            eq(queueJson.contains("\"autoNext\":true"),"auto-next defaults to enabled");
            addQueue.disconnect();
            owner="";byte[] step="action=next".getBytes(StandardCharsets.UTF_8);
            HttpURLConnection forbiddenNext=connect(base+"/api/queue/"+room.token,"POST");
            forbiddenNext.setDoOutput(true);forbiddenNext.setFixedLengthStreamingMode(step.length);
            forbiddenNext.setRequestProperty("X-Cinema-Control","1");
            try(OutputStream out=forbiddenNext.getOutputStream()){out.write(step);}
            eq(forbiddenNext.getResponseCode()==403,"guest cannot skip host-managed queue");
            forbiddenNext.disconnect();
            owner=room.access.ownerSecret;
            HttpURLConnection queueNext=connect(base+"/api/queue/"+room.token,"POST");
            queueNext.setDoOutput(true);queueNext.setFixedLengthStreamingMode(step.length);
            queueNext.setRequestProperty("X-Cinema-Control","1");
            try(OutputStream out=queueNext.getOutputStream()){out.write(step);}
            eq(queueNext.getResponseCode()==200,"host next changes source");
            String current=new String(queueNext.getInputStream().readAllBytes(),StandardCharsets.UTF_8);
            eq(current.contains("\"queueIndex\":1")&&
                current.contains("\"sourceEpoch\":2"),"source and revision advanced together");
            queueNext.disconnect();
            SharedRoom.Snapshot active=room.snapshot();
            long currentId=room.currentSource().id;
            String scoped="action=seek&time=2&controlSource="+currentId+"&controlEpoch="+active.sourceEpoch+"&controlGeneration="+active.stateGeneration;
            String[] staleControls={
                "action=seek&time=99&controlSource=1&controlEpoch="+active.sourceEpoch+"&controlGeneration="+active.stateGeneration,
                "action=seek&time=99&controlSource="+currentId+"&controlEpoch=1&controlGeneration="+active.stateGeneration,
                "action=seek&time=99&controlSource="+currentId+"&controlEpoch="+active.sourceEpoch+"&controlGeneration="+(active.stateGeneration+1)
            };
            for(String staleControl:staleControls){
                eq(rawStatus(server.port(),prefix+"Content-Length: "+staleControl.length()+"\r\n\r\n"+staleControl)==409,"stale browser control rejected");
                eq(room.snapshot().revision==active.revision,"stale browser control cannot mutate new source");
            }
            String partial="action=seek&controlSource="+currentId;
            eq(rawStatus(server.port(),prefix+"Content-Length: "+partial.length()+"\r\n\r\n"+partial)==400,"partial source reference rejected");
            eq(room.snapshot().revision==active.revision,"partial reference cannot change room");
            eq(rawStatus(server.port(),prefix+"Content-Length: "+scoped.length()+"\r\n\r\n"+scoped)==200,"current browser control accepted");
            eq(room.snapshot().revision>active.revision,"current browser control mutates room");
            HttpURLConnection youtubeMedia=connect(base+"/media/"+room.token,"GET");
            eq(youtubeMedia.getResponseCode()==404,"queued YouTube never proxied as video");
            youtubeMedia.disconnect();
            byte[] back="action=previous".getBytes(StandardCharsets.UTF_8);
            HttpURLConnection previous=connect(base+"/api/queue/"+room.token,"POST");
            previous.setDoOutput(true);previous.setFixedLengthStreamingMode(back.length);
            previous.setRequestProperty("X-Cinema-Control","1");
            try(OutputStream out=previous.getOutputStream()){out.write(back);}
            eq(previous.getResponseCode()==200,"host previous restores local MP4");
            previous.disconnect();
            // Once the current video changes, delayed byte-range requests must
            // not receive bytes belonging to a different queue item.
            HttpURLConnection staleMedia=connect(base+"/media/"+room.token+"?source=2","GET");
            eq(staleMedia.getResponseCode()==410,"stale source ID rejected");
            staleMedia.disconnect();
            HttpURLConnection staleInitial=connect(base+"/media/"+room.token+"?source=initial","GET");
            eq(staleInitial.getResponseCode()==410,"initial source alias expires after switch");
            staleInitial.disconnect();
            HttpURLConnection restored=connect(base+"/media/"+room.token+"?source=1","GET");
            restored.setRequestProperty("Range","bytes=0-2");
            eq(restored.getResponseCode()==206,"current source ID serves local video after queued YouTube");
            eq(restored.getInputStream().readAllBytes().length==3,"restored local range bytes");
            restored.disconnect();
            System.out.println("PASS: media, CSRF, presence, clock, playlist HTTP, Shorts, stale END and replay");
        } finally {Files.deleteIfExists(temp);}
        // WebM must be sent with its actual MIME type (not video/mp4).
        // This checks HTTP delivery only; browser video codec support is separate.
        Path webm=Files.createTempFile("cinema-zero-webm-", ".webm");
        try {
            Files.write(webm,payload);
            SharedRoom webmRoom=new SharedRoom("WebM",webm.toFile(),null);
            try(RoomHttpServer server=new RoomHttpServer(webmRoom,0,html)){
                server.start();
                cookie="";owner="";
                String endpoint="http://127.0.0.1:"+server.port();
                byte[] form=("code="+webmRoom.access.pin).getBytes(StandardCharsets.UTF_8);
                HttpURLConnection authenticate=connect(endpoint+"/api/join/"+webmRoom.token,"POST");
                authenticate.setDoOutput(true);
                authenticate.setFixedLengthStreamingMode(form.length);
                authenticate.setRequestProperty("X-Cinema-Control","1");
                try(OutputStream out=authenticate.getOutputStream()){out.write(form);}
                eq(authenticate.getResponseCode()==200,"WebM room PIN login succeeds");
                cookie=authenticate.getHeaderField("Set-Cookie").split(";")[0];
                authenticate.disconnect();
                HttpURLConnection head=connect("http://127.0.0.1:"+server.port()+"/media/"+webmRoom.token,"HEAD");
                eq(head.getResponseCode()==200,"WebM HEAD supported");
                eq("video/webm".equals(head.getHeaderField("Content-Type")),"WebM correct content type");
                head.disconnect();
                HttpURLConnection range=connect("http://127.0.0.1:"+server.port()+"/media/"+webmRoom.token,"GET");
                range.setRequestProperty("Range","bytes=0-3");
                eq(range.getResponseCode()==206,"WebM byte range supported");
                eq(range.getInputStream().readAllBytes().length==4,"WebM range payload");
                range.disconnect();
            }
        }finally {Files.deleteIfExists(webm);}
    }
}
