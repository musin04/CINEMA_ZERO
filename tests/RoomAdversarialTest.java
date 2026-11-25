import es.cinemazero.core.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.lang.reflect.Field;

/** One combined fault scenario on actual JVM room + TCP server. No Android or Internet. */
public final class RoomAdversarialTest {
    private static int checks;
    private static void check(boolean value,String message){checks++;if(!value)throw new AssertionError(message);}
    private static Object field(Object target,String name)throws Exception{
        Field f=target.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(target);
    }
    private static int request(String url,String cookie,String owner,String body)throws Exception{
        HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
        c.setConnectTimeout(2500);c.setReadTimeout(12000);
        c.setRequestProperty("Connection","close");
        if(cookie!=null)c.setRequestProperty("Cookie",cookie);
        if(owner!=null)c.setRequestProperty("X-Cinema-Owner",owner);
        try{
            if(body!=null){
                c.setRequestMethod("POST");c.setDoOutput(true);
                c.setRequestProperty("X-Cinema-Control","1");
                byte[] bytes=body.getBytes(StandardCharsets.UTF_8);
                c.setFixedLengthStreamingMode(bytes.length);
                try(OutputStream out=c.getOutputStream()){out.write(bytes);}
            }
            return c.getResponseCode();
        }finally{c.disconnect();}
    }
    private static void await(java.util.function.BooleanSupplier condition,String label)throws Exception{
        long deadline=System.nanoTime()+5_000_000_000L;
        while(!condition.getAsBoolean()&&System.nanoTime()<deadline)Thread.sleep(5);
        check(condition.getAsBoolean(),label);
    }
    public static void main(String[] args)throws Exception{
        Path movie=Files.createTempFile("cinema-adversarial-",".mp4");
        try{
            Files.write(movie,new byte[]{1,2,3,4});
            for(int scenario=0;scenario<3;scenario++)run(movie,scenario);
        }finally{Files.deleteIfExists(movie);}
        System.out.println("PASS RoomAdversarialTest: "+checks+" checks across 3 combined fault scenarios");
    }
    private static void run(Path movie,int scenario)throws Exception{
        AtomicLong time=new AtomicLong(1);
        AtomicReference<CountDownLatch> authObserved=new AtomicReference<>();
        SharedRoom room=new SharedRoom("Adversarial",movie.toFile(),null,null,null,null,()->{
            long now=time.get();
            CountDownLatch observed=authObserved.getAndSet(null);
            if(observed!=null)observed.countDown();
            return now;
        });
        String oldCookie="cz_session="+room.access.join(room.access.pin,"guest");
        room.setGuestControls(true,true);
        room.queueCommand("add","https://cdn.example.com/second.mp4","Second",0);
        long oldRevision=room.command("play",0).revision;
        CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);
        AtomicInteger nativeCalls=new AtomicInteger();
        ExecutorService workers=Executors.newFixedThreadPool(6);
        List<Socket> partial=new ArrayList<>();
        try(RoomHttpServer server=new RoomHttpServer(room,0,"<html>OK</html>")){
            server.start();
            int port=server.port();
            String base="http://127.0.0.1:"+port;
            String live=base+"/api/live/"+room.token,control=base+"/api/control/"+room.token;
            String state=base+"/api/state/"+room.token;
            server.setLiveSession(new LiveSession(){
                public String statusJson(){
                    nativeCalls.incrementAndGet();entered.countDown();
                    try{if(!release.await(20,TimeUnit.SECONDS))throw new IllegalStateException("test timeout");}
                    catch(InterruptedException stop){Thread.currentThread().interrupt();throw new IllegalStateException(stop);}
                    return "{\"active\":true}";
                }
                public void offer(String id,String sdp){}
                public String poll(String id){return "{}";}
                public void candidate(String id,String mid,int line,String data){}
                public void leave(String id){}
            });
            List<Future<Integer>> liveRequests=new ArrayList<>();
            for(int i=0;i<3;i++)liveRequests.add(workers.submit(()->request(live,oldCookie,null,null)));
            check(entered.await(5,TimeUnit.SECONDS),"native dependency reached");
            Semaphore lane=(Semaphore)field(server,"liveSlots");
            await(()->lane.availablePermits()==0,"LIVE saturated");
            check(request(live,oldCookie,null,null)==503,"overflow rejected under native stall");
            for(int i=0;i<6;i++){
                Socket s=new Socket("127.0.0.1",port);partial.add(s);
                s.getOutputStream().write("GET /room/".getBytes(StandardCharsets.US_ASCII));s.getOutputStream().flush();
            }
            // Old authorized request has entered HTTP but its body is deliberately delayed.
            Socket delayed=new Socket("127.0.0.1",port);partial.add(delayed);delayed.setSoTimeout(12000);
            String body="action=seek&time=999";
            CountDownLatch auth=new CountDownLatch(1);authObserved.set(auth);
            String headers="POST /api/control/"+room.token+" HTTP/1.1\r\nHost: 127.0.0.1:"+port+
                "\r\nCookie: "+oldCookie+"\r\nX-Cinema-Control: 1\r\nContent-Length: "+body.length()+"\r\n\r\n";
            delayed.getOutputStream().write(headers.getBytes(StandardCharsets.US_ASCII));delayed.getOutputStream().flush();
            check(auth.await(5,TimeUnit.SECONDS),"delayed request reached session gate");
            // Synchronize with the in-flight access check before changing virtual time.
            synchronized(room.access){}
            time.addAndGet(10_800_000L);
            ((ServerSocket)field(server,"listening")).close();
            await(()->server.isServing()&&server.listenerRecoveryCount()==1,"listener recovered under simultaneous faults");
            check(server.port()==port,"invitation port preserved");
            String fresh="cz_session="+room.access.join(room.access.pin,"owner");
            check(request(state,fresh,null,null)==200,"fresh control traffic remains available");
            SharedRoom.Snapshot switched=room.queueCommand("next",null,null,0);
            check(switched.sourceEpoch==2,"new source selected");
            room.command("pause",0);
            long before=room.snapshot().revision;
            String tag="adversarial_seek_0001";
            CountDownLatch go=new CountDownLatch(1);
            String[] commands={"action=seek&time=37&commandId="+tag,
                "action=seek&time=37&commandId="+tag,"action=end&time=10&revision="+oldRevision};
            List<Future<Integer>> controlRequests=new ArrayList<>();
            for(int i=0;i<3;i++){
                final String command=commands[(i+scenario)%3];
                controlRequests.add(workers.submit(()->{go.await();return request(control,fresh,room.access.ownerSecret,command);}));
            }
            go.countDown();
            delayed.getOutputStream().write(body.getBytes(StandardCharsets.US_ASCII));delayed.getOutputStream().flush();
            String status=new BufferedReader(new InputStreamReader(delayed.getInputStream(),StandardCharsets.US_ASCII)).readLine();
            check(status!=null&&(status.startsWith("HTTP/1.1 401")||status.startsWith("HTTP/1.1 403")),
                "expired in-flight request cannot commit");
            for(Future<Integer> result:controlRequests)check(result.get(12,TimeUnit.SECONDS)==200,"valid or stale no-op command handled");
            room.setGuestControls(false,true);
            check(request(control,fresh,null,"action=play")==403,"revocation rejects a valid session without owner secret");
            SharedRoom.Snapshot finalState=room.snapshot();
            check(finalState.revision==before+1,"duplicate command and stale END cause exactly one mutation");
            check(finalState.queueIndex==1&&finalState.sourceEpoch==2,"old END cannot skip new video");
            check(!finalState.playing&&!finalState.ended&&finalState.position==37,"authoritative playhead preserved");
            release.countDown();
            for(Future<Integer> result:liveRequests)check(result.get(12,TimeUnit.SECONDS)==401,"expired LIVE response rejected");
            check(nativeCalls.get()==1,"expired queued requests never touch native dependency");
            await(()->lane.availablePermits()==3,"LIVE capacity recovered");
            check(request(live,fresh,null,null)==200,"fresh session can use recovered LIVE");
            check(request(state,oldCookie,null,null)==401,"expired cookie remains invalid after recovery");
        }finally{
            release.countDown();
            for(Socket s:partial)try{s.close();}catch(IOException ignored){}
            workers.shutdownNow();
            workers.awaitTermination(5,TimeUnit.SECONDS);
        }
    }
}
