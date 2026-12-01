package es.cinemazero;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.os.*;
import es.cinemazero.core.RoomHttpServer;
import es.cinemazero.core.SharedRoom;
import es.cinemazero.core.RoomRecoveryPolicy;
import es.cinemazero.core.RoomStartup;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

public final class ShareService extends Service {
    public static final String ACTION_START = "es.cinemazero.START";
    public static final String ACTION_STOP = "es.cinemazero.STOP";
    public static final String ACTION_RECOVER = "es.cinemazero.RECOVER";
    public static final String ACTION_LIVE_START = "es.cinemazero.LIVE_START";
    public static final String ACTION_LIVE_STOP = "es.cinemazero.LIVE_STOP";
    public static final String ACTION_TV_DISCOVERY="es.cinemazero.TV_DISCOVERY";
    public static final String ACTION_REMOTE_START="es.cinemazero.REMOTE_START";
    public static final String ACTION_REMOTE_STOP="es.cinemazero.REMOTE_STOP";
    public static final String EXTRA_REMOTE_ORIGIN="remoteOrigin";
    public static final String EXTRA_REMOTE_KEY="remoteEnrollmentKey";
    public static final String EXTRA_TV_VISIBLE="visible";
    public static final String EXTRA_AUTO_TV_DISCOVERY="autoTvDiscovery";
    public static final String EXTRA_PROJECTION = "capture";
    public static final String EXTRA_QUALITY = "quality";
    public static final String EXTRA_MICROPHONE = "microphone";
    public static final String EXTRA_INTERNAL_AUDIO = "internalAudio";
    public static final String EXTRA_KIND = "kind";
    public static final String EXTRA_PATH = "path";
    public static final String EXTRA_TITLE = "title";
    private final CinemaForegroundNotification notification=new CinemaForegroundNotification(this);
    private static final int PORT = 8765;
    private final ExecutorService tasks = Executors.newSingleThreadExecutor();
    private static volatile ShareService activeService;
    private final RoomStartup startup=new RoomStartup();
    private RoomHttpServer roomServer;
    private RoomAdvertiser roomAdvertiser;
    private SharedRoom activeRoom;
    private final Handler mainHandler=new Handler(Looper.getMainLooper());
    private final Runnable hideTvRunnable=()->hideTvRoom();
    private LiveRtcHost liveHost;
    private RemoteLiveBridge remoteBridge;
    private final AtomicInteger liveGeneration = new AtomicInteger();

    /** Only the live service may attest that its socket is really accepting connections. */
    public static boolean isRoomServing(String token) {
        ShareService service=activeService;
        if(service==null||token==null||token.isEmpty())return false;
        synchronized(service){
            return service.activeRoom!=null&&token.equals(service.activeRoom.token)&&
                service.roomServer!=null&&service.roomServer.isServing();
        }
    }
    private static RemoteLiveBridge currentRemote(){
        ShareService service=activeService;if(service==null)return null;
        synchronized(service){return service.remoteBridge;}
    }
    public static String remoteChatSnapshot(){RemoteLiveBridge b=currentRemote();return b==null?"[]":b.chatSnapshot();}
    public static String remoteChatStatus(){RemoteLiveBridge b=currentRemote();return b==null?"Sala remota cerrada":b.chatStatus();}
    public static boolean remoteChatBusy(){RemoteLiveBridge b=currentRemote();return b!=null&&b.chatBusy();}
    public static boolean sendRemoteChat(String text){RemoteLiveBridge b=currentRemote();return b!=null&&b.sendChat(text);}
    public static boolean isPreparingRoom() {
        ShareService service=activeService;
        return service!=null&&service.startup.isPending();
    }

