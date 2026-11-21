package es.cinemazero;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Button;
import android.widget.SeekBar;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.VideoSize;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.ui.AspectRatioFrameLayout;
import androidx.media3.ui.PlayerView;
import es.cinemazero.core.FormatSupport;

/**
 * Independent native preview for the HOST phone.
 *
 * Media3 does not transcode/remux browser guests. The LAN party continues to
 * use RoomHttpServer and web/native browser capabilities separately.
 */
public final class NativePlayerActivity extends Activity {
    public static final String EXTRA_URI="es.cinemazero.PREVIEW_URI";
    public static final String EXTRA_TITLE="es.cinemazero.PREVIEW_TITLE";
    private ExoPlayer player;
    private PlayerView video;
    private LinearLayout controls, header;
    private FrameLayout root;
    private TextView status, clock, title, qualityInfo;
    private Button play, lock, skipBack, skipAhead;
    private SeekBar seekBar;
    private final Handler ui=new Handler(Looper.getMainLooper());
    private boolean controlsVisible=true, locked=false, dragging=false;
    private int jumpSeconds=10;
    private boolean ended=false;
    private final Runnable refresh=new Runnable(){
        @Override public void run(){updateProgress();ui.postDelayed(this,350);}
    };
    private final Runnable autoHide=()->{if(!locked&&player!=null&&player.isPlaying())setControlsVisible(false);};

