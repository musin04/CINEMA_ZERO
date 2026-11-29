package es.cinemazero;

import android.content.Context;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.util.Log;

/**
 * mDNS invitation discovery. Publishes the room's routing token but NEVER the
 * six-digit PIN or owner's secret; authentication still uses the existing PIN.
 * The host's HTTP server is fully usable when mDNS is blocked by the router.
 */
public final class RoomAdvertiser implements AutoCloseable {
    public static final String TYPE="_cinemazero._tcp.";
    private final NsdManager manager;
    private final NsdManager.RegistrationListener callback;
    private boolean closed,registered;

    public RoomAdvertiser(Context context,String roomName,int port,String token){
        manager=(NsdManager)context.getSystemService(Context.NSD_SERVICE);
        if(manager==null)throw new IllegalStateException("mDNS no disponible");
        NsdServiceInfo info=new NsdServiceInfo();
        info.setServiceName("Cinema Zero");
        info.setServiceType(TYPE);
        info.setPort(port);
        info.setAttribute("room",token); // Routing identifier, NOT an access credential.
        callback=new NsdManager.RegistrationListener(){
            @Override public void onServiceRegistered(NsdServiceInfo service){
                synchronized(RoomAdvertiser.this){
                    registered=true;
                    if(closed)unregisterLocked();
                }
            }
            @Override public void onRegistrationFailed(NsdServiceInfo service,int errorCode){
                synchronized(RoomAdvertiser.this){registered=false;}
            }
            @Override public void onServiceUnregistered(NsdServiceInfo service){
                synchronized(RoomAdvertiser.this){registered=false;}
            }
            @Override public void onUnregistrationFailed(NsdServiceInfo service,int errorCode){
                synchronized(RoomAdvertiser.this){registered=false;}
            }
        };
        manager.registerService(info,NsdManager.PROTOCOL_DNS_SD,callback);
    }
    private void unregisterLocked(){
        if(!registered)return;
        registered=false;
        try{manager.unregisterService(callback);}
        catch(IllegalArgumentException|IllegalStateException ignored){CrashDiagnostics.nonFatal(es.cinemazero.core.RoomDiagnostics.Code.NETWORK_MONITOR_FAILURE);}
    }
    @Override public synchronized void close(){
        if(closed)return;
        closed=true;
        unregisterLocked();
        // If registration is still in progress, onServiceRegistered will clean up.
    }
}