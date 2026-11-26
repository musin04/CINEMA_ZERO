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
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.net.wifi.WifiManager;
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
public final class TvRoomActivity extends Activity {
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ExecutorService network=Executors.newSingleThreadExecutor();
    /** Navigation or Android activity teardown may race an HTTP submission. */
    private boolean enqueueNetwork(Runnable command){
        if(!active||isFinishing()||isDestroyed())return false;
        try{network.execute(command);return true;}
        catch(RejectedExecutionException closed){
            android.util.Log.d("CinemaTV","Ignored stale network operation after exit");
            return false;
        }
    }
    private final Map<String,TvRoomLink.Endpoint> found=new LinkedHashMap<>();
    private TextView headline,connection,diagnostics,source;
    private EditText inviteInput,pinInput;
    private LinearLayout roomList,sidebar,videoOverlay;
    private ScrollView menuPane;
    private FrameLayout screen;
    private LinearLayout receiverRoot;
    private boolean webLiveFullscreen,phoneWebWorkspace;
    private ViewGroup.LayoutParams previousReceiverLayout;
    private int previousMenuVisibility,previousSystemUi,previousBarsBehavior;
    private boolean previousStatusBarVisible=true,previousNavigationBarVisible=true;
    private int[] previousReceiverPadding;
    private PlayerView playerView;
    private Button connectButton,playButton,pauseButton,fullButton,webReceiverButton;
    private WebView webReceiver;
    private boolean webReceiverActive=false,liveReceiverChosen=false,webMovieOptOut=false,webMovieCompatible=false;
    private boolean hostLiveActive=false,liveManuallyDismissed=false;
    private long lastWebSource=-1;
    private ExoPlayer player;
    private NsdManager discoveryManager;
    private NsdManager.DiscoveryListener discovery;
    private WifiManager.MulticastLock multicastLock;
    private TvRoomLink.Endpoint endpoint;
    private String cookie;
    private long activeSource=-1;
    private int generation=0,polls=0;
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
        states.addState(new int[]{android.R.attr.state_focused},bg(0xff79345c,0xfff088ba,12));
        states.addState(new int[]{android.R.attr.state_pressed},bg(0xff273C54,0xffC0D8EA,12));
        states.addState(new int[]{},bg(0xff392337,0xff966285,12));
        v.setBackground(states);
        v.setOnFocusChangeListener((view,focused)->{
            view.animate().scaleX(focused?1.025f:1f).scaleY(focused?1.025f:1f).setDuration(95).start();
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
        getWindow().setStatusBarColor(0xff0C0718);getWindow().setNavigationBarColor(0xff0C0718);
        wide=getPackageManager().hasSystemFeature(PackageManager.FEATURE_LEANBACK)||
            getResources().getConfiguration().screenWidthDp>=900;
        if(getPackageManager().hasSystemFeature(PackageManager.FEATURE_LEANBACK)){
            setRequestedOrientation(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE);
        }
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
            }catch(IllegalArgumentException ignored){}
        }
    }
    private void buildLayout(){
        LinearLayout outer=new LinearLayout(this);receiverRoot=outer;
        outer.setBackgroundColor(0xff100910);
        outer.setOrientation(wide?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        outer.setPadding(dp(wide?21:12),dp(wide?17:12),dp(wide?21:12),dp(12));
        setContentView(outer);

        ScrollView menu=new ScrollView(this);menuPane=menu;
        menu.setFillViewport(false);
        menu.setClipToPadding(false);
        sidebar=new LinearLayout(this);sidebar.setOrientation(LinearLayout.VERTICAL);
        sidebar.setPadding(dp(16),dp(17),dp(16),dp(17));
        sidebar.setBackground(bg(0xff221522,0xff956082,16));
        menu.addView(sidebar);

        add(sidebar,txt("CINEMA PRO  /  TV",22,true),10);
        add(sidebar,txt("Salas cercanas · solo la misma Wi-Fi",14,false),5);
        Button refresh=button("↻  Buscar salas");
        add(sidebar,refresh,10);refresh.setOnClickListener(v->restartDiscovery());
        roomList=new LinearLayout(this);roomList.setOrientation(LinearLayout.VERTICAL);
        add(sidebar,roomList,12);

        add(sidebar,txt("O pega el enlace privado de la invitación",14,true),4);
        inviteInput=new EditText(this);
        inviteInput.setTextSize(14);inviteInput.setTextColor(Color.WHITE);
        inviteInput.setHintTextColor(0xffBAACCD);inviteInput.setHint("http://192.168.1.2:8765/room/...");
        inviteInput.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
        inviteInput.setSingleLine(false);inviteInput.setMinLines(2);inviteInput.setMaxLines(4);
        inviteInput.setPadding(dp(13),dp(12),dp(13),dp(12));
        inviteInput.setBackground(bg(0xff101A2A,0xff476783,12));
        add(sidebar,inviteInput,8);

        add(sidebar,txt("PIN de seis números (solo lo facilita el anfitrión)",13,false),4);
        pinInput=new EditText(this);pinInput.setTextSize(22);pinInput.setTextColor(Color.WHITE);
        pinInput.setHint("000000");pinInput.setHintTextColor(0xffA6C4DB);
        pinInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        pinInput.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(6)});
        pinInput.setSingleLine(true);
        pinInput.setPadding(dp(14),dp(10),dp(14),dp(10));
        pinInput.setBackground(bg(0xff101A2A,0xff476783,12));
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
            if(webReceiverActive&&!liveReceiverChosen&&webMovieCompatible&&!webMovieOptOut){
                webMovieOptOut=true;
                leaveWebReceiver();activeSource=-1;pollRoom(true);
            }else if(webReceiverActive&&liveReceiverChosen){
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
        screen.setBackground(bg(0xff000000,0xffa36386,19));
        screen.setClipToOutline(true);
        playerView=new PlayerView(this);
        screen.addView(playerView,new FrameLayout.LayoutParams(-1,-1));

        LinearLayout overlay=new LinearLayout(this);videoOverlay=overlay;
        overlay.setOrientation(LinearLayout.VERTICAL);
        overlay.setPadding(dp(15),dp(8),dp(15),dp(10));
        overlay.setBackgroundColor(0xdd101720);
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

    @Override public void onConfigurationChanged(Configuration configuration){
        super.onConfigurationChanged(configuration);
        // Preserve the same WebView/peer when a phone rotates. The page adapts
        // via Resize; only switch native sidebar geometry at the wide breakpoint.
        boolean nextWide=getPackageManager().hasSystemFeature(PackageManager.FEATURE_LEANBACK)||configuration.screenWidthDp>=900;
        if(receiverRoot==null||nextWide==wide)return;
        wide=nextWide;
        receiverRoot.setOrientation(wide?LinearLayout.HORIZONTAL:LinearLayout.VERTICAL);
        LinearLayout.LayoutParams normalScreen=wide?new LinearLayout.LayoutParams(0,-1,1):new LinearLayout.LayoutParams(-1,dp(265));
        if(!wide)normalScreen.bottomMargin=dp(12);
        LinearLayout.LayoutParams normalMenu=wide?new LinearLayout.LayoutParams(dp(365),-1):new LinearLayout.LayoutParams(-1,0,1);
        if(wide)normalMenu.rightMargin=dp(17);
        menuPane.setLayoutParams(normalMenu);
        if(wide)screen.bringToFront();else menuPane.bringToFront();
        int[] padding={dp(wide?21:12),dp(wide?17:12),dp(wide?21:12),dp(12)};
        if(phoneWebWorkspace){
            normalScreen=wide?new LinearLayout.LayoutParams(0,-1,1):new LinearLayout.LayoutParams(-1,0,1);
            padding=new int[]{0,0,0,0};
        }
        if(webLiveFullscreen){
            previousReceiverLayout=normalScreen;previousReceiverPadding=padding;
            screen.setLayoutParams(wide?new LinearLayout.LayoutParams(0,-1,1):new LinearLayout.LayoutParams(-1,0,1));
        }else{
            screen.setLayoutParams(normalScreen);
            receiverRoot.setPadding(padding[0],padding[1],padding[2],padding[3]);
        }
        receiverRoot.requestLayout();
    }
    private void setPhoneWebWorkspace(boolean enabled){
        if(receiverRoot==null||screen==null||getPackageManager().hasSystemFeature(PackageManager.FEATURE_LEANBACK))return;
        if(webLiveFullscreen)setWebLiveFullscreen(false);
        phoneWebWorkspace=enabled;
        menuPane.setVisibility(enabled?View.GONE:View.VISIBLE);
        screen.setClipToOutline(!enabled);
        LinearLayout.LayoutParams params=wide?new LinearLayout.LayoutParams(0,-1,1):
            enabled?new LinearLayout.LayoutParams(-1,0,1):new LinearLayout.LayoutParams(-1,dp(265));
        if(!wide&&!enabled)params.bottomMargin=dp(12);
        screen.setLayoutParams(params);
        if(enabled)receiverRoot.setPadding(0,0,0,0);
        else receiverRoot.setPadding(dp(wide?21:12),dp(wide?17:12),dp(wide?21:12),dp(12));
        receiverRoot.requestLayout();
    }
    private void toggleFullscreen(){
        if(webReceiverActive&&!getPackageManager().hasSystemFeature(PackageManager.FEATURE_LEANBACK)){
            setPhoneWebWorkspace(!phoneWebWorkspace);return;
        }
        fullscreen=!fullscreen;
        // On TV, hide the sidebar and expand picture; use Back to restore it.
        View menu=menuPane;
        if(wide){
            menu.setVisibility(fullscreen?View.GONE:View.VISIBLE);
            if(videoOverlay!=null)videoOverlay.setVisibility(fullscreen?View.GONE:View.VISIBLE);
            fullButton.setText(fullscreen?"◀ Salir de cine":"⛶ Pantalla cine");
            if(fullscreen)screen.requestFocus();else fullButton.requestFocus();
        }else{
            message(fullscreen?"Usa el botón Atrás para volver a controles.":"Controles visibles.");
        }
    }
    @Override public void onBackPressed(){
        if(webLiveFullscreen){
            if(webReceiver!=null)webReceiver.evaluateJavascript("if(typeof exitCinema==='function')exitCinema();if(typeof liveExitFullscreen==='function')liveExitFullscreen();",null);
            setWebLiveFullscreen(false);return;
        }
        if(phoneWebWorkspace){setPhoneWebWorkspace(false);return;}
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

    private void choose(TvRoomLink.Endpoint e,String label){
        endpoint=e;inviteInput.setText(e.roomUrl());message("Sala seleccionada: "+label);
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
    private void startDiscovery(){
        if(discovery!=null)return;
        try{
            WifiManager wifi=(WifiManager)getApplicationContext().getSystemService(WIFI_SERVICE);
            if(wifi!=null){
                multicastLock=wifi.createMulticastLock("cinema-tv-discovery");
                multicastLock.setReferenceCounted(false);multicastLock.acquire();
            }
            discoveryManager=(NsdManager)getSystemService(NSD_SERVICE);
            if(discoveryManager==null)throw new IllegalStateException("mDNS no disponible");
            discovery=new NsdManager.DiscoveryListener(){
                @Override public void onDiscoveryStarted(String type){ui.post(()->message("Buscando salas en Wi-Fi…"));}
                @Override public void onServiceFound(NsdServiceInfo info){
                    if(!info.getServiceType().contains("_cinemazero._tcp"))return;
                    try{
                        discoveryManager.resolveService(info,new NsdManager.ResolveListener(){
                            @Override public void onResolveFailed(NsdServiceInfo s,int error){}
                            @Override public void onServiceResolved(NsdServiceInfo s){
                                try{
                                    byte[] token=s.getAttributes().get("room");
                                    if(token==null||s.getHost()==null)return;
                                    TvRoomLink.Endpoint e=TvRoomLink.fromDiscovery(
                                        s.getHost().getHostAddress(),s.getPort(),
                                        new String(token,StandardCharsets.US_ASCII));
                                    ui.post(()->{
                                        found.put(s.getServiceName(),e);showRooms();
                                        message("Sala encontrada. Selecciónala y escribe el PIN.");
                                    });
                                }catch(IllegalArgumentException ignored){}
                            }
                        });
                    }catch(RuntimeException ignored){}
                }
                @Override public void onServiceLost(NsdServiceInfo info){
                    ui.post(()->{found.remove(info.getServiceName());showRooms();});
                }
                @Override public void onDiscoveryStopped(String type){}
                @Override public void onStartDiscoveryFailed(String type,int error){
                    ui.post(()->message("Descubrimiento no disponible. Introduce el enlace privado."));
                    stopDiscovery();
                }
                @Override public void onStopDiscoveryFailed(String type,int error){}
            };
            discoveryManager.discoverServices(RoomAdvertiser.TYPE,NsdManager.PROTOCOL_DNS_SD,discovery);
        }catch(RuntimeException error){
            stopDiscovery();message("La red no permite buscar salas. Usa el enlace del QR.");
        }
    }
    private void restartDiscovery(){
        stopDiscovery();found.clear();showRooms();startDiscovery();
    }
    private void stopDiscovery(){
        NsdManager.DiscoveryListener current=discovery;discovery=null;
        if(current!=null&&discoveryManager!=null){
            try{discoveryManager.stopServiceDiscovery(current);}catch(RuntimeException ignored){}
        }
        if(multicastLock!=null){
            try{if(multicastLock.isHeld())multicastLock.release();}catch(RuntimeException ignored){}
            multicastLock=null;
        }
    }

    private static String read(HttpURLConnection connection,int max)throws IOException{
        try(InputStream input=connection.getInputStream();ByteArrayOutputStream output=new ByteArrayOutputStream()){
            byte[] data=new byte[4096];int n;
            while((n=input.read(data))!=-1){
                if(output.size()+n>max)throw new IOException("Respuesta demasiado larga");
                output.write(data,0,n);
            }
            return output.toString(StandardCharsets.UTF_8.name());
        }
    }
    private static HttpURLConnection request(String url,String cookie)throws IOException{
        HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
        c.setConnectTimeout(2500);c.setReadTimeout(3500);
        c.setUseCaches(false);c.setInstanceFollowRedirects(false);
        if(cookie!=null)c.setRequestProperty("Cookie",cookie);
        return c;
    }
    private static String form(Map<String,String> data)throws IOException{
        StringBuilder b=new StringBuilder();
        for(Map.Entry<String,String> field:data.entrySet()){
            if(b.length()>0)b.append('&');
            b.append(URLEncoder.encode(field.getKey(),"UTF-8"));
            b.append('=').append(URLEncoder.encode(field.getValue(),"UTF-8"));
        }
        return b.toString();
    }
    private static String post(String url,String cookie,Map<String,String> fields)throws IOException{
        String body=form(fields);
        HttpURLConnection c=request(url,cookie);c.setRequestMethod("POST");
        c.setDoOutput(true);c.setRequestProperty("X-Cinema-Control","1");
        c.setRequestProperty("Content-Type","application/x-www-form-urlencoded");
        byte[] bytes=body.getBytes(StandardCharsets.UTF_8);
        c.setFixedLengthStreamingMode(bytes.length);
        try(OutputStream output=c.getOutputStream()){output.write(bytes);}
        try{
            if(c.getResponseCode()!=200)throw new IOException("HTTP "+c.getResponseCode());
            return read(c,65536);
        }finally{c.disconnect();}
    }
    private static final class JoinResult{
        final String cookie;final JSONObject state;
        JoinResult(String c,JSONObject state){cookie=c;this.state=state;}
    }
    private void connect(){
        final TvRoomLink.Endpoint target;
        final String pin=pinInput.getText().toString().trim();
        try{
            String raw=inviteInput.getText().toString().trim();
            target=TvRoomLink.parse(raw);
            if(!TvRoomLink.validPin(pin))throw new IllegalArgumentException("El PIN tiene seis números");
        }catch(IllegalArgumentException invalid){message(invalid.getMessage());return;}
        generation++;int requestId=generation;
        leaveWebReceiver();
        liveReceiverChosen=false;hostLiveActive=false;liveManuallyDismissed=false;webMovieOptOut=false;webMovieCompatible=false;
        cookie=null;endpoint=target;activeSource=-1;synchronizing=false;
        if(player!=null){player.stop();player.clearMediaItems();}
        message("Validando PIN de la sala…");
        if(!enqueueNetwork(()->{
            try{
                String body=form(Collections.singletonMap("code",pin));
                HttpURLConnection conn=request(target.joinUrl(),null);
                conn.setRequestMethod("POST");conn.setDoOutput(true);
                conn.setRequestProperty("X-Cinema-Control","1");
                conn.setRequestProperty("Content-Type","application/x-www-form-urlencoded");
                byte[] bytes=body.getBytes(StandardCharsets.UTF_8);
                conn.setFixedLengthStreamingMode(bytes.length);
                try(OutputStream output=conn.getOutputStream()){output.write(bytes);}
                int http=conn.getResponseCode();
                if(http!=200)throw new IOException(http==403?"PIN incorrecto o demasiados intentos":"HTTP "+http);
                String set=conn.getHeaderField("Set-Cookie");
                String safe=set==null?"":set.split(";",2)[0];
                if(!safe.matches("cz_session=[A-Za-z0-9_-]{16,256}"))
                    throw new IOException("El servidor no devolvió sesión segura");
                read(conn,4096);conn.disconnect();
                HttpURLConnection status=request(target.stateUrl(),safe);
                JSONObject payload=new JSONObject(read(status,65536));status.disconnect();
                ui.post(()->{
                    if(requestId!=generation||!active)return;
                    cookie=safe;endpoint=target;polls=0;
                    message("● Conectado a la sala privada");
                    updateMedia(payload,0);
                    schedulePoll();
                });
            }catch(Exception error){
                ui.post(()->{if(requestId==generation&&active)message("No se pudo conectar: "+error.getMessage());});
            }
        })){
            if(active)message("Conexión cancelada: pantalla cerrada");
        }
    }
    private void schedulePoll(){
        ui.removeCallbacks(pollTask);
        if(active&&cookie!=null)ui.postDelayed(pollTask,1050);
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
                HttpURLConnection connection=request(target.stateUrl(),session);
                int http=connection.getResponseCode();
                if(http!=200)throw new IOException(http==401?"Sesión caducada: introduce de nuevo el PIN":"HTTP "+http);
                JSONObject state=new JSONObject(read(connection,65536));
                connection.disconnect();
                long rtt=SystemClock.elapsedRealtime()-started;
                final Boolean[] liveFound={null};
                if(++polls%3==0){
                    try{
                        HttpURLConnection statusLive=request(target.baseUrl()+"/api/live/"+target.token,session);
                        if(statusLive.getResponseCode()==200){
                            JSONObject info=new JSONObject(read(statusLive,4096));
                            liveFound[0]=info.optBoolean("active",false);
                        }
                        statusLive.disconnect();
                    }catch(Exception ignored){
                        // Keep the native Media3 movie running if LIVE diagnostics fail.
                    }
                    Map<String,String> presence=new LinkedHashMap<>();
                    presence.put("id",presenceId);presence.put("name","Android TV");
                    presence.put("status",playbackState);
                    presence.put("caps","engine=media3,device=tv,mp4=probe,webm=probe,mkv=probe,ts=probe,dash=probe,hls=probe");
                    try{post(target.baseUrl()+"/api/presence/"+target.token,session,presence);}
                    catch(IOException ignored){}
                }
                ui.post(()->{
                    if(myGeneration!=generation||!active)return;
                    synchronizing=false;
                    updateMedia(state,rtt);
                    if(liveFound[0]!=null){
                        boolean nowLive=liveFound[0];
                        if(nowLive&&!hostLiveActive&&!liveManuallyDismissed){
                            liveReceiverChosen=true;
                            openWebReceiver(); // PIN protected, muted receiver auto-opens LIVE.
                        }else if(!nowLive&&hostLiveActive&&liveReceiverChosen){
                            liveReceiverChosen=false;
                            if(webReceiverActive&&webMovieCompatible&&!webMovieOptOut){
                                webReceiver.getSettings().setMediaPlaybackRequiresUserGesture(true);
                                webReceiverButton.setText("◀ Usar reproductor Media3");
                            }else leaveWebReceiver();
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
                    message("Conexión interrumpida: "+error.getMessage());
                    schedulePoll();
                });
            }
        })){
            synchronizing=false;
        }
    }
    private void ensurePlayer(){
        if(player!=null)return;
        player=new ExoPlayer.Builder(this).build();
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
    /**
     * Embedded browser receiver for official YouTube IFrame and guest WebRTC LIVE.
     * It reuses the existing PIN-authenticated room UI; it does not extract YouTube
     * media, bypass protected content, or claim native Media3/WebRTC decoding.
     * The PIN is only in a URL fragment and is stripped by watch.html on load.
     */
    // Layout-only bridge. No credentials, device APIs, playback commands or
    // navigation are exposed to web content. Only an active LIVE receiver can
    // expand its own viewport; leaving LIVE restores the previous native shell.
    private final class LiveViewportBridge {
        @android.webkit.JavascriptInterface public void movieFullscreen(boolean enabled){
            ui.post(()->{
                if(isFinishing()||isDestroyed()||webReceiver==null)return;
                if(enabled){
                    if(!webReceiverActive||liveReceiverChosen||endpoint==null)return;
                    String url=webReceiver.getUrl();
                    if(url==null||!url.split("[?#]",2)[0].equals(endpoint.roomUrl()))return;
                }
                setWebLiveFullscreen(enabled);
            });
        }
        @android.webkit.JavascriptInterface public void fullscreen(boolean enabled){
            ui.post(()->{
                if(isFinishing()||isDestroyed()||webReceiver==null)return;
                if(enabled){
                    if(!webReceiverActive||!liveReceiverChosen||endpoint==null)return;
                    String url=webReceiver.getUrl();
                    if(url==null||!url.split("[?#]",2)[0].equals(endpoint.roomUrl()))return;
                }
                setWebLiveFullscreen(enabled);
            });
        }
    }
    private void setWebLiveFullscreen(boolean enabled){
        if(webLiveFullscreen==enabled||receiverRoot==null||screen==null)return;
        webLiveFullscreen=enabled;
        View decor=getWindow().getDecorView();
        if(enabled){
            previousReceiverLayout=screen.getLayoutParams();
            previousMenuVisibility=menuPane.getVisibility();
            previousSystemUi=decor.getSystemUiVisibility();
            previousReceiverPadding=new int[]{receiverRoot.getPaddingLeft(),receiverRoot.getPaddingTop(),
                receiverRoot.getPaddingRight(),receiverRoot.getPaddingBottom()};
            receiverRoot.setPadding(0,0,0,0);
            menuPane.setVisibility(View.GONE);
            screen.setClipToOutline(false);
            screen.setLayoutParams(wide?new LinearLayout.LayoutParams(0,-1,1):new LinearLayout.LayoutParams(-1,0,1));
            decor.setSystemUiVisibility(previousSystemUi|View.SYSTEM_UI_FLAG_FULLSCREEN|
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY|
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN|View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
            if(Build.VERSION.SDK_INT>=30){
                WindowInsets insets=decor.getRootWindowInsets();
                WindowInsetsController controller=getWindow().getInsetsController();
                previousStatusBarVisible=insets==null||insets.isVisible(WindowInsets.Type.statusBars());
                previousNavigationBarVisible=insets==null||insets.isVisible(WindowInsets.Type.navigationBars());
                if(controller!=null){
                    previousBarsBehavior=controller.getSystemBarsBehavior();
                    controller.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
                    controller.hide(WindowInsets.Type.systemBars());
                }
            }
        }else{
            if(previousReceiverLayout!=null)screen.setLayoutParams(previousReceiverLayout);
            if(previousReceiverPadding!=null)receiverRoot.setPadding(previousReceiverPadding[0],
                previousReceiverPadding[1],previousReceiverPadding[2],previousReceiverPadding[3]);
            menuPane.setVisibility(previousMenuVisibility);
            screen.setClipToOutline(!phoneWebWorkspace);
            decor.setSystemUiVisibility(previousSystemUi);
            if(Build.VERSION.SDK_INT>=30){
                WindowInsetsController controller=getWindow().getInsetsController();
                if(controller!=null){
                    controller.setSystemBarsBehavior(previousBarsBehavior);
                    if(previousStatusBarVisible)controller.show(WindowInsets.Type.statusBars());
                    else controller.hide(WindowInsets.Type.statusBars());
                    if(previousNavigationBarVisible)controller.show(WindowInsets.Type.navigationBars());
                    else controller.hide(WindowInsets.Type.navigationBars());
                }
            }
            previousReceiverLayout=null;previousReceiverPadding=null;
        }
        screen.requestLayout();
    }
    private void openWebReceiver(){
        if(endpoint==null||cookie==null){
            message("Primero entra en la sala mediante el PIN.");return;
        }
        String pin=pinInput.getText().toString().trim();
        if(!TvRoomLink.validPin(pin)){
            message("PIN de seis cifras necesario para el receptor web.");return;
        }
        if(webReceiverActive&&webReceiver!=null&&!getPackageManager().hasSystemFeature(PackageManager.FEATURE_LEANBACK)){
            String loaded=webReceiver.getUrl();
            if(loaded!=null&&loaded.split("[?#]",2)[0].equals(endpoint.roomUrl())){
                webReceiver.getSettings().setMediaPlaybackRequiresUserGesture(!liveReceiverChosen);
                webReceiverButton.setText(liveReceiverChosen?"◀ Volver a Media3":webMovieCompatible?"◀ Usar reproductor Media3":"◉ Ver LIVE SHARE / YouTube");
                return; // Browser owns the media transitions and preserves chat draft.
            }
        }
        if(webReceiver==null){
            webReceiver=new WebView(this);
            webReceiver.setBackgroundColor(Color.BLACK);
            webReceiver.addJavascriptInterface(new LiveViewportBridge(),"CinemaLiveViewport");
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
                    if(webReceiverActive&&endpoint!=null&&url.startsWith(endpoint.roomUrl())){
                        // Use the existing ten-foot focus style and D-pad navigation.
                        if(wide)view.evaluateJavascript("if(typeof setTvMode==='function')setTvMode(true);",null);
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
        setPhoneWebWorkspace(true);
        webReceiverButton.setText(liveReceiverChosen?"◀ Volver a Media3":webMovieCompatible?"◀ Usar reproductor Media3":"◉ Ver LIVE SHARE / YouTube");
        // Permit muted screen-share frames to appear without a TV remote click;
        // do not allow automatic playback for ordinary films or YouTube.
        webReceiver.getSettings().setMediaPlaybackRequiresUserGesture(!liveReceiverChosen);
        webReceiver.loadUrl(endpoint.roomUrl()+"#pin="+pin+
            (liveReceiverChosen?"&view=live":""));
        webReceiver.requestFocus();
        message("CINEMA PRO integrado: activa el vídeo y el sonido desde sus controles.");
    }

    private void leaveWebReceiver(){
        setWebLiveFullscreen(false);
        if(phoneWebWorkspace)setPhoneWebWorkspace(false);
        if(!webReceiverActive)return;
        webReceiverActive=false;
        if(webReceiver!=null){
            webReceiver.stopLoading();
            webReceiver.loadUrl("about:blank");
            webReceiver.setVisibility(View.GONE);
        }
        playerView.setVisibility(View.VISIBLE);
        activeSource=-1;
        if(videoOverlay!=null)videoOverlay.setVisibility(fullscreen?View.GONE:View.VISIBLE);
        if(webReceiverButton!=null)webReceiverButton.setText("◉ Ver LIVE SHARE / YouTube");
        lastWebSource=-1;
    }

    private void updateMedia(JSONObject state,long roundTrip){
        if(state==null)return;
        ensurePlayer();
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
        // Keep the actual LIVE receiver; never reload it because the VOD queue changes.
        // Phones/tablets use the same Imperial player and conversation workspace
        // as the browser. Keep native Media3 for TV, unsupported containers and
        // the explicit compatibility fallback.
        webMovieCompatible=!getPackageManager().hasSystemFeature(PackageManager.FEATURE_LEANBACK)&&
            (format.equals("mp4")||format.equals("webm")||format.equals("hls")||format.equals("dash"));
        boolean phoneWeb=webMovieCompatible&&!webMovieOptOut;
        if(webReceiverActive&&liveReceiverChosen)return;
        if(phoneWeb){
            if(!webReceiverActive){liveReceiverChosen=false;openWebReceiver();}
            if(webReceiverActive){lastWebSource=sourceId;activeSource=sourceId;return;}
        }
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
        if(activeSource!=sourceId){
            activeSource=sourceId;player.stop();player.clearMediaItems();
            if(format.equals("mp4")||format.equals("webm")||format.equals("hls")||
                format.equals("dash")||format.equals("mkv")||format.equals("ts")){
                DefaultHttpDataSource.Factory http=new DefaultHttpDataSource.Factory()
                    .setConnectTimeoutMs(2500).setReadTimeoutMs(4000)
                    .setDefaultRequestProperties(Collections.singletonMap("Cookie",cookie));
                // The same auth cookie is used for HLS manifests and all segments.
                player.release();
                player=new ExoPlayer.Builder(this)
                    .setMediaSourceFactory(new DefaultMediaSourceFactory(http)).build();
                playerView.setPlayer(player);
                player.addListener(new Player.Listener(){
                    @Override public void onPlayerError(PlaybackException error){
                        message("No se pudo decodificar: "+error.getErrorCodeName());
                    }
                });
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
                post(url,session,data);
                ui.post(()->{if(gen==generation)pollRoom(true);});
            }catch(IOException failure){
                ui.post(()->{if(gen==generation&&active)message("Control rechazado: "+failure.getMessage());});
            }
        })){
            if(active)message("El control ya no está activo. Vuelve a conectar la TV.");
        }
    }
    @Override protected void onResume(){
        super.onResume();active=true;showRooms();startDiscovery();
        if(webReceiver!=null&&webReceiverActive)webReceiver.onResume();
        if(cookie!=null){ensurePlayer();pollRoom(true);}
    }
    @Override protected void onPause(){
        active=false;generation++;synchronizing=false;
        ui.removeCallbacks(pollTask);stopDiscovery();
        if(webReceiver!=null)webReceiver.onPause();
        if(player!=null){playerView.setPlayer(null);player.release();player=null;activeSource=-1;}
        super.onPause();
    }
    @Override protected void onDestroy(){
        generation++;network.shutdownNow();stopDiscovery();
        if(webReceiver!=null){
            leaveWebReceiver();
            screen.removeView(webReceiver);
            webReceiver.removeJavascriptInterface("CinemaLiveViewport");
            webReceiver.destroy();
            webReceiver=null;
        }
        super.onDestroy();
    }
}
