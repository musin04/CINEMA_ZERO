package es.cinemazero;

import android.app.Activity;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import androidx.media3.common.*;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory;
import androidx.media3.ui.PlayerView;
import es.cinemazero.core.TvRoomLink;
import es.cinemazero.core.ConnectionRecovery;
import es.cinemazero.core.PlaybackControlPolicy;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;

/**
 * TV/tablet guest: genuine remote-first native Media3, without relying on a TV browser.
 * The host still owns the playback clock, queue and permissions.
 */
// Media3's pinned playback/transformer APIs explicitly require consumer opt-in.
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public final class TvRoomActivity extends Activity {
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ThreadPoolExecutor network=new ThreadPoolExecutor(1,1,0L,TimeUnit.MILLISECONDS,
        new ArrayBlockingQueue<>(8),new ThreadPoolExecutor.AbortPolicy());
    /** Navigation or Android activity teardown may race an HTTP submission. */
    private boolean enqueueNetwork(Runnable command){
        if(!active||isFinishing()||isDestroyed())return false;
        final int acceptedGeneration=generation;
        try{network.execute(()->{if(acceptedGeneration==generation)command.run();});return true;}
        catch(RejectedExecutionException closed){
            android.util.Log.d("CinemaTV","Ignored stale network operation after exit");
            return false;
        }
    }
    private final Map<String,TvRoomLink.Endpoint> found=new LinkedHashMap<>();
    private TextView headline,connection,diagnostics,source;
    private EditText inviteInput,pinInput;
    private LinearLayout roomList,sidebar,videoOverlay,receiverRoot;
    private ScrollView menuPane;
    private FrameLayout screen;
    private PlayerView playerView;
    private Button connectButton,playButton,pauseButton,fullButton,webReceiverButton;
    private WebView webReceiver;
    private boolean webReceiverActive=false,liveReceiverChosen=false;
    private boolean hostLiveActive=false,liveManuallyDismissed=false;
    private long lastWebSource=-1;
    private ExoPlayer player;
    private CinemaTvDiscovery tvDiscovery;
    private TvRoomLink.Endpoint endpoint;
    private String cookie;
    private long activeSource=-1;
    private volatile int generation=0;
    private int joinAttempt,pollFailures;
    private int polls=0;
    private boolean active,wide,fullscreen,guestControls;
    private boolean roomPlaying;
    private TextView playHelp;
    private final String presenceId="tv"+UUID.randomUUID().toString().replace("-","").substring(0,20);
    private final Runnable pollTask=()->pollRoom(false);
    private boolean synchronizing;

    private int dp(int size){return Math.round(getResources().getDisplayMetrics().density*size);}
    private GradientDrawable bg(int color,int border,int radius){
        GradientDrawable shape=new GradientDrawable();
        shape.setColor(color);shape.setCornerRadius(dp(radius));
        shape.setStroke(dp(1),border);return shape;
    }
    private TextView txt(String s,int sp,boolean bold){
        TextView v=new TextView(this);v.setText(s);v.setTextSize(sp);v.setTextColor(0xffF5F8FF);
        if(bold)v.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        v.setPadding(dp(4),dp(7),dp(4),dp(7));return v;
    }
    private Button button(String s){
        Button v=new Button(this);v.setText(s);v.setAllCaps(false);v.setTextSize(17);
        v.setTypeface(Typeface.DEFAULT,Typeface.BOLD);v.setTextColor(Color.WHITE);
        v.setFocusable(true);v.setMinHeight(dp(56));v.setPadding(dp(15),dp(9),dp(15),dp(9));
        StateListDrawable states=new StateListDrawable();
        states.addState(new int[]{-android.R.attr.state_enabled},bg(0xff161129,0xff352848,12));
        states.addState(new int[]{android.R.attr.state_focused},bg(0xff55288D,0xffB95BFA,12));
        states.addState(new int[]{android.R.attr.state_pressed},bg(0xff273C54,0xffC0D8EA,12));
        states.addState(new int[]{},bg(0xff28193C,0xff493262,12));
        v.setBackground(states);
        v.setOnFocusChangeListener((view,focused)->{
            CinemaMotion.tvFocus(view,focused);
            if(focused)view.post(()->{
                android.graphics.Rect rect=new android.graphics.Rect();
                view.getDrawingRect(rect);view.requestRectangleOnScreen(rect);
            });
        });
        return v;
    }
    private void add(LinearLayout box,View v,int bottom){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);
        p.bottomMargin=dp(bottom);box.addView(v,p);
    }
    private void message(String s){if(connection!=null)connection.setText(s);}
    @Override protected void onCreate(Bundle saved){
        super.onCreate(saved);
        getWindow().setStatusBarColor(0xff0C0918);getWindow().setNavigationBarColor(0xff0C0918);
        wide=getPackageManager().hasSystemFeature(PackageManager.FEATURE_LEANBACK)||
            getResources().getConfiguration().screenWidthDp>=900;
        if(getPackageManager().hasSystemFeature(PackageManager.FEATURE_LEANBACK)){
            setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
        }
        tvDiscovery=new CinemaTvDiscovery(this,ui,new CinemaTvDiscovery.Listener(){
            public void found(String label,TvRoomLink.Endpoint e){roomFound(label,e);}
            public void lost(String label){found.remove(label);showRooms();}
            public void message(String text){TvRoomActivity.this.message(text);}
        });
        buildLayout();
        playerView.setUseController(false);
        playerView.setKeepScreenOn(true);
        Intent incoming=getIntent();
        if(incoming!=null&&incoming.getData()!=null){
            String link=incoming.getData().toString();
            inviteInput.setText(link);
            try{
                TvRoomLink.Endpoint parsed=TvRoomLink.parse(link);
                if(!parsed.pin.isEmpty())pinInput.setText(parsed.pin);
            }catch(IllegalArgumentException ignored){CrashDiagnostics.nonFatal(es.cinemazero.core.RoomDiagnostics.Code.UI_FAILURE);}
        }
    }
    private void buildLayout(){
        LinearLayout outer=new LinearLayout(this);receiverRoot=outer;
        outer.setBackgroundColor(0xff0C0918);
        outer.setOrientation(wide?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        outer.setPadding(dp(wide?21:12),dp(wide?17:12),dp(wide?21:12),dp(12));
        setContentView(outer);

        ScrollView menu=new ScrollView(this);menuPane=menu;
        menu.setFillViewport(false);
        menu.setClipToPadding(false);
        sidebar=new LinearLayout(this);sidebar.setOrientation(LinearLayout.VERTICAL);
        sidebar.setPadding(dp(16),dp(17),dp(16),dp(17));
        sidebar.setBackground(bg(0xff14102E,0xff42305F,16));
        menu.addView(sidebar);

        LinearLayout brandRow=new LinearLayout(this);brandRow.setGravity(Gravity.CENTER_VERTICAL);
        android.widget.ImageView brand=new android.widget.ImageView(this);brand.setImageResource(R.drawable.cz_pro_mark);brand.setContentDescription(null);
        brandRow.addView(brand,new LinearLayout.LayoutParams(dp(44),dp(44)));
        TextView wordmark=txt("CINEMA PRO  /  TV",20,true);if(Build.VERSION.SDK_INT>=28)wordmark.setAccessibilityHeading(true);brandRow.addView(wordmark,new LinearLayout.LayoutParams(0,-2,1));
        add(sidebar,brandRow,10);
        add(sidebar,txt("Salas cercanas · solo la misma Wi-Fi",14,false),5);
        Button refresh=button("↻  Buscar salas");
        add(sidebar,refresh,10);refresh.setOnClickListener(v->restartDiscovery());
        roomList=new LinearLayout(this);roomList.setOrientation(LinearLayout.VERTICAL);
        add(sidebar,roomList,12);

        TextView inviteLabel=txt("O pega el enlace privado de la invitación",14,true);add(sidebar,inviteLabel,4);
        inviteInput=new EditText(this);inviteInput.setId(View.generateViewId());inviteLabel.setLabelFor(inviteInput.getId());
        inviteInput.setTextSize(14);inviteInput.setTextColor(Color.WHITE);
        inviteInput.setHintTextColor(0xffBAACCD);inviteInput.setHint("http://192.168.1.2:8765/room/...");
        inviteInput.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
        inviteInput.setSingleLine(false);inviteInput.setMinLines(2);inviteInput.setMaxLines(4);
        inviteInput.setPadding(dp(13),dp(12),dp(13),dp(12));
        inviteInput.setBackground(bg(0xff161129,0xff725095,12));
        add(sidebar,inviteInput,8);

        TextView pinLabel=txt("PIN de seis números (solo lo facilita el anfitrión)",13,false);add(sidebar,pinLabel,4);
        pinInput=new EditText(this);pinInput.setId(View.generateViewId());pinLabel.setLabelFor(pinInput.getId());pinInput.setTextSize(22);pinInput.setTextColor(Color.WHITE);
        pinInput.setHint("000000");pinInput.setHintTextColor(0xffC6BBD6);
        pinInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        pinInput.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(6)});
        pinInput.setSingleLine(true);
        pinInput.setPadding(dp(14),dp(10),dp(14),dp(10));
        pinInput.setBackground(bg(0xff161129,0xff725095,12));
        add(sidebar,pinInput,12);

        connectButton=button("▶  Entrar en la sala");
        add(sidebar,connectButton,15);connectButton.setOnClickListener(v->connect());
        add(sidebar,txt("CONTROLES DEL INVITADO",12,true),6);
        playButton=button("▶ Reproducir sala");
        add(sidebar,playButton,7);playButton.setOnClickListener(v->onTvPlayPressed());
        pauseButton=button("Ⅱ Pausar sala");
        add(sidebar,pauseButton,7);pauseButton.setOnClickListener(v->control("pause"));
        Button sync=button("↻ Sincronizar imagen");
        add(sidebar,sync,7);sync.setOnClickListener(v->pollRoom(true));
        webReceiverButton=button("◉ Ver LIVE SHARE / YouTube");
        add(sidebar,webReceiverButton,7);
        webReceiverButton.setOnClickListener(v->{
            if(webReceiverActive&&liveReceiverChosen){
                liveManuallyDismissed=true;
                liveReceiverChosen=false;
                leaveWebReceiver();
                pollRoom(true);
            }else{
                liveManuallyDismissed=false;
                liveReceiverChosen=true;
                openWebReceiver();
            }
        });
        fullButton=button("⛶ Pantalla cine");
        add(sidebar,fullButton,7);fullButton.setOnClickListener(v->toggleFullscreen());
        playHelp=txt("Conecta con el PIN. Si el anfitrión pausa la sala, solo él puede iniciarla salvo que comparta el control.",12,false);
        add(sidebar,playHelp,0);
        // Play must remain actionable after joining: when playback is authorized
        // it controls the room; otherwise it activates this TV or explains permission.
        playButton.setEnabled(false);pauseButton.setEnabled(false);

        screen=new FrameLayout(this);
        screen.setBackground(bg(0xff000000,0xff4D336A,19));
        screen.setClipToOutline(true);
        playerView=new PlayerView(this);
        screen.addView(playerView,new FrameLayout.LayoutParams(-1,-1));

        LinearLayout overlay=new LinearLayout(this);videoOverlay=overlay;
        overlay.setOrientation(LinearLayout.VERTICAL);
        overlay.setPadding(dp(15),dp(8),dp(15),dp(10));
        overlay.setBackgroundColor(0xee14102E);
        headline=txt("Pantalla lista para conectarse",18,true);
        source=txt("Elige una sala cercana y entra con su PIN.",13,false);
        connection=txt("Conexión sin iniciar",13,false);
        diagnostics=txt("Diagnóstico: —",12,false);
        add(overlay,headline,0);add(overlay,source,0);add(overlay,connection,0);
        add(overlay,diagnostics,0);
        FrameLayout.LayoutParams over=new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM);
        screen.addView(overlay,over);
        screen.setFocusable(true);
        screen.setOnClickListener(v->toggleFullscreen());

        if(wide){
            LinearLayout.LayoutParams left=new LinearLayout.LayoutParams(dp(365),-1);
            left.rightMargin=dp(17);outer.addView(menu,left);
            outer.addView(screen,new LinearLayout.LayoutParams(0,-1,1));
        }else{
            LinearLayout.LayoutParams stage=new LinearLayout.LayoutParams(-1,dp(265));
            stage.bottomMargin=dp(12);
            outer.addView(screen,stage);
            outer.addView(menu,new LinearLayout.LayoutParams(-1,0,1));
        }
        refresh.requestFocus();
    }

    // Layout transitions never reload the WebView or recreate its peer.
    @Override public void onConfigurationChanged(Configuration configuration){
        super.onConfigurationChanged(configuration);
        wide=getPackageManager().hasSystemFeature(PackageManager.FEATURE_LEANBACK)||configuration.screenWidthDp>=900;
        applyReceiverLayout();
        if(webReceiverActive&&webReceiver!=null&&endpoint!=null&&isCurrentReceiverUrl(webReceiver.getUrl()))
            webReceiver.evaluateJavascript("if(typeof setTvMode==='function')setTvMode("+wide+");",null);
    }
    private boolean isCurrentReceiverUrl(String url){
        return endpoint!=null&&url!=null&&url.split("[?#]",2)[0].equals(endpoint.roomUrl());
    }
    private void applyReceiverLayout(){
        if(receiverRoot==null||screen==null||menuPane==null)return;
        receiverRoot.setOrientation(wide?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        receiverRoot.setPadding(fullscreen?0:dp(wide?21:12),fullscreen?0:dp(wide?17:12),
            fullscreen?0:dp(wide?21:12),fullscreen?0:dp(12));
        LinearLayout.LayoutParams menu=wide?new LinearLayout.LayoutParams(dp(365),-1):new LinearLayout.LayoutParams(-1,0,1);
        if(wide)menu.rightMargin=dp(17);
        LinearLayout.LayoutParams stage=wide?new LinearLayout.LayoutParams(0,-1,1):
            fullscreen?new LinearLayout.LayoutParams(-1,0,1):new LinearLayout.LayoutParams(-1,dp(265));
        if(!wide&&!fullscreen)stage.bottomMargin=dp(12);
        menuPane.setLayoutParams(menu);screen.setLayoutParams(stage);
        if(wide)screen.bringToFront();else menuPane.bringToFront();
        menuPane.setVisibility(fullscreen?View.GONE:View.VISIBLE);
        screen.setClipToOutline(!fullscreen);
        videoOverlay.setVisibility(fullscreen||webReceiverActive?View.GONE:View.VISIBLE);
        fullButton.setText(fullscreen?"◀ Salir de cine":"⛶ Pantalla cine");
        receiverRoot.requestLayout();
    }
    private void toggleFullscreen(){
        fullscreen=!fullscreen;applyReceiverLayout();
        if(fullscreen){
            if(webReceiverActive&&webReceiver!=null)webReceiver.requestFocus();else screen.requestFocus();
        }else fullButton.requestFocus();
    }
    @Override public void onBackPressed(){
        if(fullscreen){toggleFullscreen();return;}
        super.onBackPressed();
    }
    @Override public boolean onKeyDown(int keyCode,KeyEvent event){
        if(keyCode==KeyEvent.KEYCODE_MEDIA_PLAY||keyCode==KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE){
            if(keyCode==KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE&&guestControls&&player!=null&&player.isPlaying())
                control("pause");
            else onTvPlayPressed();
            return true;
        }
        if(keyCode==KeyEvent.KEYCODE_MEDIA_PAUSE){
            if(guestControls)control("pause");
            else explainGuestPermission();
            return true;
        }
        return super.onKeyDown(keyCode,event);
    }
    /** A disabled guest control is not a useful instruction. Playback in one TV
     * may be activated locally ONLY when the authoritative room is already playing. */
    private void onTvPlayPressed(){
        PlaybackControlPolicy.Action decision=PlaybackControlPolicy.forTvPlay(
            endpoint!=null&&cookie!=null,activeSource>=0,guestControls,roomPlaying,
            webReceiverActive,player!=null&&player.getMediaItemCount()>0);
        switch(decision){
            case JOIN_FIRST:
                message("Entra con el PIN y espera a que se cargue el vídeo.");
                break;
            case CONTROL_ROOM:
                control("play");
                break;
            case OWNER_REQUIRED:
                explainGuestPermission();
                break;
            case FOCUS_WEB:
                message("La sala ya está reproduciendo. Pulsa Play en el reproductor web de esta TV.");
                if(webReceiver!=null)webReceiver.requestFocus();
                break;
            case WAIT_FOR_VIDEO:
                message("Preparando el vídeo. Pulsa Sincronizar si sigue sin aparecer.");
                break;
            case RESUME_LOCAL:
                player.play();
                message("▶ Reproducción activada en esta TV. El anfitrión conserva el control de la sala.");
                break;
        }
    }
    private void explainGuestPermission(){
        new CinemaDialog.Builder(this)
            .setTitle("La reproducción la controla el anfitrión")
            .setMessage("La sala está en pausa. En el móvil que creó la sala, abre Salas → Abrir mando para reproducir y pulsa Reproducir. También puede activar «Permitir controles de invitados» si quiere que esta TV controle la sala.")
            .setPositiveButton("Entendido",null)
            .show();
    }

    void roomFound(String label,TvRoomLink.Endpoint room){
        found.put(label,room);showRooms();
        if(cookie==null)message("Sala encontrada. Selecciónala y escribe el PIN.");
    }
    private void choose(TvRoomLink.Endpoint e,String label){
        ++joinAttempt;
        if(!e.roomUrl().equals(inviteInput.getText().toString()))pinInput.setText("");
        inviteInput.setText(e.roomUrl());message("Sala seleccionada: "+label);
        pinInput.requestFocus();
    }
    private void showRooms(){
        roomList.removeAllViews();
        if(found.isEmpty()){
            add(roomList,txt("Buscando… Si no aparece ninguna, pega el enlace del QR.",12,false),4);
            return;
        }
        for(Map.Entry<String,TvRoomLink.Endpoint> record:new ArrayList<>(found.entrySet())){
            String label=record.getKey();TvRoomLink.Endpoint entry=record.getValue();
            Button choice=button("▣  "+label+" · "+entry.host);
            choice.setOnClickListener(v->choose(entry,label));
            add(roomList,choice,7);
        }
    }
    private void startDiscovery(){tvDiscovery.start();}
    private void restartDiscovery(){stopDiscovery();found.clear();showRooms();startDiscovery();}
    private void stopDiscovery(){tvDiscovery.stop();}

    private void connect(){
        final TvRoomLink.Endpoint target;
        final String pin=pinInput.getText().toString().trim();
        try{
            String raw=inviteInput.getText().toString().trim();
            TvRoomLink.Endpoint address=TvRoomLink.parse(raw);
            if(!TvRoomLink.validPin(pin))throw new IllegalArgumentException("El PIN tiene seis números");
            target=TvRoomLink.create(address.host,address.port,address.token,pin);
        }catch(IllegalArgumentException invalid){message(invalid.getMessage());return;}
        final int requestId=++joinAttempt;
        message("Validando PIN de la sala…");
        if(!enqueueNetwork(()->{
            try{
                CinemaTvHttpClient.JoinResult joined=CinemaTvHttpClient.join(target,pin);
                String safe=joined.cookie;
                JSONObject payload=joined.state;
                ui.post(()->{
                    if(requestId!=joinAttempt||!active)return;
                    ++generation;
                    leaveWebReceiver();releasePlayer();
                    liveReceiverChosen=false;hostLiveActive=false;liveManuallyDismissed=false;
                    cookie=safe;endpoint=target;polls=0;pollFailures=0;synchronizing=false;
                    message("● Conectado a la sala privada");
                    updateMedia(payload,0);
                    schedulePoll();
                });
            }catch(Exception error){
                ui.post(()->{if(requestId==joinAttempt&&active)message("No se pudo conectar: "+error.getMessage());});
            }
        })){
            if(active)message("Conexión cancelada: pantalla cerrada");
        }
    }
    private void schedulePoll(){
        ui.removeCallbacks(pollTask);
        if(active&&cookie!=null)ui.postDelayed(pollTask,Math.max(1050L,ConnectionRecovery.delayMs(pollFailures)));
    }
    private void pollRoom(boolean force){
        if(!active||endpoint==null||cookie==null||synchronizing)return;
        synchronizing=true;final int myGeneration=generation;
        final TvRoomLink.Endpoint target=endpoint;
        final String session=cookie;
        final long started=SystemClock.elapsedRealtime();
        // Report decoder health, not mere connection, so the host never claims
        // a handoff succeeded before the TV can show the actual video.
        final String playbackState=player!=null&&player.getPlayerError()!=null?"error":
            player!=null&&player.isPlaying()?"playing":
            player!=null&&player.getPlaybackState()==Player.STATE_READY?"ready":"loading";
        if(!enqueueNetwork(()->{
            try{
                JSONObject state=CinemaTvHttpClient.state(target,session);
                long rtt=SystemClock.elapsedRealtime()-started;
                final Boolean[] liveFound={null};
                if(++polls%3==0){
                    try{
                        liveFound[0]=CinemaTvHttpClient.live(target,session);
                    }catch(Exception ignored){
                        // Keep the native Media3 movie running if LIVE diagnostics fail.
                    }
                    Map<String,String> presence=new LinkedHashMap<>();
                    presence.put("id",presenceId);presence.put("name","Android TV");
                    presence.put("status",playbackState);
                    presence.put("caps","engine=media3,device=tv,mp4=probe,webm=probe,mkv=probe,ts=probe,dash=probe,hls=probe");
                    try{CinemaTvHttpClient.post(target.baseUrl()+"/api/presence/"+target.token,session,presence);}
                    catch(IOException ignored){CrashDiagnostics.nonFatal(es.cinemazero.core.RoomDiagnostics.Code.UI_FAILURE);}
                }
                ui.post(()->{
                    if(myGeneration!=generation||!active)return;
                    synchronizing=false;pollFailures=0;
                    updateMedia(state,rtt);
                    if(liveFound[0]!=null){
                        boolean nowLive=liveFound[0];
                        if(nowLive&&!hostLiveActive&&!liveManuallyDismissed){
                            liveReceiverChosen=true;
                            openWebReceiver(); // PIN protected, muted receiver auto-opens LIVE.
                        }else if(!nowLive&&hostLiveActive&&liveReceiverChosen){
                            liveReceiverChosen=false;
                            leaveWebReceiver();
                        }
                        if(!nowLive)liveManuallyDismissed=false;
                        hostLiveActive=nowLive;
                    }
                    schedulePoll();
                });
            }catch(Exception error){
                ui.post(()->{
                    if(myGeneration!=generation)return;
                    synchronizing=false;
                    if(error instanceof CinemaTvHttpClient.SessionExpired){
                        cookie=null;endpoint=null;guestControls=false;
                        leaveWebReceiver();releasePlayer();
                        playButton.setEnabled(false);pauseButton.setEnabled(false);
                        message(error.getMessage());return;
                    }
                    pollFailures=Math.min(5,pollFailures+1);
                    message("Conexión interrumpida: "+error.getMessage());
                    schedulePoll();
                });
            }
        })){
            synchronizing=false;
        }
    }
    private void ensurePlayer(){
        if(player!=null||cookie==null)return;
        DefaultHttpDataSource.Factory http=new DefaultHttpDataSource.Factory()
            .setConnectTimeoutMs(2500).setReadTimeoutMs(4000)
            .setDefaultRequestProperties(Collections.singletonMap("Cookie",cookie));
        player=new ExoPlayer.Builder(this)
            .setMediaSourceFactory(new DefaultMediaSourceFactory(http)).build();
        playerView.setPlayer(player);
        player.addListener(new Player.Listener(){
            @Override public void onPlayerError(PlaybackException error){
                message("Error de reproducción: "+error.getErrorCodeName());
            }
            @Override public void onPlaybackStateChanged(int state){
                if(state==Player.STATE_BUFFERING)diagnostics.setText("Búfer: cargando…");
            }
        });
    }
    private void releasePlayer(){
        activeSource=-1;
        if(player!=null){playerView.setPlayer(null);player.release();player=null;}
    }
    /**
     * Embedded browser receiver for official YouTube IFrame and guest WebRTC LIVE.
     * It reuses the existing PIN-authenticated room UI; it does not extract YouTube
     * media, bypass protected content, or claim native Media3/WebRTC decoding.
     * The PIN is only in a URL fragment and is stripped by watch.html on load.
     */
    private void openWebReceiver(){
        if(endpoint==null||cookie==null){
            message("Primero entra en la sala mediante el PIN.");return;
        }
        String pin=endpoint.pin;
        if(!TvRoomLink.validPin(pin)){
            message("PIN de seis cifras necesario para el receptor web.");return;
        }
        if(webReceiver==null){
            webReceiver=new WebView(this);
            webReceiver.setBackgroundColor(Color.BLACK);
            webReceiver.setFocusable(true);
            webReceiver.setFocusableInTouchMode(true);
            WebSettings settings=webReceiver.getSettings();
            settings.setJavaScriptEnabled(true);
            settings.setDomStorageEnabled(true);
            // Movies and YouTube must still require a user action to play.
            // Only receive-only, initially muted LIVE will opt into autoplay.
            settings.setMediaPlaybackRequiresUserGesture(true);
            settings.setAllowFileAccess(false);
            settings.setAllowContentAccess(false);
            settings.setJavaScriptCanOpenWindowsAutomatically(false);
            settings.setSupportMultipleWindows(false);
            settings.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
            webReceiver.setWebChromeClient(new WebChromeClient(){
                @Override public void onPermissionRequest(android.webkit.PermissionRequest req){
                    // Receive-only: a TV must never silently share its mic/camera.
                    req.deny();
                }
            });
            webReceiver.setWebViewClient(new WebViewClient(){
                @Override public void onPageFinished(WebView view,String url){
                    if(webReceiverActive&&isCurrentReceiverUrl(url)){
                        // Use the existing ten-foot focus style and D-pad navigation.
                        view.evaluateJavascript("if(typeof setTvMode==='function')setTvMode("+wide+");",null);
                    }
                }
                @Override public boolean shouldOverrideUrlLoading(WebView view,WebResourceRequest request){
                    if(!request.isForMainFrame())return false; // official YouTube iframe
                    Uri next=request.getUrl();
                    if(endpoint!=null&&"http".equals(next.getScheme())&&
                       endpoint.host.equals(next.getHost())&&endpoint.port==next.getPort()&&
                       ("/room/"+endpoint.token).equals(next.getPath()))return false;
                    message("Enlace externo bloqueado en el receptor TV.");
                    return true;
                }
                @Override public void onReceivedError(WebView view,WebResourceRequest request,
                        android.webkit.WebResourceError error){
                    if(request.isForMainFrame())message("No se pudo abrir el reproductor web de la sala.");
                }
            });
            screen.addView(webReceiver,1,new FrameLayout.LayoutParams(-1,-1));
        }
        playerView.setVisibility(View.GONE);
        if(player!=null)player.pause();
        videoOverlay.setVisibility(View.GONE);
        webReceiver.setVisibility(View.VISIBLE);
        webReceiverActive=true;
        webReceiverButton.setText(liveReceiverChosen?"◀ Volver a Media3":"◉ LIVE SHARE / YouTube");
        // Permit muted screen-share frames to appear without a TV remote click;
        // do not allow automatic playback for ordinary films or YouTube.
        webReceiver.getSettings().setMediaPlaybackRequiresUserGesture(!liveReceiverChosen);
        webReceiver.loadUrl(endpoint.roomUrl()+"#pin="+pin+
            (liveReceiverChosen?"&view=live":""));
        webReceiver.requestFocus();
        message("Receptor TV integrado: usa el mando para activar YouTube o LIVE.");
    }

    private void leaveWebReceiver(){
        if(!webReceiverActive)return;
        webReceiverActive=false;
        if(webReceiver!=null){
            webReceiver.stopLoading();
            webReceiver.loadUrl("about:blank");
            webReceiver.setVisibility(View.GONE);
        }
        playerView.setVisibility(View.VISIBLE);
        if(videoOverlay!=null)videoOverlay.setVisibility(fullscreen?View.GONE:View.VISIBLE);
        if(webReceiverButton!=null)webReceiverButton.setText("◉ Ver LIVE SHARE / YouTube");
        lastWebSource=-1;
        activeSource=-1;
    }

    private void updateMedia(JSONObject state,long roundTrip){
        if(state==null)return;
        JSONObject current=state.optJSONObject("source");
        if(current==null)return;
        guestControls=state.optBoolean("guestControls",false);
        roomPlaying=state.optBoolean("playing",false)&&!state.optBoolean("ended",false);
        // Once PIN-authenticated, always allow a tap on Play. It either starts
        // permitted room playback, activates local media, or explains who can start it.
        playButton.setEnabled(cookie!=null);
        pauseButton.setEnabled(cookie!=null&&guestControls);
        playButton.setText(guestControls?"▶ Reproducir sala":
            roomPlaying?"▶ Activar vídeo en esta TV":"▶ Cómo iniciar reproducción");
        playButton.setContentDescription(guestControls?
            "Reproducir película en toda la sala":
            roomPlaying?"Activar la reproducción local de esta TV":
            "Ver cómo iniciar la reproducción desde el móvil del anfitrión");
        if(playHelp!=null)playHelp.setText(guestControls?
            "✓ El anfitrión ha permitido Play y Pausa en esta TV.":
            roomPlaying?"La sala está en marcha. Si la TV no se ve, pulsa Activar vídeo.":
            "La sala está en pausa. El anfitrión puede iniciarla desde el mando del móvil o permitir controles invitados.");
        String format=current.optString("format","unknown");
        String name=current.optString("title","Vídeo compartido");
        long sourceId=current.optLong("id",-1);
        if(sourceId<0)return;
        headline.setText(name);
        boolean primaryScreen=presenceId.equals(state.optString("primaryDisplayId",""));
        source.setText((primaryScreen?"★ PANTALLA PRINCIPAL":"TV sincronizada")+
            " · "+format.toUpperCase(Locale.ROOT)+(guestControls?
            " · control compartido":" · mando del anfitrión"));
        if(format.equals("youtube")){
            if(!webReceiverActive||lastWebSource!=sourceId){
                liveReceiverChosen=false;
                lastWebSource=sourceId;
                openWebReceiver();
            }
            activeSource=sourceId;
            return;
        }
        if(webReceiverActive){
            if(liveReceiverChosen){
                // The viewer selected LIVE explicitly. Keep the web receiver
                // despite other shared sources until the viewer exits.
                return;
            }
            leaveWebReceiver();
        }
        ensurePlayer();
        if(activeSource!=sourceId){
            activeSource=sourceId;player.stop();player.clearMediaItems();
            if(format.equals("mp4")||format.equals("webm")||format.equals("hls")||
                format.equals("dash")||format.equals("mkv")||format.equals("ts")){
                MediaItem.Builder item=new MediaItem.Builder()
                    .setUri(format.equals("hls")?endpoint.hlsUrl(sourceId):
                        format.equals("dash")?endpoint.dashUrl(sourceId):endpoint.mediaUrl(sourceId));
                if(format.equals("dash"))item.setMimeType(MimeTypes.APPLICATION_MPD);
                if(format.equals("hls"))item.setMimeType(MimeTypes.APPLICATION_M3U8);
                player.setMediaItem(item.build());
                player.prepare();
                message("Fuente cargada · sincronizando reproducción");
            }else message("Formato "+format+" no compatible con el receptor TV.");
        }
        if(!(format.equals("mp4")||format.equals("webm")||format.equals("hls")||
             format.equals("dash")||format.equals("mkv")||format.equals("ts")))return;
        boolean shouldPlay=state.optBoolean("playing",false)&&!state.optBoolean("ended",false);
        long target=(long)(state.optDouble("position",0)*1000);
        if(shouldPlay)target+=Math.min(250,Math.max(0,roundTrip/2));
        target=Math.max(0,target);
        long duration=player.getDuration();
        if(duration>0&&duration!=C.TIME_UNSET)target=Math.min(target,Math.max(0,duration-400));
        long drift=target-player.getCurrentPosition();
        if(Math.abs(drift)>1250 && player.getPlaybackState()!=Player.STATE_IDLE)player.seekTo(target);
        if(shouldPlay){
            if(!player.isPlaying())player.play();
            float speed=drift>300?1.025f:drift< -300?.975f:1f;
            if(player.getPlaybackParameters().speed!=speed)
                player.setPlaybackParameters(new PlaybackParameters(speed));
        }else{
            player.pause();
            if(player.getPlaybackParameters().speed!=1f)
                player.setPlaybackParameters(new PlaybackParameters(1f));
        }
        Format video=player.getVideoFormat();
        String dimensions=video==null||video.width<=0?"—":video.width+"×"+video.height;
        String fps=video==null||video.frameRate<=0?"—":String.format(Locale.US,"%.1f",video.frameRate);
        long buffered=Math.max(0,player.getBufferedPosition()-player.getCurrentPosition());
        diagnostics.setText("Resolución: "+dimensions+" · FPS pista: "+fps+
            " · Búfer: "+(buffered/1000)+"s · Desfase: "+drift+" ms · RTT: "+roundTrip+" ms");
    }
    private void control(String action){
        if(!guestControls||endpoint==null||cookie==null){
            message("Los controles de sala están reservados al anfitrión.");return;
        }
        final int gen=generation;final String url=endpoint.baseUrl()+"/api/control/"+endpoint.token;
        final String session=cookie;
        if(!enqueueNetwork(()->{
            try{
                Map<String,String> data=new LinkedHashMap<>();
                data.put("action",action);data.put("time","0");
                data.put("commandId",UUID.randomUUID().toString().replace("-",""));
                CinemaTvHttpClient.post(url,session,data);
                ui.post(()->{if(gen==generation)pollRoom(true);});
            }catch(IOException failure){
                ui.post(()->{if(gen==generation&&active)message("Control rechazado: "+failure.getMessage());});
            }
        })){
            if(active)message("Control ocupado. Inténtalo en unos segundos.");
        }
    }
    @Override protected void onResume(){
        super.onResume();active=true;showRooms();startDiscovery();
        if(webReceiver!=null&&webReceiverActive)webReceiver.onResume();
        if(cookie!=null)pollRoom(true);
    }
    @Override protected void onPause(){
        active=false;generation++;joinAttempt++;synchronizing=false;
        ui.removeCallbacks(pollTask);stopDiscovery();
        if(webReceiver!=null)webReceiver.onPause();
        releasePlayer();
        super.onPause();
    }
    @Override protected void onDestroy(){
        generation++;network.shutdownNow();stopDiscovery();
        if(webReceiver!=null){
            leaveWebReceiver();
            screen.removeView(webReceiver);
            webReceiver.destroy();
            webReceiver=null;
        }
        super.onDestroy();
    }
}
