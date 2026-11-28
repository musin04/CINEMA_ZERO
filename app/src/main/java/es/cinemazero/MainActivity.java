package es.cinemazero;

import android.Manifest;
import android.app.Activity;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Bitmap;
import com.google.zxing.BarcodeFormat;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.common.BitMatrix;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.*;
import android.provider.OpenableColumns;
import android.provider.Settings;
import android.text.InputType;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import es.cinemazero.core.FormatSupport;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.transformer.Composition;
import androidx.media3.transformer.ExportException;
import androidx.media3.transformer.ExportResult;
import androidx.media3.transformer.ProgressHolder;
import androidx.media3.transformer.Transformer;

public final class MainActivity extends Activity {
    // AURA 3.1 — reference-matched ultraviolet cinema design.
    // UI assets are local, accessible and lightweight; player/room logic is untouched.
    private static final int CZ_BG=0xff0C0918;
    private static final int CZ_HEADER=0xff100B20;
    private static final int CZ_SURFACE=0xff14102E;
    private static final int CZ_RAISED=0xff211836;
    private static final int CZ_INPUT=0xff161129;
    private static final int CZ_BORDER=0xff42305F;
    private static final int CZ_BORDER_SOFT=0xff352848;
    private static final int CZ_TEXT=0xffFAF6FF;
    private static final int CZ_MUTED=0xffC6BBD6;
    private static final int CZ_ACCENT=0xffB174FF;
    private static final int CZ_SUCCESS=0xff59E09F;
    private static final int CZ_ERROR=0xffFF9EAF;
    private static final int CZ_PRIMARY_INK=0xff190D29;
    private static final int CZ_QR_BORDER=0xffE4D7F6;
    private static final int CZ_GOLD=0xffFFCC82;
    private static final int CZ_MINT=0xff82E9BA;
    private static final int CZ_LILAC=0xffD99AFF;
    private static final int CZ_CORAL=0xffFF9EBF;
    private static final int CZ_BLUE=0xffC597FF;
    private static final int REQUEST_VIDEO = 1001;
    private static final int REQUEST_PROJECTION=1002, REQUEST_MICROPHONE=1003;
    private int selectedLiveQuality=1; // Balanced preview; HD is selectable per device.
    private boolean selectedLiveMic=false;
    private boolean selectedLiveInternal=false;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ExecutorService fileCopy = Executors.newSingleThreadExecutor();
    /** Reject late media tasks after Activity recreation or destruction. */
    private boolean submitFileCopy(Runnable worker){
        if(isFinishing()||isDestroyed())return false;
        try{fileCopy.execute(worker);return true;}
        catch(java.util.concurrent.RejectedExecutionException stopped){
            android.util.Log.d("CinemaOwner","Media copy cancelled: screen already closed");
            return false;
        }
    }
    private final ExecutorService qrEncoder = Executors.newSingleThreadExecutor();
    private final ExecutorService connectionProbe = Executors.newSingleThreadExecutor();
    // Each navigation invalidates stale asynchronous link/browser actions.
    // An old LAN probe must never open Chrome after a later Gestionar sala tap.
    private final java.util.concurrent.atomic.AtomicInteger lanActionEpoch=
        new java.util.concurrent.atomic.AtomicInteger();
    private boolean oneTapPending;
    private boolean oneTapAutoDiscovery;
    // A first-time user can launch LIVE with one action; the demo is only a
    // temporary room source required by the existing room engine.
    private boolean guidedLivePending;
    private long guidedLiveDeadline;
    private TextView beginnerHelp,inviteNextStep;
    private boolean localMp4NeedsAdaptation;
    private String cachedLanIp;
    private long nextLanScanAt;
    private TextView homeNetworkInfo;
    private boolean monitoringNetwork;
    private final android.net.ConnectivityManager.NetworkCallback lanChanges =
        new android.net.ConnectivityManager.NetworkCallback(){
            @Override public void onAvailable(android.net.Network network){refreshLanSoon();}
            @Override public void onLost(android.net.Network network){refreshLanSoon();}
            @Override public void onLinkPropertiesChanged(android.net.Network network,
                    android.net.LinkProperties properties){refreshLanSoon();}
        };
    private void refreshLanSoon(){
        ui.post(()->{nextLanScanAt=0; if(!isFinishing()&&!isDestroyed())updateStatus();});
    }
    private EditText urlInput;
    private TextView statusText, linkText, chosenText, joinCodeText, liveStateCard;
    private EditText roomNameInput,remoteOriginInput,remoteKeyInput;
    private TextView remoteStatusText,remoteInviteText;
    private Button remoteCopyButton,remoteChatSend;
    private TextView remoteChatFeed,remoteChatStatus;
    private EditText remoteChatInput;
    private String pendingRemoteDraft=null,pendingRemoteInvite="",lastRemoteChat="";
    private Button copyButton, browseButton,tvDiscoveryButton,convertButton,stopLiveButton;
    private TextView sourceMode;
    private LinearLayout[] navigationPages;
    private TextView[] navigationTabs;
    private ScrollView navigationScroll;
    private TextView headerStatus,homeStatus,sessionSummary,inviteHeadline,inviteSubtitle;
    private LinearLayout sessionIntro;
    private InviteSeal inviteMark;
    private View inviteQrIcon;
    private LinearLayout inviteQrDrawer,invitePinCard,inviteProgressRow;
    private View inviteQrNotice;
    private Button inviteLiveShortcut,inviteDetailsToggle;
    private long inviteStartRequestedAt;
    private Button createRoomAction,closeRoomAction,inviteShareAction,invitePlaybackAction,inviteManageAction,inviteCodeCopy,inviteRetryAction,inviteQrAction,inviteReturnAction;
    private int inviteVisualState=-1;
    private Button socialEntryButton;
    private Button homePrimaryButton;
    private LinearLayout homeContinueCard;
    private TextView homeContinueTitle,homeContinueState;
    private TextView[] inviteProgressSteps;
    private LinearLayout[] sessionSteps,sourcePickerPanels,optionsPanels;
    private LinearLayout optionsHub,optionsDetailHost;
    private int currentOptionsCategory=-1;
    private TextView[] sessionTabs,sourcePickerTabs;
    private int sourcePickerMode=0;
    private int currentTab=0,currentSessionStep=0;
    // Android 13+ predictive-back must reuse the same navigation as the Back key.
    private android.window.OnBackInvokedCallback platformBackCallback;
    private static final String[] MAIN_AREAS={"Inicio","Salas","Compartir","Ajustes"};

    private ImageView qrView;
    private String qrUrl;
    private volatile boolean importing;
    private boolean converting,shareOriginalOnce;
    private boolean projectionRequestPending;
    private String failedConversionSource;
    private File conversionOutput;
    private Transformer mediaTransformer;
    private final Runnable conversionProgress=new Runnable(){
        @Override public void run(){
            if(!converting||mediaTransformer==null)return;
            if(conversionOutput!=null&&
               (conversionOutput.length()>1_500_000_000L||
                getCacheDir().getUsableSpace()<64_000_000L)){
                cancelVideoConversion();
                chosenText.setText("Conversión detenida: límite de 1,5 GB o reserva mínima de 64 MB alcanzados. Original conservado.");
                return;
            }
            ProgressHolder progress=new ProgressHolder();
            try{
                int state=mediaTransformer.getProgress(progress);
                if(state==Transformer.PROGRESS_STATE_AVAILABLE)
                    chosenText.setText("Adaptando vídeo para invitados: "+progress.progress+"% · cancelar disponible");
                else chosenText.setText("Adaptando vídeo para invitados · el tiempo depende del códec");
            }catch(RuntimeException ignored){CrashDiagnostics.nonFatal(es.cinemazero.core.RoomDiagnostics.Code.UI_FAILURE);}
            ui.postDelayed(this,650);
        }
    };
    private String localPath;
    private String localTitle;
    private String currentRoomUrl,ownerRoomUrl;

    private boolean isActiveRoom() {
        android.content.SharedPreferences session=SessionVault.preferences(MainActivity.this);
        return "EMITIENDO".equals(session.getString("status","")) &&
            ShareService.isRoomServing(session.getString("token",""));
    }

