package es.cinemazero;

import android.app.Activity;
import android.content.ClipboardManager;
import android.content.ClipData;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.CookieManager;
import android.webkit.PermissionRequest;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.ImageView;
import android.widget.TextView;

import es.cinemazero.core.TvRoomLink;

/** Android tablet sidecar with no public website, backend or third-party WebView access. */
public final class TabletCompanionActivity extends Activity {
    private static final int BACKGROUND=0xff0C0918,CARD=0xff14102E,
        BORDER=0xff42305F,INK=0xffFAF6FF,MUTED=0xffC6BBD6,ACCENT=0xffB174FF;
    private EditText inviteInput;
    private TextView hint;
    private LinearLayout login,header;
    private ScrollView loginScroll;
    private WebView companion;
    private boolean connected=false;
    private TvRoomLink.Endpoint endpoint;

    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private GradientDrawable background(int color,int border,int radius){
        GradientDrawable d=new GradientDrawable();
        d.setColor(color);d.setCornerRadius(dp(radius));
        if(border!=0)d.setStroke(dp(1),border);
        return d;
    }
    private TextView text(String value,int size,int color,boolean strong){
        TextView result=new TextView(this);
        result.setText(value);result.setTextSize(size);result.setTextColor(color);
        result.setPadding(0,dp(6),0,dp(6));
        if(strong)result.setTypeface(Typeface.create("sans-serif-medium",Typeface.BOLD));
        return result;
    }
    private Button button(String label,boolean primary){
        Button b=new Button(this);b.setText(label);b.setTextSize(14);
        b.setAllCaps(false);b.setMinHeight(dp(52));b.setMinimumHeight(dp(52));b.setTextColor(INK);
        b.setMinWidth(0);b.setMinimumWidth(0);
        GradientDrawable surface=primary?new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff9845E8,0xff5420BC}):background(0xff211836,BORDER,12);
        surface.setCornerRadius(dp(12));surface.setStroke(dp(1),primary?ACCENT:BORDER);
        b.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x44FFFFFF),surface,null));
        CinemaMotion.pressFeedback(b);
        return b;
    }
    private void add(LinearLayout parent,View v,int bottom){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);
        p.bottomMargin=dp(bottom);parent.addView(v,p);
    }
    @Override protected void onCreate(Bundle savedInstanceState){
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(BACKGROUND);
        getWindow().setNavigationBarColor(BACKGROUND);
        LinearLayout root=new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(BACKGROUND);
        setContentView(root);

        header=new LinearLayout(this);header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(14),dp(11),dp(14),dp(9));
        header.setBackground(background(CARD,BORDER,0));
        Button exit=button("← Volver",false);
        exit.setMinWidth(dp(48));exit.setMinimumWidth(dp(48));
        exit.setPadding(dp(12),dp(8),dp(12),dp(8));
        header.addView(exit,new LinearLayout.LayoutParams(-2,-2));
        exit.setOnClickListener(v->{if(connected)disconnect();else finish();});
        ImageView brand=new ImageView(this);brand.setImageResource(R.drawable.cz_pro_mark);brand.setContentDescription(null);
        LinearLayout.LayoutParams brandParams=new LinearLayout.LayoutParams(dp(36),dp(36));brandParams.leftMargin=dp(12);header.addView(brand,brandParams);
        TextView title=text("CINEMA PRO",15,INK,true);
        title.setGravity(Gravity.CENTER_VERTICAL);title.setMaxLines(2);
        header.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        root.addView(header,new LinearLayout.LayoutParams(-1,-2));

        login=new LinearLayout(this);login.setOrientation(LinearLayout.VERTICAL);
        login.setPadding(dp(20),dp(27),dp(20),dp(20));
        loginScroll=new ScrollView(this);loginScroll.setFillViewport(false);loginScroll.setClipToPadding(false);
        loginScroll.addView(login,new ScrollView.LayoutParams(-1,-2));
        root.addView(loginScroll,new LinearLayout.LayoutParams(-1,0,1));
        add(login,text("Control complementario (tablet / TV)",25,INK,true),8);
        add(login,text("Consulta el vídeo actual, conversa, reacciona y gestiona la cola sin duplicar sonido. Usa el enlace privado enviado por el anfitrión, en la misma Wi-Fi.",14,MUTED,false),18);
        inviteInput=new EditText(this);inviteInput.setContentDescription("Enlace privado de la sala");inviteInput.setTextColor(INK);
        inviteInput.setHintTextColor(MUTED);inviteInput.setHint("http://192.168…:8765/room/…#pin=…");
        inviteInput.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_VARIATION_URI);
        inviteInput.setSingleLine(false);inviteInput.setMinLines(2);inviteInput.setMaxLines(4);
        inviteInput.setPadding(dp(14),dp(11),dp(14),dp(11));
        inviteInput.setBackground(background(CARD,BORDER,13));
        add(login,inviteInput,9);
        Button paste=button("▢  Pegar enlace",false);
        add(login,paste,8);
        paste.setOnClickListener(v->{
            ClipboardManager clipboard=(ClipboardManager)getSystemService(Context.CLIPBOARD_SERVICE);
            ClipData clip=clipboard==null?null:clipboard.getPrimaryClip();
            if(clip!=null&&clip.getItemCount()>0){
                CharSequence content=clip.getItemAt(0).coerceToText(this);
                if(content!=null)inviteInput.setText(content);
            }
        });
        Button connect=button("▤  Entrar como segunda pantalla",true);
        add(login,connect,11);connect.setOnClickListener(v->connect());
        hint=text("Tu enlace incluye el PIN. Solo se aceptan servidores de sala con IP privada y puerto 8765.",12,MUTED,false);
        add(login,hint,0);

        companion=new WebView(this);companion.setVisibility(View.GONE);
        companion.setBackgroundColor(BACKGROUND);
        companion.setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView view,WebResourceRequest request){
                if(!request.isForMainFrame())return false;
                android.net.Uri uri=request.getUrl();
                if(endpoint==null||!"http".equals(uri.getScheme())||
                    !endpoint.host.equals(uri.getHost())||
                    endpoint.port!=uri.getPort()||
                    !("/room/"+endpoint.token).equals(uri.getPath())){
                    hint.setText("Se bloqueó una navegación fuera de tu sala.");
                    return true;
                }
                return false;
            }
            @Override public void onReceivedError(WebView view,WebResourceRequest request,
                    android.webkit.WebResourceError error){
                if(request.isForMainFrame())runOnUiThread(()->{
                    disconnect();
                    hint.setText("No se pudo conectar. Comprueba la Wi-Fi y que el Android anfitrión siga activo.");
                });
            }
        });
        companion.setWebChromeClient(new WebChromeClient(){
            @Override public void onPermissionRequest(PermissionRequest request){
                request.deny(); // Companion needs no camera, microphone or capture privileges.
            }
        });
        companion.getSettings().setJavaScriptEnabled(true);
        companion.getSettings().setDomStorageEnabled(true);
        companion.getSettings().setAllowFileAccess(false);
        companion.getSettings().setAllowContentAccess(false);
        companion.getSettings().setJavaScriptCanOpenWindowsAutomatically(false);
        companion.getSettings().setSupportMultipleWindows(false);
        companion.getSettings().setMediaPlaybackRequiresUserGesture(true);
        companion.getSettings().setMixedContentMode(android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        companion.getSettings().setSafeBrowsingEnabled(true);
        CookieManager.getInstance().setAcceptCookie(true);
        root.addView(companion,new LinearLayout.LayoutParams(-1,0,1));
    }
    /** Accept copied invitation sentences but validate the extracted URI strictly. */
    private static String invitation(String raw){
        if(raw==null||raw.length()>1500)throw new IllegalArgumentException("Enlace demasiado largo");
        int start=raw.indexOf("http://");
        if(start<0)throw new IllegalArgumentException("Necesitas el enlace privado de la sala");
        String candidate=raw.substring(start).split("[\\s\\r\\n]",2)[0];
        if(candidate.length()>400)throw new IllegalArgumentException("Enlace demasiado largo");
        return candidate;
    }
    private void connect(){
        try{
            endpoint=TvRoomLink.parse(invitation(inviteInput.getText().toString()));
            if(!TvRoomLink.validPin(endpoint.pin))
                throw new IllegalArgumentException("El enlace debe incluir un PIN de 6 cifras");
            // Reconstruct the guest invitation. Drop unrelated fragments and any owner key.
            String guest=endpoint.roomUrl()+"#pin="+endpoint.pin+"&view=companion";
            connected=true;
            loginScroll.setVisibility(View.GONE);companion.setVisibility(View.VISIBLE);
            companion.loadUrl(guest);
        }catch(IllegalArgumentException bad){
            hint.setText(bad.getMessage());connected=false;
        }
    }
    private void disconnect(){
        connected=false;endpoint=null;
        companion.stopLoading();companion.loadUrl("about:blank");
        companion.setVisibility(View.GONE);CinemaMotion.visible(loginScroll,true);
        hint.setText("Desconectado. Pega un enlace nuevo para unirte otra vez.");
    }
    @Override public void onBackPressed(){
        if(connected){disconnect();return;}
        super.onBackPressed();
    }
    @Override protected void onResume(){
        super.onResume();if(companion!=null)companion.onResume();
    }
    @Override protected void onPause(){
        if(companion!=null)companion.onPause();super.onPause();
    }
    @Override protected void onDestroy(){
        if(companion!=null){
            try{companion.stopLoading();companion.loadUrl("about:blank");}catch(Exception ignored){CrashDiagnostics.nonFatal(es.cinemazero.core.RoomDiagnostics.Code.CLEANUP_FAILURE);}
            companion.destroy();
        }
        super.onDestroy();
    }
}
