package es.cinemazero.core;

import java.util.concurrent.atomic.AtomicReference;

/** One outstanding start across Android service commands and their serial worker. */
public final class RoomStartup {
    private final AtomicReference<Attempt> pending=new AtomicReference<>();
    public final class Attempt {
        private Attempt(){}
        public boolean current(){return pending.get()==this;}
        public void finish(){pending.compareAndSet(this,null);}
    }
    public Attempt begin(){
        Attempt attempt=new Attempt();
        pending.set(attempt);
        return attempt;
    }
    public void cancel(){pending.set(null);}
    public boolean isPending(){return pending.get()!=null;}
}
