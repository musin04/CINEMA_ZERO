package es.cinemazero;

import android.content.Context;
import android.content.pm.PackageManager;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.net.wifi.WifiManager;
import android.os.Handler;
import es.cinemazero.core.TvRoomLink;
import java.nio.charset.StandardCharsets;

/** Foreground discovery only; a retired scan cannot deliver delayed mDNS callbacks. */
final class CinemaTvDiscovery {
    interface Listener {
        void found(String label,TvRoomLink.Endpoint endpoint);
        void lost(String label);
        void message(String text);
    }
    private final Context context;
    private final Handler ui;
    private final Listener listener;
    private NsdManager manager;
    private NsdManager.DiscoveryListener discovery;
    private WifiManager.MulticastLock lock;
    private volatile long epoch;
    private final CinemaTvResolutionQueue resolutions;
    CinemaTvDiscovery(Context context,Handler ui,Listener listener){
        this.context=context.getApplicationContext();this.ui=ui;this.listener=listener;
        resolutions=new CinemaTvResolutionQueue(ui,(info,callback)->manager.resolveService(info,callback),this::resolved);
    }
    private void resolved(NsdServiceInfo service){
        byte[] token=service.getAttributes().get("room");
        if(token==null||service.getHost()==null)return;
        try{
            TvRoomLink.Endpoint endpoint=TvRoomLink.fromDiscovery(service.getHost().getHostAddress(),service.getPort(),new String(token,StandardCharsets.US_ASCII));
            listener.found(service.getServiceName(),endpoint);
        }catch(IllegalArgumentException ignored){CrashDiagnostics.nonFatal(es.cinemazero.core.RoomDiagnostics.Code.UI_FAILURE);}
    }
    private void deliver(long scan,Runnable action){ui.post(()->{if(scan==epoch&&discovery!=null)action.run();});}
    private void acquireWifiLock(){
        if(!context.getPackageManager().hasSystemFeature(PackageManager.FEATURE_WIFI))return;
        try{
            WifiManager wifi=(WifiManager)context.getSystemService(Context.WIFI_SERVICE);
            if(wifi!=null){
                lock=wifi.createMulticastLock("cinema-tv-discovery");
                lock.setReferenceCounted(false);lock.acquire();
            }
        }catch(RuntimeException unavailable){
            // NSD can still discover rooms over Ethernet.
            CrashDiagnostics.nonFatal(es.cinemazero.core.RoomDiagnostics.Code.NETWORK_MONITOR_FAILURE);
        }
    }
    void start(){
        if(discovery!=null)return;
        long scan=++epoch;
        try{
            acquireWifiLock();
            manager=(NsdManager)context.getSystemService(Context.NSD_SERVICE);
            if(manager==null)throw new IllegalStateException("mDNS no disponible");
            discovery=new NsdManager.DiscoveryListener(){
                public void onDiscoveryStarted(String type){deliver(scan,()->listener.message("Buscando salas en la red local…"));}
                public void onServiceFound(NsdServiceInfo info){
                    if(info.getServiceType()!=null&&info.getServiceType().contains("_cinemazero._tcp"))
                        deliver(scan,()->resolutions.found(info));
                }
                public void onServiceLost(NsdServiceInfo info){deliver(scan,()->{
                    resolutions.lost(info.getServiceName());listener.lost(info.getServiceName());
                });}
                public void onDiscoveryStopped(String type){}
                public void onStartDiscoveryFailed(String type,int error){
                    deliver(scan,()->{listener.message("Descubrimiento no disponible. Introduce el enlace privado.");stop();});
                }
                public void onStopDiscoveryFailed(String type,int error){}
            };
            manager.discoverServices(RoomAdvertiser.TYPE,NsdManager.PROTOCOL_DNS_SD,discovery);
        }catch(RuntimeException error){stop();listener.message("La red no permite buscar salas. Usa el enlace del QR.");}
    }
    void stop(){
        epoch++;
        resolutions.clear();
        NsdManager.DiscoveryListener current=discovery;discovery=null;
        if(current!=null&&manager!=null){
            try{manager.stopServiceDiscovery(current);}catch(RuntimeException ignored){CrashDiagnostics.nonFatal(es.cinemazero.core.RoomDiagnostics.Code.UI_FAILURE);}
        }
        manager=null;
        if(lock!=null){
            try{if(lock.isHeld())lock.release();}catch(RuntimeException ignored){CrashDiagnostics.nonFatal(es.cinemazero.core.RoomDiagnostics.Code.UI_FAILURE);}
            lock=null;
        }
    }
}