    private int dp(float size){return Math.round(size*getResources().getDisplayMetrics().density);}
    private GradientDrawable panel(int color,int radius) {
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));return d;
    }
    private TextView text(String value,int sp,int color,boolean bold){
        TextView v=new TextView(this);v.setText(value);v.setTextSize(sp);v.setTextColor(color);
        v.setTypeface(Typeface.create("sans-serif",bold?Typeface.BOLD:Typeface.NORMAL));v.setGravity(Gravity.CENTER_VERTICAL);
        return v;
    }
    private Button button(String value) {
        Button b=new Button(this);b.setText(value);b.setTextColor(0xfff3f4ff);
        b.setTextSize(12);b.setAllCaps(false);b.setPadding(dp(10),0,dp(10),0);
        b.setBackground(panel(0xe8263046,12));b.setMinHeight(dp(45));
        return b;
    }
    private void addControl(LinearLayout group,Button b) {
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(45),1);
        p.setMargins(dp(3),0,dp(3),0);group.addView(b,p);
    }
    private static String stamp(long ms){
        if(ms<0)return "--:--";
        long sec=ms/1000;
        if(sec>=3600)return String.format(java.util.Locale.US,"%d:%02d:%02d",sec/3600,(sec/60)%60,sec%60);
        return String.format(java.util.Locale.US,"%02d:%02d",sec/60,sec%60);
    }
    @Override protected void onCreate(Bundle savedInstanceState){
        super.onCreate(savedInstanceState);
        String uriText=getIntent().getStringExtra(EXTRA_URI);
        if(uriText==null||uriText.isEmpty()){finish();return;}
        if(!uriText.startsWith("https://")&&!uriText.startsWith("file://")){finish();return;}
        FormatSupport.Kind kind=FormatSupport.detect(uriText);
        if(!FormatSupport.nativePreviewCandidate(kind)){finish();return;}
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        enterSystemImmersive();
        buildInterface(getIntent().getStringExtra(EXTRA_TITLE),kind);
        player=new ExoPlayer.Builder(this).build();
        player.setRepeatMode(Player.REPEAT_MODE_OFF);
        video.setPlayer(player);
        player.addListener(new Player.Listener(){
            @Override public void onPlaybackStateChanged(int state){
                if(state==Player.STATE_BUFFERING){status.setText("Cargando vídeo…");showControls();}
                else if(state==Player.STATE_READY){status.setText("Listo · Media3 / ExoPlayer");ended=false;updateProgress();scheduleHide();}
                else if(state==Player.STATE_ENDED){
                    ended=true;player.pause();play.setText("↺ Repetir");status.setText("Vídeo terminado · sin bucles");
                    showControls();ui.removeCallbacks(autoHide);
                }
            }
            @Override public void onIsPlayingChanged(boolean playing){
                if(ended&&playing){player.pause();return;}
                play.setText(playing?"Ⅱ Pausa":(ended?"↺ Repetir":"▶ Play"));
                if(playing)scheduleHide();
            }
            @Override public void onPlayerError(PlaybackException error){
                status.setText("No compatible: "+error.getErrorCodeName());
                showControls();ui.removeCallbacks(autoHide);
            }
            @Override public void onVideoSizeChanged(VideoSize size){
                if(size.width>0&&size.height>0)qualityInfo.setText(size.width+" × "+size.height+" · fuente");
            }
        });
        MediaItem.Builder media=new MediaItem.Builder().setUri(Uri.parse(uriText));
        if(kind==FormatSupport.Kind.HLS)media.setMimeType(MimeTypes.APPLICATION_M3U8);
        if(kind==FormatSupport.Kind.DASH)media.setMimeType(MimeTypes.APPLICATION_MPD);
        player.setMediaItem(media.build());
        player.prepare();
        // Rotation recreates the Activity; retain its playhead, but resume
        // only after an explicit Play gesture, not with unexpected audio.
        if(savedInstanceState!=null){
            long previous=Math.max(0,savedInstanceState.getLong("video_position",0));
            if(previous>0)player.seekTo(previous);
        }
        // Explicit user interaction is required for playback; no autoplay.
        ui.post(refresh);
    }
    private void enterSystemImmersive(){
        if(Build.VERSION.SDK_INT>=30){
            getWindow().setDecorFitsSystemWindows(false);
            android.view.WindowInsetsController c=getWindow().getInsetsController();
            if(c!=null){c.hide(android.view.WindowInsets.Type.statusBars()|android.view.WindowInsets.Type.navigationBars());
                c.setSystemBarsBehavior(android.view.WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);}
        }else{
            getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY|View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN|
                View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
        }
    }
    private void buildInterface(String selected,FormatSupport.Kind kind){
        root=new FrameLayout(this);root.setBackgroundColor(Color.BLACK);
        video=new PlayerView(this);video.setUseController(false);
        video.setResizeMode(AspectRatioFrameLayout.RESIZE_MODE_FIT);
        root.addView(video,new FrameLayout.LayoutParams(-1,-1));
        video.setOnClickListener(v->{if(!locked){if(controlsVisible)setControlsVisible(false);else showControls();}});
        header=new LinearLayout(this);header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding(dp(18),dp(18),dp(18),dp(12));
        header.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{0xe80b1020,0x000b1020}));
        TextView brand=text("CINEMA ZERO  ·  MEDIA3 STUDIO",11,0xffb1a7ff,true);
        header.addView(brand);
        title=text(selected==null||selected.isEmpty()?"Vista previa":selected,20,Color.WHITE,true);
        title.setMaxLines(2);header.addView(title);
        status=text("Preparando motor nativo…",12,0xffaebbd2,false);header.addView(status);
        FrameLayout.LayoutParams headerLayout=new FrameLayout.LayoutParams(-1,-2,Gravity.TOP);
        root.addView(header,headerLayout);

        controls=new LinearLayout(this);controls.setOrientation(LinearLayout.VERTICAL);
        controls.setPadding(dp(12),dp(14),dp(12),dp(16));
        controls.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,
            new int[]{0xf2080c15,0xe0121a2c,0x00121a2c}));
        LinearLayout progress=new LinearLayout(this);
        progress.setGravity(Gravity.CENTER_VERTICAL);
        clock=text("00:00 / --:--",12,0xffd9e1fa,true);
        seekBar=new SeekBar(this);seekBar.setMax(1000);seekBar.setProgressTintList(android.content.res.ColorStateList.valueOf(0xffa7a0ff));
        progress.addView(clock);
        progress.addView(seekBar,new LinearLayout.LayoutParams(0,dp(42),1));
        controls.addView(progress);
        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener(){
            @Override public void onStartTrackingTouch(SeekBar bar){dragging=true;ui.removeCallbacks(autoHide);}
            @Override public void onProgressChanged(SeekBar bar,int progress,boolean fromUser){
                if(fromUser&&player!=null&&player.getDuration()>0)
                    clock.setText(stamp((long)(player.getDuration()*progress/1000d))+" / "+stamp(player.getDuration()));
            }
            @Override public void onStopTrackingTouch(SeekBar bar){
                if(player!=null&&player.getDuration()>0)player.seekTo((long)(player.getDuration()*bar.getProgress()/1000d));
                dragging=false;scheduleHide();
            }
        });
        skipBack=button("−10s");
        play=button("▶ Play");play.setTextColor(0xffd6d0ff);
        skipAhead=button("+10s");
        Button jump=button("Saltos 10s");
        Button speed=button("1×");
        Button quality=button("Calidad Auto");
        Button fit=button("Encajar");
        // Portrait: spacious two-row controls, not seven tiny 50dp buttons.
        // Landscape: single horizontal scroll strip keeps video height usable.
        if(getResources().getConfiguration().orientation==Configuration.ORIENTATION_LANDSCAPE){
            android.widget.HorizontalScrollView strip=new android.widget.HorizontalScrollView(this);
            strip.setHorizontalScrollBarEnabled(false);
            strip.setFillViewport(true);
            LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);
            for(Button action:new Button[]{skipBack,play,skipAhead,jump,speed,quality,fit}){
                LinearLayout.LayoutParams item=new LinearLayout.LayoutParams(dp(116),dp(43));
                item.setMargins(dp(3),0,dp(3),0);row.addView(action,item);
            }
            strip.addView(row,new android.widget.HorizontalScrollView.LayoutParams(-2,dp(43)));
            controls.addView(strip,new LinearLayout.LayoutParams(-1,dp(45)));
        }else{
            LinearLayout transport=new LinearLayout(this);transport.setGravity(Gravity.CENTER);
            addControl(transport,skipBack);addControl(transport,play);addControl(transport,skipAhead);
            controls.addView(transport);
            LinearLayout settings=new LinearLayout(this);settings.setGravity(Gravity.CENTER);
            addControl(settings,jump);addControl(settings,speed);
            addControl(settings,quality);addControl(settings,fit);
            LinearLayout.LayoutParams settingsParams=new LinearLayout.LayoutParams(-1,-2);
            settingsParams.topMargin=dp(8);controls.addView(settings,settingsParams);
        }

        LinearLayout auxiliary=new LinearLayout(this);auxiliary.setGravity(Gravity.CENTER_VERTICAL);
        auxiliary.setPadding(dp(5),dp(9),dp(5),0);
        qualityInfo=text(FormatSupport.label(kind)+" · códecs según dispositivo",11,0xff9eaecb,false);
        auxiliary.addView(qualityInfo,new LinearLayout.LayoutParams(0,-2,1));
        Button exit=button("✕ Salir");
        auxiliary.addView(exit,new LinearLayout.LayoutParams(dp(85),dp(38)));
        controls.addView(auxiliary);
        root.addView(controls,new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM));

        lock=button("◎");
        lock.setContentDescription("Bloquear o desbloquear controles");
        FrameLayout.LayoutParams lockLayout=new FrameLayout.LayoutParams(dp(47),dp(43),Gravity.TOP|Gravity.RIGHT);
        lockLayout.setMargins(0,dp(6),dp(7),0);root.addView(lock,lockLayout);
        lock.setOnClickListener(v->{
            locked=!locked;lock.setText(locked?"▣":"◎");
            lock.setContentDescription(locked?"Desbloquear controles":"Bloquear controles");
            if(locked)setControlsVisible(false);else showControls();
        });
        skipBack.setOnClickListener(v->jump(-jumpSeconds));
        skipAhead.setOnClickListener(v->jump(jumpSeconds));
        play.setOnClickListener(v->{
            if(player==null)return;
            if(player.getPlaybackState()==Player.STATE_ENDED||ended){
                ended=false;player.seekTo(0);player.play();play.setText("Ⅱ Pausa");
            }else if(player.isPlaying())player.pause();
            else player.play();
            scheduleHide();
        });
        jump.setOnClickListener(v->new AlertDialog.Builder(this).setTitle("Intervalo de salto")
            .setSingleChoiceItems(new String[]{"5 segundos","10 segundos","30 segundos"},jumpSeconds==5?0:jumpSeconds==10?1:2,
                (dialog,which)->{jumpSeconds=new int[]{5,10,30}[which];
                    skipBack.setText("−"+jumpSeconds+"s");skipAhead.setText("+"+jumpSeconds+"s");
                    jump.setText("Saltos "+jumpSeconds+"s");dialog.dismiss();scheduleHide();}).show());
        speed.setOnClickListener(v->new AlertDialog.Builder(this).setTitle("Velocidad")
            .setSingleChoiceItems(new String[]{"0,75×","1×","1,25×","1,5×","2×"},1,
                (dialog,which)->{float value=new float[]{.75f,1f,1.25f,1.5f,2f}[which];
                    if(player!=null)player.setPlaybackSpeed(value);
                    speed.setText(value+"×");dialog.dismiss();scheduleHide();}).show());
        quality.setOnClickListener(v->new AlertDialog.Builder(this).setTitle("Límite de calidad (si existe pista alternativa)")
            .setItems(new String[]{"Automática","Hasta 720p","Hasta 1080p"},
                (dialog,which)->{
                    if(player==null)return;
                    androidx.media3.common.TrackSelectionParameters.Builder params=
                        player.getTrackSelectionParameters().buildUpon();
                    if(which==0)params.clearVideoSizeConstraints();
                    else params.setMaxVideoSize(which==1?1280:1920,which==1?720:1080);
                    player.setTrackSelectionParameters(params.build());
                    quality.setText(new String[]{"Auto","720p","1080p"}[which]);
                    scheduleHide();
                }).show());
        fit.setOnClickListener(v->{
            boolean fill=video.getResizeMode()==AspectRatioFrameLayout.RESIZE_MODE_FIT;
            video.setResizeMode(fill?AspectRatioFrameLayout.RESIZE_MODE_ZOOM:AspectRatioFrameLayout.RESIZE_MODE_FIT);
            fit.setText(fill?"Rellenar":"Encajar");
            scheduleHide();
        });
        exit.setOnClickListener(v->finish());
        setContentView(root);
    }
    private void jump(int deltaSeconds){
        if(player==null)return;
        long d=player.getDuration(),target=Math.max(0,player.getCurrentPosition()+deltaSeconds*1000L);
        if(d>0)target=Math.min(target,d);
        player.seekTo(target);scheduleHide();
    }
    private void updateProgress(){
        if(player==null)return;
        long duration=player.getDuration(),current=player.getCurrentPosition();
        clock.setText(stamp(current)+" / "+stamp(duration));
        if(!dragging&&duration>0){
            seekBar.setEnabled(true);seekBar.setProgress((int)Math.min(1000,1000L*current/duration));
        }else if(duration<=0){seekBar.setEnabled(false);}
    }
    private void setControlsVisible(boolean visible){
        if(locked&&visible)return;
        controlsVisible=visible;controls.setVisibility(visible?View.VISIBLE:View.GONE);
        header.setVisibility(visible?View.VISIBLE:View.GONE);
        ui.removeCallbacks(autoHide);
    }
    private void showControls(){setControlsVisible(true);scheduleHide();}
    private void scheduleHide(){
        ui.removeCallbacks(autoHide);
        if(!locked&&player!=null&&player.isPlaying())ui.postDelayed(autoHide,4500);
    }
    @Override protected void onSaveInstanceState(Bundle out){
        if(player!=null)out.putLong("video_position",Math.max(0,player.getCurrentPosition()));
        super.onSaveInstanceState(out);
    }
    @Override protected void onPause(){super.onPause();if(player!=null)player.pause();}
    @Override protected void onResume(){super.onResume();enterSystemImmersive();}
    @Override protected void onDestroy(){
        ui.removeCallbacks(refresh);ui.removeCallbacks(autoHide);
        if(video!=null)video.setPlayer(null);
        if(player!=null){player.release();player=null;}
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        super.onDestroy();
    }
}