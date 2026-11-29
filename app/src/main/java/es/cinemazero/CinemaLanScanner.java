package es.cinemazero;

import android.os.Handler;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/** Network enumeration stays off the main thread; invalidation rejects old lifecycle results. */
final class CinemaLanScanner implements AutoCloseable {
    private final Handler ui;
    private final ThreadPoolExecutor worker=new ThreadPoolExecutor(1,1,0,TimeUnit.MILLISECONDS,
        new ArrayBlockingQueue<>(1),new ThreadPoolExecutor.DiscardOldestPolicy());
    private long revision;
    private boolean closed;
    CinemaLanScanner(Handler ui){this.ui=ui;}
    void request(Consumer<String> completion){
        if(closed)return;
        long current=++revision;
        worker.getQueue().clear();
        worker.execute(()->{
            String address=NetAddresses.localAddress();
            ui.post(()->{if(!closed&&current==revision)completion.accept(address);});
        });
    }
    void invalidate(){++revision;worker.getQueue().clear();}
    @Override public void close(){closed=true;invalidate();worker.shutdownNow();}
}
