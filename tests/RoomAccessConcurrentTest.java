import es.cinemazero.core.RoomAccess;
import java.util.concurrent.*;
import java.util.*;

public final class RoomAccessConcurrentTest {
    private static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);}
    public static void main(String[] args)throws Exception{
        RoomAccess access=new RoomAccess();
        ExecutorService pool=Executors.newFixedThreadPool(8);
        try{
            String cookie="cz_session="+access.join(access.pin,"192.168.1.10");
            String other="cz_session="+access.join(access.pin,"192.168.1.11");
            CountDownLatch start=new CountDownLatch(1);
            List<Future<String>> renewals=new ArrayList<>();
            for(int i=0;i<40;i++)renewals.add(pool.submit(()->{start.await();return "cz_session="+access.join(access.pin,"192.168.1.10",cookie);}));
            start.countDown();
            for(Future<String> f:renewals)check(cookie.equals(f.get(5,TimeUnit.SECONDS)),"concurrent refresh retains same cookie");
            String identity="simulatedPresence001",peer="simulatedLiveReceiver001";
            access.bindPresence(cookie,identity);access.bindLivePeer(cookie,peer);
            CountDownLatch race=new CountDownLatch(1);
            List<Future<Boolean>> attempts=new ArrayList<>();
            for(int i=0;i<32;i++)attempts.add(pool.submit(()->{
                race.await();
                try{access.bindLivePeer(other,peer);return false;}catch(SecurityException expected){return true;}
            }));
            race.countDown();
            for(Future<Boolean> f:attempts)check(f.get(5,TimeUnit.SECONDS),"foreign session never captures existing receiver");
            check(access.revokeParticipant(identity).contains(peer),"revocation returns owned receiver");
            check(!access.authenticated(cookie)&&access.authenticated(other),"revocation isolates the affected guest");
            try{access.requireLivePeer(cookie,peer);throw new AssertionError("revoked receiver authenticated");}catch(SecurityException expected){}
        }finally{pool.shutdownNow();check(pool.awaitTermination(5,TimeUnit.SECONDS),"executor terminates");}
        System.out.println("PASS concurrent LAN refresh, receiver ownership and revocation");
    }
}
