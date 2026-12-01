import es.cinemazero.core.RoomStartup;
import java.util.concurrent.CountDownLatch;

public final class RoomStartupTest {
    public static void main(String[] args)throws Exception{
        RoomStartup startup=new RoomStartup();
        RoomStartup.Attempt old=startup.begin();
        CountDownLatch replacementStarted=new CountDownLatch(1);
        Thread worker=new Thread(()->{
            try{replacementStarted.await();}
            catch(InterruptedException e){Thread.currentThread().interrupt();throw new AssertionError(e);}
            old.finish();
        });
        worker.start();
        RoomStartup.Attempt replacement=startup.begin();
        replacementStarted.countDown();worker.join();
        if(!startup.isPending()||!replacement.current()||old.current())throw new AssertionError("Previous completion cancelled the replacement");
        startup.cancel();
        if(replacement.current()||startup.isPending())throw new AssertionError("Stopped service still preparing");
        RoomStartup.Attempt fresh=startup.begin();
        replacement.finish();
        if(!fresh.current())throw new AssertionError("Completion after STOP affected the fresh room");
        fresh.finish();fresh.finish();
        if(startup.isPending())throw new AssertionError("Completed room still preparing");
        System.out.println("PASS stale completion, stop, restart and duplicate cleanup");
    }
}
