import es.cinemazero.core.CancellableIo;
import es.cinemazero.core.ImportCancellationBudget;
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
        saturation();
        importWorkerSaturation();
        System.out.println("PASS CancellableIoTest: asynchronous close, idempotency, late attachment, retired worker fence, bounded saturation and recovery");
    }
    private static void importWorkerSaturation()throws Exception{
        try(ImportCancellationBudget budget=new ImportCancellationBudget()){
            CountDownLatch running=new CountDownLatch(2),release=new CountDownLatch(1);
            AtomicBoolean unexpected=new AtomicBoolean();
            Runnable blocked=()->{
                running.countDown();
                while(true){try{release.await();break;}catch(InterruptedException ignored){}}
            };
            try{
                check(budget.tryStartImport(blocked),"first provider worker rejected");
                check(budget.tryStartImport(blocked),"second provider worker rejected");
                check(running.await(2,TimeUnit.SECONDS),"provider workers did not start");
                for(int i=0;i<100;i++)
                    check(!budget.tryStartImport(()->unexpected.set(true)),"blocked providers admitted unbounded work");
            }finally{release.countDown();}
            CountDownLatch recovered=new CountDownLatch(1);
            long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
            boolean admitted=false;
            while(!(admitted=budget.tryStartImport(recovered::countDown))&&System.nanoTime()<deadline)
                Thread.sleep(5);
            check(admitted&&recovered.await(2,TimeUnit.SECONDS),"import worker capacity did not recover");
            check(!unexpected.get(),"rejected import was executed or queued");
            budget.close();
            check(!budget.tryStartImport(()->unexpected.set(true)),"closed import pool accepted work");
        }
    }
    private static void saturation()throws Exception{
        try(ImportCancellationBudget budget=new ImportCancellationBudget()){
            CountDownLatch blocked=new CountDownLatch(2),release=new CountDownLatch(1),finished=new CountDownLatch(10);
            AtomicBoolean callerRan=new AtomicBoolean();
            Thread caller=Thread.currentThread();
            Runnable stubborn=()->{
                if(Thread.currentThread()==caller)callerRan.set(true);
                blocked.countDown();
                try{
                    while(true){try{release.await();break;}catch(InterruptedException ignored){}}
                }finally{finished.countDown();}
            };
            try{
                for(int i=0;i<5;i++){
                    ImportCancellationBudget.Lease lease=budget.tryReserve();
                    check(lease!=null,"admission lost available cleanup capacity");
                    check(lease.submit(stubborn),"reserved input close rejected");
                    check(lease.submit(stubborn),"reserved signal cancel rejected");
                    check(!lease.submit(stubborn),"reservation exceeded two calls");
                    lease.close();lease.close();
                }
                check(blocked.await(2,TimeUnit.SECONDS),"cleanup workers not active");
                check(budget.tryReserve()==null,"saturation must reject new import before it starts");
                check(!callerRan.get(),"foreign cleanup ran on caller");
            }finally{release.countDown();}
            check(finished.await(5,TimeUnit.SECONDS),"queued cancellations failed to drain");
            long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
            ImportCancellationBudget.Lease recovered=null;
            while((recovered=budget.tryReserve())==null&&System.nanoTime()<deadline)Thread.sleep(5);
            check(recovered!=null,"capacity never recovered");
            recovered.close();
            for(int i=0;i<100;i++){
                ImportCancellationBudget.Lease lease=budget.tryReserve();
                check(lease!=null,"normal completion leaked reservation");
                lease.close();lease.close();
            }
        }
    }
}