    /** Before sharing a link or opening Chrome, prove the same LAN URL actually responds. */
    private void withReachableRoom(Runnable verifiedAction){
        updateStatus();
        final int actionEpoch=lanActionEpoch.incrementAndGet();
        final int originTab=currentTab;
        final int originStep=currentSessionStep;
        final String invite=currentRoomUrl;
        final String token=SessionVault.preferences(MainActivity.this).getString("token","");
        if(invite==null||!ShareService.isRoomServing(token)){
            CinemaNotice.makeText(this,"La sala no está conectada. Abre CINEMA ZERO y vuelve a iniciar la sala.",
                Toast.LENGTH_LONG).show();
            return;
        }
        if(isFinishing()||isDestroyed())return;
        try{connectionProbe.execute(()->{
            boolean reachable=false;
            java.net.HttpURLConnection connection=null;
            try{
                connection=(java.net.HttpURLConnection)new java.net.URL(
                    invite.substring(0,invite.indexOf('#'))).openConnection();
                connection.setRequestMethod("HEAD");
                connection.setInstanceFollowRedirects(false);
                connection.setConnectTimeout(1800);
                connection.setReadTimeout(1800);
                connection.setUseCaches(false);
                reachable=connection.getResponseCode()==200;
            }catch(Exception problem){
                android.util.Log.w("CinemaLive","LAN invite health check failed",problem);
            }finally{
                if(connection!=null)connection.disconnect();
            }
            final boolean ready=reachable;
            ui.post(()->{
                if(isFinishing()||isDestroyed()||
                    actionEpoch!=lanActionEpoch.get()||
                    currentTab!=originTab||currentSessionStep!=originStep)return;
                if(ready&&ShareService.isRoomServing(token)&&invite.equals(currentRoomUrl))
                    verifiedAction.run();
                else{
                    updateStatus();
                    CinemaNotice.makeText(this,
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

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        SessionVault.migrate(this);
        CrashDiagnostics.install(getApplicationContext());
        selectedLiveQuality=Math.max(0,Math.min(2,
            getSharedPreferences("live_preferences",MODE_PRIVATE).getInt("quality",1)));
        if(savedInstanceState!=null){
            guidedLivePending=savedInstanceState.getBoolean("guidedLivePending",false);
            selectedLiveMic=savedInstanceState.getBoolean("selectedLiveMic",false);
            selectedLiveInternal=savedInstanceState.getBoolean("selectedLiveInternal",false);
            guidedLiveDeadline=savedInstanceState.getLong("guidedLiveDeadline",0L);
            projectionRequestPending=savedInstanceState.getBoolean("projectionRequestPending",false);
            selectedLiveQuality=Math.max(0,Math.min(2,
                savedInstanceState.getInt("selectedLiveQuality",selectedLiveQuality)));
        }
        // Sharing runs in a foreground service; keeping the display awake wastes battery.
        createUi();
        if(savedInstanceState!=null)restoreDraftState(savedInstanceState);
        if(Build.VERSION.SDK_INT>=33){
            platformBackCallback=this::handleCinemaBack;
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT,platformBackCallback);
        }
        // Do not process ACTION_SEND again on rotation/process restoration:
        // an old video URI may otherwise start a duplicate import.
        if(savedInstanceState==null)acceptSharedYouTube(getIntent());
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 110);
        }
    }

    @Override protected void onSaveInstanceState(Bundle outState){
        outState.putBoolean("guidedLivePending",guidedLivePending);
        outState.putBoolean("selectedLiveMic",selectedLiveMic);
        outState.putBoolean("selectedLiveInternal",selectedLiveInternal);
        if(urlInput!=null)outState.putString("draftUrl",urlInput.getText().toString());
        if(roomNameInput!=null)outState.putString("draftRoomName",roomNameInput.getText().toString());
        if(localPath!=null){
            outState.putString("draftLocalPath",localPath);
            outState.putString("draftLocalTitle",localTitle);
            outState.putBoolean("draftLocalNeedsAdaptation",localMp4NeedsAdaptation);
        }
        outState.putInt("draftSourceMode",sourcePickerMode);
        outState.putLong("guidedLiveDeadline",guidedLiveDeadline);
        outState.putBoolean("projectionRequestPending",projectionRequestPending);
        outState.putInt("selectedLiveQuality",selectedLiveQuality);
        super.onSaveInstanceState(outState);
    }

    /** Keep a selected local film and draft form after rotation without
     * persisting a transient content:// grant or reimporting the same video.
     * Never restore a file outside this application's private cache.
     */
    private void restoreDraftState(Bundle saved){
        String media=saved.getString("draftLocalPath","");
        if(!media.isEmpty()){
            try{
                File candidate=new File(media).getCanonicalFile();
                if(candidate.isFile()&&candidate.getParentFile().equals(
                        getCacheDir().getCanonicalFile())&&
                        candidate.getName().startsWith("cinema-video-")){
                    localPath=candidate.getAbsolutePath();
                    localTitle=saved.getString("draftLocalTitle",candidate.getName());
                    localMp4NeedsAdaptation=saved.getBoolean("draftLocalNeedsAdaptation",false);
                    if(chosenText!=null)chosenText.setText("✓ "+localTitle+" · vídeo preparado");
                }
            }catch(IOException invalid){
                android.util.Log.w("CinemaOwner","Previous local draft unavailable",invalid);
            }
        }
        if(urlInput!=null)urlInput.setText(saved.getString("draftUrl",""));
        if(roomNameInput!=null)roomNameInput.setText(saved.getString("draftRoomName",""));
        showSourcePicker(Math.max(0,Math.min(1,saved.getInt("draftSourceMode",sourcePickerMode))));
        updateSourceMode();
    }
    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        acceptSharedYouTube(intent);
    }
    /** Android Shares and VIEW: bounded import, or direct HTTPS/YouTube media links. */
    private void acceptSharedYouTube(Intent intent) {
        if(intent==null)return;
        final String action=intent.getAction();
        Uri incoming=null;
        if(Intent.ACTION_SEND.equals(action)){
            if("text/plain".equals(intent.getType())){
                String text=intent.getStringExtra(Intent.EXTRA_TEXT);
                String youtube=es.cinemazero.core.YouTubeSource.findSharedUrl(text);
                String candidate=youtube!=null?youtube:findSupportedLink(text);
                if(candidate!=null){
                    urlInput.setText(candidate);
                    chosenText.setText("✓ Enlace recibido desde Compartir · "+
                        FormatSupport.label(FormatSupport.detect(candidate)));
                    showSourcePicker(1);showSession(0);return;
                }
            }
            if(Build.VERSION.SDK_INT>=33)
                incoming=intent.getParcelableExtra(Intent.EXTRA_STREAM,Uri.class);
            else incoming=(Uri)intent.getParcelableExtra(Intent.EXTRA_STREAM);
        }else if(Intent.ACTION_VIEW.equals(action)) {
            incoming=intent.getData();
        }
        if(incoming==null)return;
        final String scheme=incoming.getScheme();
        if("https".equalsIgnoreCase(scheme)){
            String raw=incoming.toString();
            try{
                if(FormatSupport.detect(raw)!=FormatSupport.Kind.UNKNOWN){
                    urlInput.setText(raw);
                    chosenText.setText("✓ Enlace multimedia abierto · "+
                        FormatSupport.label(FormatSupport.detect(raw)));
                    showSourcePicker(1);showSession(0);return;
                }
            }catch(IllegalArgumentException invalid){
                chosenText.setText("Enlace externo rechazado: "+invalid.getMessage());return;
            }
        }else if("content".equalsIgnoreCase(scheme)||"file".equalsIgnoreCase(scheme)){
            showSourcePicker(0);showSession(0);
            importMediaUri(incoming);
            return;
        }
        chosenText.setText("No se reconoce este tipo de contenido. Comparte un archivo local o enlace HTTPS directo.");
    }
    private String findSupportedLink(String message){
        if(message==null||message.length()>6000)return null;
        java.util.regex.Matcher links=java.util.regex.Pattern.compile("https://[^\\s<>]+").matcher(message);
        while(links.find()){
            String candidate=links.group();
            while(candidate.endsWith(".")||candidate.endsWith(",")||candidate.endsWith(")")||
                candidate.endsWith(";")||candidate.endsWith("!"))
                candidate=candidate.substring(0,candidate.length()-1);
            try{
                if(FormatSupport.nativePreviewCandidate(FormatSupport.detect(candidate))){
                    es.cinemazero.core.HlsRelay.validateUri(candidate);
                    return candidate;
                }
            }catch(Exception ignored){CrashDiagnostics.nonFatal(es.cinemazero.core.RoomDiagnostics.Code.UI_FAILURE);}
        }
        return null;
    }

    private int dp(float number) { return Math.round(number * getResources().getDisplayMetrics().density); }
    private TextView text(String content, int size, int color) {
        TextView v = new TextView(this);
        v.setText(content); v.setTextSize(size); v.setTextColor(color);
        v.setPadding(0, dp(5), 0, dp(5));
        return v;
    }
    private Button button(String title) {
        Button b = new Button(this); b.setText(title); b.setAllCaps(false);
        b.setMinWidth(0);b.setMinimumWidth(0);b.setMinHeight(dp(48));b.setMinimumHeight(dp(48));
        b.setGravity(Gravity.CENTER);b.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE);
        return b;
    }

    private android.graphics.drawable.GradientDrawable rounded(int fill, int border, int radius) {
        android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(radius));
        if(border != 0) d.setStroke(dp(1),border);
        return d;
    }
    private TextView kicker(String label) {
        TextView t=text(label,11,CZ_MUTED);
        t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        t.setLetterSpacing(.14f);
        return t;
    }
    private TextView headline(String label,int size) {
        TextView t=text(label,size,CZ_TEXT);
        t.setTypeface(Typeface.create("sans-serif-medium",Typeface.BOLD));
        t.setLineSpacing(dp(2),1.04f);
        return t;
    }
    private void gap(LinearLayout parent, int amount) {
        Space space=new Space(this);
        parent.addView(space,new LinearLayout.LayoutParams(1,dp(amount)));
    }
    private LinearLayout panel(LinearLayout parent) {
        LinearLayout card=new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(20),dp(18),dp(20),dp(20));
        card.setBackground(gradient(new int[]{0xff211731,CZ_SURFACE},16,CZ_BORDER_SOFT));
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,-2);
        params.bottomMargin=dp(14);
        parent.addView(card,params);
        return card;
    }
    private void styleButton(Button b, boolean accent) {
        b.setAllCaps(false);
        b.setTypeface(Typeface.create("sans-serif-medium",Typeface.BOLD));
        b.setTextSize(accent?15:14);
        b.setTextColor(new android.content.res.ColorStateList(
            new int[][]{new int[]{-android.R.attr.state_enabled},new int[]{}},
            new int[]{CZ_MUTED,CZ_TEXT}));
        b.setMinHeight(dp(accent?56:52));
        b.setPadding(dp(14),dp(10),dp(14),dp(10));
        android.graphics.drawable.StateListDrawable background=new android.graphics.drawable.StateListDrawable();
        background.addState(new int[]{-android.R.attr.state_enabled},rounded(CZ_INPUT,CZ_BORDER_SOFT,15));
        background.addState(new int[]{},accent?gradient(new int[]{0xff812EED,0xff5314CB},12,0):
            rounded(CZ_RAISED,CZ_BORDER_SOFT,11));
        b.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x44C896FF),
            background,null));
        b.setElevation(0);
        b.setStateListAnimator(null);
    }
    private void addButton(LinearLayout card,Button b,boolean accent) {
        styleButton(b,accent);
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,-2);
        params.topMargin=dp(8);
        card.addView(b,params);
    }
    private void styleRoomAction(Button b,boolean primary,int height){
        styleButton(b,primary);b.setMinHeight(dp(height));b.setMinimumHeight(dp(height));
        b.setTextSize(primary?15:14);b.setPadding(dp(10),dp(9),dp(10),dp(9));
        android.graphics.drawable.StateListDrawable colors=new android.graphics.drawable.StateListDrawable();
        colors.addState(new int[]{-android.R.attr.state_enabled},rounded(0xff191624,0xff3E344A,14));
        colors.addState(new int[]{},primary?
            gradient(new int[]{0xffCF80FC,0xffA046ED,0xff6815CE},14,0xffC17DFA):
            gradient(new int[]{0xff292337,0xff1A1725},14,0xff41354D));
        b.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x44FFFFFF),colors,null));
    }
    /** Reference-specific vector surface. The check means the create request was
     * accepted (preparing) or completed (active); only an active room exposes its PIN. */
    private final class InviteSeal extends View {
        private final android.graphics.Paint paint=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Path mark=new android.graphics.Path();
        private int state=0;
        InviteSeal(){super(MainActivity.this);}
        void setState(int next){if(state!=next){state=next;invalidate();}}
        @Override protected void onDraw(android.graphics.Canvas canvas){
            super.onDraw(canvas);
            float unit=Math.min(getWidth()/180f,getHeight()/148f);
            if(unit<=0)return;
            canvas.save();canvas.translate(getWidth()/2f,getHeight()/2f);canvas.scale(unit,unit);
            boolean checked=state==1||state==2;
            int bright=state==3?0xffFF9EAF:0xffF0B9FF;
            int middle=state==3?0xffC04A71:0xffB25BFA;
            paint.setStyle(android.graphics.Paint.Style.FILL);
            paint.setShader(new android.graphics.RadialGradient(0,0,73,
                new int[]{0x884A236C,0x553F2263,0x2C4E286F,0x003F2263},
                new float[]{0f,.5f,.82f,1f},android.graphics.Shader.TileMode.CLAMP));
            canvas.drawCircle(0,0,73,paint);
            paint.setShader(null);paint.setStyle(android.graphics.Paint.Style.STROKE);
            paint.setColor(0x424F2B70);paint.setStrokeWidth(.8f);canvas.drawCircle(0,0,72,paint);
            paint.setStyle(android.graphics.Paint.Style.FILL);
            paint.setShader(new android.graphics.RadialGradient(0,0,66,
                new int[]{0x004B286B,0x0A7B34D3,0xB29F40FF,0x4C8C32E7,0x004C246B},
                new float[]{0f,.55f,.70f,.79f,1f},android.graphics.Shader.TileMode.CLAMP));
            canvas.drawCircle(0,0,66,paint);
            paint.setShader(new android.graphics.RadialGradient(-13,-19,74,
                new int[]{0xff57317C,0xff3A1D59,0xff20132F},new float[]{0f,.48f,1f},android.graphics.Shader.TileMode.CLAMP));
            canvas.drawCircle(0,0,46,paint);
            paint.setStyle(android.graphics.Paint.Style.STROKE);paint.setStrokeWidth(1.8f);
            paint.setShader(new android.graphics.LinearGradient(-26,-45,26,45,
                new int[]{bright,middle,bright},null,android.graphics.Shader.TileMode.CLAMP));
            canvas.drawCircle(0,0,46,paint);
            paint.setShader(null);paint.setStrokeCap(android.graphics.Paint.Cap.ROUND);
            paint.setStrokeJoin(android.graphics.Paint.Join.ROUND);
            paint.setColor(bright);paint.setStrokeWidth(8f);
            mark.reset();
            if(checked){mark.moveTo(-15,1);mark.lineTo(-5,12);mark.lineTo(17,-15);canvas.drawPath(mark,paint);}
            else if(state==3){canvas.drawLine(0,-15,0,5,paint);canvas.drawPoint(0,17,paint);}
            else{paint.setStrokeWidth(3.5f);canvas.drawCircle(0,0,15,paint);}
            canvas.restore();
        }
    }
    private void styleInviteAction(Button b,boolean primary,int height,int icon){
        styleRoomAction(b,primary,height);
        b.setTextSize(primary?14:13);b.setGravity(Gravity.CENTER);
        b.setMinHeight(dp(height));b.setMinimumHeight(dp(height));
        b.setPadding(dp(10),dp(7),dp(10),dp(7));
        b.setIncludeFontPadding(false);
        String original=b.getText().toString();
        String label=original.substring(original.indexOf("  ")+2);
        b.setContentDescription(label);
        android.graphics.drawable.Drawable art=getDrawable(icon).mutate();
        art.setBounds(0,0,dp(primary?23:20),dp(primary?23:20));
        art.setTintList(new android.content.res.ColorStateList(
            new int[][]{new int[]{-android.R.attr.state_enabled},new int[]{}},
            new int[]{0xffA99BBB,primary?Color.WHITE:0xffD7C9E7}));
        android.text.SpannableString inline=new android.text.SpannableString("■   "+label);
        inline.setSpan(new android.text.style.ImageSpan(art,android.text.style.DynamicDrawableSpan.ALIGN_CENTER),
            0,1,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        b.setText(inline);
        android.graphics.drawable.StateListDrawable states=new android.graphics.drawable.StateListDrawable();
        states.addState(new int[]{-android.R.attr.state_enabled},gradient(
            primary?new int[]{0xff654080,0xff4B246E}:new int[]{0xff251D31,0xff191521},16,0xff594367));
        states.addState(new int[]{},primary?
            gradient(new int[]{0xffCF81FA,0xffA13BE7,0xff6810C9},16,0xffC57CFA):
            gradient(new int[]{0xff2B2538,0xff1A1625},16,0xff45374F));
        b.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x44FFFFFF),states,null));
        LinearLayout.LayoutParams lp=(LinearLayout.LayoutParams)b.getLayoutParams();
        lp.topMargin=dp(7);b.setLayoutParams(lp);
    }
    private int mixColor(int base,int accent,float weight){
        float a=Math.max(0,Math.min(1,weight)),b=1-a;
        return Color.rgb(Math.round(Color.red(base)*b+Color.red(accent)*a),
            Math.round(Color.green(base)*b+Color.green(accent)*a),
            Math.round(Color.blue(base)*b+Color.blue(accent)*a));
    }
    /** Local vector illustration with color-coded background; no online images. */
    private FrameLayout iconArt(int vector,int accent,int size){
        FrameLayout badge=new FrameLayout(this);
        badge.setBackground(rounded(mixColor(CZ_RAISED,accent,.16f),
            mixColor(CZ_BORDER,accent,.42f),15));
        ImageView image=new ImageView(this);
        image.setImageResource(vector);
        image.setImageTintList(android.content.res.ColorStateList.valueOf(accent));
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        FrameLayout.LayoutParams picture=new FrameLayout.LayoutParams(dp(size-21),dp(size-21),Gravity.CENTER);
        badge.addView(image,picture);
        badge.setContentDescription(null);
        return badge;
    }
    /** One recognizable pictogram, one clear purpose, one touch target. */
    private LinearLayout actionTile(int vector,String title,String description,
                                    int accent,Runnable action){
        LinearLayout tile=new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.TOP);
        tile.setPadding(dp(15),dp(14),dp(13),dp(15));
        tile.setMinimumHeight(dp(148));
        tile.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x44BB69FF),
            gradient(new int[]{mixColor(CZ_SURFACE,accent,.11f),
                CZ_SURFACE},18,mixColor(CZ_BORDER_SOFT,accent,.25f)),null));
        tile.addView(iconArt(vector,accent,49),new LinearLayout.LayoutParams(dp(49),dp(49)));
        gap(tile,9);
        TextView name=headline(title,15);
        name.setPadding(0,0,0,dp(2));
        tile.addView(name);
        TextView sub=text(description,12,CZ_MUTED);
        sub.setMaxLines(3);
        sub.setLineSpacing(0,1.03f);
        tile.addView(sub);
        tile.setClickable(true);tile.setFocusable(true);
        tile.setContentDescription(title+". "+description);
        tile.setOnClickListener(v->action.run());
        return tile;
    }
    private void sectionLead(LinearLayout parent,int art,String overline,
                             String title,String subtitle,int accent){
        LinearLayout row=new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout illustration=iconArt(art,accent,52);
        LinearLayout.LayoutParams artParams=new LinearLayout.LayoutParams(dp(52),dp(52));
        artParams.setMargins(0,0,dp(13),0);
        row.addView(illustration,artParams);
        LinearLayout info=new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        TextView eyebrow=kicker(overline);
        eyebrow.setTextColor(accent);
        info.addView(eyebrow);
        info.addView(headline(title,20));
        row.addView(info,new LinearLayout.LayoutParams(0,-2,1));
        parent.addView(row);
        if(subtitle!=null&&!subtitle.isEmpty()){
            gap(parent,7);
            parent.addView(text(subtitle,13,CZ_MUTED));
        }
        gap(parent,9);
    }
    private void tilePair(LinearLayout parent,LinearLayout first,LinearLayout second){
        LinearLayout row=new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams left=new LinearLayout.LayoutParams(0,-2,1);
        LinearLayout.LayoutParams right=new LinearLayout.LayoutParams(0,-2,1);
        left.setMargins(0,0,dp(6),0);
        right.setMargins(dp(6),0,0,0);
        row.addView(first,left);
        row.addView(second,right);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);
        p.bottomMargin=dp(12);
        parent.addView(row,p);
    }
    private void showOptionsCategory(int category){
        if(optionsPanels==null||optionsHub==null||optionsDetailHost==null)return;
        currentOptionsCategory=category;
        optionsHub.setVisibility(category<0?View.VISIBLE:View.GONE);
        optionsDetailHost.setVisibility(category>=0?View.VISIBLE:View.GONE);
        for(int i=0;i<optionsPanels.length;i++)
            optionsPanels[i].setVisibility(i==category?View.VISIBLE:View.GONE);
        if(navigationScroll!=null)navigationScroll.scrollTo(0,0);
    }


    /** One tab at a time: no more full-app scrolling or destruction of form state. */
    private void showTab(int selected){
        if(navigationPages==null||selected<0||selected>=navigationPages.length)return;
        if(selected!=currentTab)lanActionEpoch.incrementAndGet();
        for(int i=0;i<navigationPages.length;i++){
            navigationPages[i].setVisibility(i==selected?View.VISIBLE:View.GONE);
            if(navigationTabs!=null){
                TextView tab=navigationTabs[i];
                boolean active=i==selected;
                tab.setTextColor(active?CZ_ACCENT:CZ_MUTED);
                android.graphics.drawable.Drawable artwork=tab.getCompoundDrawables()[1];
                if(artwork!=null)artwork.setTint(active?CZ_ACCENT:CZ_MUTED);
                tab.setBackground(new android.graphics.drawable.RippleDrawable(
                    android.content.res.ColorStateList.valueOf(0x33C896FF),
                    rounded(active?0xff241836:Color.TRANSPARENT,0,8),
                    rounded(Color.WHITE,0,8)));
                tab.setSelected(active);
            }
        }
        currentTab=selected;
        if(navigationScroll!=null){navigationScroll.scrollTo(0,0);
            navigationScroll.post(()->{if(currentTab==selected)navigationScroll.scrollTo(0,0);});}
        getSharedPreferences("ui",MODE_PRIVATE).edit().putInt("tab",selected).apply();
    }
    /** A guided flow that preserves actual forms, state and listeners between steps. */
    private void showSessionStep(int step){
        if(sessionSteps==null||step<0||step>=sessionSteps.length)return;
        if(step!=currentSessionStep)lanActionEpoch.incrementAndGet();
        currentSessionStep=step;
        if(sessionIntro!=null)sessionIntro.setVisibility(step==2?View.GONE:View.VISIBLE);
        for(int i=0;i<sessionSteps.length;i++){
            boolean active=i==step;
            sessionSteps[i].setVisibility(active?View.VISIBLE:View.GONE);
            sessionTabs[i].setSelected(active);
            sessionTabs[i].setTextColor(active?CZ_PRIMARY_INK:CZ_MUTED);
            sessionTabs[i].setBackground(active?gradient(new int[]{0xffD18AFC,0xffA74AF1},12,0xffCF96FF):rounded(0xff191528,0,12));
        }
        if(navigationScroll!=null){
            navigationScroll.scrollTo(0,0);
            navigationScroll.post(()->{if(currentTab==1&&currentSessionStep==step)navigationScroll.scrollTo(0,0);});
        }
        getSharedPreferences("ui",MODE_PRIVATE).edit().putInt("sessionStep",step).apply();
    }
    private void showSession(int step){showTab(1);showSessionStep(step);}
    /** Phone owns controls only; never copies the owner's secret into guest links. */
    private void openEcosystem(){
        // The explicit owner tap wins over any delayed browser / share action.
        lanActionEpoch.incrementAndGet();
        if(ownerRoomUrl==null){
            new CinemaDialog.Builder(this)
                .setTitle("Ecosistema CINEMA ZERO")
                .setMessage("¿Este dispositivo va a dirigir una sala o acompañarla?")
                .setItems(new CharSequence[]{"Crear sala como anfitrión",
                    "Unirme como segunda pantalla"},(dialog,choice)->{
                        if(choice==0)showSession(0);
                        else openTabletCompanion();
                    }).show();
            return;
        }
        if(!isActiveRoom()){
            CinemaNotice.makeText(this,"Tu sala no está conectada. Vuelve a Salas y crea o recupera la sala.",
                Toast.LENGTH_LONG).show();
            showSession(2);
            return;
        }
        try{
            // Manage the host ONLY inside Android. Never redirect owner access
            // to Chrome or expose its private credentials to an external app.
            startActivity(new Intent(this,RemoteControlActivity.class)
                // Reuse an already-open controller instead of piling up
                // extra WebRTC/Cast screens after returning from Chrome.
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(RemoteControlActivity.EXTRA_OWNER_INVITE,ownerRoomUrl));
        }catch(RuntimeException launchFailure){
            android.util.Log.e("CinemaOwner","Native owner remote could not start",launchFailure);
            CinemaNotice.makeText(this,"No se pudo abrir el mando. Tu sala sigue en Salas.",
                Toast.LENGTH_LONG).show();
        }
    }
    private void openTabletCompanion(){
        startActivity(new Intent(this,TabletCompanionActivity.class));
    }
    private void shareTabletLink(){
        if(currentRoomUrl==null){
            CinemaNotice.makeText(this,"Inicia la sala antes de invitar una tablet",Toast.LENGTH_LONG).show();
            showSession(0);return;
        }
        // Guest PIN only. Never include the owner's remote-control secret.
        String tablet=currentRoomUrl+"&view=companion";
        Intent send=new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_TEXT,
            "CINEMA ZERO · Segunda pantalla\nConecta la tablet a la misma Wi-Fi y abre:\n"+tablet);
        startActivity(Intent.createChooser(send,"Enviar enlace para tablet"));
    }
    private void openSalaViva(){
        if(ownerRoomUrl==null){
            CinemaNotice.makeText(this,"Crea una sala privada para activar Sala Viva",Toast.LENGTH_SHORT).show();
            showSession(0);return;
        }
        withReachableRoom(()->{
            try{
                startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(ownerRoomUrl+"&view=party")));
            }catch(RuntimeException browserUnavailable){
                CinemaNotice.makeText(this,"No se puede abrir Sala Viva en un navegador de este dispositivo.",
                    Toast.LENGTH_LONG).show();
            }
        });
    }
    /**
     * Screen-first onboarding. When no room exists, prepare a private demo room
     * and then request Android's mandatory MediaProjection consent.
     * The permission token is NEVER cached or reused.
     */
    private void startGuidedScreenShare(){
        if(importing||converting){
            CinemaNotice.makeText(this,"Se está preparando un vídeo. Termina o cancela la importación primero.",
                Toast.LENGTH_LONG).show();
            return;
        }
        String status=SessionVault.preferences(MainActivity.this).getString("status","");
        boolean alreadyLive=SessionVault.preferences(MainActivity.this).getBoolean("live",false);
        if("EMITIENDO".equals(status)&&isActiveRoom()){
            if(alreadyLive){
                showTab(2);
                CinemaNotice.makeText(this,"Ya compartes tu pantalla. Envía la invitación desde Salas.",
                    Toast.LENGTH_LONG).show();
                return;
            }
            beginGuidedLiveConsent();
            return;
        }
        if(ShareService.isPreparingRoom()){
            guidedLivePending=true;
            guidedLiveDeadline=SystemClock.elapsedRealtime()+60000L;
            showSession(2);
            CinemaNotice.makeText(this,"Terminando de preparar tu sala antes de pedir permiso de pantalla…",
                Toast.LENGTH_LONG).show();
            return;
        }
        if(NetAddresses.localAddress()==null){
            new CinemaDialog.Builder(this)
                .warning().setTitle("Conecta los dispositivos")
                .setMessage("Para enseñar tu pantalla, enciende el Wi-Fi o tu punto de acceso. Los otros móviles deben conectarse a la misma red.")
                .setNegativeButton("Ahora no",null)
                .setPositiveButton("Abrir ajustes de Wi-Fi",(d,w)->{
                    try{startActivity(new Intent(android.provider.Settings.ACTION_WIFI_SETTINGS));}
                    catch(Exception unavailable){
                        CinemaNotice.makeText(this,"Abre Wi-Fi desde los ajustes de Android.",Toast.LENGTH_LONG).show();
                    }
                }).show();
            return;
        }
        new CinemaDialog.Builder(this)
            .setTitle("Compartir mi pantalla")
            .setMessage("CINEMA ZERO creará una sala privada automáticamente. Después Android te pedirá permiso para enseñar la pantalla. Comparte el enlace solo con quienes quieras invitar. El sonido de otras apps no se incluye por defecto.")
            .setNegativeButton("Cancelar",null)
            .setPositiveButton("Crear sala y continuar",(dialog,which)->{
                guidedLivePending=true;
                guidedLiveDeadline=SystemClock.elapsedRealtime()+60000L;
                // The foreground service prepares the small internal demo.
                // This avoids losing the room if Android recreates this Activity.
                Intent start=new Intent(this,ShareService.class)
                    .setAction(ShareService.ACTION_START)
                    .putExtra(ShareService.EXTRA_KIND,"demo")
                    .putExtra(ShareService.EXTRA_TITLE,"Pantalla compartida")
                    .putExtra(ShareService.EXTRA_AUTO_TV_DISCOVERY,true);
                try{
                    if(Build.VERSION.SDK_INT>=26)startForegroundService(start);
                    else startService(start);
                    showSession(2);
                }catch(RuntimeException failed){
                    guidedLivePending=false;guidedLiveDeadline=0L;
                    CinemaNotice.makeText(this,"No se pudo preparar la sala: "+failed.getMessage(),
                        Toast.LENGTH_LONG).show();
                }
            }).show();
    }
    private void beginGuidedLiveConsent(){
        guidedLivePending=false;
        guidedLiveDeadline=0L;
        // Preserve the selected resolution when restarting LIVE: never silently
        // downgrade a previous 1080p choice to 720p after leaving/reentering.
        selectedLiveMic=false;
        selectedLiveInternal=false;
        showTab(2);
        CinemaNotice.makeText(this,"Acepta Compartir pantalla en el aviso de Android. Después abre lo que quieres mostrar.",
            Toast.LENGTH_LONG).show();
        requestProjection();
    }
    /** The picker makes only one source visible and marks the selected mode. */
    /** Main path: select a source, validate it and open the room automatically. */
    private void startOneTap(){
        if(importing||converting){
            CinemaNotice.makeText(this,"Termina la preparación actual antes de empezar otra.",Toast.LENGTH_SHORT).show();
            return;
        }
        boolean running=isActiveRoom();
        if(running){
            new CinemaDialog.Builder(this)
                .warning().setTitle("Tu sala sigue activa")
                .setMessage("Puedes continuar con los invitados actuales. Si creas otra sala se cerrará la anterior.")
                .setPositiveButton("Continuar en mi sala",(d,w)->showSession(2))
                .setNeutralButton("Elegir otro vídeo",(d,w)->showOneTapSources())
                .setNegativeButton("Cancelar",null).show();
        }else showOneTapSources();
    }
    private void showOneTapSources(){
        oneTapAutoDiscovery=false;
        new CinemaDialog.Builder(this)
            .sourcePicker().setTitle("¿Qué quieres ver juntos?")
            .setItems(new String[]{"Vídeo guardado en este móvil",
                "Pegar enlace de vídeo o YouTube","Probar con vídeo de ejemplo",
                "Compartir mi pantalla (directo)"},(dialog,which)->{
                if(which==3){startGuidedScreenShare();return;}
                if(which==0){
                    oneTapPending=true;
                    try{chooseVideo();}
                    catch(RuntimeException unavailable){
                        oneTapPending=false;
                        oneTapAutoDiscovery=false;
                        CinemaNotice.makeText(this,"No se pudo abrir el selector de vídeos",Toast.LENGTH_LONG).show();
                    }
                }else if(which==1)showOneTapLink();
                else{
                    oneTapPending=true;
                    loadDemo();
                }
            }).show();
    }
    private void showOneTapLink(){
        EditText link=new EditText(this);
        link.setSingleLine(false);link.setMinLines(2);
        link.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
        link.setText(urlInput.getText().toString().trim());
        link.setHint("https://...mp4, ...m3u8, ...mpd o YouTube");
        int pad=dp(18);link.setPadding(pad,pad,pad,pad);
        new CinemaDialog.Builder(this)
            .setTitle("Pega el enlace")
            .setMessage("La sala comprueba el formato y respeta las restricciones de la plataforma.")
            .setView(link)
            .setNegativeButton("Cancelar",null)
            .setPositiveButton("Crear sala",(dialog,which)->{
                String raw=link.getText().toString().trim();
                boolean valid=false;
                try{
                    valid=raw.startsWith("https://") &&
                        FormatSupport.detect(raw)!=FormatSupport.Kind.UNKNOWN;
                }catch(IllegalArgumentException invalid){}
                if(!valid){
                    CinemaNotice.makeText(this,"Se necesita un enlace HTTPS compatible",Toast.LENGTH_LONG).show();
                    showSession(0);showSourcePicker(1);
                    urlInput.setText(raw);
                    return;
                }
                urlInput.setText(raw);
                showSourcePicker(1);
                oneTapAutoDiscovery=true;
                startRoom();
            }).show();
    }

    /** Visible quick-source cards use the same real import/URL/demo workflows. */
    private void quickSource(int mode){
        if(importing||converting){
            CinemaNotice.makeText(this,"La preparación del vídeo aún está en marcha",Toast.LENGTH_SHORT).show();
            return;
        }
        boolean activeRoom=isActiveRoom();
        if(activeRoom){
            new CinemaDialog.Builder(this).warning().setTitle("Tu sala está activa")
                .setMessage("Elegir otro contenido creará una sala nueva. Los invitados anteriores tendrán que volver a entrar.")
                .setNegativeButton("Cancelar",null)
                .setNeutralButton("Continuar con la sala",(d,w)->showSession(2))
                .setPositiveButton("Nueva sala",(d,w)->launchQuickSource(mode)).show();
        }else launchQuickSource(mode);
    }
    private void launchQuickSource(int mode){
        if(mode==0){
            oneTapPending=true;
            try{chooseVideo();}
            catch(RuntimeException unavailable){
                oneTapPending=false;
                CinemaNotice.makeText(this,"No se puede abrir el selector de archivos",Toast.LENGTH_LONG).show();
            }
        }else if(mode==1)showOneTapLink();
        else{oneTapPending=true;loadDemo();}
    }
    private void addQuickSource(LinearLayout parent,int icon,String name,int mode){
        LinearLayout row=new LinearLayout(this);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setGravity(Gravity.CENTER);
        row.setPadding(dp(3),dp(9),dp(3),dp(8));
        row.setMinimumHeight(dp(84));
        row.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x44C896FF),
            gradient(new int[]{0xff222031,0xff15151F},13,0xff40314F),null));
        ImageView image=new ImageView(this);image.setImageResource(icon);
        image.setImageTintList(android.content.res.ColorStateList.valueOf(CZ_ACCENT));
        row.addView(image,new LinearLayout.LayoutParams(dp(26),dp(26)));
        TextView caption=text(mode==2?name+"\n(offline)":name,11,CZ_TEXT);
        caption.setGravity(Gravity.CENTER);
        row.addView(caption,new LinearLayout.LayoutParams(-1,-2));
        row.setFocusable(true);
        row.setContentDescription(name+". Seleccionar contenido y crear sala.");
        row.setOnClickListener(v->quickSource(mode));
        LinearLayout.LayoutParams cell=new LinearLayout.LayoutParams(0,-1,1);
        if(mode>0)cell.leftMargin=dp(8);
        parent.addView(row,cell);
    }

    private void showSourcePicker(int mode){
        if(sourcePickerPanels==null||mode<0||mode>1)return;
        sourcePickerMode=mode;
        for(int i=0;i<2;i++){
            boolean active=i==mode;
            sourcePickerPanels[i].setVisibility(active?View.VISIBLE:View.GONE);
            sourcePickerTabs[i].setSelected(active);
            sourcePickerTabs[i].setTextColor(active?CZ_PRIMARY_INK:CZ_TEXT);
            sourcePickerTabs[i].setBackground(active?gradient(new int[]{0xffD28AFD,0xffA94DF0},12,0xffC995FA):rounded(0xff211B30,0,12));
            android.graphics.drawable.Drawable icon=sourcePickerTabs[i].getCompoundDrawablesRelative()[0];
            if(icon!=null)icon.setTint(active?CZ_PRIMARY_INK:CZ_TEXT);
        }
        getSharedPreferences("ui",MODE_PRIVATE).edit().putInt("sourceMode",mode).apply();
    }
    /** Reuse the existing widgets: their event listeners and state never get copied. */
    private void moveControl(LinearLayout target,View control){
        android.view.ViewGroup previous=(android.view.ViewGroup)control.getParent();
        if(previous==null)throw new IllegalStateException("Missing control parent");
        android.view.ViewGroup.LayoutParams old=control.getLayoutParams();
        previous.removeView(control);
        LinearLayout.LayoutParams lp=old instanceof LinearLayout.LayoutParams?
            new LinearLayout.LayoutParams((LinearLayout.LayoutParams)old):
            new LinearLayout.LayoutParams(-1,-2);
        if(lp.bottomMargin==0)lp.bottomMargin=dp(8);
        target.addView(control,lp);
    }
    @Override public void onBackPressed(){handleCinemaBack();}
    private void handleCinemaBack(){
        if(currentTab==3&&currentOptionsCategory>=0){showOptionsCategory(-1);return;}
        if(currentTab==1&&currentSessionStep>0){showSessionStep(currentSessionStep-1);return;}
        if(currentTab!=0){showTab(0);return;}
        // Back on Inicio backgrounds the task. Android's root Activity survives
        // reentry without replaying its launch UI or stopping a foreground LIVE.
        if(!moveTaskToBack(false))finish();
    }
    private PopupWindow navigationMenu;
    private void openNavigationMenu(View anchor){
        if(isFinishing()||isDestroyed()||!anchor.isAttachedToWindow())return;
        if(navigationMenu!=null&&navigationMenu.isShowing()){navigationMenu.dismiss();return;}
        LinearLayout menu=new LinearLayout(this);
        menu.setOrientation(LinearLayout.VERTICAL);
        menu.setPadding(dp(8),dp(7),dp(8),dp(9));
        menu.setBackground(gradient(new int[]{0xff211638,0xff14102E,0xff0C0918},18,0xff7650A1));
        ScrollView scroll=new ScrollView(this);
        scroll.setFillViewport(false);scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(menu,new ScrollView.LayoutParams(-1,-2));
        int width=Math.min(dp(320),getResources().getDisplayMetrics().widthPixels-dp(24));
        PopupWindow popup=new PopupWindow(scroll,width,-2,true);
        popup.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        popup.setOutsideTouchable(true);popup.setElevation(dp(14));
        popup.setInputMethodMode(PopupWindow.INPUT_METHOD_NOT_NEEDED);
        popup.setAnimationStyle(R.style.CinemaObsidianDialogAnimation);
        navigationMenu=popup;
        anchor.setSelected(true);
        anchor.setBackground(gradient(new int[]{0xff57347A,0xff2C1A43},28,0));
        popup.setOnDismissListener(()->{if(navigationMenu==popup)navigationMenu=null;
            anchor.setSelected(false);anchor.setBackground(null);});
        addNavigationMenuRow(menu,popup,R.drawable.cz_pro_mark,"Cinema Pro",()->showTab(0));
        LinearLayout productRow=(LinearLayout)menu.getChildAt(menu.getChildCount()-1);
        TextView proBadge=text("PRO",10,CZ_TEXT);proBadge.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        proBadge.setGravity(Gravity.CENTER);proBadge.setPadding(dp(8),dp(4),dp(8),dp(4));
        proBadge.setBackground(gradient(new int[]{0xffC17DFF,0xff8D3BDF},14,0));
        proBadge.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);productRow.addView(proBadge);
        addNavigationMenuRow(menu,popup,R.drawable.cz_art_home,"Inicio",()->showTab(0));
        addNavigationMenuRow(menu,popup,R.drawable.cz_art_room,"Mis salas",()->showTab(1));
        addNavigationMenuRow(menu,popup,R.drawable.cz_art_folder,"Explorar contenido",()->showSession(0));
        addNavigationMenuRow(menu,popup,R.drawable.cz_art_activity,"Actividad",()->showTab(2));
        addNavigationMenuRow(menu,popup,R.drawable.cz_art_privacy,"Configuración",()->{showTab(3);showOptionsCategory(-1);});
        addNavigationMenuRow(menu,popup,R.drawable.cz_art_diagnostics,"Ayuda y soporte",()->new CinemaDialog.Builder(this)
            .setTitle("Ayuda y soporte")
            .setMessage("Para ver juntos: elige un vídeo, crea la sala y comparte el enlace o QR. Los invitados de una sala local deben estar en la misma Wi-Fi. LIVE Share requiere permiso de captura de Android. Puedes consultar los diagnósticos desde Perfil.")
            .setNegativeButton("Cerrar",null).setPositiveButton("Diagnóstico",(dialog,which)->{showTab(3);showOptionsCategory(2);}).show());
        View divider=new View(this);divider.setBackgroundColor(0xff564064);
        LinearLayout.LayoutParams line=new LinearLayout.LayoutParams(-1,dp(1));
        line.setMargins(dp(9),dp(6),dp(9),dp(6));menu.addView(divider,line);
        LinearLayout shortcuts=new LinearLayout(this);
        shortcuts.setOrientation(LinearLayout.VERTICAL);shortcuts.setVisibility(View.GONE);
        addNavigationMenuRow(menu,popup,R.drawable.cz_art_activity,"Accesos rápidos",()->{
            boolean expanded=shortcuts.getVisibility()!=View.VISIBLE;
            shortcuts.setVisibility(expanded?View.VISIBLE:View.GONE);
            sizeNavigationPopup(anchor,menu,popup,width);
            popup.update(width,popup.getHeight());
        },false);
        menu.addView(shortcuts,new LinearLayout.LayoutParams(-1,-2));
        addNavigationMenuRow(shortcuts,popup,R.drawable.cz_art_room,"Mis salas",()->showTab(1));
        addNavigationMenuRow(shortcuts,popup,R.drawable.cz_art_folder,"Elegir contenido",()->showSession(0));
        addNavigationMenuRow(shortcuts,popup,R.drawable.cz_art_live,"Crear o detener sala",()->showSession(1));
        addNavigationMenuRow(shortcuts,popup,R.drawable.cz_art_invite,"Invitar personas",()->showSession(2));
        addNavigationMenuRow(shortcuts,popup,R.drawable.cz_art_activity,"Actividad",()->showTab(2));
        addNavigationMenuRow(shortcuts,popup,R.drawable.cz_art_tv,"Abrir receptor Android TV",()->{
            Intent guest=new Intent(this,TvRoomActivity.class);
            if(currentRoomUrl!=null)guest.setData(Uri.parse(currentRoomUrl));
            startActivity(guest);
        });
        addNavigationMenuRow(shortcuts,popup,R.drawable.cz_art_wifi,"Wi-Fi / punto de acceso",()->{
            try{startActivity(new Intent("android.settings.TETHER_SETTINGS"));}
            catch(Exception e){startActivity(new Intent(Settings.ACTION_WIRELESS_SETTINGS));}
        });
        sizeNavigationPopup(anchor,menu,popup,width);
        popup.showAsDropDown(anchor,dp(-5),dp(3),Gravity.END);
    }
    private void sizeNavigationPopup(View anchor,LinearLayout menu,PopupWindow popup,int width){
        android.graphics.Rect visible=new android.graphics.Rect();
        anchor.getWindowVisibleDisplayFrame(visible);
        int maxHeight=Math.max(dp(96),Math.min(dp(450),visible.height()-dp(112)));
        menu.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));
        popup.setHeight(Math.min(menu.getMeasuredHeight(),maxHeight));
    }
    private void addNavigationMenuRow(LinearLayout parent,PopupWindow popup,int icon,String title,Runnable action){
        addNavigationMenuRow(parent,popup,icon,title,action,true);
    }
    private void addNavigationMenuRow(LinearLayout parent,PopupWindow popup,int icon,String title,Runnable action,boolean dismiss){

        LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12),dp(7),dp(10),dp(7));row.setMinimumHeight(dp(48));
        boolean active=(currentTab==0&&title.equals("Inicio"))||(currentTab==1&&title.equals("Mis salas"))||(currentTab==2&&title.equals("Actividad"))||(currentTab==3&&title.equals("Configuración"));
        row.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x55B174FF),active?gradient(new int[]{0xff7434C0,0xff4A208F},10,0xffA86AEF):rounded(Color.TRANSPARENT,0,10),rounded(Color.WHITE,0,10)));
        row.setSelected(active);
        ImageView image=new ImageView(this);image.setImageResource(icon);
        if(icon!=R.drawable.cz_pro_mark)image.setImageTintList(android.content.res.ColorStateList.valueOf(0xffE4D4F9));
        row.addView(image,new LinearLayout.LayoutParams(dp(22),dp(22)));
        TextView label=text(title,14,CZ_TEXT);label.setPadding(dp(12),0,0,0);
        row.addView(label,new LinearLayout.LayoutParams(0,-2,1));
        row.setContentDescription(title);row.setFocusable(true);row.setClickable(true);
        row.setOnClickListener(v->{if(dismiss)popup.dismiss();action.run();});
        parent.addView(row,new LinearLayout.LayoutParams(-1,-2));
    }
    private android.graphics.drawable.GradientDrawable gradient(int[] colors, int radius, int border) {
        android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TL_BR, colors);
        d.setCornerRadius(dp(radius));
        if (border != 0) d.setStroke(dp(1), border);
        return d;
    }
    private void updateSourceMode() {
        if (sourceMode == null || urlInput == null) return;
        String raw = sourcePickerMode==1?urlInput.getText().toString().trim():"";
        String label;
        if (raw.isEmpty()) label = localPath == null ? "○  ESPERANDO TU VÍDEO" : "●  "+FormatSupport.label(FormatSupport.detect(localPath))+"  ·  ORIGINAL IMPORTADO";
        else {
            try {
                String videoId = es.cinemazero.core.YouTubeSource.parseVideoId(raw);
                if (videoId != null) label = "●  YOUTUBE OFICIAL  ·  INTERNET COMPARTIDO";
                else if (FormatSupport.detect(raw)==FormatSupport.Kind.HLS)
                    label = "●  HLS ADAPTATIVO  ·  SALA COMPARTIDA";
                else if(FormatSupport.detect(raw)==FormatSupport.Kind.DASH)
                    label = "●  DASH VOD SIN DRM  ·  DASH.JS + MEDIA3";
                else if(raw.startsWith("https://"))
                    label = "●  "+FormatSupport.label(FormatSupport.detect(raw))+"  ·  COMPROBAR COMPATIBILIDAD";
                else label = "⚠  INTRODUCE UN ENLACE HTTPS";
            } catch (IllegalArgumentException bad) {
                label = "⚠  REVISA EL ENLACE DE YOUTUBE";
            }
        }
        sourceMode.setText(label);
        sourceMode.setTextColor(label.startsWith("⚠") ? CZ_ERROR : CZ_SUCCESS);
    }
    private void createUi() {
        getWindow().setStatusBarColor(CZ_BG);
        getWindow().setNavigationBarColor(CZ_BG);
        LinearLayout shell=new LinearLayout(this);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setBackgroundColor(CZ_BG);
        // Android 15+ edge-to-edge: keep hero and navigation clear of system bars.
        if(Build.VERSION.SDK_INT>=35){
            shell.setOnApplyWindowInsetsListener((view,insets)->{
                android.graphics.Insets safe=insets.getInsets(WindowInsets.Type.systemBars());
                view.setPadding(0,safe.top,0,safe.bottom);
                return insets;
            });
        }
        setContentView(shell);
        navigationScroll=new ScrollView(this);
        navigationScroll.setFillViewport(true);
        navigationScroll.setVerticalScrollBarEnabled(false);
        FrameLayout centered=new FrameLayout(this),deck=new FrameLayout(this);
        navigationPages=new LinearLayout[4];
        for(int i=0;i<navigationPages.length;i++){
            LinearLayout page=new LinearLayout(this);
            page.setOrientation(LinearLayout.VERTICAL);
            page.setPadding(dp(16),dp(15),dp(16),dp(26));
            page.setVisibility(View.GONE);
            deck.addView(page,new FrameLayout.LayoutParams(-1,-2));
            navigationPages[i]=page;
        }
        LinearLayout body=navigationPages[0],sessionPage=navigationPages[1],
            livePage=navigationPages[2],optionsPage=navigationPages[3];
        // The content and room views are staged before they are attached to the workflow.
        LinearLayout libraryPage=new LinearLayout(this),roomPage=new LinearLayout(this);
        libraryPage.setOrientation(LinearLayout.VERTICAL);
        roomPage.setOrientation(LinearLayout.VERTICAL);
        FrameLayout.LayoutParams contentWidth=new FrameLayout.LayoutParams(
            getResources().getConfiguration().screenWidthDp>=900?dp(860):-1,-2,
            Gravity.TOP|Gravity.CENTER_HORIZONTAL);
        centered.addView(deck,contentWidth);
        navigationScroll.addView(centered);
        shell.addView(navigationScroll,new LinearLayout.LayoutParams(-1,0,1));

        // Brand chrome: violet play mark + wordmark + compact crown/menu.
        LinearLayout header=new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(18),dp(8),dp(12),dp(5));
        header.setBackgroundColor(CZ_BG);
        ImageView brandMark=new ImageView(this);
        brandMark.setImageResource(R.drawable.cz_pro_mark);
        header.addView(brandMark,new LinearLayout.LayoutParams(dp(34),dp(34)));
        TextView brand=headline("CINEMA PRO",18);
        android.text.SpannableString wordmark=new android.text.SpannableString("CINEMA PRO");
        wordmark.setSpan(new android.text.style.ForegroundColorSpan(CZ_ACCENT),7,10,
            android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        wordmark.setSpan(new android.text.style.StyleSpan(Typeface.BOLD_ITALIC),7,10,
            android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        brand.setText(wordmark);
        brand.setSingleLine(true);
        brand.setEllipsize(android.text.TextUtils.TruncateAt.END);
        LinearLayout.LayoutParams wordmarkParams=new LinearLayout.LayoutParams(0,-2,1);
        wordmarkParams.leftMargin=dp(8);header.addView(brand,wordmarkParams);
        headerStatus=text("○",10,CZ_SUCCESS);
        headerStatus.setGravity(Gravity.CENTER);
        headerStatus.setPadding(dp(9),dp(5),dp(9),dp(5));
        headerStatus.setBackground(rounded(0xff15291F,0,11));
        headerStatus.setVisibility(View.GONE);
        header.addView(headerStatus);
        TextView menuButton=headline("⋯",26);
        menuButton.setTextColor(CZ_TEXT);
        menuButton.setMinWidth(dp(48));menuButton.setMinHeight(dp(48));
        menuButton.setGravity(Gravity.CENTER);
        menuButton.setFocusable(true);
        menuButton.setContentDescription("Abrir menú de CINEMA PRO");
        menuButton.setOnClickListener(v->openNavigationMenu(menuButton));
        header.addView(menuButton);
        shell.addView(header,0,new LinearLayout.LayoutParams(-1,-2));

        LinearLayout feature=new LinearLayout(this);
        feature.setOrientation(LinearLayout.VERTICAL);
        feature.setPadding(0,0,0,dp(6));
        // Reference home tabs route to real existing actions; no fictional catalog.
        LinearLayout quickNav=new LinearLayout(this);
        quickNav.setGravity(Gravity.CENTER_VERTICAL);
        String[] homeLabels={"Inicio","Explorar","Salas","Mi lista"};
        int[] homeIcons={R.drawable.cz_art_home,R.drawable.cz_art_folder,R.drawable.cz_art_room,R.drawable.cz_art_queue};
        Runnable[] homeRoutes={()->showTab(0),()->showOneTapSources(),()->showSession(0),()->{
            if(isActiveRoom())openSalaViva();else showSession(0);
        }};
        for(int i=0;i<homeLabels.length;i++){
            final Runnable route=homeRoutes[i];
            TextView navItem=text(homeLabels[i],11,i==0?CZ_TEXT:CZ_MUTED);
            navItem.setGravity(Gravity.CENTER);navItem.setMinHeight(dp(52));navItem.setFocusable(true);
            android.graphics.drawable.Drawable art=getDrawable(homeIcons[i]).mutate();
            art.setTint(i==0?CZ_TEXT:CZ_MUTED);art.setBounds(0,0,dp(20),dp(20));
            navItem.setCompoundDrawables(null,art,null,null);navItem.setCompoundDrawablePadding(dp(4));
            navItem.setBackground(new android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(0x44C896FF),
                i==0?gradient(new int[]{0xff65338E,0xff27183F},13,0xff9564C5):rounded(0xff171321,0xff31273C,13),null));
            navItem.setOnClickListener(v->route.run());
            LinearLayout.LayoutParams navLayout=new LinearLayout.LayoutParams(0,-2,1);
            if(i>0)navLayout.leftMargin=dp(5);quickNav.addView(navItem,navLayout);
        }
        feature.addView(quickNav,new LinearLayout.LayoutParams(-1,-2));gap(feature,10);
        ImageView scenery=new ImageView(this);
        scenery.setImageResource(R.drawable.cz_pro_home);
        scenery.setScaleType(ImageView.ScaleType.CENTER_CROP);
        scenery.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        int heroHeight=Math.min(240,Math.max(130,(getResources().getConfiguration().screenWidthDp-32)/2));
        FrameLayout hero=new FrameLayout(this);
        hero.setClipToOutline(true);hero.setBackground(rounded(CZ_BG,0,14));
        hero.addView(scenery,new FrameLayout.LayoutParams(-1,-1));
        View fade=new View(this);
        fade.setBackground(new android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{0x000C0918,0x160C0918,0xdd0C0918,0xff0C0918}));
        hero.addView(fade,new FrameLayout.LayoutParams(-1,-1));
        LinearLayout heroCopy=new LinearLayout(this);
        heroCopy.setOrientation(LinearLayout.VERTICAL);heroCopy.setPadding(dp(4),0,dp(4),dp(6));
        FrameLayout.LayoutParams heroCopyParams=new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM);
        hero.addView(heroCopy,heroCopyParams);
        int copyHeight=Math.max(heroHeight+20,Math.min(245,(getResources().getConfiguration().screenWidthDp-32)*5/9));
        feature.addView(hero,new LinearLayout.LayoutParams(-1,dp(copyHeight)));
        TextView heroTitle=headline("Bienvenido a\nCinema Pro",30);
        android.text.SpannableString heroWordmark=new android.text.SpannableString("Bienvenido a\nCinema Pro");
        heroWordmark.setSpan(new android.text.style.ForegroundColorSpan(0xffD38BFF),13,23,
            android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        heroTitle.setText(heroWordmark);
        heroTitle.setLetterSpacing(-.03f);
        if(Build.VERSION.SDK_INT>=28)heroTitle.setAccessibilityHeading(true);
        heroCopy.addView(heroTitle);
        TextView heroSubtitle=text("Reproduce, comparte y disfruta\ndel mejor contenido, juntos.",14,CZ_TEXT);
        heroSubtitle.setLineSpacing(dp(2),1.06f);
        heroCopy.addView(heroSubtitle);
        // Actual playback continues from the owner engine, not demo progress bars.
        homeContinueCard=new LinearLayout(this);homeContinueCard.setOrientation(LinearLayout.VERTICAL);
        homeContinueCard.setPadding(dp(12),dp(10),dp(12),dp(12));
        homeContinueCard.setBackground(gradient(new int[]{0xff271A3C,0xff16111F},16,0xff573B74));
        homeContinueCard.setVisibility(View.GONE);
        homeContinueCard.addView(headline("Continuar viendo",16));
        homeContinueTitle=headline("Mi sala",15);homeContinueCard.addView(homeContinueTitle);
        homeContinueState=text("Sala privada",12,CZ_MUTED);homeContinueCard.addView(homeContinueState);
        Button resumeRoom=button("▶  Continuar reproducción");
        addButton(homeContinueCard,resumeRoom,true);styleRoomAction(resumeRoom,true,48);
        resumeRoom.setOnClickListener(v->openEcosystem());
        gap(feature,10);feature.addView(homeContinueCard,new LinearLayout.LayoutParams(-1,-2));
        gap(feature,4);
        Button watchTogether=button("▶  Ver juntos");
        homePrimaryButton=watchTogether;
        watchTogether.setContentDescription("Ver juntos. Elegir vídeo y crear sala automáticamente.");
        addButton(feature,watchTogether,true);
        watchTogether.setMinHeight(dp(54));
        watchTogether.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x44FFFFFF),
            gradient(new int[]{0xffC16BFF,0xff8D26DF,0xff6823C4},16,0xffBD75FF),null));
        watchTogether.setOnClickListener(v->startOneTap());
        gap(feature,10);
        LinearLayout homeSocial=panel(feature);homeSocial.setPadding(dp(13),dp(10),dp(13),dp(12));
        homeSocial.setBackground(gradient(new int[]{0xff261937,0xff171221},17,0xff5B3D7E));
        sectionLead(homeSocial,R.drawable.cz_art_room,"SALA PRIVADA","Ver juntos",
            "Crea una sala o entra con una invitación.",CZ_ACCENT);
        LinearLayout homeSocialRow=new LinearLayout(this);
        Button createFromHome=button("+  Crear sala"),joinFromHome=button("▦  Unirse a sala");
        styleRoomAction(createFromHome,true,48);styleRoomAction(joinFromHome,false,48);
        LinearLayout.LayoutParams createCell=new LinearLayout.LayoutParams(0,-2,1);
        createCell.rightMargin=dp(5);homeSocialRow.addView(createFromHome,createCell);
        LinearLayout.LayoutParams joinCell=new LinearLayout.LayoutParams(0,-2,1);
        joinCell.leftMargin=dp(5);homeSocialRow.addView(joinFromHome,joinCell);
        homeSocial.addView(homeSocialRow);
        createFromHome.setOnClickListener(v->showSession(0));
        joinFromHome.setOnClickListener(v->startActivity(new Intent(this,TvRoomActivity.class)));
        beginnerHelp=text("",13,CZ_MUTED);
        beginnerHelp.setVisibility(View.GONE);
        feature.addView(beginnerHelp);
        gap(feature,8);
        TextView sourceHeading=headline("Reproducción rápida",16);
        if(Build.VERSION.SDK_INT>=28)sourceHeading.setAccessibilityHeading(true);
        feature.addView(sourceHeading);
        gap(feature,6);
        LinearLayout sources=new LinearLayout(this);
        addQuickSource(sources,R.drawable.cz_art_folder,"Vídeo local",0);
        addQuickSource(sources,R.drawable.cz_art_link,"Enlace",1);
        addQuickSource(sources,R.drawable.cz_art_demo,"Demostración",2);
        feature.addView(sources,new LinearLayout.LayoutParams(-1,-2));
        gap(feature,6);
        Button shareMyScreen=button("▣   LIVE Share\n      Comparte tu pantalla en vivo");
        addButton(feature,shareMyScreen,false);
        shareMyScreen.setGravity(Gravity.CENTER_VERTICAL|Gravity.START);
        shareMyScreen.setContentDescription("LIVE Share. Compartir pantalla. Crea la sala y solicita permiso de Android.");
        shareMyScreen.setOnClickListener(v->startGuidedScreenShare());
        LinearLayout.LayoutParams featuredParams=new LinearLayout.LayoutParams(-1,-2);
        featuredParams.bottomMargin=dp(12);
        body.addView(feature,featuredParams);

        LinearLayout content=panel(libraryPage);
        content.setPadding(dp(14),dp(12),dp(14),dp(16));
        content.setBackground(gradient(new int[]{0xff1A142B,0xff12101F},20,0xff35264B));
        ImageView roomArt=new ImageView(this);
        roomArt.setScaleType(ImageView.ScaleType.FIT_CENTER);
        roomArt.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        try(InputStream artwork=getAssets().open("cinema-room-reference.jpg.base64")){
            ByteArrayOutputStream buffer=new ByteArrayOutputStream();
            byte[] bytes=new byte[4096];int read;
            while((read=artwork.read(bytes))!=-1)buffer.write(bytes,0,read);
            byte[] jpeg=android.util.Base64.decode(buffer.toByteArray(),android.util.Base64.DEFAULT);
            Bitmap image=android.graphics.BitmapFactory.decodeByteArray(jpeg,0,jpeg.length);
            if(image==null)roomArt.setImageResource(R.drawable.cz_pro_mark);
            else roomArt.setImageBitmap(image);
        }catch(Exception unavailable){roomArt.setImageResource(R.drawable.cz_pro_mark);}
        content.addView(roomArt,new LinearLayout.LayoutParams(-1,dp(100)));
        TextView roomQuestion=headline("¿Qué vamos a ver?",23);
        roomQuestion.setGravity(Gravity.CENTER);
        roomQuestion.setPadding(0,dp(3),0,dp(12));
        content.addView(roomQuestion);
        chosenText=text("Sin contenido seleccionado",12,CZ_MUTED);
        chosenText.setPadding(dp(12),dp(11),dp(12),dp(11));
        chosenText.setBackground(rounded(0xff221E34,0xff403351,12));
        android.graphics.drawable.Drawable fileIndicator=getDrawable(R.drawable.cz_art_movie).mutate();
        fileIndicator.setTint(CZ_MUTED);fileIndicator.setBounds(0,0,dp(20),dp(20));
        chosenText.setCompoundDrawablesRelative(fileIndicator,null,null,null);chosenText.setCompoundDrawablePadding(dp(9));
        content.addView(chosenText);
        browseButton=button("Importa un vídeo\nDesde tu dispositivo");
        addButton(content,browseButton,false);
        browseButton.setOnClickListener(v->chooseVideo());
        cancelImportButton=button("■  Cancelar importación");
        addButton(content,cancelImportButton,false);
        setImportCancelVisible(false);
        cancelImportButton.setOnClickListener(v->{
            if(converting){
                cancelVideoConversion();
            }else{
                cancelImport=true;
                chosenText.setText("Cancelación solicitada. Se eliminará la copia temporal.");
            }
        });
        Button preview=button("▶  VISTA PREVIA PRO · Media3");
        addButton(content,preview,true);
        preview.setOnClickListener(v->openNativePreview());
        convertButton=button("⇄  Crear MP4 compatible (H.264 + AAC)");
        addButton(content,convertButton,false);
        convertButton.setOnClickListener(v->convertLocalVideo(false));
        TextView compatibilityInfo=text("Para MKV/TS, Media3 puede adaptar el vídeo si tu dispositivo lo permite. La copia original se conserva.",12,CZ_MUTED);
        content.addView(compatibilityInfo);
        Button demo=button("▶  Probar vídeo de demostración");
        addButton(content,demo,false);
        demo.setOnClickListener(v->loadDemo());
        TextView onlineLabel=kicker("ENLACE ONLINE");
        content.addView(onlineLabel);
        urlInput=new EditText(this);
        urlInput.setTextSize(14);
        urlInput.setTextColor(CZ_TEXT);
        urlInput.setHintTextColor(CZ_MUTED);
        urlInput.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
        urlInput.setSingleLine(false);
        urlInput.setMinLines(2);urlInput.setMaxLines(4);
        urlInput.setPadding(dp(15),dp(14),dp(15),dp(14));
        urlInput.setBackground(rounded(CZ_INPUT,CZ_BORDER,13));
        urlInput.setHint("https://youtube.com/watch?v=...\nhttps://ejemplo.com/master.m3u8");
        urlInput.setText(getSharedPreferences("form",MODE_PRIVATE).getString("url",""));
        LinearLayout.LayoutParams input=new LinearLayout.LayoutParams(-1,-2);
        input.topMargin=dp(9);
        content.addView(urlInput,input);
        sourceMode=kicker("○  ESPERANDO TU VÍDEO");
        sourceMode.setTextSize(11);
        sourceMode.setLetterSpacing(.05f);
        sourceMode.setPadding(dp(11),dp(12),dp(11),dp(12));
        sourceMode.setBackground(rounded(CZ_SURFACE,CZ_BORDER,11));
        LinearLayout.LayoutParams detection=new LinearLayout.LayoutParams(-1,-2);
        detection.topMargin=dp(11);
        content.addView(sourceMode,detection);
        updateSourceMode();
        urlInput.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s,int start,int count,int after) {}
            @Override public void onTextChanged(CharSequence s,int start,int before,int count) { updateSourceMode(); }
            @Override public void afterTextChanged(android.text.Editable e) {}
        });
        Button ytExample=button("▶  Cargar ejemplo oficial de YouTube");
        addButton(content,ytExample,false);
        ytExample.setOnClickListener(v -> {
            urlInput.setText("https://www.youtube.com/watch?v=M7lc1UVf-VE");
            showSourcePicker(1);
            chosenText.setText("✓ Ejemplo oficial preparado.");
            updateSourceMode();
        });
        // Secondary media tools live behind a disclosure, not in the main flow.
        Button toolsToggle=button("⚙  Más herramientas de contenido");
        addButton(content,toolsToggle,false);
        LinearLayout toolsDrawer=new LinearLayout(this);
        toolsDrawer.setOrientation(LinearLayout.VERTICAL);
        toolsDrawer.setVisibility(View.GONE);
        toolsDrawer.setPadding(dp(9),dp(5),dp(9),dp(10));
        toolsDrawer.setBackground(rounded(CZ_RAISED,CZ_BORDER,13));
        for(Button action:new Button[]{preview,convertButton,demo,ytExample}){
            ((android.view.ViewGroup)action.getParent()).removeView(action);
            addButton(toolsDrawer,action,false);
        }
        content.addView(toolsDrawer);
        toolsToggle.setOnClickListener(v->{
            boolean open=toolsDrawer.getVisibility()!=View.VISIBLE;
            toolsDrawer.setVisibility(open?View.VISIBLE:View.GONE);
            toolsToggle.setText(open?"Ocultar herramientas  ⌃":"Más herramientas  ⌄");
        });
        TextView sourceNote=text("YouTube utiliza su reproductor oficial. Los archivos originales nunca se modifican.",12,CZ_MUTED);
        toolsDrawer.addView(sourceNote);
        // One choice at a time: long link forms no longer sit under local import controls.
        LinearLayout sourceSwitch=new LinearLayout(this);
        sourceSwitch.setOrientation(LinearLayout.HORIZONTAL);
        sourceSwitch.setPadding(dp(4),dp(4),dp(4),dp(4));
        sourceSwitch.setBackground(rounded(CZ_HEADER,CZ_BORDER_SOFT,13));
        sourcePickerPanels=new LinearLayout[2];
        sourcePickerTabs=new TextView[2];
        String[] sourceLabels={"Archivo","Enlace"};
        for(int i=0;i<2;i++){
            final int choice=i;
            TextView tab=text(sourceLabels[i],14,CZ_TEXT);
            android.graphics.drawable.Drawable sourceIcon=getDrawable(i==0?R.drawable.cz_art_folder:R.drawable.cz_art_link).mutate();
            sourceIcon.setBounds(0,0,dp(19),dp(19));sourceIcon.setTint(CZ_TEXT);
            tab.setCompoundDrawablesRelative(sourceIcon,null,null,null);tab.setCompoundDrawablePadding(dp(6));
            tab.setPadding(dp(12),0,dp(10),0);
            tab.setGravity(Gravity.CENTER);
            tab.setMinHeight(dp(48));tab.setClickable(true);tab.setFocusable(true);
            tab.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(49),1);
            p.setMargins(dp(2),0,dp(2),0);
            sourceSwitch.addView(tab,p);
            sourcePickerTabs[i]=tab;
            tab.setOnClickListener(v->showSourcePicker(choice));
            sourcePickerPanels[i]=new LinearLayout(this);
            sourcePickerPanels[i].setOrientation(LinearLayout.VERTICAL);
        }
        content.addView(sourceSwitch,2);
        content.addView(sourcePickerPanels[0],3);
        content.addView(sourcePickerPanels[1],4);
        moveControl(sourcePickerPanels[0],browseButton);
        moveControl(sourcePickerPanels[0],chosenText);
        // Cancellation stays reachable even if the user switches source tabs mid-import.
        content.removeView(cancelImportButton);
        content.addView(cancelImportButton,5,new LinearLayout.LayoutParams(-1,-2));
        moveControl(toolsDrawer,compatibilityInfo);
        for(View view:new View[]{onlineLabel,urlInput,sourceMode})
            moveControl(sourcePickerPanels[1],view);
        // The original import Button and its click listener remain the only import entry.
        android.graphics.drawable.GradientDrawable uploadSurface=rounded(0xff171326,0,14);
        uploadSurface.setStroke(dp(1),0xff9369BD,dp(5),dp(4));
        android.graphics.drawable.StateListDrawable uploadStates=new android.graphics.drawable.StateListDrawable();
        uploadStates.addState(new int[]{-android.R.attr.state_enabled},rounded(0xff1E192E,0xff403351,14));
        uploadStates.addState(new int[]{},uploadSurface);
        browseButton.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x44C896FF),uploadStates,rounded(Color.WHITE,0,14)));
        browseButton.setMinHeight(dp(112));browseButton.setMinimumHeight(dp(112));
        browseButton.setPadding(dp(10),dp(13),dp(10),dp(12));browseButton.setGravity(Gravity.CENTER);
        browseButton.setTextSize(16);browseButton.setLineSpacing(dp(3),1f);
        android.text.SpannableString uploadCopy=new android.text.SpannableString("Importa un vídeo\nDesde tu dispositivo");
        uploadCopy.setSpan(new android.text.style.RelativeSizeSpan(.80f),17,uploadCopy.length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        uploadCopy.setSpan(new android.text.style.ForegroundColorSpan(CZ_MUTED),17,uploadCopy.length(),android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        browseButton.setText(uploadCopy);
        android.graphics.drawable.Drawable cloud=getDrawable(R.drawable.cz_room_upload).mutate();
        cloud.setBounds(0,0,dp(38),dp(38));browseButton.setCompoundDrawables(null,cloud,null,null);
        browseButton.setCompoundDrawablePadding(dp(5));
        browseButton.setContentDescription("Importa un vídeo desde tu dispositivo");
        toolsToggle.setText("Más herramientas  ⌄");toolsToggle.setTextSize(12);
        toolsToggle.setMinHeight(dp(40));toolsToggle.setMinimumHeight(dp(40));
        showSourcePicker(getSharedPreferences("ui",MODE_PRIVATE).getInt("sourceMode",
            urlInput.getText().length()>0?1:0));

        LinearLayout net=panel(optionsPage);
        sectionLead(net,R.drawable.cz_art_wifi,"CONEXIÓN LOCAL",
            "Wi-Fi y punto de acceso","Conecta tus dispositivos a la misma red para compartir.",CZ_ACCENT);
        Button hotspot=button("⌁  Abrir ajustes de punto de acceso");
        addButton(net,hotspot,false);
        hotspot.setOnClickListener(v->{
            try{startActivity(new Intent("android.settings.TETHER_SETTINGS"));}
            catch(Exception e){startActivity(new Intent(Settings.ACTION_WIRELESS_SETTINGS));}
        });
        net.addView(text("MP4/HLS: solo el anfitrión necesita Internet. YouTube: el invitado debe poder acceder a YouTube mediante el hotspot del anfitrión. No sirve una Wi-Fi sin salida exterior.",12,CZ_MUTED));
        Button tvMode=button("▣  Abrir receptor para tablet o TV");
        addButton(net,tvMode,false);
        tvMode.setOnClickListener(v->{
            Intent guest=new Intent(this,TvRoomActivity.class);
            if(currentRoomUrl!=null)guest.setData(Uri.parse(currentRoomUrl));
            startActivity(guest);
        });
        tvDiscoveryButton=button("📺 Hacer visible esta sala para Android TV (5 min)");
        addButton(net,tvDiscoveryButton,false);
        tvDiscoveryButton.setOnClickListener(v->{
            String state=SessionVault.preferences(MainActivity.this).getString("status","");
            if(!isActiveRoom()){
                CinemaNotice.makeText(this,"Primero inicia tu sala.",Toast.LENGTH_LONG).show();return;
            }
            long expires=SessionVault.preferences(MainActivity.this).getLong("tvDiscoverUntil",0);
            boolean enable=expires<=System.currentTimeMillis();
            Intent action=new Intent(this,ShareService.class)
                .setAction(ShareService.ACTION_TV_DISCOVERY)
                .putExtra(ShareService.EXTRA_TV_VISIBLE,enable);
            startService(action);
            CinemaNotice.makeText(this,enable?
                "Tu sala será visible en esta Wi-Fi durante cinco minutos. El PIN sigue siendo necesario.":
                "Anuncio de TV desactivado.",Toast.LENGTH_LONG).show();
        });
        TextView tvPrivacy=text("La detección por TV solo se activa durante cinco minutos y nunca publica el PIN. El QR funciona aunque no actives la búsqueda.",12,CZ_MUTED);
        net.addView(tvPrivacy);

        LinearLayout live=panel(roomPage);
        live.setPadding(dp(18),dp(14),dp(18),dp(15));
        live.setBackground(gradient(new int[]{0xff1B1727,0xff12101D},20,0xff393044));
        LinearLayout createHeading=new LinearLayout(this);
        createHeading.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout createArt=iconArt(R.drawable.cz_art_room,0xffD088FA,58);
        createArt.setBackground(gradient(new int[]{0xff49305E,0xff271A3D},16,0xff9E65C9));
        LinearLayout.LayoutParams createArtLayout=new LinearLayout.LayoutParams(dp(58),dp(58));
        createArtLayout.rightMargin=dp(14);createHeading.addView(createArt,createArtLayout);
        LinearLayout createLabels=new LinearLayout(this);createLabels.setOrientation(LinearLayout.VERTICAL);
        TextView createEyebrow=kicker("PASO 2 · CREAR SALA");
        createEyebrow.setTextColor(0xffE4A2FF);createEyebrow.setPadding(0,0,0,dp(4));
        createLabels.addView(createEyebrow);
        TextView createTitle=headline("Ponle nombre\na tu sala",22);createTitle.setPadding(0,0,0,0);
        createLabels.addView(createTitle);
        createHeading.addView(createLabels,new LinearLayout.LayoutParams(0,-2,1));
        live.addView(createHeading);
        gap(live,10);
        TextView createDescription=text("Comparte tu vídeo en una sala privada.",14,CZ_MUTED);
        createDescription.setPadding(0,0,0,dp(12));live.addView(createDescription);
        TextView roomNameLabel=kicker("NOMBRE DE TU SALA");roomNameLabel.setPadding(0,0,0,dp(4));
        live.addView(roomNameLabel);
        roomNameInput=new EditText(this);
        roomNameInput.setSingleLine(true);
        roomNameInput.setTextSize(15);
        roomNameInput.setTextColor(CZ_TEXT);
        roomNameInput.setHintTextColor(CZ_MUTED);
        roomNameInput.setHint("Ejemplo: Cine de casa");
        roomNameInput.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(48)});
        roomNameInput.setText(getSharedPreferences("form",MODE_PRIVATE).getString("roomName","Mi cine"));
        roomNameInput.setBackground(gradient(new int[]{0xff201835,0xff161129},12,0xff523971));
        roomNameInput.setPadding(dp(14),dp(13),dp(14),dp(13));
        LinearLayout.LayoutParams roomNameLayout=new LinearLayout.LayoutParams(-1,-2);
        roomNameLayout.topMargin=dp(5);
        roomNameLayout.bottomMargin=dp(12);
        live.addView(roomNameInput,roomNameLayout);
        TextView privacyTitle=kicker("PRIVACIDAD");live.addView(privacyTitle);
        LinearLayout privateCard=new LinearLayout(this);privateCard.setGravity(Gravity.CENTER_VERTICAL);
        privateCard.setPadding(dp(12),dp(9),dp(12),dp(9));
        privateCard.setBackground(gradient(new int[]{0xff211836,0xff161129},12,0xff725095));
        privateCard.addView(iconArt(R.drawable.cz_art_privacy,CZ_ACCENT,42),new LinearLayout.LayoutParams(dp(42),dp(42)));
        LinearLayout privateCopy=new LinearLayout(this);privateCopy.setOrientation(LinearLayout.VERTICAL);privateCopy.setPadding(dp(10),0,0,0);
        privateCopy.addView(headline("Privada",15));privateCopy.addView(text("Solo con invitación y PIN",12,CZ_MUTED));
        privateCard.addView(privateCopy,new LinearLayout.LayoutParams(0,-2,1));live.addView(privateCard);
        gap(live,5);
        Button advancedRoom=button("Opciones avanzadas  ›");addButton(live,advancedRoom,false);styleRoomAction(advancedRoom,false,44);
        advancedRoom.setOnClickListener(v->{showTab(3);showOptionsCategory(3);});
        Button start=button("▶  Crear sala");
        addButton(live,start,true);createRoomAction=start;styleRoomAction(start,true,50);
        start.setOnClickListener(v->startRoom());
        Button stop=button("■  Cerrar sala definitivamente");
        addButton(live,stop,false);closeRoomAction=stop;styleRoomAction(stop,false,48);
        stop.setOnClickListener(v->new CinemaDialog.Builder(this)
            .destructive().setTitle("¿Cerrar toda la sala?")
            .setMessage("Esto desconecta a todos los invitados y desactiva LIVE SHARE. Para dejar de compartir solamente tu pantalla usa Detener LIVE en Compartir.")
            .setNegativeButton("Cancelar",null)
            .setPositiveButton("Cerrar sala",(dialog,which)->
                startService(new Intent(this,ShareService.class)
                    .setAction(ShareService.ACTION_STOP)))
            .show());
        gap(live,12);
        statusText=text("●  Estado: Detenido",13,CZ_SUCCESS);
        statusText.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
        statusText.setPadding(dp(14),dp(10),dp(14),dp(10));
        statusText.setBackground(rounded(0xff171321,0xff50435F,12));
        live.addView(statusText);
        gap(live,8);
        linkText=text("Cuando inicies la sala, aquí aparecerá tu enlace privado.",13,CZ_TEXT);
        linkText.setTextIsSelectable(true);
        linkText.setPadding(dp(14),dp(11),dp(14),dp(11));
        linkText.setBackground(rounded(CZ_INPUT,CZ_BORDER_SOFT,12));
        live.addView(linkText);
        joinCodeText=text("CÓDIGO PRIVADO: —",14,CZ_TEXT);
        joinCodeText.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        joinCodeText.setLetterSpacing(.09f);
        joinCodeText.setPadding(dp(14),dp(12),dp(14),dp(12));
        joinCodeText.setBackground(rounded(CZ_RAISED,CZ_BORDER,12));
        LinearLayout.LayoutParams codeParams=new LinearLayout.LayoutParams(-1,-2);
        codeParams.topMargin=dp(9);
        live.addView(joinCodeText,codeParams);
        TextView qrNotice=text("El QR incluye el código privado. Los invitados no podrán controlar la sala sin autorización.",12,CZ_MUTED);
        live.addView(qrNotice);
        qrView=new ImageView(this);
        qrView.setVisibility(View.GONE);
        qrView.setPadding(dp(14),dp(14),dp(14),dp(14));
        qrView.setBackground(rounded(Color.WHITE,CZ_QR_BORDER,16));
        LinearLayout.LayoutParams qrLayout=new LinearLayout.LayoutParams(dp(235),dp(235));
        qrLayout.gravity=Gravity.CENTER_HORIZONTAL;
        qrLayout.topMargin=dp(18);
        qrLayout.bottomMargin=dp(12);
        live.addView(qrView,qrLayout);
        copyButton=button("▢  Copiar enlace privado");
        addButton(live,copyButton,false);
        copyButton.setEnabled(false);
        copyButton.setOnClickListener(v->{
            if(currentRoomUrl!=null){
                ((android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE))
                    .setPrimaryClip(ClipData.newPlainText("Sala CINEMA ZERO",currentRoomUrl));
                CinemaNotice.makeText(this,"Enlace copiado",Toast.LENGTH_SHORT).show();
            }
        });
        Button share=button("↗  Compartir invitación");
        addButton(live,share,false);
        share.setOnClickListener(v->withReachableRoom(()->{
            Intent send=new Intent(Intent.ACTION_SEND);
            send.setType("text/plain");
            send.putExtra(Intent.EXTRA_TEXT,"Únete a mi sala CINEMA ZERO desde la misma Wi-Fi:\n"+currentRoomUrl);
            startActivity(Intent.createChooser(send,"Compartir acceso privado"));
        }));
        Button open=button("⛶  ENTRAR COMO ANFITRIÓN");
        addButton(live,open,true);
        // Managing an Android-owned room is a native task: never bounce the
        // owner into Chrome, where a lost browser tab looks like a lost room.
        // Owner controls use authenticated local loopback and require only our
        // actual running service. A Wi-Fi invitation probe is for GUEST links,
        // not for the host's native management button.
        open.setOnClickListener(v->openEcosystem());
        // Room actions must stay reachable above QR and long invitation links.
        android.view.ViewGroup.LayoutParams openLayout=open.getLayoutParams();
        live.removeView(open);
        live.addView(open,live.indexOfChild(stop)+1,openLayout);
        // The QR takes up 235dp; show it only when explicitly requested.
        LinearLayout qrDrawer=new LinearLayout(this);
        qrDrawer.setOrientation(LinearLayout.VERTICAL);
        qrDrawer.setVisibility(View.GONE);
        android.view.ViewGroup.LayoutParams qrLayoutPreserved=qrView.getLayoutParams();
        live.removeView(qrView);
        qrDrawer.addView(qrView,qrLayoutPreserved);
        Button qrDisclosure=button("▧  Mostrar QR de invitación");
        styleButton(qrDisclosure,false);
        LinearLayout.LayoutParams qrButtonLayout=new LinearLayout.LayoutParams(-1,dp(53));
        qrButtonLayout.topMargin=dp(8);
        int qrIndex=live.indexOfChild(copyButton);
        live.addView(qrDisclosure,qrIndex,qrButtonLayout);
        live.addView(qrDrawer,qrIndex+1,new LinearLayout.LayoutParams(-1,-2));
        qrDisclosure.setOnClickListener(v->{
            if(currentRoomUrl==null){
                CinemaNotice.makeText(this,"Inicia tu sala para mostrar el QR",Toast.LENGTH_SHORT).show();return;
            }
            boolean expanded=qrDrawer.getVisibility()!=View.VISIBLE;
            qrDrawer.setVisibility(expanded?View.VISIBLE:View.GONE);
            qrDisclosure.setText(expanded?"⌃  Ocultar QR":"▧  Mostrar QR de invitación");
        });
        gap(livePage,10);
        LinearLayout cast=panel(livePage);
        sectionLead(cast,R.drawable.cz_art_live,"COMPARTIR PANTALLA",
            "Enseña lo que ves",null,CZ_ACCENT);
        cast.addView(text("Hasta cuatro invitados pueden ver tu pantalla en la misma red Wi‑Fi. Gira el móvil para cambiar la orientación de la emisión.",14,CZ_MUTED));
        liveStateCard=text("○ LIVE detenido · sala independiente",14,CZ_MUTED);
        liveStateCard.setPadding(dp(14),dp(14),dp(14),dp(14));
        liveStateCard.setBackground(rounded(CZ_SURFACE,CZ_BORDER,12));
        cast.addView(liveStateCard);
        gap(cast,10);
        Button beginLive=button("◎  Compartir pantalla completa");
        addButton(cast,beginLive,true);
        beginLive.setOnClickListener(v->startGuidedScreenShare());
        stopLiveButton=button("■  Detener LIVE · conservar mi sala");
        addButton(cast,stopLiveButton,false);
        stopLiveButton.setOnClickListener(v->{
            if(!SessionVault.preferences(MainActivity.this).getBoolean("live",false)){
                CinemaNotice.makeText(this,"No hay pantalla compartida. La sala sigue disponible.",Toast.LENGTH_SHORT).show();
                return;
            }
            liveStateCard.setText("◌ Deteniendo solo la pantalla… Sala e invitados conservados.");
            stopLiveButton.setEnabled(false);
            try{startService(new Intent(this,ShareService.class)
                .setAction(ShareService.ACTION_LIVE_STOP));}
            catch(RuntimeException problem){
                stopLiveButton.setEnabled(true);
                liveStateCard.setText("No se pudo detener LIVE: "+problem.getMessage());
            }
        });
        Button advancedLive=button("⚙  Elegir calidad y opciones de audio");
        addButton(cast,advancedLive,false);
        advancedLive.setOnClickListener(v->startLiveShare());
        Button inviteLive=button("↗  Enviar enlace a los invitados");
        addButton(cast,inviteLive,false);
        inviteLive.setOnClickListener(v->showSession(2));
        cast.addView(text("Acepta el permiso de Android y envía el enlace. Los invitados abren Directo y pueden activar el sonido desde allí.",13,CZ_MUTED));
        Button guestControl=button("👥  Dar o quitar control a invitados");
        addButton(cast,guestControl,false);
        guestControl.setOnClickListener(v->openEcosystem());
        cast.addView(text("Detener LIVE corta la pantalla sin cerrar la sala, conservarás tu enlace y PIN. Cerrar sala está separado en Salas.",12,CZ_MUTED));
        cast.addView(text("El anfitrión controla quién puede pausar o reproducir. La pantalla se recibe por Wi-Fi local (misma red, sin aislamiento de dispositivos). Android solicita autorización por cada captura. El audio interno solo funciona con aplicaciones que permitan capturarlo; contenido DRM no se puede compartir.",12,CZ_MUTED));
        gap(livePage,10);

        LinearLayout remote=panel(livePage);
        sectionLead(remote,R.drawable.cz_art_invite,"OTRA RED · OPCIONAL",
            "Comparte a distancia",null,CZ_LILAC);
        remote.addView(text("Primero inicia LIVE SHARE. Para conectarte desde redes diferentes se necesita un servidor independiente con HTTPS y TURN configurado. No se publica directamente tu móvil en Internet.",13,CZ_MUTED));
        Button remoteOptions=button("⚙  Configurar acceso HTTPS");
        addButton(remote,remoteOptions,false);
        LinearLayout remoteSettings=new LinearLayout(this);
        remoteSettings.setOrientation(LinearLayout.VERTICAL);
        remoteSettings.setPadding(dp(10),dp(12),dp(10),dp(12));
        remoteSettings.setBackground(rounded(CZ_RAISED,CZ_BORDER,13));
        remoteSettings.setVisibility(View.GONE);
        remote.addView(remoteSettings);
        remoteOptions.setOnClickListener(v->{
            boolean expandedRemote=remoteSettings.getVisibility()!=View.VISIBLE;
            remoteSettings.setVisibility(expandedRemote?View.VISIBLE:View.GONE);
            remoteOptions.setText(expandedRemote?"⌃  Ocultar configuración":"⚙  Configurar acceso HTTPS");
        });
        remoteOriginInput=new EditText(this);
        remoteOriginInput.setTextColor(CZ_TEXT);
        remoteOriginInput.setHintTextColor(CZ_MUTED);
        remoteOriginInput.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
        remoteOriginInput.setSingleLine(true);
        remoteOriginInput.setHint("https://cine.tudominio.com");
        remoteOriginInput.setText(getSharedPreferences("form",MODE_PRIVATE).getString("remoteOrigin","https://cinema-zero-https-production.up.railway.app"));
        remoteOriginInput.setPadding(dp(13),dp(12),dp(13),dp(12));
        remoteOriginInput.setBackground(rounded(CZ_INPUT,CZ_BORDER,11));
        remoteSettings.addView(kicker("URL HTTPS DEL SERVIDOR REMOTO"));
        remoteSettings.addView(remoteOriginInput);
        remoteKeyInput=new EditText(this);
        remoteKeyInput.setTextColor(CZ_TEXT);
        remoteKeyInput.setHintTextColor(CZ_MUTED);
        remoteKeyInput.setSingleLine(true);
        remoteKeyInput.setHint("Clave de acceso al servidor (32+ caracteres)");
        remoteKeyInput.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_PASSWORD);
        remoteKeyInput.setPadding(dp(13),dp(12),dp(13),dp(12));
        remoteKeyInput.setBackground(rounded(CZ_INPUT,CZ_BORDER,11));
        gap(remoteSettings,10);
        remoteSettings.addView(remoteKeyInput);
        Button remoteStart=button("◎ Habilitar acceso remoto LIVE");
        addButton(remoteSettings,remoteStart,true);
        remoteStart.setOnClickListener(v->{
            boolean activeLive=SessionVault.preferences(MainActivity.this).getBoolean("live",false);
            if(!activeLive){
                CinemaNotice.makeText(this,"Inicia primero LIVE SHARE con consentimiento Android",Toast.LENGTH_LONG).show();
                return;
            }
            String origin=remoteOriginInput.getText().toString().trim();
            String secret=remoteKeyInput.getText().toString().trim();
            getSharedPreferences("form",MODE_PRIVATE).edit().putString("remoteOrigin",origin).apply();
            Intent command=new Intent(this,ShareService.class).setAction(ShareService.ACTION_REMOTE_START)
                .putExtra(ShareService.EXTRA_REMOTE_ORIGIN,origin)
                .putExtra(ShareService.EXTRA_REMOTE_KEY,secret);
            startService(command);
            remoteKeyInput.getText().clear(); // Never persist an enrollment secret.
            remoteStatusText.setText("Negociando sala remota por HTTPS…");
        });
        Button remoteStop=button("■ Detener solo acceso remoto");
        addButton(remote,remoteStop,false);
        remoteStop.setOnClickListener(v->startService(
            new Intent(this,ShareService.class).setAction(ShareService.ACTION_REMOTE_STOP)));
        remoteStatusText=text("Acceso remoto no configurado",13,CZ_SUCCESS);
        remote.addView(remoteStatusText);
        remoteInviteText=text("El enlace HTTPS privado aparecerá aquí.",12,CZ_TEXT);
        remoteInviteText.setTextIsSelectable(true);
        remote.addView(remoteInviteText);
        remoteCopyButton=button("▢ Copiar invitación remota");
        addButton(remote,remoteCopyButton,false);
        remoteCopyButton.setEnabled(false);
        remoteCopyButton.setOnClickListener(v->{
            String url=SessionVault.preferences(MainActivity.this).getString("remoteWatchUrl","");
            if(url.isEmpty())return;
            ((android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE))
                .setPrimaryClip(ClipData.newPlainText("CINEMA ZERO remoto",url));
            CinemaNotice.makeText(this,"Enlace remoto privado copiado (incluye PIN)",Toast.LENGTH_SHORT).show();
        });
        remote.addView(kicker("CHAT DEL DIRECTO REMOTO"));
        remoteChatFeed=text("Sin mensajes",13,CZ_TEXT);
        ScrollView chatScroll=new ScrollView(this);chatScroll.addView(remoteChatFeed);
        remote.addView(chatScroll,new LinearLayout.LayoutParams(-1,dp(180)));
        remoteChatInput=new EditText(this);remoteChatInput.setTextColor(CZ_TEXT);remoteChatInput.setHintTextColor(CZ_MUTED);
        remoteChatInput.setHint("Escribe a los espectadores");remoteChatInput.setSingleLine(true);
        remoteChatInput.setFilters(new android.text.InputFilter[]{new android.text.InputFilter.LengthFilter(160)});
        remote.addView(remoteChatInput);
        remoteChatSend=button("Enviar mensaje");addButton(remote,remoteChatSend,false);remoteChatSend.setEnabled(false);
        remoteChatStatus=text("",12,CZ_MUTED);remote.addView(remoteChatStatus);
        remoteChatSend.setOnClickListener(v->{
            String draft=remoteChatInput.getText().toString();
            if(ShareService.sendRemoteChat(draft)){
                pendingRemoteDraft=draft;pendingRemoteInvite=SessionVault.preferences(MainActivity.this).getString("remoteWatchUrl","");
                remoteChatSend.setEnabled(false);remoteChatStatus.setText("Enviando…");
            }else remoteChatStatus.setText("Escribe un mensaje y espera a que la sala esté disponible.");
        });
        remote.addView(text("La clave de servidor se borra del formulario después de enviarla, sin guardarla. El enlace remoto incluye PIN en el fragmento; compártelo solo con invitados. TURN puede generar tráfico facturable según el proveedor.",12,CZ_MUTED));
        gap(body,10);
        LinearLayout compatibilityPanel=panel(optionsPage);
        sectionLead(compatibilityPanel,R.drawable.cz_art_diagnostics,"FORMATOS Y RENDIMIENTO",
            "Compatibilidad y diagnóstico","Comprueba qué puede reproducir cada dispositivo.",CZ_GOLD);
        compatibilityPanel.addView(text("Vídeos MP4, WebM y archivos compatibles por LAN. HLS/DASH VOD se comparten con segmentos controlados; YouTube utiliza su reproductor oficial. Los DRM y anuncios obligatorios se respetan.",13,CZ_MUTED));
        Button diagnostic=button("↗  Abrir diagnóstico web de mi sala");
        addButton(compatibilityPanel,diagnostic,true);
        diagnostic.setOnClickListener(v->{
            if(ownerRoomUrl==null){
                CinemaNotice.makeText(this,"Inicia una sala para consultar su calidad",Toast.LENGTH_SHORT).show();
                showSession(0);return;
            }
            withReachableRoom(()->{
                try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(ownerRoomUrl+"&view=info")));}
                catch(RuntimeException browserUnavailable){
                    CinemaNotice.makeText(this,"No se puede abrir el diagnóstico web",Toast.LENGTH_LONG).show();
                }
            });
        });
        compatibilityPanel.addView(text("El panel del navegador permite consultar búfer, resolución, sincronización y estado WebSocket cuando estén disponibles.",12,CZ_MUTED));
        try{
            String installed=getPackageManager().getPackageInfo(getPackageName(),0).versionName;
            compatibilityPanel.addView(text("Versión instalada de la APK: "+installed,12,CZ_MUTED));
        }catch(Exception ignored){CrashDiagnostics.nonFatal(es.cinemazero.core.RoomDiagnostics.Code.UI_FAILURE);}
        Button lastCrash=button("Copiar diagnóstico del último cierre");
        addButton(compatibilityPanel,lastCrash,false);
        final String previousCrash=CrashDiagnostics.lastReport(this);
        if(previousCrash.isEmpty()){
            lastCrash.setText("✓ Sin cierres Java registrados");
            lastCrash.setEnabled(false);
        }else{
            lastCrash.setOnClickListener(v->{
                android.content.ClipboardManager clipboard=(android.content.ClipboardManager)
                    getSystemService(CLIPBOARD_SERVICE);
                if(clipboard!=null){
                    clipboard.setPrimaryClip(ClipData.newPlainText(
                        "CINEMA ZERO diagnóstico del cierre",previousCrash));
                    CinemaNotice.makeText(this,"Diagnóstico copiado · puedes compartirlo con soporte",
                        Toast.LENGTH_LONG).show();
                }
            });
        }
        Button currentDiagnostics=button("Copiar diagnóstico de esta sesión");
        addButton(compatibilityPanel,currentDiagnostics,false);
        currentDiagnostics.setOnClickListener(v->{
            android.content.ClipboardManager clipboard=(android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE);
            if(clipboard!=null){
                clipboard.setPrimaryClip(ClipData.newPlainText("CINEMA PRO diagnóstico",CrashDiagnostics.nonFatalReport()));
                CinemaNotice.makeText(this,"Diagnóstico de esta sesión copiado",Toast.LENGTH_SHORT).show();
            }
        });
        LinearLayout privacyPanel=panel(optionsPage);
        sectionLead(privacyPanel,R.drawable.cz_art_privacy,"SEGURIDAD DE SALA",
            "Privacidad y permisos","El control de la experiencia está en tus manos.",CZ_MINT);
        privacyPanel.addView(text("Cada sala utiliza una dirección privada y un PIN de seis dígitos. El anfitrión decide quién controla la reproducción, puede expulsar invitados y moderar Sala Viva.",13,CZ_MUTED));
        privacyPanel.addView(text("Los accesos por Wi-Fi son HTTP local: utiliza redes de confianza y evita compartir secretos. La conexión remota requiere HTTPS y un servidor configurado.",12,CZ_MUTED));
        Button privateRoom=button("▶  Revisar PIN e invitaciones");
        addButton(privacyPanel,privateRoom,false);
        privateRoom.setOnClickListener(v->showSession(2));
        // LUMEN HOME: one prominent current state, one primary CTA, four illustrated journeys.
        LinearLayout overview=panel(body);
        overview.setPadding(dp(13),dp(9),dp(13),dp(10));
        TextView dashboardEyebrow=headline("Estados de tu sala",16);
        dashboardEyebrow.setTextColor(CZ_MUTED);
        overview.addView(dashboardEyebrow);
        homeStatus=text("Sin sala activa",13,CZ_TEXT);
        homeStatus.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        homeStatus.setPadding(dp(3),dp(4),dp(3),dp(4));
        overview.addView(homeStatus);
        gap(overview,8);
        homeNetworkInfo=text("Comprobando conexión local…",12,CZ_MUTED);
        overview.addView(homeNetworkInfo);
        gap(body,8);
        Button extraActions=button("⌄  Más funciones");
        addButton(body,extraActions,false);
        LinearLayout extraPanel=new LinearLayout(this);
        extraPanel.setOrientation(LinearLayout.VERTICAL);
        extraPanel.setVisibility(View.GONE);
        body.addView(extraPanel);
        TextView explore=kicker("HERRAMIENTAS OPCIONALES");
        explore.setTextColor(CZ_ACCENT);
        extraPanel.addView(explore);
        gap(extraPanel,5);
        tilePair(extraPanel,
            actionTile(R.drawable.cz_art_room,"Ver juntos",
                "Crea una sesión para tu gente.",CZ_ACCENT,()->showSession(0)),
            actionTile(R.drawable.cz_art_chat,"Sala Viva",
                "Chat y reacciones · se abre en navegador.",CZ_LILAC,()->openSalaViva()));
        tilePair(extraPanel,
            actionTile(R.drawable.cz_art_live,"LIVE Share",
                "Enseña tu pantalla en directo.",CZ_CORAL,()->showTab(2)),
            actionTile(R.drawable.cz_art_tv,"Ecosistema",
                "Móvil mando · TV cine · tablet apoyo.",CZ_MINT,()->openEcosystem()));
        extraActions.setOnClickListener(v->{
            boolean show=extraPanel.getVisibility()!=View.VISIBLE;
            extraPanel.setVisibility(show?View.VISIBLE:View.GONE);
            extraActions.setText(show?"⌃  Ocultar funciones":"⌄  Más funciones");
        });
        Button tipsToggle=button("ⓘ  ¿Cómo empiezo?");
        addButton(body,tipsToggle,false);
        LinearLayout guide=panel(body);
        guide.setVisibility(View.GONE);
        sectionLead(guide,R.drawable.cz_art_queue,"GUÍA RÁPIDA",
            "De la idea a la sala","Tres pasos, sin configuraciones complicadas.",CZ_GOLD);
        guide.addView(text("PARA VER UNA PELÍCULA\n1. Toca Ver juntos y elige tu vídeo.\n2. Envía el enlace con el botón Compartir invitación.\n3. Pulsa Abrir mando y después Reproducir.\n\nPARA ENSEÑAR TU PANTALLA\n1. Toca Compartir mi pantalla.\n2. Acepta el permiso de Android y abre la aplicación que quieras mostrar.\n3. Invita a otra persona: la pantalla aparecerá en Directo y podrá activar su sonido.",13,CZ_MUTED));
        guide.addView(text("Los otros dispositivos deben estar en tu misma Wi-Fi o punto de acceso. Algunas aplicaciones protegidas no permiten capturar imagen o sonido.",12,CZ_MUTED));
        tipsToggle.setOnClickListener(v->{
            boolean expanded=guide.getVisibility()!=View.VISIBLE;
            guide.setVisibility(expanded?View.VISIBLE:View.GONE);
            tipsToggle.setText(expanded?"⌃  Ocultar guía":"ⓘ  ¿Cómo empiezo?");
        });
        // State stays at the very top; illustrations are below the operational action.
        body.removeView(overview);
        body.addView(overview,body.indexOfChild(feature)+1);

        // The old buttons and listener references are replaced by direct, task-specific tiles.
        // The web room keeps the exact same media, PIN and session implementation.
        // ONE user task: choose a source, start the room, and invite guests.
        // The original functional views are attached once to these stages.
        sessionIntro=new LinearLayout(this);sessionIntro.setOrientation(LinearLayout.VERTICAL);
        sessionPage.addView(sessionIntro,new LinearLayout.LayoutParams(-1,-2));
        sessionIntro.addView(headline("Crear sala",27));
        sessionSummary=text("Mira contenido con tus amigos en sincronía.",13,CZ_MUTED);
        sessionIntro.addView(sessionSummary);
        gap(sessionIntro,13);
        LinearLayout stepsBar=new LinearLayout(this);
        stepsBar.setOrientation(LinearLayout.HORIZONTAL);
        stepsBar.setPadding(dp(4),dp(4),dp(4),dp(4));
        stepsBar.setBackground(rounded(0xff171326,0xff322348,15));
        String[] stepLabels={"01 · Elegir","02 · Crear","03 · Invitar"};
        sessionSteps=new LinearLayout[stepLabels.length];
        sessionTabs=new TextView[stepLabels.length];
        for(int i=0;i<stepLabels.length;i++){
            final int step=i;
            TextView tab=text(new String[]{"① Elegir","② Crear","③ Invitar"}[i],12,CZ_MUTED);
            tab.setGravity(Gravity.CENTER);
            tab.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
            tab.setMinHeight(dp(48));
            tab.setClickable(true);
            tab.setFocusable(true);
            tab.setContentDescription("Paso "+(i+1)+": "+stepLabels[i].substring(5));
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(49),1);
            p.setMargins(dp(2),0,dp(2),0);
            if(i>0){View connector=new View(this);connector.setBackground(rounded(0xff6C4A90,0,2));
                LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(dp(9),dp(2));cp.gravity=Gravity.CENTER_VERTICAL;stepsBar.addView(connector,cp);}
            stepsBar.addView(tab,p);
            sessionTabs[i]=tab;
            tab.setOnClickListener(v->showSessionStep(step));
            sessionSteps[i]=new LinearLayout(this);
            sessionSteps[i].setOrientation(LinearLayout.VERTICAL);
            sessionSteps[i].setVisibility(View.GONE);
        }
        sessionIntro.addView(stepsBar,new LinearLayout.LayoutParams(-1,-2));
        gap(sessionIntro,14);
        for(LinearLayout step:sessionSteps)
            sessionPage.addView(step,new LinearLayout.LayoutParams(-1,-2));
        sessionSteps[0].addView(libraryPage);
        Button toRoom=button("Continuar   →");
        addButton(content,toRoom,true);
        // Main CTA stays in the source card, immediately above optional tools.
        android.view.ViewGroup.LayoutParams nextLayout=toRoom.getLayoutParams();
        content.removeView(toRoom);
        content.addView(toRoom,content.indexOfChild(toolsToggle),nextLayout);
        toRoom.setTextSize(16);toRoom.setMinHeight(dp(50));toRoom.setMinimumHeight(dp(50));
        toRoom.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x44FFFFFF),
            gradient(new int[]{0xffC97CFA,0xffA34BED,0xff8032D7},14,0xffC68AFA),null));
        toRoom.setOnClickListener(v->showSessionStep(1));

        sessionSteps[1].addView(roomPage);
        Button toInvite=button("Ver invitaciones   →");
        addButton(sessionSteps[1],toInvite,false);
        toInvite.setVisibility(View.GONE);
        toInvite.setOnClickListener(v->showSessionStep(2));
        inviteRetryAction=toInvite;

        // Reference invitation: compact success/status card and genuine room PIN.
        LinearLayout invite=panel(sessionSteps[2]);
        invite.setPadding(dp(14),dp(12),dp(14),dp(14));
        invite.setBackground(gradient(new int[]{0xff20132F,0xff130D20,0xff100D18},25,0xff63408B));
        // Vector-drawn neon seal: concentric halo, luminous ring and rounded check,
        // matching the approved reference rather than using a system font glyph.
        InviteSeal successMark=new InviteSeal();
        inviteMark=successMark;
        successMark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams glowLayout=new LinearLayout.LayoutParams(dp(152),dp(125));
        glowLayout.gravity=Gravity.CENTER_HORIZONTAL;invite.addView(successMark,glowLayout);
        inviteHeadline=headline("¡Sala creada!",21);
        inviteHeadline.setGravity(Gravity.CENTER);inviteHeadline.setPadding(0,dp(1),0,dp(6));
        inviteHeadline.setIncludeFontPadding(false);
        invite.addView(inviteHeadline);
        inviteSubtitle=text("Tu sala se está activando. En unos segundos estará lista para invitar a otros.",13,CZ_MUTED);
        inviteSubtitle.setGravity(Gravity.CENTER);inviteSubtitle.setPadding(dp(4),0,dp(4),0);
        inviteSubtitle.setIncludeFontPadding(false);inviteSubtitle.setLineSpacing(dp(2),1f);
        invite.addView(inviteSubtitle);
        // Progress derives only from observable request/service/link states.
        LinearLayout inviteProgress=new LinearLayout(this);inviteProgress.setGravity(Gravity.CENTER);inviteProgressRow=inviteProgress;
        inviteProgress.setVisibility(View.GONE);
        inviteProgressSteps=new TextView[4];String[] labels={"Solicitud","Sala","Enlace","Lista"};
        for(int i=0;i<labels.length;i++){
            TextView progress=text("○\n"+labels[i],10,CZ_MUTED);
            progress.setGravity(Gravity.CENTER);progress.setMinHeight(dp(42));
            inviteProgress.addView(progress,new LinearLayout.LayoutParams(0,-2,1));inviteProgressSteps[i]=progress;
            if(i<3){View connector=new View(this);connector.setBackgroundColor(0xff603C82);
                LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(dp(10),dp(2));cp.gravity=Gravity.CENTER_VERTICAL;inviteProgress.addView(connector,cp);}
        }
        LinearLayout.LayoutParams progressLayout=new LinearLayout.LayoutParams(-1,-2);progressLayout.topMargin=dp(8);
        invite.addView(inviteProgress,progressLayout);
        inviteNextStep=text("",12,CZ_MUTED);
        inviteNextStep.setGravity(Gravity.CENTER);inviteNextStep.setVisibility(View.GONE);
        invite.addView(inviteNextStep);
        for(View control:new View[]{linkText,joinCodeText,qrNotice,qrDisclosure,qrDrawer,
            copyButton,share,open})moveControl(invite,control);
        LinearLayout pinCard=new LinearLayout(this);invitePinCard=pinCard;
        pinCard.setVisibility(View.GONE);
        pinCard.setGravity(Gravity.CENTER_VERTICAL);
        pinCard.setPadding(dp(12),dp(9),dp(10),dp(9));
        pinCard.setMinimumHeight(dp(68));
        pinCard.setBackground(gradient(new int[]{0xff332045,0xff20162D,0xff191321},18,0xffC26EFC));
        FrameLayout qrIcon=iconArt(R.drawable.cz_room_qr,0xffD593FF,48);
        inviteQrIcon=qrIcon;
        qrIcon.setBackground(gradient(new int[]{0xff523064,0xff2F1D46},16,0xff64427F));
        LinearLayout.LayoutParams qrIconLayout=new LinearLayout.LayoutParams(dp(48),dp(48));
        qrIconLayout.rightMargin=dp(10);pinCard.addView(qrIcon,qrIconLayout);
        qrIcon.setClickable(true);qrIcon.setFocusable(true);qrIcon.setContentDescription("Mostrar u ocultar QR de invitación");
        qrIcon.setOnClickListener(v->{if(currentRoomUrl!=null)qrDisclosure.performClick();});
        LinearLayout pinLabels=new LinearLayout(this);pinLabels.setOrientation(LinearLayout.VERTICAL);
        TextView pinLabel=kicker("CÓDIGO DE SALA");pinLabel.setPadding(0,0,0,dp(3));pinLabels.addView(pinLabel);
        invite.removeView(joinCodeText);
        joinCodeText.setTextSize(25);joinCodeText.setTextColor(CZ_TEXT);
        joinCodeText.setGravity(Gravity.START);joinCodeText.setPadding(0,0,0,0);
        joinCodeText.setBackground(null);joinCodeText.setLetterSpacing(.09f);
        joinCodeText.setIncludeFontPadding(false);joinCodeText.setMaxLines(1);
        joinCodeText.setAutoSizeTextTypeUniformWithConfiguration(15,25,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        pinLabels.addView(joinCodeText,new LinearLayout.LayoutParams(-1,-2));
        pinCard.addView(pinLabels,new LinearLayout.LayoutParams(0,-2,1));
        inviteCodeCopy=button("");
        inviteCodeCopy.setContentDescription("Copiar código de sala");
        inviteCodeCopy.setPadding(0,0,0,0);inviteCodeCopy.setMinWidth(0);inviteCodeCopy.setMinimumWidth(0);
        inviteCodeCopy.setMinHeight(0);inviteCodeCopy.setMinimumHeight(0);
        inviteCodeCopy.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x55C896FF),
            rounded(0xff30233E,0xff463459,13),null));
        android.graphics.drawable.Drawable pinCopyArt=getDrawable(R.drawable.cz_room_copy).mutate();
        pinCopyArt.setBounds(0,0,dp(22),dp(22));inviteCodeCopy.setCompoundDrawables(null,null,null,null);
        // The icon is a centered drawable; no platform text glyph or fake PIN.
        inviteCodeCopy.setForeground(new android.graphics.drawable.InsetDrawable(pinCopyArt,dp(13)));
        inviteCodeCopy.setOnClickListener(v->{
            String pin=SessionVault.preferences(MainActivity.this).getString("pin","");
            if(!isActiveRoom()||pin.isEmpty())return;
            ((android.content.ClipboardManager)getSystemService(CLIPBOARD_SERVICE))
                .setPrimaryClip(ClipData.newPlainText("Código de sala",pin));
            CinemaNotice.makeText(this,"Código copiado",Toast.LENGTH_SHORT).show();
        });
        pinCard.addView(inviteCodeCopy,new LinearLayout.LayoutParams(dp(48),dp(48)));
        LinearLayout.LayoutParams pinLayout=new LinearLayout.LayoutParams(-1,-2);pinLayout.topMargin=dp(12);pinLayout.bottomMargin=dp(4);
        invite.addView(pinCard,pinLayout);
        qrDrawer.setVisibility(View.GONE);
        inviteQrDrawer=qrDrawer;
        qrView.setBackground(rounded(Color.WHITE,0xffA763FF,19));
        qrView.setPadding(dp(14),dp(14),dp(14),dp(14));
        linkText.setVisibility(View.GONE);
        qrNotice.setVisibility(View.GONE);
        invite.removeView(qrDrawer);
        invite.addView(qrDrawer,new LinearLayout.LayoutParams(-1,-2));
        invite.removeView(share);
        addButton(invite,share,true);
        share.setText("↗  Compartir invitación");
        styleInviteAction(share,true,48,R.drawable.cz_invite_share);inviteShareAction=share;share.setVisibility(View.GONE);
        Button openOwnerPlayback=button("▶  Abrir mando de reproducción");
        addButton(invite,openOwnerPlayback,false);styleInviteAction(openOwnerPlayback,false,46,R.drawable.cz_invite_play);openOwnerPlayback.setVisibility(View.GONE);
        invitePlaybackAction=openOwnerPlayback;
        openOwnerPlayback.setContentDescription("Abrir el mando del anfitrión para reproducir o pausar la sala");
        openOwnerPlayback.setOnClickListener(v->{
            if(!isActiveRoom()||ownerRoomUrl==null)return;
            openEcosystem();
        });
        invite.removeView(open);
        addButton(invite,open,false);
        open.setText("⚙  Gestionar sala");styleInviteAction(open,false,46,R.drawable.cz_invite_manage);inviteManageAction=open;open.setVisibility(View.GONE);
        Button retryInvite=button("Crear sala");
        addButton(invite,retryInvite,true);styleRoomAction(retryInvite,true,48);
        retryInvite.setOnClickListener(v->showSessionStep(1));
        retryInvite.setVisibility(View.GONE);
        inviteReturnAction=retryInvite;
        // Secondary functions remain reachable in a separate, compact disclosure.
        // The reference card itself contains exactly the PIN and the three main actions.
        LinearLayout extras=panel(sessionSteps[2]);
        extras.setPadding(dp(12),dp(4),dp(12),dp(10));
        extras.setBackground(gradient(new int[]{0xff21182D,0xff15121E},18,0xff392A4B));
        LinearLayout details=new LinearLayout(this);
        details.setOrientation(LinearLayout.VERTICAL);
        details.setVisibility(View.GONE);
        Button more=button("Opciones adicionales  ⌄");inviteDetailsToggle=more;
        addButton(extras,more,false);styleRoomAction(more,false,44);more.setTextSize(13);
        extras.addView(details);
        for(View control:new View[]{linkText,qrNotice,qrDisclosure,copyButton})
            moveControl(details,control);
        linkText.setVisibility(View.VISIBLE);
        qrNotice.setVisibility(View.VISIBLE);inviteQrNotice=qrNotice;
        qrNotice.setText("El QR y el enlace incluyen acceso privado a tu sala.");qrNotice.setTextSize(12);
        qrNotice.setPadding(0,dp(5),0,dp(5));
        qrDisclosure.setVisibility(View.VISIBLE);
        styleRoomAction(qrDisclosure,false,44);styleRoomAction(copyButton,false,44);
        for(View control:new View[]{linkText,qrNotice,qrDisclosure,copyButton}){
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(5);control.setLayoutParams(lp);
        }
        qrDisclosure.setText("▧  Mostrar QR");
        inviteQrAction=qrDisclosure;
        qrDisclosure.setOnClickListener(v->{
            if(currentRoomUrl==null)return;
            boolean expanded=qrDrawer.getVisibility()!=View.VISIBLE;
            qrDrawer.setVisibility(expanded?View.VISIBLE:View.GONE);
            qrDisclosure.setText(expanded?"⌃  Ocultar QR":"▧  Mostrar QR");
        });
        Button shareFromRoom=button("◎  Compartir pantalla ahora");
        addButton(details,shareFromRoom,false);styleRoomAction(shareFromRoom,false,44);inviteLiveShortcut=shareFromRoom;
        shareFromRoom.setOnClickListener(v->startGuidedScreenShare());
        Button editRoom=button("←  Ajustar los detalles de la sala");
        addButton(details,editRoom,false);styleRoomAction(editRoom,false,44);
        editRoom.setOnClickListener(v->showSessionStep(1));
        more.setOnClickListener(v->{
            boolean expanded=details.getVisibility()!=View.VISIBLE;
            details.setVisibility(expanded?View.VISIBLE:View.GONE);
            more.setText(expanded?"Opciones adicionales  ⌃":"Opciones adicionales  ⌄");
            more.setContentDescription(expanded?"Ocultar opciones adicionales":"Mostrar opciones adicionales");
        });
        showSessionStep(Math.max(0,Math.min(2,getSharedPreferences("ui",MODE_PRIVATE)
            .getInt("sessionStep",0))));

        // LIVE keeps the main action visible and folds away advanced remote enrollment.
        remote.setVisibility(View.GONE);
        LinearLayout remoteTeaser=actionTile(R.drawable.cz_art_invite,
            "Conectar otra red","Acceso HTTPS opcional con servidor y TURN.",
            CZ_LILAC,()->{
                boolean opening=remote.getVisibility()!=View.VISIBLE;
                remote.setVisibility(opening?View.VISIBLE:View.GONE);
                if(opening&&navigationScroll!=null)
                    navigationScroll.post(()->navigationScroll.smoothScrollTo(0,remote.getTop()));
            });
        livePage.addView(remoteTeaser,livePage.indexOfChild(remote),
            new LinearLayout.LayoutParams(-1,-2));

        // LUMEN OPTIONS: an illustrated control center, not endless settings on one page.
        LinearLayout tvPanel=panel(optionsPage);
        sectionLead(tvPanel,R.drawable.cz_art_tv,"SALÓN Y PANTALLAS",
            "Android TV y tablets","Abre el receptor o descubre una sala de confianza.",CZ_MINT);
        for(View control:new View[]{tvMode,tvDiscoveryButton,tvPrivacy})
            moveControl(tvPanel,control);
        Button ecosystemEntry=button("🎛  Abrir mando y continuidad");
        addButton(tvPanel,ecosystemEntry,true);
        ecosystemEntry.setOnClickListener(v->openEcosystem());
        Button tabletInvite=button("▤  Compartir segunda pantalla con tablet");
        addButton(tvPanel,tabletInvite,false);
        tabletInvite.setOnClickListener(v->shareTabletLink());
        Button joinAsTablet=button("▣  Usar este Android como segunda pantalla");
        addButton(tvPanel,joinAsTablet,false);
        joinAsTablet.setOnClickListener(v->openTabletCompanion());
        optionsPanels=new LinearLayout[]{net,tvPanel,compatibilityPanel,privacyPanel};
        optionsHub=new LinearLayout(this);
        optionsHub.setOrientation(LinearLayout.VERTICAL);
        optionsHub.addView(kicker("AURA · CENTRO DE CONTROL"));
        optionsHub.addView(headline("Todo en su sitio.",26));
        optionsHub.addView(text("Elige qué quieres configurar. Solo verás las opciones de esa sección.",13,CZ_MUTED));
        gap(optionsHub,12);
        tilePair(optionsHub,
            actionTile(R.drawable.cz_art_wifi,"Wi-Fi y red",
                "Conectar móviles sin complicarte.",CZ_ACCENT,()->showOptionsCategory(0)),
            actionTile(R.drawable.cz_art_tv,"Android TV",
                "Pantallas, recepción y detección.",CZ_MINT,()->showOptionsCategory(1)));
        tilePair(optionsHub,
            actionTile(R.drawable.cz_art_diagnostics,"Diagnóstico",
                "Formatos, señal y rendimiento.",CZ_GOLD,()->showOptionsCategory(2)),
            actionTile(R.drawable.cz_art_privacy,"Privacidad",
                "PIN, invitados y seguridad.",CZ_LILAC,()->showOptionsCategory(3)));
        Button updates=button("Buscar actualizaciones");
        addButton(optionsHub,updates,false);
        updates.setOnClickListener(v->startActivity(new Intent(this,CinemaUpdateActivity.class)));
        optionsPage.addView(optionsHub,0,new LinearLayout.LayoutParams(-1,-2));
        optionsDetailHost=new LinearLayout(this);
        optionsDetailHost.setOrientation(LinearLayout.VERTICAL);
        Button backToHub=button("←  Volver a todas las opciones");
        addButton(optionsDetailHost,backToHub,false);
        backToHub.setOnClickListener(v->showOptionsCategory(-1));
        for(LinearLayout section:optionsPanels){
            optionsPage.removeView(section);
            optionsDetailHost.addView(section);
        }
        optionsPage.addView(optionsDetailHost,new LinearLayout.LayoutParams(-1,-2));
        showOptionsCategory(-1);

        // Four meaningful destinations. Invitation is a step, not a fifth app.
        LinearLayout bottom=new LinearLayout(this);
        bottom.setGravity(Gravity.CENTER_VERTICAL);
        bottom.setPadding(dp(7),dp(5),dp(7),dp(8));
        bottom.setBackgroundColor(0xff0D0B16);
        View navigationDivider=new View(this);
        navigationDivider.setBackgroundColor(CZ_BORDER_SOFT);
        shell.addView(navigationDivider,new LinearLayout.LayoutParams(-1,dp(1)));
        String[] tabs={"Inicio","Salas","Actividad","Perfil"};
        int[] tabIcons={R.drawable.cz_art_home,R.drawable.cz_art_room,
            R.drawable.cz_art_activity,R.drawable.cz_art_profile};
        navigationTabs=new TextView[tabs.length];
        for(int i=0;i<tabs.length;i++){
            final int page=i;
            TextView nav=new TextView(this);
            nav.setText(tabs[i]);nav.setTextSize(12);
            android.graphics.drawable.Drawable tabIcon=getDrawable(tabIcons[i]).mutate();
            tabIcon.setTint(CZ_MUTED);
            tabIcon.setBounds(0,0,dp(23),dp(23));
            nav.setCompoundDrawables(null,tabIcon,null,null);
            nav.setCompoundDrawablePadding(dp(3));
            nav.setGravity(Gravity.CENTER);
            nav.setTypeface(Typeface.create("sans-serif-medium",Typeface.BOLD));
            nav.setMinHeight(dp(56));
            nav.setContentDescription("Ir a "+tabs[i]);
            nav.setClickable(true);nav.setFocusable(true);
            LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(0,-2,1);
            params.setMargins(dp(2),0,dp(2),0);
            bottom.addView(nav,params);
            navigationTabs[i]=nav;
            nav.setOnClickListener(v->{
                if(page==3)showOptionsCategory(-1);
                showTab(page);
            });
        }
        shell.addView(bottom,new LinearLayout.LayoutParams(-1,-2));
        android.content.SharedPreferences uiPrefs=getSharedPreferences("ui",MODE_PRIVATE);
        int savedTab=uiPrefs.getInt("tab",0);
        if(!uiPrefs.getBoolean("auraDesignSeen",false)){
            savedTab=0;
            uiPrefs.edit().putBoolean("auraDesignSeen",true).apply();
        }
        showTab(Math.max(0,Math.min(3,savedTab)));
    }

    private void loadDemo() {
        final boolean autoStart=oneTapPending;
        oneTapPending=false;
        if (importing) return;
        oneTapAutoDiscovery=autoStart;
        importing = true;
        browseButton.setEnabled(false);
        chosenText.setText("Preparando vídeo de prueba...");
        if(!submitFileCopy(() -> {
            File target = new File(getCacheDir(),
                "cinema-video-demo-" + android.os.SystemClock.elapsedRealtime() + ".mp4");
            try (InputStream source = getAssets().open("prueba-cinema-zero.mp4");
                 OutputStream dest = new BufferedOutputStream(new FileOutputStream(target))) {
                byte[] data = new byte[32768];
                int n;
                while ((n = source.read(data)) != -1) {
                    if(Thread.currentThread().isInterrupted())
                        throw new IOException("Preparación cancelada al salir");
                    dest.write(data, 0, n);
                }
                ui.post(() -> {
                    if(isFinishing()||isDestroyed()){target.delete();return;}
                    // Never publish a partially copied video to UI state.
                    localPath = target.getAbsolutePath();
                    localTitle = "Demostración CINEMA ZERO";
                    localMp4NeedsAdaptation=false;
                    urlInput.setText("");
                    showSourcePicker(0);
                    chosenText.setText("✓ Vídeo de prueba listo. Pulsa Crear sala.");
                    updateSourceMode();
                    importing = false;
                    browseButton.setEnabled(true);
                    if(autoStart&&!isFinishing()&&!isDestroyed())startRoom();
                });
            } catch (Exception e) {
                target.delete();
                ui.post(() -> {
                    if(isFinishing()||isDestroyed())return;
                    chosenText.setText("No se pudo cargar la demostración: " + e.getMessage());
                    guidedLivePending=false;guidedLiveDeadline=0L;
                    oneTapAutoDiscovery=false;
                    importing = false;
                    browseButton.setEnabled(true);
                });
            }
        })){
            importing=false;oneTapAutoDiscovery=false;
            browseButton.setEnabled(true);
        }
    }

    private void chooseVideo() {
        Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
        i.addCategory(Intent.CATEGORY_OPENABLE);
        i.setType("*/*");
        i.putExtra(Intent.EXTRA_MIME_TYPES,new String[]{
            "video/*","video/mp4","video/webm","video/x-matroska",
            "video/mp2t","application/octet-stream"});
        startActivityForResult(i, REQUEST_VIDEO);
    }
    /** Host-only Media3 preview; it never claims the guest browser can decode MKV/TS/DASH. */
    private void openNativePreview() {
        if (importing) { CinemaNotice.makeText(this,"Termina la importación primero",Toast.LENGTH_SHORT).show(); return; }
        String raw=urlInput.getText().toString().trim();
        String source;
        String description;
        if (!raw.isEmpty()) {
            try{
                if(es.cinemazero.core.YouTubeSource.parseVideoId(raw)!=null){
                    CinemaNotice.makeText(this,"YouTube usa su reproductor oficial en la sala",Toast.LENGTH_LONG).show();
                    return;
                }
            }catch(IllegalArgumentException bad){
                statusText.setText(bad.getMessage());return;
            }
            if(!raw.startsWith("https://")){
                statusText.setText("Media3 solo acepta URLs HTTPS directas.");return;
            }
            if(!FormatSupport.nativePreviewCandidate(FormatSupport.detect(raw))){
                statusText.setText("Enlace sin formato reconocible. Usa MP4, WebM, MKV, TS, HLS .m3u8 o DASH .mpd.");
                return;
            }
            source=raw;description="Vista previa · "+FormatSupport.label(FormatSupport.detect(raw));
        }else if(localPath!=null&&new File(localPath).isFile()){
            source=Uri.fromFile(new File(localPath)).toString();
            description=localTitle==null?"Vídeo del móvil":localTitle;
        }else{
            statusText.setText("Selecciona un archivo o introduce un enlace antes de previsualizar.");
            return;
        }
        Intent player=new Intent(this,NativePlayerActivity.class);
        player.putExtra(NativePlayerActivity.EXTRA_URI,source);
        player.putExtra(NativePlayerActivity.EXTRA_TITLE,description);
        startActivity(player);
    }
    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if(requestCode==REQUEST_PROJECTION){
            projectionRequestPending=false;
            if(resultCode==RESULT_OK&&data!=null){
                Intent start=new Intent(this,ShareService.class)
                    .setAction(ShareService.ACTION_LIVE_START)
                    .putExtra(ShareService.EXTRA_PROJECTION,data)
                    .putExtra(ShareService.EXTRA_QUALITY,selectedLiveQuality)
                    .putExtra(ShareService.EXTRA_MICROPHONE,selectedLiveMic)
                    .putExtra(ShareService.EXTRA_INTERNAL_AUDIO,selectedLiveInternal);
                try{
                    // A fresh projection permission may need to revive the service.
                    // Android 8+ then requires foreground promotion immediately.
                    if(Build.VERSION.SDK_INT>=26)startForegroundService(start);
                    else startService(start);
                    statusText.setText("LIVE: permiso concedido; preparando vídeo en segundo plano…");
                }catch(RuntimeException error){
                    android.util.Log.e("CinemaLive","Android refused foreground screen capture",error);
                    statusText.setText("No se inició LIVE: "+error.getClass().getSimpleName()+
                        ". La sala sigue disponible; revisa los permisos y vuelve a intentar.");
                }
            }else {
                statusText.setText("Pantalla no compartida. Si quieres volver a intentarlo, pulsa Compartir mi pantalla.");
                CinemaNotice.makeText(this,"Puedes seguir usando la sala. No se activó la captura.",Toast.LENGTH_LONG).show();
            }
            return;
        }
        if(requestCode==REQUEST_VIDEO && (resultCode!=RESULT_OK||data==null||data.getData()==null)){
            oneTapPending=false;oneTapAutoDiscovery=false;return;
        }
        if (requestCode != REQUEST_VIDEO) return;
        showSourcePicker(0);
        importMediaUri(data.getData());
    }

    private static final long MAX_IMPORTED_BYTES=1_500_000_000L;
    private volatile boolean cancelImport;
    private Button cancelImportButton;
    private void setImportCancelVisible(boolean active){if(cancelImportButton!=null){cancelImportButton.setEnabled(active);cancelImportButton.setVisibility(active?View.VISIBLE:View.GONE);}}
    private String inspectLocalMedia(File file){
        android.media.MediaExtractor extractor=new android.media.MediaExtractor();
        String video="—",audio="—",size="—",fps="—";
        try{
            extractor.setDataSource(file.getAbsolutePath());
            int tracks=extractor.getTrackCount();
            for(int i=0;i<Math.min(32,tracks);i++){
                android.media.MediaFormat track=extractor.getTrackFormat(i);
                String mime=track.containsKey(android.media.MediaFormat.KEY_MIME)?
                    track.getString(android.media.MediaFormat.KEY_MIME):"";
                if(mime!=null&&mime.startsWith("video/")){
                    video=mime;
                    if(track.containsKey(android.media.MediaFormat.KEY_WIDTH)&&
                        track.containsKey(android.media.MediaFormat.KEY_HEIGHT))
                        size=track.getInteger(android.media.MediaFormat.KEY_WIDTH)+"×"+
                            track.getInteger(android.media.MediaFormat.KEY_HEIGHT);
                    if(track.containsKey(android.media.MediaFormat.KEY_FRAME_RATE))
                        fps=track.getInteger(android.media.MediaFormat.KEY_FRAME_RATE)+" fps";
                }else if(mime!=null&&mime.startsWith("audio/"))audio=mime;
            }
        }catch(Exception unsupported){
            return "Pistas no identificadas; el archivo puede requerir otro decodificador.";
        }finally{try{extractor.release();}catch(Exception ignored){CrashDiagnostics.nonFatal(es.cinemazero.core.RoomDiagnostics.Code.UI_FAILURE);}}
        return "Vídeo "+video+" · audio "+audio+" · "+size+" · "+fps;
    }
    private void importMediaUri(Uri uri){
        final boolean autoStart=oneTapPending;
        oneTapPending=false;
        if(importing){chosenText.setText("Ya hay una importación en curso; puedes cancelarla.");return;}
        if(uri==null||(!"content".equalsIgnoreCase(uri.getScheme())&&
            !"file".equalsIgnoreCase(uri.getScheme()))){
            chosenText.setText("Solo se aceptan archivos content:// o file:// compartidos.");return;
        }
        String name="vídeo";
        long hint=-1;
        try(Cursor cursor=getContentResolver().query(uri,null,null,null,null)){
            if(cursor!=null&&cursor.moveToFirst()){
                int n=cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                int s=cursor.getColumnIndex(OpenableColumns.SIZE);
                if(n>=0&&!cursor.isNull(n))name=cursor.getString(n);
                if(s>=0&&!cursor.isNull(s))hint=cursor.getLong(s);
            }
        }catch(Exception ignored){CrashDiagnostics.nonFatal(es.cinemazero.core.RoomDiagnostics.Code.UI_FAILURE);}
        if("vídeo".equals(name)&&uri.getLastPathSegment()!=null)
            name=uri.getLastPathSegment();
        name=name.replaceAll("[\\p{Cc}\\p{Cf}]"," ").trim();
        if(name.length()>100)name=name.substring(0,100);
        String mime=null;
        try{mime=getContentResolver().getType(uri);}catch(Exception ignored){CrashDiagnostics.nonFatal(es.cinemazero.core.RoomDiagnostics.Code.UI_FAILURE);}
        FormatSupport.Kind kind=FormatSupport.detect(name);
        if(!FormatSupport.canImportLocal(kind))kind=FormatSupport.fromMime(mime);
        if(!FormatSupport.canImportLocal(kind)){
            chosenText.setText("Formato local no admitido. Comparte MP4, WebM, MKV o MPEG-TS.");
            return;
        }
        final String suffix=kind==FormatSupport.Kind.WEBM?".webm":
            kind==FormatSupport.Kind.MATROSKA?".mkv":
            kind==FormatSupport.Kind.MPEG_TS?".ts":".mp4";
        final String title=name;final long expected=hint;
        final FormatSupport.Kind importedKind=kind;
        if(expected>MAX_IMPORTED_BYTES){
            chosenText.setText("El archivo supera el límite local de 1,5 GB.");return;
        }
        if(expected>0&&expected+64_000_000L>getCacheDir().getUsableSpace()){
            chosenText.setText("Espacio insuficiente para importar sin agotar el almacenamiento.");return;
        }
        importing=true;cancelImport=false;
        oneTapAutoDiscovery=autoStart;
        if(browseButton!=null)browseButton.setEnabled(false);
        if(cancelImportButton!=null)setImportCancelVisible(true);
        chosenText.setText("Importando "+title+" · cancelar si necesitas…");
        if(!submitFileCopy(()->{
            File target=new File(getCacheDir(),"cinema-video-"+System.currentTimeMillis()+suffix);
            try{
                try(InputStream in=getContentResolver().openInputStream(uri);
                    OutputStream out=new BufferedOutputStream(new FileOutputStream(target))){
                    if(in==null)throw new IOException("No se pudo leer el archivo compartido");
                    byte[] block=new byte[128*1024];int n;long total=0;
                    while((n=in.read(block))!=-1){
                        if(cancelImport||Thread.currentThread().isInterrupted())
                            throw new IOException("Importación cancelada");
                        total+=n;
                        if(total>MAX_IMPORTED_BYTES)throw new IOException("Archivo superior a 1,5 GB");
                        if(getCacheDir().getUsableSpace()<64_000_000L)
                            throw new IOException("Espacio insuficiente; copia detenida de forma segura");
                        out.write(block,0,n);
                    }
                    if(total==0)throw new IOException("Archivo vacío");
                }
                if(cancelImport)throw new IOException("Importación cancelada");
                String properties=inspectLocalMedia(target);
                boolean adaptMp4=false;
                if(importedKind==FormatSupport.Kind.MP4){
                    try{adaptMp4=!compatibleMp4(target);}
                    catch(IOException|RuntimeException inspectionUnavailable){
                        // Unknown codec metadata is not proof that conversion is required.
                        properties+=" · comprueba la reproducción con tus invitados";
                    }
                }
                final boolean requiresAdaptation=adaptMp4;
                final String mediaProperties=properties;
                // Old cache copies are not automatically removed while an active
                // room may still be serving them; clean up only if not in use.
                ui.post(()->{
                    if(isFinishing()||isDestroyed()){target.delete();return;}
                    localPath=target.getAbsolutePath();localTitle=title;
                    localMp4NeedsAdaptation=requiresAdaptation;
                    urlInput.setText("");
                    showSourcePicker(0);
                    chosenText.setText("✓ "+title+" · "+mediaProperties+
                        " · compatibilidad final depende del receptor");
                    updateSourceMode();
                    importing=false;
                    if(browseButton!=null)browseButton.setEnabled(true);
                    if(cancelImportButton!=null)setImportCancelVisible(false);
                    if(autoStart&&!isFinishing()&&!isDestroyed())startRoom();
                });
            }catch(Exception failure){
                target.delete();
                ui.post(()->{
                    if(isFinishing()||isDestroyed())return;
                    chosenText.setText("Importación detenida: "+failure.getMessage());
                    oneTapAutoDiscovery=false;
                    importing=false;
                    if(browseButton!=null)browseButton.setEnabled(true);
                    if(cancelImportButton!=null)setImportCancelVisible(false);
                });
            }
        })){
            importing=false;oneTapAutoDiscovery=false;
            if(browseButton!=null)browseButton.setEnabled(true);
            if(cancelImportButton!=null)setImportCancelVisible(false);
        }
    }
    private void startLiveShare(){
        String state=SessionVault.preferences(MainActivity.this).getString("status","");
        if(!isActiveRoom()){
            CinemaNotice.makeText(this,"La sala no está disponible. Espera la recuperación o crea una nueva.",Toast.LENGTH_LONG).show();
            return;
        }
        LinearLayout choices=new LinearLayout(this);
        choices.setOrientation(LinearLayout.VERTICAL);
        choices.setPadding(dp(18),dp(8),dp(18),dp(4));
        final int[] pendingQuality={Math.max(0,Math.min(2,selectedLiveQuality))};
        RadioGroup modes=new RadioGroup(this);
        modes.setOrientation(LinearLayout.HORIZONTAL);
        int[] qualityOrder={1,2,0};
        String[] qualityLabels={"Ahorro\n480p · 15 FPS","Equilibrado\n720p · 24 FPS","Alta\n1080p · 30 FPS"};
        int[] ids=new int[3];
        RadioButton[] cards=new RadioButton[3];
        for(int i=0;i<qualityOrder.length;i++){
            final int quality=qualityOrder[i];
            RadioButton choice=new RadioButton(this);
            choice.setId(View.generateViewId());ids[quality]=choice.getId();cards[quality]=choice;
            choice.setButtonDrawable((android.graphics.drawable.Drawable)null);
            choice.setText(qualityLabels[quality]);choice.setTextSize(11);
            choice.setTextColor(CZ_TEXT);choice.setGravity(Gravity.CENTER);
            choice.setMinHeight(dp(64));choice.setPadding(dp(4),dp(8),dp(4),dp(8));
            RadioGroup.LayoutParams qp=new RadioGroup.LayoutParams(0,-2,1);
            if(i>0)qp.leftMargin=dp(5);
            modes.addView(choice,qp);
        }
        modes.setOnCheckedChangeListener((group,checked)->{
            for(int q=0;q<cards.length;q++){
                boolean active=ids[q]==checked;
                if(active)pendingQuality[0]=q;
                cards[q].setBackground(gradient(active?new int[]{0xff6532A0,0xff352054}:
                    new int[]{CZ_RAISED,CZ_SURFACE},10,active?CZ_ACCENT:CZ_BORDER_SOFT));
            }
        });
        modes.check(ids[pendingQuality[0]]);
        choices.addView(modes);
        TextView bitrateHint=text("480p: 700 kbps · 720p: 1.800 kbps · 1080p: 3.500 kbps",11,CZ_MUTED);
        choices.addView(bitrateHint);
        CheckBox mic=new CheckBox(this);
        mic.setText("Incluir micrófono");
        mic.setChecked(selectedLiveMic);
        choices.addView(mic);
        CheckBox internal=new CheckBox(this);
        internal.setText("Audio interno de apps que permiten captura (Android 10+) · experimental");
        internal.setChecked(selectedLiveInternal&&Build.VERSION.SDK_INT>=29);
        internal.setEnabled(Build.VERSION.SDK_INT>=29);
        choices.addView(internal);
        mic.setOnCheckedChangeListener((view,checked)->{
            if(checked)internal.setChecked(false);
        });
        internal.setOnCheckedChangeListener((view,checked)->{
            if(checked)mic.setChecked(false);
        });
        new CinemaDialog.Builder(this)
            .setTitle("Compartir pantalla")
            .setMessage("La pantalla podrá verse por invitados autorizados. Audio interno solo de apps que permitan ser capturadas y mediante canal WebRTC experimental (no se garantiza sincronía). Elige calidad y acepta la captura Android.")
            .setView(choices)
            .setNegativeButton("Cancelar",null)
            .setPositiveButton("Iniciar transmisión",(dialog,which)->{
                selectedLiveQuality=pendingQuality[0];
                getSharedPreferences("live_preferences",MODE_PRIVATE).edit()
                    .putInt("quality",selectedLiveQuality).apply();
                selectedLiveMic=mic.isChecked();
                selectedLiveInternal=internal.isChecked()&&Build.VERSION.SDK_INT>=29;
                if((selectedLiveMic||selectedLiveInternal)&&android.os.Build.VERSION.SDK_INT>=23&&
                   checkSelfPermission(Manifest.permission.RECORD_AUDIO)!=PackageManager.PERMISSION_GRANTED){
                    requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO},REQUEST_MICROPHONE);
                }else requestProjection();
            }).show();
    }
    private void requestProjection(){
        if(projectionRequestPending){
            CinemaNotice.makeText(this,"Ya hay una solicitud de pantalla pendiente.",Toast.LENGTH_SHORT).show();
            return;
        }
        try{
            android.media.projection.MediaProjectionManager manager=
                (android.media.projection.MediaProjectionManager)
                    getSystemService(Context.MEDIA_PROJECTION_SERVICE);
            if(manager==null)throw new IllegalStateException("Captura de pantalla no disponible");
            projectionRequestPending=true;
            // Android 14+ otherwise defaults to offering an individual app window.
            // We share the complete phone display, with the user's consent.
            Intent consent=Build.VERSION.SDK_INT>=34?
                manager.createScreenCaptureIntent(
                    android.media.projection.MediaProjectionConfig.createConfigForDefaultDisplay()):
                manager.createScreenCaptureIntent();
            startActivityForResult(consent,REQUEST_PROJECTION);
        }catch(RuntimeException error){
            projectionRequestPending=false;
            android.util.Log.e("CinemaLive","Projection consent could not be requested",error);
            statusText.setText("No se pudo pedir la captura: "+error.getMessage());
        }
    }
    @Override public void onRequestPermissionsResult(int requestCode,String[] permissions,int[] grants){
        super.onRequestPermissionsResult(requestCode,permissions,grants);
        if(requestCode==REQUEST_MICROPHONE){
            if(grants.length==0||grants[0]!=PackageManager.PERMISSION_GRANTED){
                selectedLiveMic=false;selectedLiveInternal=false;
                CinemaNotice.makeText(this,"Permiso de audio denegado: LIVE continuará solo con vídeo",Toast.LENGTH_LONG).show();
            }
            requestProjection();
        }
    }
    private static boolean compatibleMp4(File file) throws IOException {
        MediaExtractor extractor=new MediaExtractor();
        try {
            extractor.setDataSource(file.getAbsolutePath());
            boolean hasVideo=false;
            for(int n=0;n<extractor.getTrackCount();n++){
                MediaFormat track=extractor.getTrackFormat(n);
                String mime=track.getString(MediaFormat.KEY_MIME);
                if(mime==null)continue;
                if(mime.startsWith("video/")){
                    hasVideo=true;
                    if(!"video/avc".equals(mime))return false;
                }else if(mime.startsWith("audio/")&&!"audio/mp4a-latm".equals(mime)){
                    return false;
                }
            }
            return hasVideo;
        } finally {extractor.release();}
    }

    private void cancelVideoConversion(){
        if(!converting)return;
        converting=false;
        ui.removeCallbacks(conversionProgress);
        if(mediaTransformer!=null){mediaTransformer.cancel();mediaTransformer=null;}
        if(conversionOutput!=null){conversionOutput.delete();conversionOutput=null;}
        if(browseButton!=null)browseButton.setEnabled(true);
        if(convertButton!=null)convertButton.setEnabled(true);
        if(cancelImportButton!=null)setImportCancelVisible(false);
        chosenText.setText("Conversión cancelada: se conserva el vídeo original.");
    }

    private void conversionFailed(String reason,boolean startAfter){
        if(!converting)return;
        converting=false;
        ui.removeCallbacks(conversionProgress);
        mediaTransformer=null;
        if(conversionOutput!=null){conversionOutput.delete();conversionOutput=null;}
        if(browseButton!=null)browseButton.setEnabled(true);
        if(convertButton!=null)convertButton.setEnabled(true);
        if(cancelImportButton!=null)setImportCancelVisible(false);
        failedConversionSource=localPath;
        chosenText.setText("No se pudo crear MP4 compatible: "+reason+" · el original sigue disponible.");
        if(startAfter&&!isFinishing()){
            new CinemaDialog.Builder(this)
                .warning().setTitle("Conversión no disponible")
                .setMessage("Este dispositivo no pudo exportar H.264/AAC. Puedes emitir el original, pero los navegadores pueden no reproducirlo.")
                .setNegativeButton("Cancelar",null)
                .setPositiveButton("Compartir original", (d,which)->{
                    shareOriginalOnce=true;startRoom();
                }).show();
        }
    }

    private void convertLocalVideo(boolean startAfter){
        if(importing||converting){
            CinemaNotice.makeText(this,"Ya hay una importación o conversión en curso",Toast.LENGTH_SHORT).show();
            return;
        }
        if(localPath==null||!new File(localPath).isFile()){
            chosenText.setText("Importa primero un vídeo local para adaptarlo.");return;
        }
        final File input=new File(localPath);
        if(!FormatSupport.canImportLocal(FormatSupport.detect(input.getName()))){
            chosenText.setText("Este formato no admite la conversión local de archivos.");return;
        }
        try{
            if(!input.getCanonicalFile().getParentFile().equals(getCacheDir().getCanonicalFile()))
                throw new IOException("El archivo debe estar importado en la aplicación.");
            long required=Math.max(128_000_000L,input.length()+64_000_000L);
            if(getCacheDir().getUsableSpace()<required)
                throw new IOException("Espacio insuficiente para crear una copia MP4.");
            final File output=new File(getCacheDir(),
                "cinema-video-compatible-"+SystemClock.elapsedRealtime()+".mp4");
            conversionOutput=output;converting=true;
            browseButton.setEnabled(false);
            convertButton.setEnabled(false);
            setImportCancelVisible(true);
            chosenText.setText("Preparando MP4 H.264/AAC · no cierres la aplicación durante el proceso");
            mediaTransformer=new Transformer.Builder(this)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                .addListener(new Transformer.Listener(){
                    @Override public void onCompleted(Composition composition,ExportResult result){
                        if(!converting)return;
                        try{
                            if(!output.isFile()||output.length()==0||output.length()>1_500_000_000L)
                                throw new IOException("Tamaño de MP4 incompatible o fuera de límite");
                            if(!compatibleMp4(output))
                                throw new IOException("El resultado no tiene pistas H.264/AAC compatibles");
                            converting=false;
                            mediaTransformer=null;conversionOutput=null;
                            ui.removeCallbacks(conversionProgress);
                            localPath=output.getAbsolutePath();
                            localMp4NeedsAdaptation=false;
                            failedConversionSource=null;
                            browseButton.setEnabled(true);
                            convertButton.setEnabled(true);
                            setImportCancelVisible(false);
                            chosenText.setText("✓ MP4 H.264/AAC preparado · "+output.length()/1_000_000L+" MB · original conservado");
                            updateSourceMode();
                            if(startAfter&&!isFinishing())startRoom();
                        }catch(IOException bad){conversionFailed(bad.getMessage(),startAfter);}
                    }
                    @Override public void onError(Composition composition,ExportResult result,ExportException error){
                        conversionFailed(error.getMessage()==null?"Códec no compatible":error.getMessage(),startAfter);
                    }
                }).build();
            mediaTransformer.start(MediaItem.fromUri(Uri.fromFile(input)),output.getAbsolutePath());
            ui.post(conversionProgress);
        }catch(Exception error){
            if(converting)conversionFailed(error.getMessage(),startAfter);
            else chosenText.setText("Conversión no iniciada: "+error.getMessage());
        }
    }

    private void startRoom() {
        if(NetAddresses.localAddress()==null){
            statusText.setText("No hay Wi-Fi o punto de acceso con dirección local.");
            new CinemaDialog.Builder(this)
                .warning().setTitle("Conecta los dispositivos")
                .setMessage("Activa Wi-Fi o tu punto de acceso e intenta de nuevo. No necesitas Internet para compartir un vídeo local.")
                .setPositiveButton("Abrir ajustes de Wi-Fi",(d,w)->startActivity(
                    new Intent(Settings.ACTION_WIFI_SETTINGS)))
                .setNegativeButton("Más tarde",null).show();
            return;
        }
        if(importing||converting) { CinemaNotice.makeText(this,"Termina la importación o conversión primero",Toast.LENGTH_SHORT).show(); return; }
        if(sourcePickerMode==0&&localPath!=null&&!shareOriginalOnce){
            FormatSupport.Kind kind=FormatSupport.detect(localPath);
            if((kind==FormatSupport.Kind.MATROSKA||kind==FormatSupport.Kind.MPEG_TS||
                kind==FormatSupport.Kind.MP4&&localMp4NeedsAdaptation)
               &&!localPath.equals(failedConversionSource)){
                convertLocalVideo(true);
                return;
            }
        }
        shareOriginalOnce=false;
        String raw = sourcePickerMode==1?urlInput.getText().toString().trim():"";
        String kind, path, title;
        if (!raw.isEmpty()) {
            if (!raw.startsWith("https://")) { statusText.setText("Usa una URL directa HTTPS válida."); return; }
            String youtubeId;
            try {
                youtubeId = es.cinemazero.core.YouTubeSource.parseVideoId(raw);
            } catch (IllegalArgumentException invalid) {
                statusText.setText(invalid.getMessage());
                return;
            }
            FormatSupport.Kind kindDetected=FormatSupport.detect(raw);
            if(youtubeId==null&&!FormatSupport.nativePreviewCandidate(kindDetected)){
                statusText.setText("Contenedor no identificado o incompatible: selecciona MP4, WebM, MKV, TS, HLS o DASH.");
                return;
            }
            if(!FormatSupport.browserGuestCandidate(kindDetected))
                CinemaNotice.makeText(this,"Esta fuente requiere un receptor Media3 compatible. La web indicará su limitación.",Toast.LENGTH_LONG).show();
            kind = "url"; path = raw;
            title = youtubeId == null ? "Vídeo compartido" : "YouTube · Ver juntos";
            if (youtubeId != null) {
                CinemaNotice.makeText(this,
                  "YouTube requiere Internet compartido para cada invitado",
                  Toast.LENGTH_LONG).show();
            }
        } else if (sourcePickerMode==0 && localPath != null && new File(localPath).isFile()) {
            FormatSupport.Kind localKind=FormatSupport.detect(localPath);
            if(!FormatSupport.nativePreviewCandidate(localKind)){
                statusText.setText("Formato local no compatible con Media3.");
                return;
            }
            if(!FormatSupport.browserGuestCandidate(localKind))
                CinemaNotice.makeText(this,"Los receptores Android Media3 pueden abrir este archivo; algunos navegadores no. Comprueba los códecs.",Toast.LENGTH_LONG).show();
            kind = "file"; path = localPath; title = localTitle;
        } else {
            statusText.setText("Elige un archivo o añade un enlace antes de iniciar.");
            chosenText.setText("Selecciona primero el contenido de la sesión.");
            showSession(0);return;
        }
        String customName=roomNameInput==null?"":roomNameInput.getText().toString().trim();
        if(!customName.isEmpty())title=customName;
        getSharedPreferences("form",MODE_PRIVATE).edit()
            .putString("url",raw).putString("roomName",customName).apply();
        boolean advertiseTv=oneTapAutoDiscovery;
        oneTapAutoDiscovery=false;
        Intent command = new Intent(this, ShareService.class).setAction(ShareService.ACTION_START)
            .putExtra(ShareService.EXTRA_AUTO_TV_DISCOVERY,advertiseTv)
            .putExtra(ShareService.EXTRA_KIND, kind)
            .putExtra(ShareService.EXTRA_PATH, path)
            .putExtra(ShareService.EXTRA_TITLE, title);
        try {
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(command);
            else startService(command);
            inviteStartRequestedAt=SystemClock.elapsedRealtime();
            statusText.setText("Preparando la sala privada…");
            showSession(2); // The code/QR become available as soon as the server is ready.
            updateStatus();
        } catch (Exception e) {
            guidedLivePending=false;guidedLiveDeadline=0L;
            statusText.setText("No se pudo iniciar: " + e.getMessage());
        }
    }
    private final Runnable ticker = new Runnable() {
        @Override public void run() { updateStatus(); ui.postDelayed(this, 1000); }
    };
    private static void setTextIfChanged(TextView view,String value){
        if(!android.text.TextUtils.equals(view.getText(),value))view.setText(value);
    }
    private void updateStatus() {
        String status = SessionVault.preferences(MainActivity.this).getString("status", "DETENIDO");
        String token = SessionVault.preferences(MainActivity.this).getString("token","");
        String pin = SessionVault.preferences(MainActivity.this).getString("pin","");
        String owner = SessionVault.preferences(MainActivity.this).getString("ownerSecret","");
        boolean live=SessionVault.preferences(MainActivity.this).getBoolean("live",false);
        String liveError=SessionVault.preferences(MainActivity.this).getString("liveError","");
        long tvUntil=SessionVault.preferences(MainActivity.this).getLong("tvDiscoverUntil",0);
        boolean tvVisible=tvUntil>System.currentTimeMillis();
        if(tvDiscoveryButton!=null)setTextIfChanged(tvDiscoveryButton,tvVisible?
            "■ Ocultar sala a televisores · visible "+
                Math.max(1,(tvUntil-System.currentTimeMillis()+59999)/60000)+" min":
            "📺 Hacer visible esta sala para Android TV (5 min)");
        boolean roomActive="EMITIENDO".equals(status)&&ShareService.isRoomServing(token);
        boolean interrupted="EMITIENDO".equals(status)&&!roomActive;
        live=roomActive&&live;
        boolean servicePreparing=ShareService.isPreparingRoom();
        boolean startPending=inviteStartRequestedAt>0&&SystemClock.elapsedRealtime()-inviteStartRequestedAt<2500L;
        if(roomActive||servicePreparing||status.startsWith("ERROR"))inviteStartRequestedAt=0;
        boolean preparing=!roomActive&&(servicePreparing||interrupted||startPending&&!status.startsWith("ERROR"));
        String roomStatus=roomActive?"Activa":preparing?"Preparando":status.startsWith("ERROR")?status:"DETENIDO".equals(status)?"Detenido":status;
        setTextIfChanged(statusText,"●  Estado: "+roomStatus+
            (live?" · LIVE SHARE activo":liveError.isEmpty()?"":" · LIVE: "+liveError));
        statusText.setTextColor(status.startsWith("ERROR")?CZ_ERROR:preparing?CZ_ACCENT:CZ_SUCCESS);
        setTextIfChanged(joinCodeText,!roomActive||pin.isEmpty()?"—":pin);
        if(createRoomAction!=null)createRoomAction.setEnabled(!preparing&&!roomActive);
        if(closeRoomAction!=null)closeRoomAction.setEnabled(roomActive||preparing);
        if(inviteRetryAction!=null)inviteRetryAction.setVisibility(roomActive?View.VISIBLE:View.GONE);
        if(liveStateCard!=null)setTextIfChanged(liveStateCard,live?
            "● LIVE ACTIVO · Pantalla compartida. Puedes detener solo la pantalla.":
            roomActive?"○ Pantalla detenida · Sala y enlace disponibles":
            "○ Sin sala activa · crea o reabre una sala para emitir");
        if(stopLiveButton!=null)stopLiveButton.setEnabled(live);
        if(guidedLivePending){
            if(roomActive&&!isFinishing()&&!isDestroyed()){
                beginGuidedLiveConsent();
            }else if(status.startsWith("ERROR")||
                     (guidedLiveDeadline>0&&SystemClock.elapsedRealtime()>guidedLiveDeadline)){
                guidedLivePending=false;
                guidedLiveDeadline=0L;
                CinemaNotice.makeText(this,"No se pudo preparar el directo. Revisa Wi-Fi y vuelve a pulsar Compartir mi pantalla.",
                    Toast.LENGTH_LONG).show();
            }
        }
        if(beginnerHelp!=null){
            beginnerHelp.setVisibility(roomActive?View.VISIBLE:View.GONE);
            setTextIfChanged(beginnerHelp,live?
                "Puedes abrir otra app mientras compartes. Envía el enlace desde Salas.":
                "Tu sala está lista. Ve a Salas para invitar a tus amigos.");
        }
        int visual=roomActive?2:preparing?1:status.startsWith("ERROR")?3:0;
        if(inviteMark!=null&&inviteVisualState!=visual){
            inviteVisualState=visual;
            inviteMark.setState(visual);
            android.view.ViewGroup.LayoutParams sealSize=inviteMark.getLayoutParams();
            sealSize.width=dp(visual==0||visual==3?112:152);sealSize.height=dp(visual==0||visual==3?92:125);
            inviteMark.setLayoutParams(sealSize);
        }
        if(inviteHeadline!=null)setTextIfChanged(inviteHeadline,roomActive?"¡Sala creada!":
            preparing?"Preparando tu sala":status.startsWith("ERROR")?"No se pudo crear la sala":"Crea tu sala privada");
        if(inviteReturnAction!=null){inviteReturnAction.setVisibility(visual==0||visual==3?View.VISIBLE:View.GONE);
            setTextIfChanged(inviteReturnAction,visual==3?"Volver a intentar":"Crear sala");}
        if(headerStatus!=null){
            headerStatus.setVisibility(roomActive?View.VISIBLE:View.GONE);
            setTextIfChanged(headerStatus,live?"● En directo":"● Sala activa");
        }
        if(homeContinueCard!=null){
            homeContinueCard.setVisibility(roomActive?View.VISIBLE:View.GONE);
            if(roomActive){String actualTitle=SessionVault.preferences(MainActivity.this).getString("resumeTitle","");
                setTextIfChanged(homeContinueTitle,actualTitle.isEmpty()?"Mi sala":actualTitle);
                setTextIfChanged(homeContinueState,live?"Pantalla compartida · sala activa":"Sala privada activa");}
        }
        if(homePrimaryButton!=null)setTextIfChanged(homePrimaryButton,
            roomActive?"▶  Continuar mi sala":"▶  Ver juntos");
        if(homeStatus!=null)setTextIfChanged(homeStatus,roomActive?
            "● Sala activa"+(live?" · pantalla compartida":"")+" · lista para invitar":
            status.startsWith("ERROR")?"⚠ No se pudo crear la sala · vuelve a intentarlo":
            "○ Elige un vídeo y empezamos");
        if(sessionSummary!=null)setTextIfChanged(sessionSummary,roomActive?
            "Tu sala está en marcha · Invitar comparte el acceso":
            currentSessionStep==0?"Mira contenido con tus amigos en sincronía.":
                "Aún no hay sala activa · completa los pasos para empezar.");
        long now=SystemClock.elapsedRealtime();
        if(now>=nextLanScanAt){
            cachedLanIp=NetAddresses.localAddress();
            nextLanScanAt=now+4000L;
        }
        String localIp=cachedLanIp;
        if(homeNetworkInfo!=null)setTextIfChanged(homeNetworkInfo,localIp==null?
            "⚠ No hay red local. Activa Wi-Fi o punto de acceso.":
            "✓ Red local lista · los invitados deben conectarse a la misma Wi-Fi");
        String roomPath=!roomActive||token.isEmpty()||localIp==null||pin.isEmpty()?null:
            "http://"+localIp+":8765/room/"+token;
        currentRoomUrl=roomPath==null?null:roomPath+"#pin="+pin;
        ownerRoomUrl=roomPath==null||owner.isEmpty()?null:
            roomPath+"#pin="+pin+"&owner="+owner;
        if(socialEntryButton!=null)socialEntryButton.setVisibility(
            roomActive&&ownerRoomUrl!=null?View.VISIBLE:View.GONE);
        setTextIfChanged(linkText,currentRoomUrl == null ?
            (roomActive?"Enlace pendiente. Comprueba la conexión Wi-Fi.":preparing?"Preparando enlace…":"El enlace estará disponible al crear la sala.") :
            "Dirección privada:\n" + currentRoomUrl);
        copyButton.setEnabled(currentRoomUrl != null);
        boolean inviteLinkReady=roomActive&&currentRoomUrl!=null;
        boolean inviteOwnerReady=roomActive&&ownerRoomUrl!=null;
        // Resolve a single final presentation per refresh. Avoid toggling text
        // and visibility twice every second while the network is recovering.
        String inviteDescription=roomActive?
            (!inviteLinkReady?"Sala creada. Activa Wi-Fi o el punto de acceso para invitar.":
                live?"Tu pantalla se está compartiendo. Invita a tus amigos.":"Comparte la invitación y empieza a ver juntos."):
            preparing?"Tu sala se está activando. En unos segundos estará lista para invitar a otros.":
            status.startsWith("ERROR")?"Revisa la conexión y vuelve a crear tu sala.":"El código y la invitación aparecerán cuando esté lista.";
        if(inviteSubtitle!=null)setTextIfChanged(inviteSubtitle,inviteDescription);
        String readinessMessage=visual==3?status:
            roomActive&&!inviteLinkReady?"Esperando una dirección de red local.":
            inviteLinkReady&&!inviteOwnerReady?"El enlace de invitación está listo. El mando aún no está disponible.":"";
        if(inviteNextStep!=null){
            setTextIfChanged(inviteNextStep,readinessMessage);
            inviteNextStep.setVisibility(readinessMessage.isEmpty()?View.GONE:View.VISIBLE);
        }
        if(inviteProgressRow!=null)inviteProgressRow.setVisibility(preparing||roomActive&&!inviteLinkReady?View.VISIBLE:View.GONE);
        if(invitePinCard!=null)invitePinCard.setVisibility(roomActive&&!pin.isEmpty()?View.VISIBLE:View.GONE);
        if(inviteShareAction!=null)inviteShareAction.setVisibility(inviteLinkReady?View.VISIBLE:View.GONE);
        if(invitePlaybackAction!=null)invitePlaybackAction.setVisibility(inviteOwnerReady?View.VISIBLE:View.GONE);
        if(inviteManageAction!=null)inviteManageAction.setVisibility(inviteOwnerReady?View.VISIBLE:View.GONE);
        if(inviteQrNotice!=null)inviteQrNotice.setVisibility(inviteLinkReady?View.VISIBLE:View.GONE);
        if(inviteQrAction!=null)inviteQrAction.setVisibility(inviteLinkReady?View.VISIBLE:View.GONE);
        copyButton.setVisibility(inviteLinkReady?View.VISIBLE:View.GONE);
        if(inviteLiveShortcut!=null)inviteLiveShortcut.setEnabled(!preparing);
        if(inviteProgressSteps!=null){
            boolean[] complete={roomActive||preparing,roomActive,currentRoomUrl!=null,currentRoomUrl!=null&&ownerRoomUrl!=null};
            String[] labels={"Solicitud","Sala","Enlace","Lista"};
            for(int i=0;i<complete.length;i++){
                boolean pending=preparing&&i==1;
                setTextIfChanged(inviteProgressSteps[i],(complete[i]?"✓":pending?"◉":"○")+"\n"+labels[i]);
                inviteProgressSteps[i].setTextColor(complete[i]?CZ_ACCENT:pending?CZ_LILAC:CZ_MUTED);
            }
        }
        if(inviteShareAction!=null)inviteShareAction.setEnabled(currentRoomUrl!=null);
        if(invitePlaybackAction!=null)invitePlaybackAction.setEnabled(roomActive&&ownerRoomUrl!=null);
        if(inviteManageAction!=null)inviteManageAction.setEnabled(roomActive&&ownerRoomUrl!=null);
        if(inviteCodeCopy!=null)inviteCodeCopy.setEnabled(roomActive&&!pin.isEmpty());
        if(inviteQrAction!=null)inviteQrAction.setEnabled(currentRoomUrl!=null);
        if(inviteQrIcon!=null){inviteQrIcon.setEnabled(currentRoomUrl!=null);inviteQrIcon.setAlpha(currentRoomUrl==null?.55f:1f);}
        if(inviteQrDrawer!=null&&currentRoomUrl==null){
            inviteQrDrawer.setVisibility(View.GONE);
            if(inviteQrAction!=null)setTextIfChanged(inviteQrAction,"▧  Mostrar QR");
        }
        if(remoteStatusText!=null){
            String state=SessionVault.preferences(MainActivity.this)
                .getString("remoteState","Acceso remoto no configurado");
            String invite=SessionVault.preferences(MainActivity.this)
                .getString("remoteWatchUrl","");
            setTextIfChanged(remoteStatusText,state);
            setTextIfChanged(remoteInviteText,invite.isEmpty()?
                "Sin enlace remoto. Conecta el servidor HTTPS después de iniciar LIVE.":invite);
            remoteCopyButton.setEnabled(!invite.isEmpty());
            if(remoteChatSend!=null){
                boolean busy=ShareService.remoteChatBusy();String chatState=ShareService.remoteChatStatus();
                remoteChatSend.setEnabled(!invite.isEmpty()&&!busy);
                setTextIfChanged(remoteChatStatus,chatState);
                if(pendingRemoteDraft!=null&&!busy){
                    if(invite.equals(pendingRemoteInvite)&&"Mensaje enviado".equals(chatState)&&pendingRemoteDraft.equals(remoteChatInput.getText().toString()))remoteChatInput.getText().clear();
                    pendingRemoteDraft=null;pendingRemoteInvite="";
                }
                String snapshot=ShareService.remoteChatSnapshot();
                if(!snapshot.equals(lastRemoteChat)){
                    lastRemoteChat=snapshot;StringBuilder messages=new StringBuilder();
                    try{org.json.JSONArray chat=new org.json.JSONArray(snapshot);for(int i=0;i<chat.length();i++){
                        org.json.JSONObject item=chat.optJSONObject(i);if(item!=null)messages.append(item.optString("name")).append(": ").append(item.optString("text")).append('\n');
                    }}catch(org.json.JSONException ignored){CrashDiagnostics.nonFatal(es.cinemazero.core.RoomDiagnostics.Code.REQUEST_FAILURE);}
                    setTextIfChanged(remoteChatFeed,messages.length()==0?"Sin mensajes":messages.toString());
                }
            }
        }
        if (!java.util.Objects.equals(currentRoomUrl, qrUrl)) {
            final String invite=currentRoomUrl;
            final boolean changedBefore=qrUrl!=null;
            qrUrl=invite;
            if(invite==null){
                qrView.setImageDrawable(null);
                qrView.setVisibility(View.GONE);
            }else{
                // Encoding 440x440 bitmap off the main thread avoids a visible UI hitch.
                try{qrEncoder.execute(()->{
                    try{
                        BitMatrix matrix=new MultiFormatWriter().encode(invite,
                            BarcodeFormat.QR_CODE,440,440);
                        int[] pixels=new int[440*440];
                        for(int y=0;y<440;y++)for(int x=0;x<440;x++)
                            pixels[y*440+x]=matrix.get(x,y)?Color.BLACK:Color.WHITE;
                        Bitmap bitmap=Bitmap.createBitmap(pixels,440,440,Bitmap.Config.ARGB_8888);
                        ui.post(()->{
                            if(!isFinishing()&&!isDestroyed()&&invite.equals(qrUrl)){
                                qrView.setImageBitmap(bitmap);
                                qrView.setBackgroundColor(Color.WHITE);
                                qrView.setVisibility(View.VISIBLE);
                            }else bitmap.recycle();
                        });
                    }catch(Exception bad){
                        ui.post(()->{
                            if(invite.equals(qrUrl)&&!isFinishing())qrView.setVisibility(View.GONE);
                        });
                    }
                });}catch(java.util.concurrent.RejectedExecutionException closing){
                    // A network change racing with Activity destruction must
                    // not restart a QR encoding job on a stopped executor.
                    android.util.Log.d("CinemaOwner","QR generation skipped: UI already closing");
                }
            }
            if(changedBefore&&invite!=null&&homeNetworkInfo!=null)
                homeNetworkInfo.setText("La dirección de la sala cambió. Vuelve a compartir el QR.");
        }
    }
    @Override protected void onResume() {
        super.onResume();
        // When Android killed the old service, restore the room without ever
        // reusing an old MediaProjection permission or opening a dead URL.
        android.content.SharedPreferences session=SessionVault.preferences(MainActivity.this);
        if(session.getBoolean("resumeRoom",false)&&
            !ShareService.isRoomServing(session.getString("resumeToken",""))&&
            !ShareService.isPreparingRoom()){
            try{
                Intent recover=new Intent(this,ShareService.class).setAction(ShareService.ACTION_RECOVER);
                if(Build.VERSION.SDK_INT>=26)startForegroundService(recover);
                else startService(recover);
            }catch(RuntimeException denied){
                android.util.Log.w("CinemaLive","Android blocked room recovery",denied);
                CinemaNotice.makeText(this,"Android no permitió recuperar la sala. Vuelve a abrirla desde Salas.",
                    Toast.LENGTH_LONG).show();
            }
        }
        ui.removeCallbacks(ticker);
        nextLanScanAt=0;
        try{
            android.net.ConnectivityManager manager=(android.net.ConnectivityManager)
                getSystemService(CONNECTIVITY_SERVICE);
            if(manager!=null&&!monitoringNetwork){
                manager.registerDefaultNetworkCallback(lanChanges);
                monitoringNetwork=true;
            }
        }catch(RuntimeException ignored){CrashDiagnostics.nonFatal(es.cinemazero.core.RoomDiagnostics.Code.UI_FAILURE);}
        ui.post(ticker);
    }
    @Override protected void onPause() {
        lanActionEpoch.incrementAndGet();
        ui.removeCallbacks(ticker);
        if(monitoringNetwork){
            try{
                android.net.ConnectivityManager manager=(android.net.ConnectivityManager)
                    getSystemService(CONNECTIVITY_SERVICE);
                if(manager!=null)manager.unregisterNetworkCallback(lanChanges);
            }catch(RuntimeException ignored){CrashDiagnostics.nonFatal(es.cinemazero.core.RoomDiagnostics.Code.UI_FAILURE);}
            monitoringNetwork=false;
        }
        super.onPause();
    }
    @Override protected void onDestroy() {
        if(navigationMenu!=null)navigationMenu.dismiss();
        if(Build.VERSION.SDK_INT>=33&&platformBackCallback!=null){
            getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(platformBackCallback);
            platformBackCallback=null;
        }
        cancelVideoConversion();
        ui.removeCallbacks(conversionProgress);
        fileCopy.shutdownNow();qrEncoder.shutdownNow();connectionProbe.shutdownNow();
        super.onDestroy();
    }
}
