package es.cinemazero.core;

import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;

/** Reserve both foreign cleanup calls before admitting an import. No caller-runs,
 * unbounded queues, or silent rejection caused by other admitted imports. */
public final class ImportCancellationBudget implements AutoCloseable {
    private static final int CAPACITY=10, PER_IMPORT=2;
    private final Semaphore slots=new Semaphore(CAPACITY);
    private final ThreadPoolExecutor executor=new ThreadPoolExecutor(2,2,30,TimeUnit.SECONDS,
        // The semaphore bounds outstanding work to ten, including running work.
        // Allow ten queued slots to cover the transition of a finishing worker.
        new ArrayBlockingQueue<>(CAPACITY),task->{
            Thread thread=new Thread(task,"CinemaImportCancel");thread.setDaemon(true);return thread;
        },new ThreadPoolExecutor.AbortPolicy());
    // Provider reads/metadata calls can ignore both interruption and cancellation.
    // Bound the actual import workers process-wide as well as their cleanup calls.
    private final ThreadPoolExecutor imports=new ThreadPoolExecutor(2,2,30,TimeUnit.SECONDS,
        new SynchronousQueue<>(),task->{
            Thread thread=new Thread(task,"CinemaImport");thread.setDaemon(true);return thread;
        },new ThreadPoolExecutor.AbortPolicy());
    private final AtomicBoolean closed=new AtomicBoolean();
    public ImportCancellationBudget(){
        executor.allowCoreThreadTimeOut(true);
        imports.allowCoreThreadTimeOut(true);
    }
    public boolean tryStartImport(Runnable task){
        if(closed.get())return false;
        try{imports.execute(task);return true;}
        catch(RejectedExecutionException busy){return false;}
    }
    public Lease tryReserve(){
        if(closed.get()||!slots.tryAcquire(PER_IMPORT))return null;
        if(closed.get()){slots.release(PER_IMPORT);return null;}
        return new Lease();
    }
    public final class Lease implements AutoCloseable {
        private int unused=PER_IMPORT;
        private Lease(){}
        public synchronized boolean submit(Runnable task){
            if(unused==0)return false;
            unused--;
            try{executor.execute(()->{try{task.run();}finally{slots.release();}});return true;}
            catch(RejectedExecutionException stopped){slots.release();return false;}
        }
        @Override public synchronized void close(){
            slots.release(unused);unused=0;
        }
    }
    @Override public void close(){
        if(closed.compareAndSet(false,true)){imports.shutdown();executor.shutdown();}
    }
}
