package es.cinemazero;

import android.widget.FrameLayout;

import androidx.fragment.app.FragmentActivity;
import es.cinemazero.core.CastReceiverEvents;
import es.cinemazero.core.ConnectionRecovery;
import es.cinemazero.core.OwnerControlRoute;
import androidx.mediarouter.media.MediaRouter;
import androidx.mediarouter.media.MediaRouteSelector;
import androidx.mediarouter.app.MediaRouteButton;
import com.google.android.gms.cast.MediaInfo;
import com.google.android.gms.cast.MediaMetadata;
import com.google.android.gms.cast.MediaLoadRequestData;
import com.google.android.gms.cast.MediaSeekOptions;
import com.google.android.gms.cast.framework.CastButtonFactory;
import com.google.android.gms.cast.framework.CastContext;
import com.google.android.gms.cast.framework.CastSession;
import com.google.android.gms.cast.framework.media.RemoteMediaClient;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import es.cinemazero.core.TvRoomLink;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * LAN-only Android owner remote. TV owns the picture, the phone owns playback
 * commands; the authoritative room clock and media never move into this Activity.
 */
public final class RemoteControlActivity extends FragmentActivity {
    public static final String EXTRA_OWNER_INVITE="es.cinemazero.ownerInvite";
    private static final int BG=0xff0C0918,PANEL=0xff14102E,RAISED=0xff211836;
    private static final int TEXT=0xffFAF6FF,MUTED=0xffC6BBD6,ACCENT=0xffB174FF;
    private static final int BORDER=0xff42305F,GREEN=0xff59E09F,GOLD=0xffFFCC82;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final ExecutorService network=Executors.newSingleThreadExecutor();
    private final AtomicBoolean polling=new AtomicBoolean(false);
    private final String presenceId="remote"+UUID.randomUUID().toString().replace("-","").substring(0,20);
    private volatile TvRoomLink.Endpoint endpoint;
    private String ownerSecret="";
    // Written from HTTP worker and the UI retry button, read from both.
    private volatile String cookie="";
    private volatile boolean active=false;
    private int pollCount=0;
    private JSONObject lastState;
    private long acceptedGeneration,acceptedSequence;
    private TextView headline,stateText,positionText,deviceCount,primaryText,feedback;
    private Button playButton,pauseButton,nextButton,guestPermissionButton;
    private volatile boolean guestPermissionInFlight=false;
    private TextView guestPermissionInfo;
    private LinearLayout tvChoices,castPanel,roomPanel,screensPanel,secondaryPanel,recoveryPanel;
    private TextView recoverySubtitle,recoverySteps;
    private TextView discoveryHint;
    private MediaRouter mediaRouter;
    private MediaRouteSelector castSelector;
    private boolean routesRegistered,castAvailable;
    private int readyTvs;
    private String lastTvLayout="";
    private final MediaRouter.Callback routeCallback=new MediaRouter.Callback(){
        @Override public void onRouteAdded(MediaRouter r,MediaRouter.RouteInfo route){refreshCastRoutes();}
        @Override public void onRouteRemoved(MediaRouter r,MediaRouter.RouteInfo route){refreshCastRoutes();}
        @Override public void onRouteChanged(MediaRouter r,MediaRouter.RouteInfo route){refreshCastRoutes();}
    };
    private int reconnectFailures;
    private volatile long retryAt;
    private Button retryButton;
    private CastContext castContext;
    private MediaRouteButton castButton;
    private LinearLayout castButtonSlot;
    private boolean castSetupRequested;
    private volatile boolean uiReady;
    private TextView castState;
    private String castLoadedKey="",castSourceUrl="";
    private final CastReceiverEvents castEvents=new CastReceiverEvents();
    private boolean castPending=false,wasCasting=false;
    private long castRetryAfter=0,castCorrectionAt=0;
    private final Runnable updater=new Runnable(){
        @Override public void run(){if(active&&uiReady){refresh();ui.postDelayed(this,1100);}}
    };
    private int dp(int value){return Math.round(value*getResources().getDisplayMetrics().density);}
    private GradientDrawable bg(int color,int stroke,int radius){
        GradientDrawable draw=new GradientDrawable();
        draw.setColor(color);draw.setCornerRadius(dp(radius));
        if(stroke!=0)draw.setStroke(dp(1),stroke);
        return draw;
    }
    private GradientDrawable linear(int top,int bottom,int stroke,int radius){
        GradientDrawable draw=new GradientDrawable(
            GradientDrawable.Orientation.TL_BR,new int[]{top,bottom});
        draw.setCornerRadius(dp(radius));
        if(stroke!=0)draw.setStroke(dp(1),stroke);
        return draw;
    }
    private TextView text(String value,int size,int color,boolean bold){
        TextView v=new TextView(this);v.setText(value);v.setTextSize(size);v.setTextColor(color);
        if(bold)v.setTypeface(Typeface.create("sans-serif-medium",Typeface.BOLD));
        v.setPadding(0,dp(5),0,dp(5));return v;
    }
    private Button button(String value,boolean prominent){
        Button b=new Button(this);b.setText(value);b.setAllCaps(false);b.setTextSize(14);
        b.setTextColor(TEXT);
        b.setTypeface(Typeface.create("sans-serif-medium",Typeface.BOLD));
        b.setMinHeight(dp(46));b.setMinimumHeight(dp(46));b.setMinWidth(0);b.setMinimumWidth(0);
        b.setPadding(dp(10),dp(8),dp(10),dp(8));b.setGravity(Gravity.CENTER);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x55CF81FF),
            prominent?linear(0xffC56EFF,0xff8024D5,0xffBD6AFE,23):
                linear(RAISED,0xff171024,BORDER,17),null));
        b.setStateListAnimator(null);
        return b;
    }
    private LinearLayout group(LinearLayout parent){
        LinearLayout card=new LinearLayout(this);card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(13),dp(13),dp(13),dp(14));
        card.setBackground(linear(0xff271A38,0xff15111E,0xff614481,22));
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,-2);
        params.bottomMargin=dp(13);parent.addView(card,params);return card;
    }
    private void add(LinearLayout parent,View child,int margin){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);
        p.bottomMargin=dp(margin);parent.addView(child,p);
    }
    private void pair(LinearLayout parent,Button a,Button b){
        LinearLayout row=new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        // Match the tallest wrapped label, never clip text to a fixed height.
        LinearLayout.LayoutParams left=new LinearLayout.LayoutParams(0,-1,1);
        LinearLayout.LayoutParams right=new LinearLayout.LayoutParams(0,-1,1);
        a.setMinHeight(dp(48));a.setMinimumHeight(dp(48));
        b.setMinHeight(dp(48));b.setMinimumHeight(dp(48));
        a.setTextSize(13);b.setTextSize(13);
        row.setBaselineAligned(false);
        left.rightMargin=dp(5);right.leftMargin=dp(5);
        row.addView(a,left);row.addView(b,right);
        add(parent,row,10);
    }
    @Override protected void onCreate(Bundle saved){
        super.onCreate(saved);
        try{
            String invite=getIntent().getStringExtra(EXTRA_OWNER_INVITE);
            if(invite==null)throw new IllegalArgumentException("Falta la sala");
            endpoint=TvRoomLink.parse(invite);
            if(!TvRoomLink.validPin(endpoint.pin))throw new IllegalArgumentException("Falta PIN");
            URI uri=new URI(invite);
            String fragment=uri.getRawFragment();
            for(String part:(fragment==null?"":fragment).split("&"))
                if(part.startsWith("owner="))ownerSecret=part.substring("owner=".length());
            if(!ownerSecret.matches("[0-9a-f]{64}"))
                throw new IllegalArgumentException("No hay credenciales de anfitrión");
        }catch(Exception bad){
            CinemaNotice.makeText(this,"Inicia la sala desde este móvil para usar el mando.",Toast.LENGTH_LONG).show();
            finish();return;
        }
        try {
            buildUi();
            uiReady=true;
        }catch(RuntimeException|LinkageError broken){
            // Optional widgets must NEVER take down a running foreground
            // projection/server or trigger Android's "App keeps stopping" loop.
            android.util.Log.e("CinemaOwner","Could not initialize owner controller",broken);
            showSafeControllerFailure(broken);
        }
    }
    private void showSafeControllerFailure(Throwable broken){
        uiReady=false;
        active=false;
        ui.removeCallbacks(updater);
        String diagnostic=broken.getClass().getSimpleName();
        StackTraceElement[] trace=broken.getStackTrace();
        if(trace.length>0)diagnostic+=" · "+trace[0].getClassName()+"."+trace[0].getMethodName()+
            ":"+trace[0].getLineNumber();
        getSharedPreferences("diagnostics",MODE_PRIVATE).edit()
            .putString("ownerInitFailure",diagnostic).apply();
        LinearLayout fallback=new LinearLayout(this);
        fallback.setOrientation(LinearLayout.VERTICAL);
        fallback.setPadding(dp(20),dp(40),dp(20),dp(20));
        fallback.setBackgroundColor(BG);
        add(fallback,text("No se pudo abrir el mando",23,TEXT,true),12);
        add(fallback,text("El mando no ha pedido cerrar la sala ni detener LIVE. Vuelve a Salas para comprobar la emisión y reintenta sin forzar el cierre de la aplicación.",14,MUTED,false),12);
        add(fallback,text("Diagnóstico: "+diagnostic,12,MUTED,false),10);
        final String detail=diagnostic;
        Button copy=button("Copiar diagnóstico del error",false);
        add(fallback,copy,8);
        copy.setOnClickListener(v->{
            android.content.ClipboardManager clipboard=(android.content.ClipboardManager)
                getSystemService(CLIPBOARD_SERVICE);
            if(clipboard!=null)clipboard.setPrimaryClip(android.content.ClipData.newPlainText(
                "CINEMA ZERO · diagnóstico del mando",detail));
            CinemaNotice.makeText(this,"Diagnóstico copiado",Toast.LENGTH_SHORT).show();
        });
        Button back=button("← Volver a Salas",true);
        add(fallback,back,10);
        back.setOnClickListener(v->finish());
        setContentView(fallback);
    }
    private void buildUi(){
        getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);
        scroll.setBackgroundColor(BG);
        if(android.os.Build.VERSION.SDK_INT>=35){
            scroll.setOnApplyWindowInsetsListener((view,insets)->{
                android.graphics.Insets safe=insets.getInsets(
                    android.view.WindowInsets.Type.systemBars());
                view.setPadding(0,safe.top,0,safe.bottom);
                return insets;
            });
        }
        LinearLayout page=new LinearLayout(this);page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(12),dp(12),dp(12),dp(20));scroll.addView(page);
        setContentView(scroll);
        Button back=button("←  Sala privada",false);
        back.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
        add(page,back,10);back.setOnClickListener(v->finish());
        LinearLayout room=group(page);
        roomPanel=room;
        stateText=text("Verificando acceso privado…",13,GREEN,false);add(room,stateText,5);
        android.widget.ImageView poster=new android.widget.ImageView(this);
        poster.setImageResource(R.drawable.cz_pro_room);
        poster.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
        poster.setBackground(bg(BG,0xff604581,14));
        poster.setClipToOutline(true);
        poster.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        room.addView(poster,new LinearLayout.LayoutParams(-1,dp(116)));
        LinearLayout meta=new LinearLayout(this);
        meta.setGravity(Gravity.CENTER_VERTICAL);
        headline=text("Mi sala",18,TEXT,true);
        headline.setMaxLines(3);headline.setEllipsize(android.text.TextUtils.TruncateAt.END);
        headline.setPadding(0,dp(6),dp(8),dp(6));
        meta.addView(headline,new LinearLayout.LayoutParams(0,-2,1));
        Button viewRoom=button("Ver sala ›",false);viewRoom.setTextSize(12);
        viewRoom.setMaxWidth(dp(104));viewRoom.setMinHeight(dp(44));viewRoom.setMinimumHeight(dp(44));
        meta.addView(viewRoom,new LinearLayout.LayoutParams(-2,-2));viewRoom.setOnClickListener(v->openRoom("player"));
        add(room,meta,4);
        positionText=text("00:00",14,MUTED,true);
        positionText.setGravity(Gravity.CENTER);add(room,positionText,7);
        playButton=button("▶",true);
        playButton.setContentDescription("Reproducir la sala");
        pauseButton=button("Ⅱ",false);
        pauseButton.setContentDescription("Pausar la sala");
        playButton.setEnabled(false);
        pauseButton.setEnabled(false);
        pauseButton.setVisibility(View.GONE);
        LinearLayout transport=new LinearLayout(this);
        transport.setGravity(Gravity.CENTER);
        Button minus=button("",false),plus=button("",false);
        minus.setTextSize(12);plus.setTextSize(12);
        minus.setPadding(0,0,0,0);plus.setPadding(0,0,0,0);
        minus.setForeground(new SkipGlyph(this,R.drawable.cz_skip_back,15));
        plus.setForeground(new SkipGlyph(this,R.drawable.cz_skip_forward,15));
        minus.setContentDescription("Retroceder quince segundos");
        plus.setContentDescription("Avanzar quince segundos");
        minus.setBackground(new RippleDrawable(ColorStateList.valueOf(0x44C896FF),linear(0xff312541,0xff171420,0xff4E3B61,28),null));
        plus.setBackground(new RippleDrawable(ColorStateList.valueOf(0x44C896FF),linear(0xff312541,0xff171420,0xff4E3B61,28),null));
        transport.addView(minus,new LinearLayout.LayoutParams(dp(52),dp(52)));
        FrameLayout center=new FrameLayout(this);
        LinearLayout.LayoutParams centerParams=new LinearLayout.LayoutParams(dp(60),dp(60));
        centerParams.setMargins(dp(16),0,dp(16),0);
        transport.addView(center,centerParams);
        for(Button control:new Button[]{playButton,pauseButton}){
            control.setBackground(new RippleDrawable(ColorStateList.valueOf(0x66FFFFFF),
                linear(0xffD38DFC,0xff8427D4,0xffDBA4FF,40),null));
            control.setTextColor(TEXT);control.setPadding(0,0,0,0);control.setTextSize(22);
            center.addView(control,new FrameLayout.LayoutParams(-1,-1));
        }
        transport.addView(plus,new LinearLayout.LayoutParams(dp(52),dp(52)));
        add(room,transport,10);
        playButton.setOnClickListener(v->action("control","play",0,""));
        pauseButton.setOnClickListener(v->action("control","pause",0,""));
        minus.setOnClickListener(v->seek(-15));plus.setOnClickListener(v->seek(15));
        Button inviteRoom=button("▦ Invitar",true),devices=button("▣ Dispositivos",false);
        pair(room,inviteRoom,devices);
        inviteRoom.setOnClickListener(v->{
            Intent invite=new Intent(Intent.ACTION_SEND).setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT,endpoint.roomUrl()+"#pin="+endpoint.pin);
            startActivity(Intent.createChooser(invite,"Invitar a la sala privada"));
        });
        Button castShortcut=button("▣ Cast",false),queueShortcut=button("☷ Cola",false);
        pair(room,castShortcut,queueShortcut);
        queueShortcut.setOnClickListener(v->openRoom("queue"));
        castShortcut.setOnClickListener(v->prepareCastOnDemand());
        Button chatShortcut=button("▤ Chat de la sala  ›",false);
        add(room,chatShortcut,9);chatShortcut.setOnClickListener(v->openRoom("party"));
        // Less-used owner actions stay available without taking over the screen.
        LinearLayout ownerOptions=new LinearLayout(this);ownerOptions.setOrientation(LinearLayout.VERTICAL);
        ownerOptions.setVisibility(View.GONE);
        Button ownerMore=button("Opciones de reproducción  ⌄",false);add(room,ownerMore,4);
        room.addView(ownerOptions,new LinearLayout.LayoutParams(-1,-2));
        ownerMore.setOnClickListener(v->{boolean expand=ownerOptions.getVisibility()!=View.VISIBLE;
            ownerOptions.setVisibility(expand?View.VISIBLE:View.GONE);
            ownerMore.setText(expand?"Opciones de reproducción  ⌃":"Opciones de reproducción  ⌄");});
        guestPermissionInfo=text("Solo el anfitrión controla la reproducción.",12,MUTED,false);
        add(ownerOptions,guestPermissionInfo,6);
        guestPermissionButton=button("Permitir controles de invitados",false);
        guestPermissionButton.setEnabled(false);
        guestPermissionButton.setContentDescription("Permitir o restringir que otros dispositivos controlen la reproducción");
        add(ownerOptions,guestPermissionButton,7);
        guestPermissionButton.setOnClickListener(v->toggleGuestPermission());
        Button replay=button("↺ Reproducir desde el principio",false);
        add(ownerOptions,replay,7);replay.setOnClickListener(v->action("control","replay",0,""));
        nextButton=button("⏭ Siguiente vídeo de la cola",false);add(ownerOptions,nextButton,4);
        nextButton.setOnClickListener(v->action("queue","next",0,""));
        LinearLayout screens=group(page);
        screensPanel=screens;
        devices.setOnClickListener(v->scroll.smoothScrollTo(0,screens.getTop()));
        add(screens,text("PASO 2 · ELEGIR PANTALLA (OPCIONAL)",11,ACCENT,true),2);
        add(screens,text("Enviar a un dispositivo",22,TEXT,true),4);
        primaryText=text("Buscando televisiones conectadas…",13,MUTED,false);
        add(screens,primaryText,9);
        tvChoices=new LinearLayout(this);tvChoices.setOrientation(LinearLayout.VERTICAL);
        add(screens,tvChoices,6);
        discoveryHint=text("Buscando receptores compatibles en tu red…",13,MUTED,false);
        add(screens,discoveryHint,7);
        Button discover=button("⌁  Buscar salas en Android TV",false);
        add(screens,discover,7);discover.setOnClickListener(v->{
            startService(new Intent(this,ShareService.class)
                .setAction(ShareService.ACTION_TV_DISCOVERY)
                .putExtra(ShareService.EXTRA_TV_VISIBLE,true));
            CinemaNotice.makeText(this,"Activa CINEMA ZERO en Android TV y busca tu sala.",Toast.LENGTH_LONG).show();
        });
        add(screens,text("La TV debe entrar con el PIN y aparecer como conectada. Seleccionarla no modifica la posición ni vuelve a enviar el vídeo.",12,MUTED,false),0);
        LinearLayout cast=group(page);
        castPanel=cast;
        castPanel.setVisibility(View.GONE);
        add(cast,text("GOOGLE CAST",11,ACCENT,true),3);
        add(cast,text("Chromecast disponible",20,TEXT,true),5);
        add(cast,text("Dispositivos Chromecast o Google Cast compatibles. No requiere instalar CINEMA ZERO en la TV, pero el receptor sí necesita conexión de red y debe poder alcanzar este móvil.",13,MUTED,false),10);
        castButtonSlot=new LinearLayout(this);
        cast.addView(castButtonSlot,new LinearLayout.LayoutParams(-1,-2));
        castState=text("Google Cast opcional · no afecta a tu sala ni a LIVE",13,MUTED,false);
        add(cast,castState,7);
        add(cast,text("MP4/WebM y HLS/DASH sin DRM compatibles. El enlace multimedia se autoriza durante 4 horas y se revoca al desconectar o cerrar la sala. No funciona en televisiones sin receptor Cast.",12,MUTED,false),0);
        // Never create MediaRouteButton or request Play Services during
        // opening the primary owner controls: both are optional integrations.
        Button enableCast=button("📺 Buscar Chromecast (opcional)",false);
        add(screens,enableCast,8);
        enableCast.setOnClickListener(v->prepareCastOnDemand());

        LinearLayout secondary=group(page);
        secondaryPanel=secondary;
        add(secondary,text("SEGUNDA PANTALLA",11,GREEN,true),3);
        add(secondary,text("Tablet: sala sin vídeo duplicado",19,TEXT,true),3);
        add(secondary,text("Chat, reacciones, cola y participantes sin reproducir audio en la tablet.",13,MUTED,false),10);
        Button invite=button("↗  Compartir enlace para tablet",true);
        add(secondary,invite,9);
        invite.setOnClickListener(v->{
            String link=endpoint.roomUrl()+"#pin="+endpoint.pin+"&view=companion";
            Intent share=new Intent(Intent.ACTION_SEND);share.setType("text/plain");
            share.putExtra(Intent.EXTRA_TEXT,"Abre CINEMA ZERO en tu tablet conectada a la misma Wi-Fi:\n"+link);
            startActivity(Intent.createChooser(share,"Invitar segunda pantalla"));
        });
        deviceCount=text("Dispositivos: esperando…",13,MUTED,false);
        add(secondary,deviceCount,0);
        recoveryPanel=group(page);
        recoveryPanel.setVisibility(View.GONE);
        recoveryPanel.setPadding(dp(18),dp(20),dp(18),dp(24));
        TextView repairIcon=text("⟳",54,ACCENT,true);
        repairIcon.setGravity(Gravity.CENTER);
        repairIcon.setBackground(bg(0xff28133E,0xff8E45D5,100));
        LinearLayout.LayoutParams repairIconParams=new LinearLayout.LayoutParams(dp(88),dp(88));
        repairIconParams.gravity=Gravity.CENTER_HORIZONTAL;
        recoveryPanel.addView(repairIcon,repairIconParams);
        TextView repairTitle=text("Reparación automática",23,TEXT,true);
        repairTitle.setGravity(Gravity.CENTER);
        add(recoveryPanel,repairTitle,4);
        recoverySubtitle=text("Reconectando tu sala de forma segura…",13,MUTED,false);
        recoverySubtitle.setGravity(Gravity.CENTER);
        add(recoveryPanel,recoverySubtitle,13);
        recoverySteps=text("✓ Problema detectado\\n◌ Restableciendo conexión\\n○ Recuperando la reproducción",
            13,TEXT,false);
        recoverySteps.setLineSpacing(dp(5),1.08f);
        recoverySteps.setPadding(dp(14),dp(12),dp(14),dp(12));
        recoverySteps.setBackground(bg(RAISED,BORDER,16));
        add(recoveryPanel,recoverySteps,16);
        feedback=text("Conecta la TV a la misma Wi-Fi. Solo el anfitrión puede elegir la pantalla principal.",12,MUTED,false);
        feedback.setContentDescription("Estado de conexión del mando");
        add(page,feedback,8);
        retryButton=button("↻  Reconectar ahora",true);
        retryButton.setVisibility(View.GONE);
        add(recoveryPanel,retryButton,0);
        page.removeView(recoveryPanel);
        page.addView(recoveryPanel,1);
        retryButton.setOnClickListener(v->{
            reconnectFailures=0;retryAt=0;cookie="";
            android.content.SharedPreferences session=SessionVault.preferences(RemoteControlActivity.this);
            if(session.getBoolean("resumeRoom",false)&&
                !ShareService.isRoomServing(session.getString("resumeToken",""))&&
                !ShareService.isPreparingRoom()){
                try{
                    Intent recover=new Intent(this,ShareService.class).setAction(ShareService.ACTION_RECOVER);
                    if(android.os.Build.VERSION.SDK_INT>=26)startForegroundService(recover);
                    else startService(recover);
                }catch(RuntimeException refused){
                    android.util.Log.w("CinemaLive","Remote recovery request failed",refused);
                }
            }
            feedback.setText("Intentando recuperar la conexión con la sala…");
            retryButton.setVisibility(View.GONE);
            refresh();
        });
    }
    private void openRoom(String view){
        if(endpoint==null)return;
        try{
            startActivity(new Intent(Intent.ACTION_VIEW,android.net.Uri.parse(endpoint.roomUrl()+
                "#pin="+endpoint.pin+"&owner="+ownerSecret+"&view="+view)));
        }catch(android.content.ActivityNotFoundException unavailable){
            CinemaNotice.makeText(this,"Abre la invitación en un navegador compatible.",Toast.LENGTH_LONG).show();
        }
    }
    /** Google Cast is a manually requested secondary feature, not a startup dependency. */
    private void prepareCastOnDemand(){
        if(castButton==null){
            try{
                MediaRouteButton button=new MediaRouteButton(this);
                button.setContentDescription("Buscar y seleccionar dispositivos Google Cast");
                LinearLayout.LayoutParams size=new LinearLayout.LayoutParams(dp(72),dp(64));
                castButtonSlot.addView(button,size);
                castButton=button;
            }catch(RuntimeException|LinkageError unavailable){
                android.util.Log.w("CinemaOwner","Google Cast button unavailable",unavailable);
                if(castState!=null)castState.setText("Chromecast no disponible en este dispositivo.");
                CinemaNotice.makeText(this,"Chromecast no disponible; la sala sigue funcionando.",
                    Toast.LENGTH_LONG).show();
                return;
            }
        }
        if(castPanel!=null)castPanel.setVisibility(View.VISIBLE);
        if(!castSetupRequested){
            castSetupRequested=true;
            initCastFramework();
        }else if(mediaRouter!=null)refreshCastRoutes();
        else if(castState!=null)castState.setText("Google Cast no está conectado. Prueba de nuevo más tarde.");
    }
    private HttpURLConnection connection(String path,boolean post)throws IOException{
        // This Android device is the room owner: use loopback while our own
        // server is alive. The Wi-Fi/hotspot IP may change between screens
        // without affecting playback, PIN cookies or local owner controls.
        // Do NOT modify the guest invitation or authentication headers.
        boolean local=ShareService.isRoomServing(endpoint.token);
        String base=OwnerControlRoute.baseUrl(endpoint.host,endpoint.port,local);
        HttpURLConnection c=(HttpURLConnection)new URL(base+path+"/"+endpoint.token).openConnection();
        c.setConnectTimeout(2500);c.setReadTimeout(3500);c.setInstanceFollowRedirects(false);
        c.setUseCaches(false);
        if(!cookie.isEmpty())c.setRequestProperty("Cookie",cookie);
        if(post){
            c.setRequestMethod("POST");c.setDoOutput(true);
            c.setRequestProperty("X-Cinema-Control","1");
            c.setRequestProperty("X-Cinema-Owner",ownerSecret);
            c.setRequestProperty("Content-Type","application/x-www-form-urlencoded");
        }
        return c;
    }
    private static String form(Map<String,String> data)throws IOException{
        StringBuilder out=new StringBuilder();
        for(Map.Entry<String,String> entry:data.entrySet()){
            if(out.length()>0)out.append('&');
            out.append(URLEncoder.encode(entry.getKey(),"UTF-8")).append('=')
               .append(URLEncoder.encode(entry.getValue(),"UTF-8"));
        }
        return out.toString();
    }
    private JSONObject post(String path,Map<String,String> args)throws Exception{
        HttpURLConnection c=connection(path,true);
        byte[] body=form(args).getBytes(StandardCharsets.UTF_8);
        c.setFixedLengthStreamingMode(body.length);
        try{
            try(OutputStream out=c.getOutputStream()){out.write(body);}
            int response=c.getResponseCode();
            if(response!=200)throw new IOException("Control rechazado: HTTP "+response);
            return new JSONObject(read(c,65536));
        }finally{c.disconnect();}
    }
    private static String read(HttpURLConnection c,int limit)throws IOException{
        try(InputStream in=c.getInputStream()){
            byte[] block=new byte[2048];
            java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();
            for(int n;(n=in.read(block))!=-1;){
                if(out.size()+n>limit)throw new IOException("Respuesta excesiva");
                out.write(block,0,n);
            }
            return out.toString("UTF-8");
        }
    }
    private void join()throws Exception{
        HttpURLConnection c=connection("/api/join",true);
        byte[] bytes=form(java.util.Collections.singletonMap("code",endpoint.pin))
            .getBytes(StandardCharsets.UTF_8);
        c.setFixedLengthStreamingMode(bytes.length);
        try{
            try(OutputStream out=c.getOutputStream()){out.write(bytes);}
            if(c.getResponseCode()!=200)throw new IOException("No autorizado: comprueba tu sala");
            String header=c.getHeaderField("Set-Cookie");
            String session=header==null?"":header.split(";",2)[0];
            if(!session.matches("cz_session=[A-Za-z0-9_-]{16,256}"))
                throw new IOException("Sesión de sala inválida");
            JSONObject response=new JSONObject(read(c,2048));
            if(!response.optBoolean("owner",false))
                throw new IOException("La sesión no tiene permisos de anfitrión");
            cookie=session;
        }finally{c.disconnect();}
    }
    private JSONObject state()throws Exception{
        HttpURLConnection c=connection("/api/state",false);
        try{
            int code=c.getResponseCode();
            if(code==401){
                // Rejoin on the next poll instead of recursively retrying forever.
                cookie="";
                throw new IOException("Sesión caducada: reconectando de forma segura");
            }
            if(code!=200)throw new IOException("Estado HTTP "+code);
            return new JSONObject(read(c,65536));
        }finally{c.disconnect();}
    }
    private void announce()throws Exception{
        Map<String,String> data=new LinkedHashMap<>();
        data.put("id",presenceId);data.put("name","Mando");
        data.put("status","ready");data.put("caps","device=remote,engine=android");
        post("/api/presence",data);
    }
    /** Reject late UI/Cast operations after the owner controller has gone. */
    private boolean submitNetwork(Runnable work){
        if(!active||!uiReady||isFinishing()||isDestroyed())return false;
        try{network.execute(work);return true;}
        catch(java.util.concurrent.RejectedExecutionException closed){
            android.util.Log.d("CinemaOwner","Ignored network command after remote shutdown");
            return false;
        }
    }
    private void refresh(){
        if(!active||!uiReady||isFinishing()||isDestroyed()||
            System.currentTimeMillis()<retryAt||!polling.compareAndSet(false,true))return;
        try{network.execute(()->{
            try{
                if(cookie.isEmpty())join();
                if(++pollCount%3==0)announce();
                JSONObject snapshot=state();
                reconnectFailures=0;retryAt=0;
                ui.post(()->{
                    if(active&&uiReady)try{
                        render(snapshot);
                        retryButton.setVisibility(View.GONE);
                        recoveryPanel.setVisibility(View.GONE);
                        screensPanel.setVisibility(View.VISIBLE);
                        roomPanel.setVisibility(View.VISIBLE);
                        secondaryPanel.setVisibility(View.VISIBLE);
                        playButton.setEnabled(true);pauseButton.setEnabled(true);
                        guestPermissionButton.setEnabled(!guestPermissionInFlight);
                    }catch(RuntimeException|LinkageError badUi){
                        android.util.Log.e("CinemaOwner","Owner UI update failed",badUi);
                        showSafeControllerFailure(badUi);
                    }
                });
            }catch(Exception failure){
                // Rebind ONLY to the local IP of this very same active room;
                // never follow untrusted network discovery or weaken PIN/owner.
                String nextIp=NetAddresses.localAddress();
                String activeToken=SessionVault.preferences(RemoteControlActivity.this)
                    .getString("token","");
                boolean serverReady=ShareService.isRoomServing(activeToken);
                boolean sameRoom=serverReady&&"EMITIENDO".equals(SessionVault.preferences(RemoteControlActivity.this)
                    .getString("status","")) &&
                    ConnectionRecovery.canSwitchHost(endpoint.host,nextIp,
                        activeToken,endpoint.token);
                if(sameRoom){
                    endpoint=TvRoomLink.create(nextIp,endpoint.port,endpoint.token,endpoint.pin);
                    cookie="";
                }
                reconnectFailures=Math.min(32,reconnectFailures+1);
                long pause=ConnectionRecovery.delayMs(reconnectFailures);
                retryAt=System.currentTimeMillis()+pause;
                String message=!serverReady?
                    "El servidor de la sala se desconectó. Vuelve a Salas o pulsa Reconectar para recuperarlo.":
                    sameRoom?
                    "Tu Wi-Fi cambió. Recuperando la sala con una dirección nueva…":
                    nextIp==null?
                    "Sin red local. Activa Wi-Fi o punto de acceso y pulsa Reconectar.":
                    "Se perdió la sala. Reintentando de forma segura en "+(pause/1000)+" s.";
                ui.post(()->{
                    if(active&&uiReady){
                        feedback.setText(message);
                        recoverySubtitle.setText(message);
                        recoverySteps.setText(sameRoom?
                            "✓ Conexión interrumpida detectada\\n✓ Dirección local actualizada\\n◌ Recuperando autenticación y sincronización":
                            "✓ Problema de conexión detectado\\n◌ Comprobando red y acceso a la sala\\n○ Sincronización pendiente");
                        recoveryPanel.setVisibility(View.VISIBLE);
                        screensPanel.setVisibility(View.GONE);
                        roomPanel.setVisibility(View.GONE);
                        secondaryPanel.setVisibility(View.GONE);
                        retryButton.setVisibility(View.VISIBLE);
                        playButton.setEnabled(false);pauseButton.setEnabled(false);
                        guestPermissionButton.setEnabled(false);
                    }
                });
            }finally{polling.set(false);}
        });}catch(java.util.concurrent.RejectedExecutionException stopped){
            // A queued refresh may race with the Activity being destroyed.
            polling.set(false);
        }
    }
    private static String clock(double seconds){
        int s=(int)Math.max(0,Math.min(86400,seconds));
        return String.format(java.util.Locale.US,"%02d:%02d:%02d",s/3600,(s/60)%60,s%60);
    }
    private boolean acceptState(JSONObject state){
        long generation=state.optLong("stateGeneration",-1),sequence=state.optLong("stateSequence",-1);
        if(generation<1||sequence<1)return acceptedGeneration==0;
        if(generation<acceptedGeneration||(generation==acceptedGeneration&&sequence<=acceptedSequence))return false;
        if(generation!=acceptedGeneration){lastTvLayout="";castEvents.reset();}
        acceptedGeneration=generation;acceptedSequence=sequence;return true;
    }
    private void render(JSONObject state){
        if(!acceptState(state))return;
        lastState=state;
        JSONObject source=state.optJSONObject("source");
        headline.setText(source==null?"Sala activa":source.optString("title","Sala activa"));
        boolean playing=state.optBoolean("playing",false),ended=state.optBoolean("ended",false);
        stateText.setText(ended?"■ Película finalizada":playing?"● Reproduciendo en sala":"Ⅱ Sala en pausa");
        positionText.setText(clock(state.optDouble("position",0)));
        playButton.setText(ended?"↺":"▶");
        playButton.setContentDescription(ended?"Repetir la sala":"Reproducir la sala");
        playButton.setVisibility(playing&&!ended?View.GONE:View.VISIBLE);
        pauseButton.setVisibility(playing&&!ended?View.VISIBLE:View.GONE);
        boolean guestsAllowed=state.optBoolean("guestControls",false);
        if(guestPermissionInfo!=null)guestPermissionInfo.setText(guestsAllowed?
            "✓ Los invitados pueden reproducir, pausar y mover la posición.":
            "Solo el anfitrión controla la sala. La TV puede activar su vídeo cuando ya se está reproduciendo.");
        if(guestPermissionButton!=null){
            guestPermissionButton.setText(guestsAllowed?
                "Restringir control al anfitrión":"Permitir controles de invitados");
            guestPermissionButton.setEnabled(!guestPermissionInFlight);
        }
        deviceCount.setText("Conectados: "+state.optInt("connected",0)+
            " · preparados: "+state.optInt("ready",0));
        JSONArray queue=state.optJSONArray("queue");
        nextButton.setEnabled(queue!=null&&state.optInt("queueIndex",0)<queue.length()-1);
        JSONArray participants=state.optJSONArray("participants");
        final String selected=state.optString("primaryDisplayId","");
        String screensKey=String.valueOf(participants)+"|"+selected;
        boolean layoutChanged=!screensKey.equals(lastTvLayout);
        if(layoutChanged){lastTvLayout=screensKey;tvChoices.removeAllViews();}
        int tvCount=0;
        String selectedTvState="";
        if(participants!=null)for(int i=0;i<participants.length();i++){
            JSONObject p=participants.optJSONObject(i);
            if(p==null||!p.optString("capabilities","").contains("device=tv")||
                p.optBoolean("owner",false))continue;
            tvCount++;
            final String id=p.optString("id","");
            boolean primary=id.equals(selected);
            String playback=p.optString("state","loading");
            boolean decoderReady="ready".equals(playback)||"playing".equals(playback);
            if(primary)selectedTvState=playback;
            String name=p.optString("name","Android TV");
            if(!layoutChanged)continue;
            Button screen=button(primary?"★ "+name+" · Principal":
                decoderReady?"▶ Continuar en "+name:
                "◷ "+name+" · "+("error".equals(playback)?"Error":"Preparando vídeo"),decoderReady&&!primary);
            screen.setEnabled(!primary&&decoderReady);
            add(tvChoices,screen,9);
            screen.setOnClickListener(v->handoff(id));
        }
        boolean tvConfirmed=!selected.isEmpty()&&"playing".equals(selectedTvState)&&
            state.optBoolean("playing",false);
        primaryText.setText(selected.isEmpty()?
            "Ninguna TV seleccionada · "+tvCount+" detectada(s)":
            tvConfirmed?"✓ Pantalla principal reproduciendo · confirmado por TV":
            "◷ TV elegida · esperando confirmación de reproducción");
        if(tvCount==0&&layoutChanged){
            add(tvChoices,text("Sin Android TV emparejada. Abre CINEMA ZERO en tu TV e introduce el PIN de tu sala.",13,MUTED,false),3);
        }
        readyTvs=tvCount;
        updateDeviceHint();
        feedback.setText(tvConfirmed?
            "✓ Traspaso confirmado por el receptor Android TV":
            selected.isEmpty()?"● Mando conectado · elige una TV preparada":
            "◷ Traspaso solicitado · esperando respuesta real de la TV");
        if(castSetupRequested)try{
            syncCast(state);
        }catch(RuntimeException|LinkageError optionalCastFailure){
            android.util.Log.w("CinemaOwner","Optional Cast playback unavailable",optionalCastFailure);
            if(castState!=null)castState.setText("Cast interrumpido; la sala local sigue disponible.");
        }
    }

    private void updateDeviceHint(){
        if(discoveryHint==null)return;
        discoveryHint.setText(readyTvs>0?
            "✓ "+readyTvs+" Android TV detectada(s) · comprueba qué receptor está preparado":
            castAvailable?"✓ Chromecast compatible detectado · elige el receptor Cast":
            "Sin receptores detectados. Asegura la misma Wi-Fi, abre CINEMA ZERO en Android TV o comprueba que tu Chromecast esté encendido.");
    }
    /** Passive Cast discovery only while the owner remote is foregrounded. */
    private void startCastDiscovery(){
        if(!active||!uiReady||isFinishing()||isDestroyed()||mediaRouter==null||castSelector==null||routesRegistered)return;
        try{
            mediaRouter.addCallback(castSelector,routeCallback,MediaRouter.CALLBACK_FLAG_REQUEST_DISCOVERY);
            routesRegistered=true;
            refreshCastRoutes();
        }catch(RuntimeException|LinkageError invalid){routesRegistered=false;}
    }
    private void stopCastDiscovery(){
        if(mediaRouter!=null&&routesRegistered){
            try{mediaRouter.removeCallback(routeCallback);}catch(RuntimeException|LinkageError ignored){CrashDiagnostics.nonFatal(es.cinemazero.core.RoomDiagnostics.Code.CAST_FAILURE);}
            routesRegistered=false;
        }
    }
    private void refreshCastRoutes(){
        if(!active||!uiReady||isFinishing()||isDestroyed()||mediaRouter==null||castSelector==null)return;
        try{
            castAvailable=mediaRouter.isRouteAvailable(castSelector,
                MediaRouter.AVAILABILITY_FLAG_IGNORE_DEFAULT_ROUTE |
                MediaRouter.AVAILABILITY_FLAG_REQUIRE_MATCH);
            CastSession session=castSession();
            if(session!=null&&session.isConnected())castAvailable=true;
            if(castPanel!=null)castPanel.setVisibility(castAvailable?View.VISIBLE:View.GONE);
            if(castAvailable&&castState!=null&&(session==null||!session.isConnected()))
                castState.setText("✓ Receptor Cast detectado · elige dónde reproducir");
            updateDeviceHint();
        }catch(RuntimeException|LinkageError ignored){CrashDiagnostics.nonFatal(es.cinemazero.core.RoomDiagnostics.Code.CAST_FAILURE);}
    }
    /** Cast discovery is provided by the official Google Play Services sender SDK. */
    private void initCastFramework(){
        try{
            CastContext.getSharedInstance(this,command->ui.post(command))
                .addOnSuccessListener(context->{
                    if(isFinishing()||isDestroyed()||!active||!uiReady)return;
                    castContext=context;
                    try{
                        CastButtonFactory.setUpMediaRouteButton(getApplicationContext(),castButton);
                        castSelector=context.getMergedSelector();
                        mediaRouter=MediaRouter.getInstance(this);
                        startCastDiscovery();
                        refreshCastRoutes();
                    }catch(RuntimeException|LinkageError error){
                        castState.setText("No se pudo abrir el selector Cast: "+error.getClass().getSimpleName());
                    }
                }).addOnFailureListener(error->{
                    if(!isFinishing()&&!isDestroyed()&&active&&uiReady&&castState!=null)
                        castState.setText("Google Cast no disponible: comprueba Google Play Services");
                });
        }catch(RuntimeException|LinkageError absent){
            castState.setText("Este móvil no dispone de Google Cast.");
        }
    }
    private CastSession castSession(){
        return castContext==null?null:castContext.getSessionManager().getCurrentCastSession();
    }
    private static long milliseconds(double seconds){
        if(!Double.isFinite(seconds))return 0;
        return Math.max(0,Math.round(Math.min(86400,seconds)*1000));
    }
    /** Connect or follow a new source without altering the master room clock. */
    private void syncCast(JSONObject state){
        if(castState==null||!active||!uiReady)return;
        CastSession session=castSession();
        if(session==null||!session.isConnected()){
            if(wasCasting){
                wasCasting=false;castLoadedKey="";castSourceUrl="";
                castEvents.reset();
                castPending=false;castRetryAfter=0;
                // No PIN is ever sent to a receiver; revoke its previous bearer.
                submitNetwork(()->{
                    try{if(!cookie.isEmpty())post("/api/cast",
                        java.util.Collections.singletonMap("action","revoke"));}
                    catch(Exception ignored){CrashDiagnostics.nonFatal(es.cinemazero.core.RoomDiagnostics.Code.REQUEST_FAILURE);}
                });
            }
            if(castContext!=null)castState.setText("Selecciona un dispositivo Cast en la misma Wi-Fi.");
            return;
        }
        wasCasting=true;
        JSONObject src=state.optJSONObject("source");
        if(src==null)return;
        String format=src.optString("format","");
        if(!("mp4".equals(format)||"webm".equals(format)||
             "hls".equals(format)||"dash".equals(format))){
            castState.setText("Formato no compatible con Cast directo: "+format+
                ". Utiliza el receptor Android TV para otros formatos.");
            return;
        }
        long id=src.optLong("id",-1),epoch=state.optLong("sourceEpoch",-1);
        if(id<=0||epoch<=0)return;
        String key=session.getSessionId()+":"+id+":"+epoch;
        if(!key.equals(castLoadedKey)){
            if(castPending||System.currentTimeMillis()<castRetryAfter)return;
            castPending=true;
            castState.setText("Autorizando vídeo y preparando recepción Cast…");
            final String expected=key;
            final long target=id,sourceEpoch=epoch;
            if(!submitNetwork(()->{
                try{
                    if(cookie.isEmpty())join();
                    JSONObject grant=post("/api/cast",
                        java.util.Collections.singletonMap("action","issue"));
                    String relative=grant.optString("path","");
                    if(!relative.startsWith("/cast/"+endpoint.token+"?")||
                        grant.optLong("sourceId")!=target||
                        grant.optLong("sourceEpoch")!=sourceEpoch)
                        throw new IOException("La fuente cambió durante el traspaso");
                    String url=endpoint.baseUrl()+relative;
                    ui.post(()->loadCast(expected,url,format,
                        src.optString("title","Vídeo compartido"),state));
                }catch(Exception fail){
                    ui.post(()->{
                        castPending=false;castRetryAfter=System.currentTimeMillis()+9000;
                        if(active&&uiReady)castState.setText("No se pudo enviar a Cast: "+fail.getMessage());
                    });
                }
            })){
                castPending=false;
                castRetryAfter=System.currentTimeMillis()+9000;
            }
            return;
        }
        RemoteMediaClient remote=session.getRemoteMediaClient();
        if(remote==null||remote.getMediaInfo()==null||
            !castSourceUrl.equals(remote.getMediaInfo().getContentId()))return;
        // Guest/TV controls change the same authoritative room; follow its clock
        // with a bounded adjustment, not by restarting a Cast receiver repeatedly.
        long now=System.currentTimeMillis();
        boolean playing=state.optBoolean("playing")&&!state.optBoolean("ended");
        CastReceiverEvents.Event receiverEvent=castEvents.sample(
            key,state.optLong("revision",-1),playing,state.optBoolean("ended"),
            milliseconds(state.optDouble("position",0)),
            remote.isPlaying()?"playing":remote.isPaused()?"paused":"unknown",
            remote.getApproximateStreamPosition(),now,castCorrectionAt+4000);
        if(receiverEvent!=null){
            castCorrectionAt=now;
            physicalCastCommand(receiverEvent,id,epoch);
            return;
        }
        if(now-castCorrectionAt<2200)return;
        if(playing&&remote.isPaused()){
            castCorrectionAt=now;remote.play();
        }else if(!playing&&remote.isPlaying()){
            castCorrectionAt=now;remote.pause();
        }else if(remote.isPlaying()&&playing){
            long drift=Math.abs(remote.getApproximateStreamPosition()-
                milliseconds(state.optDouble("position",0)));
            if(drift>2700){
                castCorrectionAt=now;
                remote.seek(new MediaSeekOptions.Builder()
                    .setPosition(milliseconds(state.optDouble("position",0))).build());
            }
        }
        castState.setText("● Chromecast conectado · "+format.toUpperCase(java.util.Locale.ROOT)+
            " · reloj de sala sincronizado");
    }
    /**
     * Relay only observed physical receiver commands. The room's revision and
     * source binding are checked atomically by SharedRoom.castCommand().
     */
    private void physicalCastCommand(CastReceiverEvents.Event event,long sourceId,long epoch){
        castState.setText("◷ Sincronizando mando físico con la sala…");
        submitNetwork(()->{
            try{
                Map<String,String> data=new LinkedHashMap<>();
                data.put("action",event.action);
                data.put("time",Double.toString(event.positionMs/1000.0));
                data.put("castRevision",Long.toString(event.revision));
                data.put("castSource",Long.toString(sourceId));
                data.put("castEpoch",Long.toString(epoch));
                data.put("commandId",UUID.randomUUID().toString().replace("-",""));
                JSONObject changed=post("/api/control",data);
                ui.post(()->{
                    castEvents.reset();
                    castCorrectionAt=System.currentTimeMillis();
                    if(active&&uiReady){
                        render(changed);
                        castState.setText("✓ Mando físico sincronizado con la sala");
                    }
                });
            }catch(Exception error){
                ui.post(()->{
                    castEvents.reset();
                    castCorrectionAt=System.currentTimeMillis();
                    if(active&&uiReady)castState.setText(
                        "La sala prevalece sobre Cast: "+error.getMessage());
                });
            }
        });
    }
    private void loadCast(String expected,String url,String format,String title,JSONObject state){
        CastSession session=castSession();
        // A pending ticket may arrive after a source change. Never load old media.
        JSONObject fresh=lastState, freshSource=fresh==null?null:fresh.optJSONObject("source");
        String actual=session==null||freshSource==null?"":session.getSessionId()+":"+
            freshSource.optLong("id",-1)+":"+
            fresh.optLong("sourceEpoch",-1);
        if(session==null||!session.isConnected()||!expected.equals(actual)){
            castPending=false;castRetryAfter=System.currentTimeMillis()+2000;return;
        }
        RemoteMediaClient client=session.getRemoteMediaClient();
        if(client==null){castPending=false;castRetryAfter=System.currentTimeMillis()+5000;return;}
        try{
            MediaMetadata meta=new MediaMetadata(MediaMetadata.MEDIA_TYPE_MOVIE);
            meta.putString(MediaMetadata.KEY_TITLE,title);
            MediaInfo info=new MediaInfo.Builder(url)
                .setStreamType(MediaInfo.STREAM_TYPE_BUFFERED)
                .setContentType("webm".equals(format)?"video/webm":
                    "hls".equals(format)?"application/x-mpegurl":
                    "dash".equals(format)?"application/dash+xml":"video/mp4")
                .setMetadata(meta).build();
            client.load(new MediaLoadRequestData.Builder()
                .setMediaInfo(info)
                .setAutoplay(fresh.optBoolean("playing")&&!fresh.optBoolean("ended"))
                .setCurrentTime(milliseconds(fresh.optDouble("position",0))).build())
                .setResultCallback(result->{
                    castPending=false;
                    if(!active||!uiReady)return;
                    JSONObject current=lastState,source=current==null?null:current.optJSONObject("source");
                    CastSession connected=castSession();
                    String currentKey=connected==null||source==null?"":connected.getSessionId()+":"+
                        source.optLong("id",-1)+":"+current.optLong("sourceEpoch",-1);
                    if(!expected.equals(currentKey)){castRetryAfter=0;return;}
                    if(result.getStatus().isSuccess()){
                        castLoadedKey=expected;castSourceUrl=url;
                        castEvents.reset();
                        castCorrectionAt=System.currentTimeMillis();
                        castState.setText("✓ Enviado al Chromecast · "+title);
                    }else{
                        castRetryAfter=System.currentTimeMillis()+10000;
                        castState.setText("El receptor Cast rechazó el vídeo. Comprueba formato y acceso Wi-Fi.");
                    }
                });
        }catch(RuntimeException error){
            castPending=false;castRetryAfter=System.currentTimeMillis()+10000;
            castState.setText("Error al cargar Cast: "+error.getMessage());
        }
    }
    private void applyCastControl(String action,JSONObject state){
        CastSession session=castSession();
        if(session==null||!session.isConnected()||castLoadedKey.isEmpty())return;
        RemoteMediaClient client=session.getRemoteMediaClient();
        if(client==null||client.getMediaInfo()==null||
            !castSourceUrl.equals(client.getMediaInfo().getContentId()))return;
        castCorrectionAt=System.currentTimeMillis();
        castEvents.reset();
        try{
            switch(action){
                case "play":client.play();break;
                case "pause":client.pause();break;
                case "seek":case "replay":
                    client.seek(new MediaSeekOptions.Builder()
                        .setPosition(milliseconds(state.optDouble("position",0)))
                        .setResumeState(state.optBoolean("playing")?
                            MediaSeekOptions.RESUME_STATE_PLAY:MediaSeekOptions.RESUME_STATE_PAUSE)
                        .build());
                    break;
                default:break; // source change is loaded separately by syncCast().
            }
        }catch(RuntimeException e){castState.setText("Control Cast no disponible: "+e.getMessage());}
    }
    /** The mobile owner uses the existing server permission endpoint; no
     * guest is given owner credentials and the server remains the authority. */
    private void toggleGuestPermission(){
        if(!active||!uiReady||isFinishing()||isDestroyed()||guestPermissionInFlight)return;
        if(lastState==null||cookie.isEmpty()){
            CinemaNotice.makeText(this,"Conecta primero el mando a tu sala.",Toast.LENGTH_LONG).show();
            return;
        }
        boolean currentlyAllowed=lastState.optBoolean("guestControls",false);
        if(currentlyAllowed){setGuestPermission(false);return;}
        try{new CinemaDialog.Builder(this)
            .setTitle("¿Permitir controles a los invitados?")
            .setMessage("Todos los invitados conectados con el PIN podrán reproducir, pausar y adelantar la película, incluida la TV. Puedes retirar este permiso cuando quieras.")
            .setNegativeButton("Cancelar",null)
            .setPositiveButton("Permitir",(dialog,which)->setGuestPermission(true)).show();}
        catch(RuntimeException unable){
            CinemaNotice.makeText(this,"No se pudo abrir el permiso. Vuelve al mando y reintenta.",Toast.LENGTH_LONG).show();
        }
    }
    private void setGuestPermission(boolean allow){
        if(guestPermissionInFlight||!active||!uiReady)return;
        guestPermissionInFlight=true;
        if(guestPermissionButton!=null)guestPermissionButton.setEnabled(false);
        try{network.execute(()->{
            try{
                Map<String,String> form=new LinkedHashMap<>();
                form.put("allow",allow?"true":"false");
                JSONObject result=post("/api/permissions",form);
                ui.post(()->{
                    guestPermissionInFlight=false;
                    if(active&&uiReady){
                        render(result);
                        feedback.setText(allow?"✓ Controles invitados activados.":
                            "✓ Control reservado al anfitrión.");
                    }
                });
            }catch(Exception failure){
                ui.post(()->{
                    guestPermissionInFlight=false;
                    if(!active||!uiReady)return;
                    if(guestPermissionButton!=null)guestPermissionButton.setEnabled(true);
                    feedback.setText("No se pudieron cambiar los permisos: "+failure.getMessage());
                });
            }
        });}catch(java.util.concurrent.RejectedExecutionException stopped){
            guestPermissionInFlight=false;
            if(guestPermissionButton!=null)guestPermissionButton.setEnabled(true);
            if(active&&uiReady)feedback.setText("El mando ya no está activo. Ábrelo de nuevo.");
        }
    }
    private void seek(int delta){
        if(lastState==null){CinemaNotice.makeText(this,"Esperando conexión",Toast.LENGTH_SHORT).show();return;}
        action("control","seek",Math.max(0,lastState.optDouble("position",0)+delta),"");
    }
    private void action(String route,String verb,double position,String id){
        if(lastState==null||cookie.isEmpty()){
            CinemaNotice.makeText(this,"Conecta primero el mando",Toast.LENGTH_SHORT).show();return;
        }
        if("play".equals(verb)&&lastState.optBoolean("ended",false))verb="replay";
        final String operation=verb;
        submitNetwork(()->{
            try{
                Map<String,String> data=new LinkedHashMap<>();
                data.put("action",operation);
                if("control".equals(route)){
                    data.put("time",Double.toString(position));
                    data.put("commandId",UUID.randomUUID().toString().replace("-",""));
                }else if("display".equals(route))data.put("id",id);
                JSONObject result=post("/api/"+route,data);
                ui.post(()->{if(active&&uiReady){render(result);if(lastState==result)applyCastControl(operation,result);}});
            }catch(Exception e){
                ui.post(()->{if(active&&uiReady)feedback.setText("Acción no completada: "+e.getMessage());});
            }
        });
    }
    private void handoff(String id){
        if(lastState==null||lastState.optBoolean("ended",false)){
            CinemaNotice.makeText(this,"La película ha finalizado. Pulsa Repetir para comenzar.",Toast.LENGTH_LONG).show();
            return;
        }
        final boolean wasPaused=!lastState.optBoolean("playing",false);
        submitNetwork(()->{
            try{
                Map<String,String> data=new LinkedHashMap<>();
                data.put("action","select");data.put("id",id);
                JSONObject selected=post("/api/display",data);
                JSONObject result=selected;
                // Explicit user tap means continue on TV; preserve the exact server playhead.
                if(wasPaused){
                    Map<String,String> play=new LinkedHashMap<>();
                    play.put("action","play");play.put("time","0");
                    play.put("commandId",UUID.randomUUID().toString().replace("-",""));
                    result=post("/api/control",play);
                }
                final JSONObject view=result;
                ui.post(()->{if(active&&uiReady){render(view);
                    feedback.setText("◷ Continuidad solicitada. Comprobando el reproductor de TV…");
                }});
            }catch(Exception e){
                ui.post(()->{if(active&&uiReady)feedback.setText("No se pudo continuar en TV: "+e.getMessage());});
            }
        });
    }
    @Override protected void onNewIntent(Intent intent){
        super.onNewIntent(intent);
        String oldInvite=getIntent()==null?null:getIntent().getStringExtra(EXTRA_OWNER_INVITE);
        String newInvite=intent==null?null:intent.getStringExtra(EXTRA_OWNER_INVITE);
        setIntent(intent);
        if(!java.util.Objects.equals(oldInvite,newInvite)){
            active=false;
            ui.removeCallbacks(updater);
            stopCastDiscovery();
            // A new room has a different token/PIN/owner secret. Recreate the
            // screen instead of keeping an authenticated cookie for the old one.
            if(newInvite==null){finish();return;}
            recreate();
            return;
        }
        if(uiReady){
            retryAt=0;
            ui.removeCallbacks(updater);
            if(active&&uiReady)ui.post(updater);
        }
    }
    @Override protected void onResume(){
        super.onResume();
        // A failed owner controller must stay inert even when Android resumes it.
        active=uiReady&&!isFinishing()&&!isDestroyed();
        retryAt=0;
        if(uiReady){
            startCastDiscovery();
            if(endpoint!=null){ui.removeCallbacks(updater);ui.post(updater);}
        }
    }
    @Override protected void onPause(){
        active=false;ui.removeCallbacks(updater);stopCastDiscovery();super.onPause();
    }
    @Override protected void onDestroy(){
        active=false;ui.removeCallbacks(updater);stopCastDiscovery();network.shutdownNow();
        super.onDestroy();
    }
}