    @Override public void onCreate() {
        super.onCreate();
        SessionVault.migrate(this);
        CrashDiagnostics.install(getApplicationContext());
        activeService=this;
        notification.createChannel();
    }
    /** Secondary commands must not cancel START_STICKY room recovery. */
    private int roomRestartPolicy(){
        return SessionVault.preferences(ShareService.this).getBoolean("resumeRoom",false)?
            START_STICKY:START_NOT_STICKY;
    }
    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        // Android may restart a START_STICKY foreground service without its old Intent.
        // Recreate the LAN room; MediaProjection is NEVER resumed without consent.
        if(intent==null){
            if(!SessionVault.preferences(ShareService.this).getBoolean("resumeRoom",false)){
                stopSelf(startId);return START_NOT_STICKY;
            }
            intent=new Intent(this,ShareService.class).setAction(ACTION_RECOVER);
        }
        final Intent command=intent;
        String action = intent.getAction();
        if (ACTION_STOP.equals(action)) {
            SessionVault.preferences(ShareService.this).edit().putBoolean("resumeRoom",false).apply();
            startup.cancel();
            liveGeneration.incrementAndGet();
            // Immediately inform the UI, but never close the HTTP/WebRTC
            // engines on the Android main thread (large peer teardown blocks).
            state("CERRANDO SALA…","");
            try{
                tasks.execute(()->{
                    try{stopSharing();}
                    catch(RuntimeException|LinkageError error){
                        android.util.Log.e("CinemaLive","Room close failed",error);
                        state("ERROR: No se pudo completar el cierre de la sala","");
                    }finally{
                        mainHandler.post(()->stopSelf(startId));
                    }
                });
            }catch(java.util.concurrent.RejectedExecutionException stopped){
                stopSelf(startId);
            }
            return START_NOT_STICKY;
        }
        if(ACTION_TV_DISCOVERY.equals(action)){
            if(intent.getBooleanExtra(EXTRA_TV_VISIBLE,false))advertiseTvRoom();
            else hideTvRoom();
            return roomRestartPolicy();
        }
        if(ACTION_LIVE_STOP.equals(action)){
            liveGeneration.incrementAndGet();
            stopLive(true);
            return roomRestartPolicy();
        }
        if(ACTION_REMOTE_STOP.equals(action)){
            stopRemote();return roomRestartPolicy();
        }
        if(ACTION_REMOTE_START.equals(action)){
            startRemote(intent);return roomRestartPolicy();
        }
        if(ACTION_LIVE_START.equals(action)){
            final int requestEpoch=liveGeneration.incrementAndGet();
            // Promote immediately after consent, satisfying Android's 5-second FGS rule.
            // WebRTC initialization must not block the Android main thread.
            try{
                startVisibleNotification(true);
                tasks.execute(()->{
                    try{startLive(command,requestEpoch);}
                    catch(RuntimeException|LinkageError failure){
                        android.util.Log.e("CinemaLive","LIVE initialization failed",failure);
                        SessionVault.preferences(ShareService.this).edit()
                            .putBoolean("live",false)
                            .putString("liveError","No se pudo iniciar la captura: "+failure.getClass().getSimpleName()).apply();
                        try{startVisibleNotification(false);}catch(RuntimeException ignored){CrashDiagnostics.nonFatal(es.cinemazero.core.RoomDiagnostics.Code.LIVE_FAILURE);}
                    }
                });
            }catch(RuntimeException|LinkageError error){
                android.util.Log.e("CinemaLive","Screen sharing permission/foreground error",error);
                SessionVault.preferences(ShareService.this).edit()
                    .putBoolean("live",false)
                    .putString("liveError","Android rechazó el inicio de LIVE: "+error.getClass().getSimpleName()).apply();
                try{if(roomServer!=null)startVisibleNotification(false);
                    else{stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();}}
                catch(RuntimeException ignored){CrashDiagnostics.nonFatal(es.cinemazero.core.RoomDiagnostics.Code.LIVE_FAILURE);stopSelf();}
            }
            return roomRestartPolicy();
        }
        final boolean recovering=ACTION_RECOVER.equals(action);
        if (!ACTION_START.equals(action)&&!recovering) return START_NOT_STICKY;
        android.content.SharedPreferences previous=SessionVault.preferences(ShareService.this);
        if(recovering){
            if(!previous.getBoolean("resumeRoom",false)){
                stopSelf(startId);return START_NOT_STICKY;
            }
            if(isRoomServing(previous.getString("resumeToken",""))||startup.isPending())
                return START_STICKY;
            final long now=android.os.SystemClock.elapsedRealtime();
            final long started=previous.getLong("recoveryWindowStarted",0L);
            final int attempts=previous.getInt("recoveryAttempts",0);
            if(!RoomRecoveryPolicy.canTry(now,started,attempts)){
                // Never keep resurrecting a broken foreground process in a
                // tight loop. Users can still create a fresh room explicitly.
                previous.edit().putBoolean("resumeRoom",false)
                    .remove("resumeToken").remove("resumePin").remove("resumeOwnerSecret").remove("resumePath")
                    .putBoolean("live",false)
                    .putString("status","ERROR: Recuperación automática detenida tras tres intentos. Crea una nueva sala.")
                    .apply();
                android.util.Log.w("CinemaLive","Room recovery throttled after repeated failures");
                stopSelf(startId);return START_NOT_STICKY;
            }
            previous.edit()
                .putInt("recoveryAttempts",RoomRecoveryPolicy.nextAttempt(now,started,attempts))
                .putLong("recoveryWindowStarted",
                    RoomRecoveryPolicy.resetWindow(now,started)?now:started)
                .apply();
        }
        final RoomStartup.Attempt attempt=startup.begin();
        try{startVisibleNotification();}
        catch(RuntimeException|LinkageError error){
            android.util.Log.e("CinemaLive","Room foreground startup failed",error);
            attempt.finish();
            previous.edit().putBoolean("resumeRoom",false).apply();
            state("ERROR: Android no permitió mantener la sala activa","");
            stopSelf(startId);
            return START_NOT_STICKY;
        }
        final String kind = recovering?previous.getString("resumeKind",null):intent.getStringExtra(EXTRA_KIND);
        final String path = recovering?previous.getString("resumePath",null):intent.getStringExtra(EXTRA_PATH);
        final String title = recovering?previous.getString("resumeTitle",null):intent.getStringExtra(EXTRA_TITLE);
        final String previousToken=recovering?previous.getString("resumeToken",null):null;
        final String previousPin=recovering?previous.getString("resumePin",null):null;
        final String previousOwner=recovering?previous.getString("resumeOwnerSecret",null):null;
        final boolean discoverTv=!recovering&&intent.getBooleanExtra(EXTRA_AUTO_TV_DISCOVERY,false);
        state("Preparando sala…", "");
        try{tasks.execute(() -> {
            File createdDemo=null;
            File unclaimedCheckpoint=null;
            boolean demoAttachedToActiveRoom=false;
            try {
                if(!attempt.current())return;
                stopEngineOnly();
                if(!attempt.current())return;
                CinemaRoomPreparation.Prepared prepared=CinemaRoomPreparation.prepare(this,PORT,kind,path,title,previousToken,previousPin,previousOwner,recovering);
                createdDemo=prepared.createdDemo;
                SharedRoom newRoom=prepared.room;
                if(!recovering)unclaimedCheckpoint=checkpointFile(newRoom.token);
                RoomHttpServer server=prepared.server;
                try{server.start();}catch(IOException|RuntimeException failure){server.close();throw failure;}
                boolean accepted;
                synchronized(this){
                    accepted=attempt.current();
                    if(accepted){roomServer=server;activeRoom=newRoom;}
                }
                if(!accepted){server.close();return;}
                demoAttachedToActiveRoom=true;
                // Store only app-private recovery data. Cookies are deliberately not persisted.
                // Rejoining clients reauthenticate with their existing private invitation PIN.
                String replacedToken=previous.getString("resumeToken","");
                boolean savedResume=SessionVault.preferences(ShareService.this).edit()
                    .putBoolean("resumeRoom",true)
                    // A successful socket bind during an automatic recovery is
                    // NOT proof of process stability. Preserve the retry budget
                    // in case Android immediately restarts a crashing process.
                    // Only an explicit fresh start resets the budget.
                    .putInt("recoveryAttempts",recovering?
                        previous.getInt("recoveryAttempts",0):0)
                    .putLong("recoveryWindowStarted",recovering?
                        previous.getLong("recoveryWindowStarted",0L):0L)
                    .putString("resumeKind",kind)
                    .putString("resumePath",path==null?"":path)
                    .putString("resumeTitle",title==null?"":title)
                    .putString("resumeToken",newRoom.token)
                    .putString("resumePin",newRoom.access.pin)
                    .putString("resumeOwnerSecret",newRoom.access.ownerSecret)
                    .putLong("tvDiscoverUntil",0).commit();
                if(!savedResume)throw new IOException("No se pudo confirmar la recuperación de la sala");
                unclaimedCheckpoint=null;
                if(!replacedToken.equals(newRoom.token)&&replacedToken.matches("[0-9a-f]{40}"))
                    checkpointFile(replacedToken).delete();
                if(!attempt.current())return;
                state("EMITIENDO",newRoom.token,newRoom.access.pin,newRoom.access.ownerSecret);
                // ONE TAP opt-in: advertise this routing token for five minutes.
                // TV pairing still demands the private PIN; ownerSecret is never broadcast.
                if(discoverTv)
                    advertiseTvRoom();
                SessionVault.preferences(ShareService.this).edit()
                    .putBoolean("live",false).remove("liveError").apply();
            } catch (Exception e) {
                if (attempt.current()) {
                    SessionVault.preferences(ShareService.this).edit()
                        .putBoolean("resumeRoom",false).putBoolean("live",false)
                        .remove("resumeToken").remove("resumePin").remove("resumeOwnerSecret").remove("resumePath").apply();
                    state("ERROR: " + e.getMessage(), "");
                    stopSelf(startId);
                }
            } finally {
                attempt.finish();
                if(unclaimedCheckpoint!=null)unclaimedCheckpoint.delete();
                // An interrupted or failed preparation must never leak copies
                // into the cache, even if a newer request replaces this room.
                if(!demoAttachedToActiveRoom&&createdDemo!=null)createdDemo.delete();
            }
        });}catch(java.util.concurrent.RejectedExecutionException stopping){
            // A delayed ACTION_START/ACTION_RECOVER can race with onDestroy()
            // after its executor has shut down. Never crash Android's main
            // thread or leave a permanent "Preparando sala…" indicator.
            android.util.Log.w("CinemaLive","Room creation ignored during service shutdown");
            attempt.finish();
            SessionVault.preferences(ShareService.this).edit()
                .putBoolean("resumeRoom",false)
                .putBoolean("live",false).apply();
            state("DETENIDO", "");
            stopSelf(startId);
            return START_NOT_STICKY;
        }
        return START_STICKY;
    }

    private void startVisibleNotification() { startVisibleNotification(false); }
    private void startVisibleNotification(boolean live){notification.show(live);}
    private void state(String message, String token) {
        state(message,token,"","");
    }
    private void state(String message, String token, String pin, String ownerSecret) {
        SessionVault.preferences(ShareService.this).edit()
            .putString("status",message).putString("token",token)
            .putString("pin",pin).putString("ownerSecret",ownerSecret).apply();
    }
    /** Projection begins only after an explicit Android consent result. */
    private void startLive(Intent intent,int requestEpoch){
        if(requestEpoch!=liveGeneration.get())return;
        RoomHttpServer server;
        synchronized(this){server=roomServer;}
        if(server==null){
            SessionVault.preferences(ShareService.this).edit().putString("liveError","Primero inicia una sala").apply();
            stopForeground(STOP_FOREGROUND_REMOVE);
            stopSelf();
            return;
        }
        Intent capture;
        if(Build.VERSION.SDK_INT>=33)capture=intent.getParcelableExtra(EXTRA_PROJECTION,Intent.class);
        else capture=(Intent)intent.getParcelableExtra(EXTRA_PROJECTION);
        if(capture==null){
            SessionVault.preferences(ShareService.this).edit().putString("liveError","Sin consentimiento de pantalla").apply();
            try{startVisibleNotification(false);}catch(RuntimeException ignored){CrashDiagnostics.nonFatal(es.cinemazero.core.RoomDiagnostics.Code.LIVE_FAILURE);}
            return;
        }
        stopLive(false);
        LiveRtcHost host=null;
        try{
            // FGS mediaProjection was already promoted on the main thread after consent.
            host=new LiveRtcHost(this,capture,intent.getIntExtra(EXTRA_QUALITY,1),
                intent.getBooleanExtra(EXTRA_MICROPHONE,false),
                intent.getBooleanExtra(EXTRA_INTERNAL_AUDIO,false),
                ()->{
                    // A revoked/cancelled capture must not reactivate an obsolete host.
                    if(requestEpoch==liveGeneration.get()){
                        liveGeneration.incrementAndGet();
                        stopLive(true);
                    }
                });
            host.start();
            final boolean current;
            synchronized(this){
                current=roomServer==server&&requestEpoch==liveGeneration.get();
                if(current){
                    liveHost=host;server.setLiveSession(host);
                }
            }
            if(!current){
                host.close();
                if(roomServer!=null)startVisibleNotification(false);
                return;
            }
            SessionVault.preferences(ShareService.this).edit()
                .putBoolean("live",true).remove("liveError").apply();
        }catch(Exception|LinkageError error){
            if(host!=null){try{host.close();}catch(RuntimeException cleanup){
                android.util.Log.w("CinemaLive","LIVE cleanup failed",cleanup);
            }}
            try{if(roomServer!=null)startVisibleNotification(false);}
            catch(RuntimeException restore){
                android.util.Log.w("CinemaLive","Could not restore foreground notification",restore);
            }
            android.util.Log.e("CinemaLive","LIVE capture failed",error);
            SessionVault.preferences(ShareService.this).edit()
                .putBoolean("live",false).putString("liveError",
                    error.getMessage()==null?"No se pudo iniciar WebRTC":error.getMessage()).apply();
        }
    }
    private synchronized void startRemote(Intent intent){
        if(roomServer==null||liveHost==null){
            SessionVault.preferences(ShareService.this).edit()
                .putString("remoteState","Inicia primero la sala y LIVE SHARE").apply();
            return;
        }
        stopRemote();
        try{
            remoteBridge=new RemoteLiveBridge(this,liveHost,
                intent.getStringExtra(EXTRA_REMOTE_ORIGIN),
                intent.getStringExtra(EXTRA_REMOTE_KEY));
            remoteBridge.start();
        }catch(Exception error){
            SessionVault.preferences(ShareService.this).edit()
                .putString("remoteState","Error de configuración remota: "+error.getMessage()).apply();
        }
    }
    private synchronized void stopRemote(){
        RemoteLiveBridge old=remoteBridge;remoteBridge=null;
        if(old!=null)old.close();
    }
    /**
     * Invalidate the active stream immediately. Native WebRTC/EGL and audio
     * teardown can block, so do it on the service's serial worker whenever
     * Android calls this on the UI thread. The room and its invite survive.
     */
    private void stopLive(boolean restoreNotification){
        final RemoteLiveBridge oldRemote;
        final LiveRtcHost oldHost;
        synchronized(this){
            if(roomServer!=null)roomServer.setLiveSession(null);
            oldRemote=remoteBridge;remoteBridge=null;
            oldHost=liveHost;liveHost=null;
        }
        SessionVault.preferences(ShareService.this).edit().putBoolean("live",false).apply();
        if(restoreNotification){
            try{if(roomServer!=null)startVisibleNotification(false);}
            catch(RuntimeException failure){
                android.util.Log.w("CinemaLive","Notification restore failed",failure);
            }
        }
        Runnable cleanup=()->{
            try{releaseLive(oldRemote,oldHost);}
            catch(RuntimeException|LinkageError failure){
                android.util.Log.w("CinemaLive","WebRTC cleanup failed",failure);
            }
        };
        if(android.os.Looper.myLooper()==android.os.Looper.getMainLooper()){
            try{tasks.execute(cleanup);}
            catch(java.util.concurrent.RejectedExecutionException stopped){
                // Android may deliver MediaProjection.onStop after service
                // destruction. Do not abandon an old native stream merely
                // because the serialized executor was already shut down.
                android.util.Log.w("CinemaLive","Service closed; releasing LIVE in emergency worker");
                Thread emergency=new Thread(cleanup,"CinemaLiveFinalCleanup");
                emergency.setDaemon(true);
                emergency.start();
            }
        }else cleanup.run();
    }
    private void releaseLive(RemoteLiveBridge remote,LiveRtcHost host){
        try{
            if(remote!=null)remote.close();
        }catch(RuntimeException|LinkageError failure){
            android.util.Log.w("CinemaLive","Remote cleanup failed",failure);
        }finally{
            if(host!=null)host.close();
        }
    }
    /**
     * Never broadcast the random room routing token by default.
     * Opt-in mDNS expires after five minutes; PIN and owner secret are never sent.
     */
    private synchronized void advertiseTvRoom(){
        if(roomServer==null||activeRoom==null){
            SessionVault.preferences(ShareService.this).edit()
                .putString("tvDiscoverError","Primero inicia una sala").apply();
            return;
        }
        hideTvRoom();
        try{
            roomAdvertiser=new RoomAdvertiser(this,activeRoom.title,roomServer.port(),activeRoom.token);
            long until=System.currentTimeMillis()+5*60*1000L;
            SessionVault.preferences(ShareService.this).edit()
                .putLong("tvDiscoverUntil",until).remove("tvDiscoverError").apply();
            mainHandler.postDelayed(hideTvRunnable,5*60*1000L);
        }catch(RuntimeException problem){
            roomAdvertiser=null;
            SessionVault.preferences(ShareService.this).edit()
                .putString("tvDiscoverError","mDNS no disponible en esta red")
                .putLong("tvDiscoverUntil",0).apply();
        }
    }
    private synchronized void hideTvRoom(){
        mainHandler.removeCallbacks(hideTvRunnable);
        if(roomAdvertiser!=null){roomAdvertiser.close();roomAdvertiser=null;}
        // The timeout callback must release the advertiser, never recurse.
        SessionVault.preferences(ShareService.this).edit()
            .putLong("tvDiscoverUntil",0).apply();
    }
    private void stopEngineOnly() {
        liveGeneration.incrementAndGet();
        final RoomHttpServer server;
        final RoomAdvertiser advertiser;
        final RemoteLiveBridge remote;
        final LiveRtcHost host;
        final File oldDemo;
        synchronized(this){
            server=roomServer; roomServer=null;
            advertiser=roomAdvertiser; roomAdvertiser=null;
            remote=remoteBridge; remoteBridge=null;
            host=liveHost; liveHost=null;
            oldDemo=activeRoom==null?null:activeRoom.localFile;
            activeRoom=null;
        }
        // The UI checks room availability under the same monitor. Release it
        // before closing sockets or waiting for WebRTC/EGL.
        SessionVault.preferences(ShareService.this).edit()
            .putBoolean("live",false).putLong("tvDiscoverUntil",0).apply();
        mainHandler.removeCallbacks(hideTvRunnable);
        try{
            if(server!=null)server.close();
        }finally{
            try{
                if(advertiser!=null)advertiser.close();
            }finally{releaseLive(remote,host);}
        }
        if(oldDemo!=null&&oldDemo.getName().startsWith("cinema-video-live-")){
            try{
                if(oldDemo.getCanonicalFile().getParentFile().equals(getCacheDir().getCanonicalFile()))
                    oldDemo.delete();
            }catch(IOException ignored){CrashDiagnostics.nonFatal(es.cinemazero.core.RoomDiagnostics.Code.CLEANUP_FAILURE);}
        }
    }
    private File checkpointFile(String token){
        return CinemaRoomPreparation.checkpointFile(this,token);
    }
    private void stopSharing() {
        String token=SessionVault.preferences(ShareService.this).getString("resumeToken","");
        stopEngineOnly();
        if(token.matches("[0-9a-f]{40}"))checkpointFile(token).delete();
        SessionVault.preferences(ShareService.this).edit().putBoolean("resumeRoom",false)
            .remove("resumeToken").remove("resumePin").remove("resumeOwnerSecret")
            .remove("resumePath").remove("remoteWatchUrl").remove("remotePin").remove("remoteResume").apply();
        state("DETENIDO", "");
        stopForeground(STOP_FOREGROUND_REMOVE);
    }
    @Override public void onDestroy() {
        if(activeService==this)activeService=null;
        // Invalidate any outstanding room/MediaProjection initialization before
        // the serialized teardown. No permission token may be reused on restart.
        startup.cancel();
        liveGeneration.incrementAndGet();
        // Preserve the diagnostic error message if server startup failed.
        String status = SessionVault.preferences(ShareService.this).getString("status", "");
        if ("EMITIENDO".equals(status) || status.startsWith("Preparando")) {
            state("DETENIDO", "");
        }
        // Closing WebRTC/EGL, MediaProjection, mDNS and open sockets on Android's
        // main thread can cause an ANR or a native teardown race. The previous
        // shutdownNow() also discarded the pending stopLive() cleanup Runnable.
        // The same serial executor that starts LIVE must always finish closing it.
        try{
            tasks.execute(()->{
                try{stopEngineOnly();}
                catch(RuntimeException|LinkageError cleanup){
                    android.util.Log.e("CinemaLive","Service shutdown cleanup failed",cleanup);
                }
            });
        }catch(java.util.concurrent.RejectedExecutionException alreadyStopped){
            // If the normal executor was unexpectedly stopped, still release
            // the native resources off Android's main thread, rather than
            // leaking the MediaProjection/WebRTC session.
            android.util.Log.w("CinemaLive","Room teardown worker stopped; emergency cleanup");
            Thread cleanup=new Thread(()->{
                try{stopEngineOnly();}
                catch(RuntimeException|LinkageError failure){
                    android.util.Log.e("CinemaLive","Emergency cleanup failed",failure);
                }
            },"CinemaRoomFinalCleanup");
            cleanup.setDaemon(true);
            cleanup.start();
        }
        tasks.shutdown();
        super.onDestroy();
    }
    @Override public IBinder onBind(Intent intent) { return null; }
}
