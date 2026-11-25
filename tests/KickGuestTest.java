import es.cinemazero.core.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

public final class KickGuestTest {
    static int checks;
    static void ok(boolean pass,String message){checks++;if(!pass)throw new AssertionError(message);}
    static HttpURLConnection request(String url,String method,String cookie,String owner,String body)throws Exception{
        HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
        c.setConnectTimeout(2000);c.setReadTimeout(2000);c.setRequestMethod(method);
        c.setInstanceFollowRedirects(false);
        if(cookie!=null)c.setRequestProperty("Cookie",cookie);
        if(owner!=null)c.setRequestProperty("X-Cinema-Owner",owner);
        if(body!=null){
            c.setDoOutput(true);c.setRequestProperty("X-Cinema-Control","1");
            c.setRequestProperty("Content-Type","application/x-www-form-urlencoded");
            byte[] bytes=body.getBytes(StandardCharsets.UTF_8);
            c.setFixedLengthStreamingMode(bytes.length);
            try(OutputStream out=c.getOutputStream()){out.write(bytes);}
        }
        return c;
    }
    private static final class Live implements LiveSession {
        String lastLeave;
        public String statusJson(){return "{\"active\":true}";}
        public String poll(String id){return "{}";}
        public void offer(String id,String sdp){}
        public void candidate(String id,String mid,int line,String sdp){}
        public void leave(String id){lastLeave=id;}
    }
    public static void main(String[] args)throws Exception{
        Path file=Files.createTempFile("cinema-nexus-kick-",".mp4");
        Files.write(file,new byte[]{1,2,3,4});
        try{
            SharedRoom room=new SharedRoom("Kick",file.toFile(),null);
            try(RoomHttpServer server=new RoomHttpServer(room,0,"<html>__ROOM_TITLE__</html>")){
                server.start();
                String url="http://127.0.0.1:"+server.port();
                String ownerCookie="cz_session="+room.access.join(room.access.pin,"127.0.0.8");
                String guestCookie="cz_session="+room.access.join(room.access.pin,"127.0.0.1");
                String thirdCookie="cz_session="+room.access.join(room.access.pin,"127.0.0.2");
                String guestId="guestsample12345678901";
                String ownerId="ownersample12345678901";
                room.access.bindPresence(ownerCookie,ownerId);
                room.heartbeat(ownerId,"ready","Owner",true);
                room.access.bindPresence(guestCookie,guestId);
                room.heartbeat(guestId,"playing","Guest",false);
                Live live=new Live();server.setLiveSession(live);
                String liveId="livestream123456789012";
                room.access.bindLivePeer(guestCookie,liveId);
                HttpURLConnection rejected=request(url+"/api/kick/"+room.token,"POST",
                    thirdCookie,null,"id="+guestId);
                ok(rejected.getResponseCode()==403,"guest cannot kick another guest");
                rejected.disconnect();
                HttpURLConnection ownerDenied=request(url+"/api/kick/"+room.token,"POST",
                    ownerCookie,room.access.ownerSecret,"id="+ownerId);
                ok(ownerDenied.getResponseCode()==404,"host identity cannot be removed");
                ownerDenied.disconnect();
                HttpURLConnection kicked=request(url+"/api/kick/"+room.token,"POST",
                    ownerCookie,room.access.ownerSecret,"id="+guestId);
                ok(kicked.getResponseCode()==200,"owner expels authorized guest");
                kicked.disconnect();
                ok(liveId.equals(live.lastLeave),"kicked WebRTC peer is closed");
                ok(!room.access.authenticated(guestCookie),"guest's PIN session revoked");
                ok(room.access.authenticated(ownerCookie),"host keeps access");
                ok(room.access.authenticated(thirdCookie),"other guests keep their sessions");
                ok(!room.snapshot().toJson().contains(guestId),"participant removed");
                HttpURLConnection old=request(url+"/api/state/"+room.token,"GET",guestCookie,null,null);
                ok(old.getResponseCode()==401,"kicked guest cannot read HTTP room");
                old.disconnect();
                HttpURLConnection other=request(url+"/api/state/"+room.token,"GET",thirdCookie,null,null);
                ok(other.getResponseCode()==200,"unaffected guest keeps playback");
                other.disconnect();
                boolean denied=false;
                try{room.access.join(room.access.pin,"127.0.0.1");}
                catch(SecurityException expected){denied=true;}
                ok(denied,"guest address is temporarily refused rejoin");
                ok(room.access.join(room.access.pin,"127.0.0.3").length()==48,
                    "different LAN guest can still join");
                denied=false;
                try{room.access.bindPresence(thirdCookie,ownerId);}
                catch(SecurityException expected){denied=true;}
                ok(denied,"guest session cannot claim host presence ID");
                // Model competing HTTP requests: regardless of scheduling, an
                // expelled participant must not reappear due to an in-flight heartbeat.
                java.util.concurrent.ExecutorService workers=java.util.concurrent.Executors.newFixedThreadPool(2);
                try{
                    for(int round=0;round<16;round++){
                        final String client="raceParticipant"+round;
                        final String cookie="cz_session="+room.access.join(room.access.pin,"race-"+round);
                        room.access.bindPresence(cookie,client);
                        room.heartbeat(client,"ready","Race",false);
                        java.util.concurrent.CountDownLatch start=new java.util.concurrent.CountDownLatch(1);
                        java.util.concurrent.Future<Integer> heartbeat=workers.submit(()->{
                            start.await();
                            HttpURLConnection c=request(url+"/api/presence/"+room.token,"POST",
                                cookie,null,"id="+client+"&status=playing&name=Race");
                            try{return c.getResponseCode();}finally{c.disconnect();}
                        });
                        java.util.concurrent.Future<Integer> kick=workers.submit(()->{
                            start.await();
                            HttpURLConnection c=request(url+"/api/kick/"+room.token,"POST",
                                ownerCookie,room.access.ownerSecret,"id="+client);
                            try{return c.getResponseCode();}finally{c.disconnect();}
                        });
                        start.countDown();
                        int heartStatus=heartbeat.get(8,java.util.concurrent.TimeUnit.SECONDS);
                        ok(heartStatus==200||heartStatus==401||heartStatus==403,"race heartbeat valid outcome");
                        ok(kick.get(8,java.util.concurrent.TimeUnit.SECONDS)==200,"race kick succeeded");
                        ok(!room.access.authenticated(cookie),"race cannot revive revoked cookie");
                        ok(!room.snapshot().participantsJson.contains(client),"race cannot resurrect expelled guest");
                    }
                }finally{workers.shutdownNow();}

            }
        }finally{Files.deleteIfExists(file);}
        System.out.println("PASS KickGuestTest: "+checks+" checks");
    }
}
