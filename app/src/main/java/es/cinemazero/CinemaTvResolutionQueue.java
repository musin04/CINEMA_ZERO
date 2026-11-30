package es.cinemazero;

import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.os.Handler;
import java.util.LinkedHashMap;
import java.util.function.Consumer;

/** Main-thread queue for the single active resolution on legacy NSD implementations. */
final class CinemaTvResolutionQueue {
    interface Resolver { void resolve(NsdServiceInfo service,NsdManager.ResolveListener callback); }
    private final Handler ui;
    private final Resolver resolver;
    private final Consumer<NsdServiceInfo> resolved;
    private final LinkedHashMap<String,NsdServiceInfo> waiting=new LinkedHashMap<>();
    private NsdManager.ResolveListener running;
    private String activeName;

    CinemaTvResolutionQueue(Handler ui,Resolver resolver,Consumer<NsdServiceInfo> resolved){
        this.ui=ui;this.resolver=resolver;this.resolved=resolved;
    }
    void found(NsdServiceInfo info){
        String name=info.getServiceName();
        if(name==null||name.equals(activeName))return;
        if(waiting.size()<64||waiting.containsKey(name))waiting.put(name,info);
        advance();
    }
    void lost(String name){
        waiting.remove(name);
        if(name!=null&&name.equals(activeName))activeName=null;
    }
    void clear(){
        // The outstanding platform call still occupies the NSD slot until its callback.
        waiting.clear();activeName=null;
    }
    private void advance(){
        if(running!=null||waiting.isEmpty())return;
        activeName=waiting.keySet().iterator().next();
        NsdServiceInfo next=waiting.remove(activeName);
        NsdManager.ResolveListener callback=new NsdManager.ResolveListener(){
            public void onResolveFailed(NsdServiceInfo info,int error){ui.post(()->complete(this,null));}
            public void onServiceResolved(NsdServiceInfo info){ui.post(()->complete(this,info));}
        };
        running=callback;
        try{resolver.resolve(next,callback);}
        catch(RuntimeException failure){
            CrashDiagnostics.nonFatal(es.cinemazero.core.RoomDiagnostics.Code.UI_FAILURE);
            ui.post(()->complete(callback,null));
        }
    }
    private void complete(NsdManager.ResolveListener callback,NsdServiceInfo info){
        if(callback!=running)return;
        boolean publish=info!=null&&activeName!=null&&activeName.equals(info.getServiceName());
        running=null;activeName=null;
        try{if(publish)resolved.accept(info);}
        finally{advance();}
    }
}
