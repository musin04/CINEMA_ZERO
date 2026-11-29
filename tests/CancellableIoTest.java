import es.cinemazero.core.CancellableIo;
import java.io.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

public final class CancellableIoTest {
    private static void check(boolean value,String reason){if(!value)throw new AssertionError(reason);}
    public static void main(String[] args)throws Exception{
        CancellableIo io=new CancellableIo();
        CountDownLatch attached=new CountDownLatch(1),released=new CountDownLatch(1),done=new CountDownLatch(1);
        AtomicBoolean interrupted=new AtomicBoolean(),closed=new AtomicBoolean();
        AtomicReference<Throwable> failure=new AtomicReference<>();
        Thread thread=new Thread(()->{
            io.enter();
            try{
                io.attach(()->{closed.set(true);released.countDown();});
                attached.countDown();
                try{released.await();}catch(InterruptedException stopped){interrupted.set(true);released.await();}
            }catch(Throwable bad){failure.set(bad);}
            finally{io.exit();done.countDown();}
        });
        thread.setDaemon(true);thread.start();
        check(attached.await(2,TimeUnit.SECONDS),"worker not attached");
        java.util.List<Runnable> tasks=new java.util.ArrayList<>();
        io.cancel(tasks::add);io.cancel(tasks::add);
        check(tasks.size()==1&&!closed.get(),"cancel must dispatch once, not block caller");
        tasks.get(0).run();
        check(done.await(2,TimeUnit.SECONDS),"blocked input did not retire");
        check(closed.get()&&failure.get()==null,"resource cleanup failed");
        try{io.attach(()->{});throw new AssertionError("late input accepted");}catch(IOException expected){}
        CancellableIo finished=new CancellableIo();finished.enter();finished.exit();finished.cancel(tasks::add);
        check(!Thread.currentThread().isInterrupted(),"retired worker interrupted");
        System.out.println("PASS CancellableIoTest: asynchronous close, idempotency, late attachment and retired worker fence");
    }
}
