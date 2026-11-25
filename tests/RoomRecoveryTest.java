import es.cinemazero.core.RoomHttpServer;
import es.cinemazero.core.SharedRoom;
import java.io.File;
import java.io.FileOutputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** Real JVM socket and credential regression for host process recovery. */
public final class RoomRecoveryTest {
    private static void check(boolean condition,String message) {
        if(!condition)throw new AssertionError(message);
    }
    private static void rejects(Runnable job,String reason) {
        try { job.run();throw new AssertionError("Accepted invalid "+reason); }
        catch(IllegalArgumentException expected) { /* fail closed */ }
    }
    public static void main(String[] args)throws Exception {
        File source=File.createTempFile("cinema-recovery-", ".mp4");
        try {
            try(FileOutputStream out=new FileOutputStream(source)) {
                out.write(new byte[]{0,0,0,1});
            }
            SharedRoom first=new SharedRoom("Pantalla",source,null);
            String oldCookie=first.access.join(first.access.pin,"127.0.0.1");
            check(first.access.authenticated("cz_session="+oldCookie),
                "First room failed to authenticate its cookie");
            SharedRoom restored=new SharedRoom("Pantalla",source,null,
                first.token,first.access.pin,first.access.ownerSecret);
            check(first.token.equals(restored.token),"Guest room URL must survive restart");
            check(first.access.pin.equals(restored.access.pin),"Guest PIN must survive restart");
            check(first.access.ownerSecret.equals(restored.access.ownerSecret),
                "Owner must keep the same secret");
            check(!restored.access.authenticated("cz_session="+oldCookie),
                "Old cookie cannot silently survive a process restart");
            String resumedCookie=restored.access.join(restored.access.pin,"127.0.0.1");
            check(restored.access.authenticated("cz_session="+resumedCookie),
                "Guest must rejoin with the unchanged private PIN");
            RoomHttpServer server=new RoomHttpServer(restored,0,
                "<!doctype html><html><body>OK</body></html>");
            check(!server.isServing(),"Not started cannot claim to be serving");
            try {
                server.start();
                check(server.isServing(),"Bound room socket must be visible");
                HttpURLConnection probe=(HttpURLConnection)new URL(
                    "http://127.0.0.1:"+server.port()+"/room/"+restored.token).openConnection();
                try {
                    probe.setConnectTimeout(2500);
                    probe.setReadTimeout(2500);
                    probe.setRequestMethod("HEAD");
                    check(probe.getResponseCode()==200,"Local browser URL must answer HEAD");
                } finally {probe.disconnect();}
            } finally {server.close();}
            check(!server.isServing(),"Closed socket must not show an active room");
            // Force the exact accept-loop failure without stopping the room.
            // Its port, authenticated session, queue and playhead must survive.
            try(RoomHttpServer healing=new RoomHttpServer(restored,0,"<html>OK</html>")){
                healing.start();
                int originalPort=healing.port();
                String cookie="cz_session="+resumedCookie;
                restored.command("seek",42);
                java.lang.reflect.Field listening=RoomHttpServer.class.getDeclaredField("listening");
                listening.setAccessible(true);
                for(int attempt=1;attempt<=3;attempt++){
                    ((java.net.ServerSocket)listening.get(healing)).close();
                    long deadline=System.nanoTime()+4_000_000_000L;
                    while((!healing.isServing()||healing.listenerRecoveryCount()!=attempt)&&
                        System.nanoTime()<deadline)Thread.sleep(10);
                    check(healing.isServing(),"listener autonomously rebinds");
                    check(healing.port()==originalPort,"invitation port remains stable");
                    check(healing.listenerRecoveryCount()==attempt,"bounded recovery counter");
                    HttpURLConnection state=(HttpURLConnection)new URL("http://127.0.0.1:"+
                        originalPort+"/api/state/"+restored.token).openConnection();
                    try{
                        state.setRequestProperty("Cookie",cookie);
                        state.setConnectTimeout(2000);state.setReadTimeout(2000);
                        check(state.getResponseCode()==200,"existing cookie survives listener recovery");
                        check(restored.snapshot().position==42,"recovery preserves paused playhead");
                    }finally{state.disconnect();}
                }
                ((java.net.ServerSocket)listening.get(healing)).close();
                Thread.sleep(1500);
                check(!healing.isServing()&&healing.listenerRecoveryCount()==3,
                    "persistent listener failure does not trigger infinite recovery");
            }
            // Hold more clients than the core HTTP worker count, so the
            // close path must release both active and queued sockets.
            for(int cycle=0;cycle<3;cycle++){
                RoomHttpServer candidate=new RoomHttpServer(restored,0,"<html>OK</html>");
                java.util.List<java.net.Socket> clients=new java.util.ArrayList<>();
                try{
                    candidate.start();
                    for(int i=0;i<18;i++){
                        java.net.Socket client=new java.net.Socket();
                        clients.add(client);
                        client.connect(new java.net.InetSocketAddress("127.0.0.1",candidate.port()),2000);
                        client.setSoTimeout(2000);
                        client.getOutputStream().write("GET /".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
                        client.getOutputStream().flush();
                    }
                    candidate.close();
                    for(java.net.Socket client:clients){
                        try{check(client.getInputStream().read()==-1,"Closed room must terminate incomplete HTTP requests");}
                        catch(java.net.SocketException reset){/* TCP reset is also an actual termination. */}
                    }
                    check(!candidate.isServing(),"Closed room cannot remain visible");
                    try{candidate.start();throw new AssertionError("Closed server must not restart its disposed executor");}
                    catch(java.io.IOException expected){/* a new server is required */}
                }finally{
                    candidate.close();
                    for(java.net.Socket client:clients)client.close();
                }
            }
            // A slow set of clients must not put fresh control traffic behind
            // the executor's old unbounded-in-time FIFO wait.
            try(RoomHttpServer busy=new RoomHttpServer(restored,0,"<html>OK</html>")){
                busy.start();
                java.util.List<java.net.Socket> partial=new java.util.ArrayList<>();
                try{
                    for(int i=0;i<12;i++){
                        java.net.Socket socket=new java.net.Socket("127.0.0.1",busy.port());
                        partial.add(socket);
                        socket.getOutputStream().write("GET /room/".getBytes(java.nio.charset.StandardCharsets.US_ASCII));
                        socket.getOutputStream().flush();
                    }
                    HttpURLConnection probe=(HttpURLConnection)new URL(
                        "http://127.0.0.1:"+busy.port()+"/room/"+restored.token).openConnection();
                    try{
                        probe.setConnectTimeout(2000);probe.setReadTimeout(2500);
                        check(probe.getResponseCode()==200,"fresh request grows workers instead of waiting behind slow readers");
                    }finally{probe.disconnect();}
                }finally{for(java.net.Socket socket:partial)socket.close();}
            }
            rejects(()->new SharedRoom("X",source,null,"bad",
                first.access.pin,first.access.ownerSecret),"routing token");
            rejects(()->new SharedRoom("X",source,null,first.token,
                "wrong",first.access.ownerSecret),"PIN");
            rejects(()->new SharedRoom("X",source,null,first.token,
                first.access.pin,"invalid"),"owner secret");
            System.out.println("PASS RoomRecoveryTest: credential continuity, cookie revocation, real HEAD and socket lifecycle");
        } finally {source.delete();}
    }
}
