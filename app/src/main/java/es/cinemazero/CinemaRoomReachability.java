package es.cinemazero;
import android.app.Activity;
import android.os.Handler;
import android.widget.Toast;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import java.util.function.Predicate;

/** Bounded, lifecycle-aware LAN probe; callers provide current room and navigation snapshots. */
final class CinemaRoomReachability {
    private final Activity activity;
    private final Handler ui;
    private final IntSupplier tab,step;
    private final Supplier<String> url,tokenSupplier;
    private final Predicate<String> serving;
    private final Runnable refresh;
    CinemaRoomReachability(Activity activity,Handler ui,IntSupplier tab,IntSupplier step,
            Supplier<String> url,Supplier<String> tokenSupplier,Predicate<String> serving,Runnable refresh){
        this.activity=activity;this.ui=ui;this.tab=tab;this.step=step;this.url=url;
        this.tokenSupplier=tokenSupplier;this.serving=serving;this.refresh=refresh;
    }
    // A rapid series of invite taps keeps only the newest waiting probe.
    private final java.util.concurrent.ThreadPoolExecutor connectionProbe =
        new java.util.concurrent.ThreadPoolExecutor(1,1,0,java.util.concurrent.TimeUnit.MILLISECONDS,
            new java.util.concurrent.ArrayBlockingQueue<>(1),new java.util.concurrent.ThreadPoolExecutor.DiscardOldestPolicy());
    // Each navigation invalidates stale asynchronous link/browser actions.
    // An old LAN probe must never open Chrome after a later Gestionar sala tap.
    private final java.util.concurrent.atomic.AtomicInteger lanActionEpoch=
        new java.util.concurrent.atomic.AtomicInteger();
    void beforeRoomStart(Runnable ready,Runnable unavailable){
        int request=lanActionEpoch.incrementAndGet();
        connectionProbe.execute(()->{
            boolean available=NetAddresses.localAddress()!=null;
            ui.post(()->{
                if(request!=lanActionEpoch.get()||activity.isFinishing()||activity.isDestroyed())return;
                if(available)ready.run();
                else unavailable.run();
            });
        });
    }
    /** Before sharing a link or opening Chrome, prove the same LAN URL actually responds. */
    void verify(Runnable verifiedAction){
        refresh.run();
        final int actionEpoch=lanActionEpoch.incrementAndGet();
        final int originTab=tab.getAsInt();
        final int originStep=step.getAsInt();
        final String invite=url.get();
        final String token=tokenSupplier.get();
        if(invite==null||!serving.test(token)){
            CinemaNotice.makeText(activity,"La sala no está conectada. Abre CINEMA ZERO y vuelve a iniciar la sala.",
                Toast.LENGTH_LONG).show();
            return;
        }
        if(activity.isFinishing()||activity.isDestroyed())return;
        connectionProbe.getQueue().clear();
        try{connectionProbe.execute(()->{
            boolean reachable=false;
            java.net.HttpURLConnection connection=null;
            try{
                es.cinemazero.core.TvRoomLink.Endpoint destination=es.cinemazero.core.TvRoomLink.parse(invite);
                if(!destination.token.equals(token))throw new java.io.IOException("Sala sustituida");
                connection=es.cinemazero.core.TransportPolicy.openLan(destination.roomUrl(),false);
                connection.setRequestMethod("HEAD");
                connection.setInstanceFollowRedirects(false);
                connection.setConnectTimeout(1800);
                connection.setReadTimeout(1800);
                connection.setUseCaches(false);
                reachable=connection.getResponseCode()==200;
            }catch(Exception problem){
                CrashDiagnostics.nonFatal(es.cinemazero.core.RoomDiagnostics.Code.NETWORK_MONITOR_FAILURE);
            }finally{
                if(connection!=null)connection.disconnect();
            }
            final boolean ready=reachable;
            ui.post(()->{
                if(activity.isFinishing()||activity.isDestroyed()||
                    actionEpoch!=lanActionEpoch.get()||
                    tab.getAsInt()!=originTab||step.getAsInt()!=originStep)return;
                if(ready&&serving.test(token)&&invite.equals(url.get()))
                    verifiedAction.run();
                else{
                    refresh.run();
                    CinemaNotice.makeText(activity,
                        "No se puede abrir la sala desde esta red. Comprueba Wi-Fi, punto de acceso y aislamiento entre dispositivos; vuelve a intentar.",
                        Toast.LENGTH_LONG).show();
                }
            });
        });}catch(java.util.concurrent.RejectedExecutionException closing){
            // Back/navigation may close the Activity before a pending LAN check
            // enters its worker. Never turn this harmless race into a force close.
            android.util.Log.d("CinemaOwner","LAN probe skipped: UI already closing");
        }
    }

    void invalidate(){lanActionEpoch.incrementAndGet();connectionProbe.getQueue().clear();}
    void close(){invalidate();connectionProbe.shutdownNow();}
}
