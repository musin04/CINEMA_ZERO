package es.cinemazero.core;

import java.io.Closeable;
import java.io.IOException;
import java.util.function.Consumer;

/** Single-operation ownership: interrupt its worker and close a registered blocking input off caller thread. */
public final class CancellableIo {
    private Thread worker;
    private Closeable resource;
    private boolean cancelled;
    public synchronized void enter()throws IllegalStateException{
        if(worker!=null)throw new IllegalStateException("Operation already entered");
        worker=Thread.currentThread();
        if(cancelled)worker.interrupt();
    }
    public synchronized void attach(Closeable input)throws IOException{
        if(cancelled)throw new IOException("Importación cancelada");
        if(resource!=null)throw new IllegalStateException("Input already attached");
        resource=input;
    }
    public synchronized void detach(Closeable input){if(resource==input)resource=null;}
    public synchronized void exit(){resource=null;worker=null;}
    public void cancel(Consumer<Runnable> dispatch){
        Closeable retired;
        synchronized(this){
            if(cancelled)return;
            cancelled=true;
            if(worker!=null)worker.interrupt();
            retired=resource;resource=null;
        }
        if(retired!=null)dispatch.accept(()->{try{retired.close();}catch(IOException|RuntimeException ignored){}});
    }
}
