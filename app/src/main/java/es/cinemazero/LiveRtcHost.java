package es.cinemazero;

import android.content.Context;
import android.content.Intent;
import android.graphics.Point;
import android.os.Build;
import java.nio.ByteBuffer;
import android.media.projection.MediaProjection;
import android.os.Handler;
import android.os.Looper;
import android.view.WindowManager;
import android.view.Display;
import android.hardware.display.DisplayManager;
import android.util.Log;
import es.cinemazero.core.LiveSession;
import es.cinemazero.core.RoomQueue;
import es.cinemazero.core.ResourceBudget;
import org.webrtc.*;
import java.util.*;
import java.util.Base64;

/**
 * LAN-only WebRTC source. One user-approved MediaProjection is shared between
 * at most four browser receivers. ICE host candidates only: no STUN/TURN or
 * external signaling. Optional application playback audio uses the Android Q+
 * capture policy and a bounded encrypted WebRTC DataChannel (not an RTP audio
 * track, not a guarantee of low latency or permission to capture every app).
 */
public final class LiveRtcHost implements LiveSession, AutoCloseable {
    public static final int MAX_VIEWERS=4;
    // Public identifier of one projection; never used as an access secret.
    private final String sessionId=java.util.UUID.randomUUID().toString();
    // Abandoned browser peers must not block a fresh join for 45 seconds.
    private static final long PEER_TTL=25000;
    private final Context context;
    private final Intent capturePermission;
    private final Runnable onStopped;
    private final boolean microphone, internalAudio;
    private InternalAudioCapture internalCapture;
    private volatile boolean internalAudioReady=false;
    private String internalAudioError="";
    private volatile int width,height;
    private final int fps,bitrate,maxShortEdge;
    private final ResourceBudget budget;
    private int targetFps,targetBitrate,budgetTier;
    private final java.util.concurrent.atomic.AtomicBoolean budgetPending=new java.util.concurrent.atomic.AtomicBoolean();
    private final Handler resizeHandler=new Handler(Looper.getMainLooper());
    // Reconfiguring a WebRTC Surface/VirtualDisplay can block for GL work.
    // Never perform it synchronously from the Android UI/display callback.
    private final java.util.concurrent.ExecutorService resizeWorker=
        java.util.concurrent.Executors.newSingleThreadExecutor(task->{
            Thread thread=new Thread(task,"CinemaLiveResize");
            thread.setDaemon(true);
            return thread;
        });
    private final Runnable budgetTick=new Runnable(){
        @Override public void run(){
            if(closed||!active)return;
            if(budgetPending.compareAndSet(false,true)){
                try{resizeWorker.execute(()->{
                    try{sampleBudget();}
                    catch(RuntimeException|LinkageError unavailable){Log.w("CinemaLive","Resource sample unavailable",unavailable);}
                    finally{budgetPending.set(false);}
                });}catch(java.util.concurrent.RejectedExecutionException stopped){budgetPending.set(false);}
            }
            if(!closed&&active)resizeHandler.postDelayed(this,5000);
        }
    };
    private void sampleBudget(){
        int thermal=-1,battery=-1;boolean powerSave=false,lowMemory=false;
        try{
            android.os.PowerManager power=(android.os.PowerManager)context.getSystemService(Context.POWER_SERVICE);
            if(power!=null){powerSave=power.isPowerSaveMode();if(Build.VERSION.SDK_INT>=29)thermal=power.getCurrentThermalStatus();}
        }catch(RuntimeException ignored){CrashDiagnostics.nonFatal(es.cinemazero.core.RoomDiagnostics.Code.LIVE_FAILURE);}
        try{
            android.os.BatteryManager manager=(android.os.BatteryManager)context.getSystemService(Context.BATTERY_SERVICE);
            if(manager!=null){int capacity=manager.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY);
                if(capacity>=0&&capacity<=100)battery=capacity;}
        }catch(RuntimeException ignored){CrashDiagnostics.nonFatal(es.cinemazero.core.RoomDiagnostics.Code.LIVE_FAILURE);}
        try{
            android.app.ActivityManager manager=(android.app.ActivityManager)context.getSystemService(Context.ACTIVITY_SERVICE);
            if(manager!=null){android.app.ActivityManager.MemoryInfo info=new android.app.ActivityManager.MemoryInfo();
                manager.getMemoryInfo(info);lowMemory=info.lowMemory;}
        }catch(RuntimeException ignored){CrashDiagnostics.nonFatal(es.cinemazero.core.RoomDiagnostics.Code.LIVE_FAILURE);}
        synchronized(this){
            if(closed||!active)return;
            ResourceBudget.Decision next=budget.sample(thermal,battery,powerSave,lowMemory,viewers.size());
            budgetTier=next.tier;
            if(targetFps!=next.fps){
                try{videoSource.adaptOutputFormat(width,height,next.fps);targetFps=next.fps;}
                catch(RuntimeException|LinkageError unsupported){Log.w("CinemaLive","FPS budget unavailable",unsupported);}
            }
            applyViewerBudget(next.bitrate);
        }
    }
    /** Call under the host monitor, including at peer admission. */
    private void applyViewerBudget(int limit){
        targetBitrate=limit;
        for(Viewer viewer:viewers.values()){
            if(viewer.appliedBitrate!=limit&&applyBitrate(viewer.videoSender,limit))
                viewer.appliedBitrate=limit;
        }
    }
    private static boolean applyBitrate(RtpSender sender,int limit){
        if(sender==null)return false;
        try{
            RtpParameters parameters=sender.getParameters();
            if(parameters==null||parameters.encodings==null||parameters.encodings.isEmpty())return false;
            for(RtpParameters.Encoding encoding:parameters.encodings)encoding.maxBitrateBps=limit;
            return sender.setParameters(parameters);
        }catch(RuntimeException|LinkageError unavailable){return false;}
    }
    private final java.util.concurrent.atomic.AtomicReference<int[]> pendingResize=new java.util.concurrent.atomic.AtomicReference<>();
    private final java.util.concurrent.atomic.AtomicBoolean resizeScheduled=new java.util.concurrent.atomic.AtomicBoolean();
    private void drainResize(){
        try{
            int[] latest=pendingResize.getAndSet(null);
            if(!closed&&latest!=null)resizeCapture(latest[0],latest[1]);
        }finally{
            resizeScheduled.set(false);
            if(!closed&&pendingResize.get()!=null)scheduleResize();
        }
    }
    private void scheduleResize(){
        if(closed||!resizeScheduled.compareAndSet(false,true))return;
        try{resizeWorker.execute(this::drainResize);}
        catch(java.util.concurrent.RejectedExecutionException stopped){resizeScheduled.set(false);pendingResize.set(null);}
    }
    private void queueResize(int requestedWidth,int requestedHeight){
        if(closed||requestedWidth<=0||requestedHeight<=0)return;
        pendingResize.set(new int[]{requestedWidth,requestedHeight});
        scheduleResize();
    }
    // Native close and SDP calls can wait for the WebRTC signaling thread.
    // Its callbacks must return before acquiring the host monitor or calling JNI.
    private void postSignaling(Runnable event){
        if(closed)return;
        try{
            resizeWorker.execute(()->{
                synchronized(LiveRtcHost.this){if(!closed)event.run();}
            });
        }catch(java.util.concurrent.RejectedExecutionException stopped){
            // close() invalidated this host and its pending signaling.
        }
    }
    private DisplayManager displayManager;
    private final DisplayManager.DisplayListener displayListener=new DisplayManager.DisplayListener(){
        @Override public void onDisplayAdded(int id){}
        @Override public void onDisplayRemoved(int id){}
        @Override public void onDisplayChanged(int id){
            if(id!=Display.DEFAULT_DISPLAY||closed)return;
            refreshDisplayCapture();
        }
    };
    private final Map<String, Viewer> viewers=new LinkedHashMap<>();
    private PeerConnectionFactory factory;
    private EglBase egl;
    private ScreenCapturerAndroid capturer;
    private SurfaceTextureHelper surface;
    private VideoSource videoSource;
    private VideoTrack videoTrack;
    private AudioSource audioSource;
    private AudioTrack audioTrack;
    private volatile boolean active=false, closed=false;

    private static final class Viewer {
        final String id;
        final PeerConnection peer;
        RtpSender videoSender;int appliedBitrate;
        volatile DataChannel internalPcm;
        boolean retired;
        final ArrayDeque<IceCandidate> pending=new ArrayDeque<>();
        final ArrayList<IceCandidate> early=new ArrayList<>();
        String answer="";
        boolean remoteReady=false;
        boolean connected=false;
        long seen=System.currentTimeMillis();
        Viewer(String id,PeerConnection peer){this.id=id;this.peer=peer;}
    }

    public LiveRtcHost(Context context,Intent capturePermission,int quality,boolean microphone,
                       boolean internalAudio,Runnable onStopped){
        this.context=context.getApplicationContext();
        this.capturePermission=new Intent(Objects.requireNonNull(capturePermission));
        this.microphone=microphone&&!internalAudio;
        this.internalAudio=internalAudio;
        this.onStopped=onStopped;
        int[] max={480,720,1080};
        int[] rates={15,24,30};
        int[] bits={700000,1800000,3500000};
        int profile=Math.max(0,Math.min(quality,2));
        fps=rates[profile];bitrate=bits[profile];maxShortEdge=max[profile];
        budget=new ResourceBudget(fps,bitrate);targetFps=fps;targetBitrate=bitrate;
        WindowManager wm=(WindowManager)context.getSystemService(Context.WINDOW_SERVICE);
        Point size=new Point();
        wm.getDefaultDisplay().getRealSize(size);
        int[] dimensions=scaledDimensions(size.x,size.y);
        width=dimensions[0];height=dimensions[1];
    }

    /** Preserve the selected quality budget when rotating or switching app windows. */
    private int[] scaledDimensions(int sourceWidth,int sourceHeight){
        int w=Math.max(1,sourceWidth),h=Math.max(1,sourceHeight);
        int smaller=Math.min(w,h),larger=Math.max(w,h);
        double scale=Math.min(1.0,Math.min(maxShortEdge/(double)smaller,1920.0/larger));
        return new int[]{Math.max(2,((int)(w*scale)/2)*2),
                         Math.max(2,((int)(h*scale)/2)*2)};
    }

    /** Does not recreate MediaProjection or renegotiate WebRTC peers on rotation. */
    private synchronized void resizeCapture(int sourceWidth,int sourceHeight){
        if(closed||capturer==null||sourceWidth<=0||sourceHeight<=0)return;
        int[] output=scaledDimensions(sourceWidth,sourceHeight);
        if(output[0]==width&&output[1]==height)return;
        try{
            capturer.changeCaptureFormat(output[0],output[1],fps);
            width=output[0];height=output[1];
            videoSource.adaptOutputFormat(width,height,targetFps);
        }catch(RuntimeException unsupported){
            Log.w("CinemaLive","Could not resize active screen capture",unsupported);
        }
    }

    private void refreshDisplayCapture(){
        if(closed)return;
        WindowManager wm=(WindowManager)context.getSystemService(Context.WINDOW_SERVICE);
        if(wm==null)return;
        Point size=new Point();
        wm.getDefaultDisplay().getRealSize(size);
        queueResize(size.x,size.y);
    }

    public synchronized void start()throws Exception{
        if(active||closed)throw new IllegalStateException("Sesión usada");
        PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions.builder(context)
            .createInitializationOptions());
        try{
            egl=EglBase.create();
            factory=PeerConnectionFactory.builder()
                .setVideoEncoderFactory(new DefaultVideoEncoderFactory(egl.getEglBaseContext(),true,true))
                .setVideoDecoderFactory(new DefaultVideoDecoderFactory(egl.getEglBaseContext()))
                .createPeerConnectionFactory();
            videoSource=factory.createVideoSource(true);
            videoTrack=factory.createVideoTrack("cinema-screen",videoSource);
            capturer=new ScreenCapturerAndroid(capturePermission,new MediaProjection.Callback(){
                @Override public void onStop(){
                    resizeHandler.post(()->{if(!closed&&onStopped!=null)onStopped.run();});
                }
                @Override public void onCapturedContentResize(int newWidth,int newHeight){
                    // Android 14+ reports the selected app window size, which may be
                    // smaller than the entire display. Never force full-screen pixels.
                    resizeHandler.post(()->{
                        if(closed)return;
                        // Content changes and display rotations share one serial resize worker.
                        queueResize(newWidth,newHeight);
                    });
                }
            });
            surface=SurfaceTextureHelper.create("CinemaLiveCapture",egl.getEglBaseContext());
            if(surface==null)throw new IllegalStateException("No se pudo iniciar SurfaceTexture");
            capturer.initialize(surface,context,videoSource.getCapturerObserver());
            // One MediaProjection consent grants exactly this capture session.
            capturer.startCapture(width,height,fps);
            displayManager=(DisplayManager)context.getSystemService(Context.DISPLAY_SERVICE);
            if(displayManager!=null)
                displayManager.registerDisplayListener(displayListener,resizeHandler);
            // MediaProjection may have started while a landscape transition was
            // in flight. Re-read the real display size after capture begins.
            refreshDisplayCapture();
            if(this.microphone){
                audioSource=factory.createAudioSource(new MediaConstraints());
                audioTrack=factory.createAudioTrack("cinema-microphone",audioSource);
            }
            // PlaybackCapture uses this screen capture's MediaProjection. NEVER
            // request a second projection token (Android 14+ rejects reuse).
            if(internalAudio){
                if(Build.VERSION.SDK_INT<29)internalAudioError="Requiere Android 10";
                else{
                    try{
                        internalCapture=new InternalAudioCapture();
                        internalCapture.start(context,capturer.getMediaProjection(),this::broadcastInternalPcm);
                        internalAudioReady=true;
                    }catch(RuntimeException denied){
                        internalAudioReady=false;
                        internalAudioError=denied.getMessage()==null?"Sin permiso de audio":denied.getMessage();
                        if(internalCapture!=null){internalCapture.close();internalCapture=null;}
                    }
                }
            }
            active=true;
            resizeHandler.post(budgetTick);
        }catch(Exception|LinkageError fail){
            close();
            throw fail;
        }
    }

    /** PCM16/48kHz/mono over the already authenticated, DTLS-protected PeerConnection.
     *  Limit queue growth; skip old frames instead of accumulating latency. */
    private synchronized void broadcastInternalPcm(byte[] block){
        if(closed||!active||block==null||block.length>4096)return;
        for(Viewer viewer:viewers.values()){
            DataChannel channel=viewer.internalPcm;
            if(channel==null||channel.state()!=DataChannel.State.OPEN||
               !es.cinemazero.core.LivePcmBudget.canEnqueue(channel.bufferedAmount(),block.length))continue;
            try{channel.send(new DataChannel.Buffer(ByteBuffer.wrap(block),true));}
            catch(RuntimeException disconnected){/* Guest can disconnect any time. */}
        }
    }

    /** Native WebRTC disposal is best-effort per resource, not all-or-nothing. */
    private static void safeNativeRelease(String label,Runnable action){
        try{action.run();}
        catch(RuntimeException|LinkageError failed){
            Log.w("CinemaLive","Unable to release "+label,failed);
        }
    }
    private static void closeViewer(Viewer v){
        DataChannel channel;
        synchronized(v){
            v.retired=true;
            channel=v.internalPcm;
            v.internalPcm=null;
        }
        if(channel!=null){
            safeNativeRelease("guest audio channel",channel::close);
            safeNativeRelease("guest audio channel allocation",channel::dispose);
        }
        safeNativeRelease("guest connection",v.peer::close);
        safeNativeRelease("guest connection allocation",v.peer::dispose);
    }

    private synchronized void evictStale(){
        long now=System.currentTimeMillis();
        for(Iterator<Map.Entry<String,Viewer>> it=viewers.entrySet().iterator();it.hasNext();){
            Viewer v=it.next().getValue();
            if(now-v.seen>PEER_TTL){
                it.remove();closeViewer(v);
            }
        }
    }
    @Override public synchronized String statusJson(){
        evictStale();
        return "{\"active\":"+active+",\"session\":"+RoomQueue.quote(sessionId)+",\"width\":"+width+",\"height\":"+height+
            ",\"fps\":"+targetFps+",\"bitrate\":"+targetBitrate+",\"budgetTier\":"+budgetTier+",\"viewers\":"+viewers.size()+
            ",\"maxViewers\":"+MAX_VIEWERS+",\"audio\":"+
            RoomQueue.quote(microphone?"microphone":internalAudioReady?"internal":"off")+
            ",\"audioError\":"+RoomQueue.quote(internalAudioError)+"}";
    }
    @Override public synchronized void offer(String id,String sdp){
        offerWithIce(id,sdp,Collections.emptyList());
    }
    /**
     * Remote viewers may require STUN/TURN. Each offer obtains its own
     * credentials from the authenticated HTTPS broker; never bake provider
     * credentials into APK assets or Android strings.
     */
    public synchronized void offerWithIce(String id,String sdp,
                    List<PeerConnection.IceServer> iceServers){
        if(!active||closed)throw new IllegalStateException("Live detenido");
        if(sdp==null||sdp.length()>32000)throw new IllegalArgumentException("SDP excesivo");
        evictStale();
        if(viewers.containsKey(id))leave(id);
        if(viewers.size()>=MAX_VIEWERS)throw new IllegalStateException("Límite de espectadores");
        PeerConnection.RTCConfiguration cfg=iceConfiguration(iceServers);
        final java.util.concurrent.atomic.AtomicReference<Viewer> slot=
            new java.util.concurrent.atomic.AtomicReference<>();
        PeerConnection connection=factory.createPeerConnection(cfg,new PeerConnection.Observer(){
            @Override public void onSignalingChange(PeerConnection.SignalingState state){}
            @Override public void onIceConnectionChange(PeerConnection.IceConnectionState state){
                postSignaling(()->{
                    Viewer v=slot.get();
                    if(v!=null&&!closed&&active&&viewers.get(id)==v)
                        v.connected=state==PeerConnection.IceConnectionState.CONNECTED||
                            state==PeerConnection.IceConnectionState.COMPLETED;
                });
            }
            @Override public void onIceConnectionReceivingChange(boolean receiving){}
            @Override public void onIceGatheringChange(PeerConnection.IceGatheringState state){}
            @Override public void onIceCandidate(IceCandidate candidate){
                postSignaling(()->{
                    Viewer v=slot.get();
                    if(v==null||viewers.get(id)!=v)return;
                    if(v.pending.size()>=es.cinemazero.core.RemoteIceDeliveryPolicy.BUFFER_LIMIT){
                        // No silent loss: the receiver will see missing and renegotiate.
                        leave(id);return;
                    }
                    v.pending.add(candidate);
                });
            }
            @Override public void onIceCandidatesRemoved(IceCandidate[] candidates){}
            @Override public void onAddStream(MediaStream stream){}
            @Override public void onRemoveStream(MediaStream stream){}
            @Override public void onDataChannel(DataChannel channel){
                Viewer v=slot.get();
                if(v!=null&&!closed&&internalAudioReady&&"cz-internal-pcm".equals(channel.label())){
                    synchronized(v){
                        if(!v.retired&&v.internalPcm==null){
                            v.internalPcm=channel;
                            return;
                        }
                    }
                }
                channel.close();channel.dispose();
            }
            @Override public void onRenegotiationNeeded(){}
            @Override public void onAddTrack(RtpReceiver receiver,MediaStream[] streams){}
        });
        if(connection==null)throw new IllegalStateException("PeerConnection no disponible");
        Viewer viewer=new Viewer(id,connection);slot.set(viewer);
        viewers.put(id,viewer);
        // A native initialization failure must release its reserved viewer
        // immediately; otherwise repeated joins exhaust the four peer slots.
        try{
        RtpSender videoSender=connection.addTrack(videoTrack,Collections.singletonList("cinema-live"));
        if(videoSender==null){leave(id);throw new IllegalStateException("Sin emisor de vídeo");}
        viewer.videoSender=videoSender;
        // Reduce existing peers immediately, before the next periodic sample.
        applyViewerBudget(Math.min(targetBitrate,budget.current(viewers.size()).bitrate));
        if(audioTrack!=null)connection.addTrack(audioTrack,Collections.singletonList("cinema-live"));
        // Signaling callbacks may arrive after Android stops MediaProjection,
        // after a viewer leaves, or after another offer replaces this peer.
        // Never use a disposed native PeerConnection from an asynchronous callback.
        try{
            connection.setRemoteDescription(new Observer(){
                @Override public void onSetSuccess(){
                    postSignaling(()->{
                        if(closed||!active||viewers.get(id)!=viewer)return;
                        try{
                            viewer.remoteReady=true;
                            for(IceCandidate early:viewer.early)viewer.peer.addIceCandidate(early);
                            viewer.early.clear();
                            connection.createAnswer(new Observer(){
                                @Override public void onCreateSuccess(SessionDescription answer){
                                    postSignaling(()->{
                                        if(closed||!active||viewers.get(id)!=viewer)return;
                                        try{
                                            connection.setLocalDescription(new Observer(){
                                                @Override public void onSetSuccess(){
                                                    postSignaling(()->{
                                                        if(!closed&&active&&viewers.get(id)==viewer)
                                                            viewer.answer=encode(answer.description);
                                                    });
                                                }
                                                @Override public void onSetFailure(String reason){
                                                    postSignaling(()->{
                                                        if(viewers.get(id)==viewer)leave(id);
                                                    });
                                                }
                                            },answer);
                                        }catch(RuntimeException|LinkageError failed){
                                            Log.w("CinemaLive","ICE local SDP rejected",failed);
                                            if(viewers.get(id)==viewer)leave(id);
                                        }
                                    });
                                }
                                @Override public void onCreateFailure(String reason){
                                    postSignaling(()->{if(viewers.get(id)==viewer)leave(id);});
                                }
                            },new MediaConstraints());
                        }catch(RuntimeException|LinkageError failed){
                            Log.w("CinemaLive","ICE answer initialization failed",failed);
                            if(viewers.get(id)==viewer)leave(id);
                        }
                    });
                }
                @Override public void onSetFailure(String reason){
                    postSignaling(()->{if(viewers.get(id)==viewer)leave(id);});
                }
            },new SessionDescription(SessionDescription.Type.OFFER,sdp));
        }catch(RuntimeException|LinkageError failed){
            // A failed offer must never leave a native peer occupying a slot.
            if(viewers.get(id)==viewer)leave(id);
            throw new IllegalStateException("No se pudo negociar la sesión WebRTC",failed);
        }
        }catch(LinkageError nativeInitFailed){
            if(viewers.get(id)==viewer)leave(id);
            throw new IllegalStateException("WebRTC nativo no disponible",nativeInitFailed);
        }catch(RuntimeException failed){
            if(viewers.get(id)==viewer)leave(id);
            throw failed;
        }
    }
    private static String encode(String s){
        return Base64.getEncoder().encodeToString(s.getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }
    private static PeerConnection.RTCConfiguration iceConfiguration(List<PeerConnection.IceServer> servers){
        PeerConnection.RTCConfiguration cfg=new PeerConnection.RTCConfiguration(
            servers==null?Collections.emptyList():new ArrayList<>(servers));
        cfg.sdpSemantics=PeerConnection.SdpSemantics.UNIFIED_PLAN;
        cfg.iceTransportsType=PeerConnection.IceTransportsType.ALL;
        return cfg;
    }
    synchronized void refreshIceServers(String id,List<PeerConnection.IceServer> servers){
        Viewer viewer=viewers.get(id);
        if(viewer!=null&&!closed&&!viewer.peer.setConfiguration(iceConfiguration(servers)))
            CrashDiagnostics.nonFatal(es.cinemazero.core.RoomDiagnostics.Code.REQUEST_FAILURE);
    }
    @Override public synchronized String poll(String id){
        if(!active)return "{\"active\":false}";
        evictStale();
        Viewer viewer=viewers.get(id);
        if(viewer==null)return "{\"active\":true,\"missing\":true}";
        viewer.seen=System.currentTimeMillis();
        StringBuilder json=new StringBuilder("{\"active\":true,\"connected\":")
            .append(viewer.connected).append(",\"answer\":")
            .append(RoomQueue.quote(viewer.answer)).append(",\"candidates\":[");
        int i=0;
        while(!viewer.pending.isEmpty()&&i++<32){
            IceCandidate candidate=viewer.pending.remove();
            if(i>1)json.append(',');
            json.append("{\"mid\":").append(RoomQueue.quote(candidate.sdpMid==null?"":candidate.sdpMid))
                .append(",\"line\":").append(candidate.sdpMLineIndex)
                .append(",\"data\":").append(RoomQueue.quote(encode(candidate.sdp))).append('}');
        }
        return json.append("]}").toString();
    }
    @Override public synchronized void candidate(String id,String mid,int line,String candidate){
        Viewer v=viewers.get(id);
        if(v==null||!active)throw new IllegalStateException("Espectador inexistente");
        if(candidate==null||candidate.length()>2048||!candidate.startsWith("candidate:"))
            throw new IllegalArgumentException("ICE inválido");
        v.seen=System.currentTimeMillis();
        IceCandidate ice=new IceCandidate(mid,line,candidate);
        if(v.remoteReady)v.peer.addIceCandidate(ice);
        else if(v.early.size()<128)v.early.add(ice);
        else{leave(id);throw new IllegalStateException("Cola ICE de negociación saturada; vuelve a conectar");}
    }
    @Override public synchronized void leave(String id){
        Viewer viewer=viewers.remove(id);
        if(viewer!=null)closeViewer(viewer);
    }
    @Override public void close(){
        final ArrayList<Viewer> oldViewers;
        synchronized(this){
            if(closed)return;
            closed=true;active=false;
            oldViewers=new ArrayList<>(viewers.values());
            viewers.clear();
        }
        resizeHandler.removeCallbacks(budgetTick);
        pendingResize.set(null);
        resizeWorker.shutdownNow();
        if(displayManager!=null){
            safeNativeRelease("display listener",()->displayManager.unregisterDisplayListener(displayListener));
            displayManager=null;
        }
        if(internalCapture!=null){
            InternalAudioCapture old=internalCapture;internalCapture=null;
            safeNativeRelease("internal capture",old::close);
        }
        internalAudioReady=false;
        if(capturer!=null){
            ScreenCapturerAndroid old=capturer;capturer=null;
            safeNativeRelease("screen capture",old::stopCapture);
            safeNativeRelease("screen capture allocation",old::dispose);
        }
        for(Viewer viewer:oldViewers)closeViewer(viewer);
        if(surface!=null){
            SurfaceTextureHelper old=surface;surface=null;
            safeNativeRelease("capture surface",old::dispose);
        }
        if(videoTrack!=null){VideoTrack old=videoTrack;videoTrack=null;safeNativeRelease("video track",old::dispose);}
        if(videoSource!=null){VideoSource old=videoSource;videoSource=null;safeNativeRelease("video source",old::dispose);}
        if(audioTrack!=null){AudioTrack old=audioTrack;audioTrack=null;safeNativeRelease("audio track",old::dispose);}
        if(audioSource!=null){AudioSource old=audioSource;audioSource=null;safeNativeRelease("audio source",old::dispose);}
        if(factory!=null){PeerConnectionFactory old=factory;factory=null;safeNativeRelease("peer factory",old::dispose);}
        if(egl!=null){EglBase old=egl;egl=null;safeNativeRelease("EGL",old::release);}
    }
    private static abstract class Observer implements SdpObserver {
        @Override public void onCreateSuccess(SessionDescription sdp){}
        @Override public void onSetSuccess(){}
        @Override public void onCreateFailure(String reason){}
        @Override public void onSetFailure(String reason){}
    }
}
