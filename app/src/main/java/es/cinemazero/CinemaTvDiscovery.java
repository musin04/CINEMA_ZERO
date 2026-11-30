package es.cinemazero;

import android.content.Context;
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
    CinemaTvDiscovery(Context context,Handler ui,Listener listener){
        this.context=context.getApplicationContext();this.ui=ui;this.listener=listener;
    }
    private void deliver(long scan,Runnable action){ui.post(()->{if(scan==epoch&&discovery!=null)action.run();});}
    void start(){
        if(discovery!=null)return;
        long scan=++epoch;
        try{
            WifiManager wifi=(WifiManager)context.getSystemService(Context.WIFI_SERVICE);
            if(wifi!=null){lock=wifi.createMulticastLock("cinema-tv-discovery");lock.setReferenceCounted(false);lock.acquire();}
            manager=(NsdManager)context.getSystemService(Context.NSD_SERVICE);
            if(manager==null)throw new IllegalStateException("mDNS no disponible");
            final NsdManager resolver=manager;
            discovery=new NsdManager.DiscoveryListener(){
                public void onDiscoveryStarted(String type){deliver(scan,()->listener.message("Buscando salas en Wi-Fi…"));}
                public void onServiceFound(NsdServiceInfo info){
                    if(scan!=epoch||!info.getServiceType().contains("_cinemazero._tcp"))return;
                    try{
                        resolver.resolveService(info,new NsdManager.ResolveListener(){
                            public void onResolveFailed(NsdServiceInfo service,int error){}
                            public void onServiceResolved(NsdServiceInfo service){
                                try{
                                    byte[] token=service.getAttributes().get("room");
                                    if(token==null||service.getHost()==null)return;
                                    TvRoomLink.Endpoint endpoint=TvRoomLink.fromDiscovery(service.getHost().getHostAddress(),service.getPort(),new String(token,StandardCharsets.US_ASCII));
                                    deliver(scan,()->listener.found(service.getServiceName(),endpoint));
                                }catch(IllegalArgumentException ignored){CrashDiagnostics.nonFatal(es.cinemazero.core.RoomDiagnostics.Code.UI_FAILURE);}
                            }
                        });
                    }catch(RuntimeException ignored){CrashDiagnostics.nonFatal(es.cinemazero.core.RoomDiagnostics.Code.UI_FAILURE);}
                }
                public void onServiceLost(NsdServiceInfo info){deliver(scan,()->listener.lost(info.getServiceName()));}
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
