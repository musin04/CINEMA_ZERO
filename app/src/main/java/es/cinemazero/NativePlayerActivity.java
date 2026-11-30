package es.cinemazero;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.util.TypedValue;
import android.provider.OpenableColumns;
import android.database.Cursor;
import java.util.List;
import java.util.ArrayList;
import java.lang.ref.WeakReference;
import android.content.Context;
import android.os.CancellationSignal;
import android.content.res.AssetFileDescriptor;
import es.cinemazero.core.CancellableIo;
import es.cinemazero.core.ImportCancellationBudget;
import java.io.InputStream;
import java.io.IOException;
import androidx.media3.common.C;
import androidx.media3.common.Tracks;
import androidx.media3.common.TrackSelectionOverride;
import androidx.media3.common.TrackSelectionParameters;
import androidx.media3.common.Format;
import androidx.media3.ui.SubtitleView;
import es.cinemazero.core.SubtitleCues;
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
// Media3's pinned playback/transformer APIs explicitly require consumer opt-in.
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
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
    private static final int REQUEST_SUBTITLES=1047;
    // A provider can ignore both interruption and Binder cancellation. Keep
    // the number of blocked reads bounded across all player Activity instances.
    private static final ImportCancellationBudget subtitleTasks=new ImportCancellationBudget();
    private static final class SubtitleLoad {
        final CancellationSignal signal=new CancellationSignal();
        final CancellableIo io=new CancellableIo();
        final ImportCancellationBudget.Lease cleanup;
        SubtitleLoad(ImportCancellationBudget.Lease cleanup){this.cleanup=cleanup;}
        void cancel(){
            io.cancel(task->cleanup.submit(task));
            cleanup.submit(signal::cancel);
            cleanup.close();
        }
    }
    private SubtitleLoad subtitleLoad;
    private SubtitleCues externalCues;
    private TextView subtitleOverlay;
    private Button subtitlesButton, audioButton, qualityButton;
    private boolean showExternal=false;
    private long subtitleOffsetMs=0;
    private int subtitleSizeSp=24;
    private float subtitleBottomFraction=.12f;
    private String subtitleSourceName="";
    private boolean resumed;
    private long displayedPositionSeconds=Long.MIN_VALUE,displayedDurationSeconds=Long.MIN_VALUE;
    private final Runnable refreshSubtitles=new Runnable() {
        @Override public void run(){
            if(!resumed||!showExternal||externalCues==null||player==null)return;
            updateSubtitleOverlay();
            ui.postDelayed(this,125);
        }
    };
    private final Runnable refresh=new Runnable(){
        @Override public void run(){
            if(!resumed||!controlsVisible||player==null)return;
            updateProgress();
            ui.postDelayed(this,350);
        }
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
        Button b=new Button(this);b.setText(value);b.setTextColor(0xffF8F1FF);
        b.setTextSize(12);b.setAllCaps(false);b.setPadding(dp(10),0,dp(10),0);
        GradientDrawable surface=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xff2B1D43,0xff161129});
        surface.setCornerRadius(dp(15));surface.setStroke(dp(1),0xff59416C);
        b.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x55C896FF),surface,null));
        b.setMinHeight(dp(48));b.setMinimumHeight(dp(48));b.setStateListAnimator(null);
        CinemaMotion.pressFeedback(b);
        return b;
    }
    private void updateSkipGlyphs(){
        skipBack.setForeground(new SkipGlyph(this,R.drawable.cz_skip_back,jumpSeconds));
        skipAhead.setForeground(new SkipGlyph(this,R.drawable.cz_skip_forward,jumpSeconds));
        skipBack.setContentDescription("Retroceder "+jumpSeconds+" segundos");
        skipAhead.setContentDescription("Avanzar "+jumpSeconds+" segundos");
    }
    private void addControl(LinearLayout group,Button b) {
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(48),1);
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
        buildInterface(getIntent().getStringExtra(EXTRA_TITLE),kind);
        enterSystemImmersive();
        player=new ExoPlayer.Builder(this).build();
        player.setRepeatMode(Player.REPEAT_MODE_OFF);
        // Never surprise the viewer with automatic subtitles; explicitly
        // selecting an embedded or external track enables them on demand.
        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT,true).build());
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
    }
    private void enterSystemImmersive(){
        if(Build.VERSION.SDK_INT>=30){
            getWindow().setDecorFitsSystemWindows(false);
            android.view.WindowInsetsController c=getWindow().getDecorView().getWindowInsetsController();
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
        subtitleOverlay=text("",subtitleSizeSp,Color.WHITE,true);
        subtitleOverlay.setGravity(Gravity.CENTER);
        subtitleOverlay.setPadding(dp(12),dp(6),dp(12),dp(6));
        subtitleOverlay.setShadowLayer(dp(3),0,dp(2),Color.BLACK);
        subtitleOverlay.setBackground(panel(0x77000000,7));
        subtitleOverlay.setVisibility(View.GONE);
        FrameLayout.LayoutParams captionParams=new FrameLayout.LayoutParams(-2,-2,Gravity.CENTER_HORIZONTAL|Gravity.BOTTOM);
        captionParams.leftMargin=dp(22);captionParams.rightMargin=dp(22);
        captionParams.bottomMargin=dp(110);
        root.addView(subtitleOverlay,captionParams);
        // PlayerView can ignore touch when its built-in controller is disabled.
        root.setOnClickListener(v->{
            if(locked)return;
            if(controlsVisible)setControlsVisible(false);
            else showControls();
        });
        header=new LinearLayout(this);header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding(dp(18),dp(18),dp(64),dp(12));
        header.setBackground(new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            new int[]{0xe80C0918,0x000C0918}));
        LinearLayout brandRow=new LinearLayout(this);brandRow.setGravity(Gravity.CENTER_VERTICAL);
        android.widget.ImageView logo=new android.widget.ImageView(this);logo.setImageResource(R.drawable.cz_pro_mark);logo.setContentDescription(null);
        brandRow.addView(logo,new LinearLayout.LayoutParams(dp(28),dp(28)));
        TextView brand=text("CINEMA PRO",12,0xffDDC1F4,true);brandRow.addView(brand,new LinearLayout.LayoutParams(0,-2,1));
        header.addView(brandRow);
        title=text(selected==null||selected.isEmpty()?"Vista previa":selected,20,Color.WHITE,true);
        title.setMaxLines(2);header.addView(title);
        status=text("Preparando motor nativo…",12,0xffBAACCD,false);header.addView(status);
        FrameLayout.LayoutParams headerLayout=new FrameLayout.LayoutParams(-1,-2,Gravity.TOP);
        root.addView(header,headerLayout);

        controls=new LinearLayout(this);controls.setOrientation(LinearLayout.VERTICAL);
        controls.setPadding(dp(12),dp(14),dp(12),dp(16));
        controls.setBackground(new GradientDrawable(GradientDrawable.Orientation.BOTTOM_TOP,
            new int[]{0xf50C0918,0xe514102E,0x0014102E}));
        LinearLayout progress=new LinearLayout(this);
        progress.setGravity(Gravity.CENTER_VERTICAL);
        clock=text("00:00 / --:--",12,0xffB95BFA,true);
        seekBar=new SeekBar(this);seekBar.setContentDescription("Posición del vídeo");seekBar.setMax(1000);seekBar.setProgressTintList(android.content.res.ColorStateList.valueOf(0xffB95BFA));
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
                dragging=false;
                displayedPositionSeconds=Long.MIN_VALUE;
                updateProgress();scheduleHide();
            }
        });
        skipBack=button("");
        play=button("▶ Play");play.setTextColor(0xffF8F1FF);
        GradientDrawable primary=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{0xffD48AFC,0xff9A39E6,0xff6820C4});
        primary.setCornerRadius(dp(28));primary.setStroke(dp(1),0xffE2AFFF);
        play.setBackground(new android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x66FFFFFF),primary,null));
        skipAhead=button("");
        updateSkipGlyphs();
        Button jump=button("Saltos 10s");
        Button speed=button("1×");
        Button quality=button("Calidad Auto");
        qualityButton=quality;
        audioButton=button("Audio / Pistas");
        subtitlesButton=button("Subtítulos");
        Button fit=button("Encajar");
        // Portrait: spacious two-row controls, not seven tiny 50dp buttons.
        // Landscape: single horizontal scroll strip keeps video height usable.
        if(getResources().getConfiguration().orientation==Configuration.ORIENTATION_LANDSCAPE){
            android.widget.HorizontalScrollView strip=new android.widget.HorizontalScrollView(this);
            strip.setHorizontalScrollBarEnabled(false);
            strip.setFillViewport(true);
            LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);
            for(Button action:new Button[]{skipBack,play,skipAhead,jump,speed,quality,fit,audioButton,subtitlesButton}){
                LinearLayout.LayoutParams item=new LinearLayout.LayoutParams(dp(116),dp(48));
                item.setMargins(dp(3),0,dp(3),0);row.addView(action,item);
            }
            strip.addView(row,new android.widget.HorizontalScrollView.LayoutParams(-2,dp(48)));
            controls.addView(strip,new LinearLayout.LayoutParams(-1,dp(50)));
        }else{
            LinearLayout transport=new LinearLayout(this);transport.setGravity(Gravity.CENTER);
            addControl(transport,skipBack);addControl(transport,play);addControl(transport,skipAhead);
            controls.addView(transport);
            LinearLayout settings=new LinearLayout(this);settings.setGravity(Gravity.CENTER);
            addControl(settings,jump);addControl(settings,speed);
            addControl(settings,quality);addControl(settings,fit);
            LinearLayout.LayoutParams settingsParams=new LinearLayout.LayoutParams(-1,-2);
            settingsParams.topMargin=dp(8);controls.addView(settings,settingsParams);
            LinearLayout tracks=new LinearLayout(this);tracks.setGravity(Gravity.CENTER);
            addControl(tracks,audioButton);addControl(tracks,subtitlesButton);
            LinearLayout.LayoutParams trackParams=new LinearLayout.LayoutParams(-1,-2);
            trackParams.topMargin=dp(8);controls.addView(tracks,trackParams);
        }

        LinearLayout auxiliary=new LinearLayout(this);auxiliary.setGravity(Gravity.CENTER_VERTICAL);
        auxiliary.setPadding(dp(5),dp(9),dp(5),0);
        qualityInfo=text(FormatSupport.label(kind)+" · códecs según dispositivo",11,0xffBAACCD,false);
        auxiliary.addView(qualityInfo,new LinearLayout.LayoutParams(0,-2,1));
        Button exit=button("✕ Salir");
        auxiliary.addView(exit,new LinearLayout.LayoutParams(dp(85),dp(48)));
        controls.addView(auxiliary);
        root.addView(controls,new FrameLayout.LayoutParams(-1,-2,Gravity.BOTTOM));

        lock=button("◎");
        lock.setContentDescription("Bloquear o desbloquear controles");
        FrameLayout.LayoutParams lockLayout=new FrameLayout.LayoutParams(dp(48),dp(48),Gravity.TOP|Gravity.RIGHT);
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
        jump.setOnClickListener(v->new CinemaDialog.Builder(this).setTitle("Intervalo de salto")
            .setSingleChoiceItems(new String[]{"5 segundos","10 segundos","30 segundos"},jumpSeconds==5?0:jumpSeconds==10?1:2,
                (dialog,which)->{jumpSeconds=new int[]{5,10,30}[which];
                    updateSkipGlyphs();
                    jump.setText("Saltos "+jumpSeconds+"s");dialog.dismiss();scheduleHide();}).show());
        speed.setOnClickListener(v->new CinemaDialog.Builder(this).setTitle("Velocidad")
            .setSingleChoiceItems(new String[]{"0,75×","1×","1,25×","1,5×","2×"},1,
                (dialog,which)->{float value=new float[]{.75f,1f,1.25f,1.5f,2f}[which];
                    if(player!=null)player.setPlaybackSpeed(value);
                    speed.setText(value+"×");dialog.dismiss();scheduleHide();}).show());
        quality.setOnClickListener(v->showTrackPicker(C.TRACK_TYPE_VIDEO));
        audioButton.setOnClickListener(v->showTrackPicker(C.TRACK_TYPE_AUDIO));
        subtitlesButton.setOnClickListener(v->showSubtitleMenu());
        fit.setOnClickListener(v->{
            boolean fill=video.getResizeMode()==AspectRatioFrameLayout.RESIZE_MODE_FIT;
            video.setResizeMode(fill?AspectRatioFrameLayout.RESIZE_MODE_ZOOM:AspectRatioFrameLayout.RESIZE_MODE_FIT);
            fit.setText(fill?"Rellenar":"Encajar");
            scheduleHide();
        });
        exit.setOnClickListener(v->finish());
        setContentView(root);
    }

    private static final class TrackChoice {
        final Tracks.Group group;
        final int index;
        final String label;
        TrackChoice(Tracks.Group group,int index,String label){
            this.group=group;this.index=index;this.label=label;
        }
    }
    private List<TrackChoice> tracksFor(int kind){
        List<TrackChoice> out=new ArrayList<>();
        if(player==null)return out;
        for(Tracks.Group group:player.getCurrentTracks().getGroups()){
            if(group.getType()!=kind)continue;
            for(int i=0;i<group.length;i++){
                if(!group.isTrackSupported(i))continue;
                Format format=group.getTrackFormat(i);
                String language=format.language==null||"und".equals(format.language)
                    ? "Sin idioma":format.language.toUpperCase(java.util.Locale.ROOT);
                String display=format.label==null||format.label.trim().isEmpty()?"":format.label+" · ";
                if(kind==C.TRACK_TYPE_VIDEO){
                    String pixels=format.height>0?format.height+"p":"Resolución sin declarar";
                    display+=pixels+(format.bitrate>0?" · "+Math.round(format.bitrate/1000f)+" kb/s":"");
                }else if(kind==C.TRACK_TYPE_AUDIO){
                    display+=language+(format.channelCount>0?" · "+format.channelCount+" canales":"");
                }else{
                    display+=language;
                }
                out.add(new TrackChoice(group,i,display));
            }
        }
        return out;
    }
    private void showTrackPicker(int type){
        if(player==null)return;
        List<TrackChoice> options=tracksFor(type);
        String[] labels=new String[options.size()+1];
        labels[0]=type==C.TRACK_TYPE_VIDEO?"Automática (adaptativa)":"Audio automático";
        for(int i=0;i<options.size();i++)labels[i+1]=options.get(i).label;
        new CinemaDialog.Builder(this)
            .setTitle(type==C.TRACK_TYPE_VIDEO?"Calidad de imagen":"Idioma / pista de audio")
            .setItems(labels,(dialog,index)->{
                TrackSelectionParameters.Builder params=player.getTrackSelectionParameters().buildUpon();
                params.clearOverridesOfType(type);
                if(index>0){
                    TrackChoice choice=options.get(index-1);
                    params.setOverrideForType(new TrackSelectionOverride(
                        choice.group.getMediaTrackGroup(),choice.index));
                }else if(type==C.TRACK_TYPE_VIDEO){
                    params.clearVideoSizeConstraints();
                }
                player.setTrackSelectionParameters(params.build());
                if(type==C.TRACK_TYPE_VIDEO)qualityButton.setText(index==0?"Calidad Auto":labels[index]);
                else audioButton.setText(index==0?"Audio Auto":labels[index]);
                showControls();
            }).show();
    }
    private void showSubtitleMenu(){
        String[] choices=new String[]{
            "Sin subtítulos",
            "Pistas internas / HLS",
            "Cargar SRT / WebVTT",
            "Ajustar sincronización (±250 ms)",
            "Tamaño de letra",
            "Posición vertical"
        };
        new CinemaDialog.Builder(this).setTitle("Subtítulos · CINEMA ZERO")
            .setItems(choices,(dialog,which)->{
                if(which==0){
                    showExternal=false;
                    ui.removeCallbacks(refreshSubtitles);
                    player.setTrackSelectionParameters(player.getTrackSelectionParameters()
                        .buildUpon().clearOverridesOfType(C.TRACK_TYPE_TEXT)
                        .setTrackTypeDisabled(C.TRACK_TYPE_TEXT,true).build());
                    subtitleOverlay.setVisibility(View.GONE);
                    subtitlesButton.setText("Subtítulos OFF");
                }else if(which==1)showTextTracks();
                else if(which==2)selectExternalSubtitle();
                else if(which==3)showSubtitleOffset();
                else if(which==4)showSubtitleSize();
                else if(which==5)showSubtitlePosition();
                showControls();
            }).show();
    }
    private void showTextTracks(){
        List<TrackChoice> options=tracksFor(C.TRACK_TYPE_TEXT);
        String[] labels=new String[options.size()+1];
        labels[0]="Auto / según idioma";
        for(int i=0;i<options.size();i++)labels[i+1]=options.get(i).label;
        if(options.isEmpty()){
            new CinemaDialog.Builder(this).setMessage("Este vídeo no ofrece pistas internas. Puedes cargar un archivo SRT o WebVTT.")
                .setPositiveButton("Aceptar",null).show();
            return;
        }
        new CinemaDialog.Builder(this).setTitle("Pistas de subtítulos")
            .setItems(labels,(dialog,index)->{
                showExternal=false;ui.removeCallbacks(refreshSubtitles);subtitleOverlay.setVisibility(View.GONE);
                TrackSelectionParameters.Builder params=player.getTrackSelectionParameters().buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT,false)
                    .clearOverridesOfType(C.TRACK_TYPE_TEXT);
                if(index>0){
                    TrackChoice c=options.get(index-1);
                    params.setOverrideForType(new TrackSelectionOverride(c.group.getMediaTrackGroup(),c.index));
                }
                player.setTrackSelectionParameters(params.build());
                subtitlesButton.setText(index==0?"Subtítulos Auto":labels[index]);
                applyEmbeddedSubtitleStyle();
            }).show();
    }
    private void selectExternalSubtitle(){
        Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT);
        pick.addCategory(Intent.CATEGORY_OPENABLE);
        pick.setType("*/*");
        pick.putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"text/plain","text/vtt","application/x-subrip",
            "application/octet-stream"});
        startActivityForResult(pick,REQUEST_SUBTITLES);
    }
    @Override protected void onActivityResult(int code,int result,Intent data){
        super.onActivityResult(code,result,data);
        if(code!=REQUEST_SUBTITLES||result!=RESULT_OK||data==null||data.getData()==null)return;
        Uri uri=data.getData();
        if(subtitleLoad!=null){subtitleLoad.cancel();subtitleLoad=null;}
        ImportCancellationBudget.Lease cleanup=subtitleTasks.tryReserve();
        if(cleanup==null){status.setText("Proveedor de subtítulos ocupado. Inténtalo de nuevo.");return;}
        SubtitleLoad load=new SubtitleLoad(cleanup);
        subtitleLoad=load;
        Context app=getApplicationContext();
        WeakReference<NativePlayerActivity> receiver=new WeakReference<>(this);
        status.setText("Cargando subtítulos…");
        if(!subtitleTasks.tryStartImport(()->readSubtitles(app,uri,load,receiver))){
            subtitleLoad=null;cleanup.close();
            status.setText("Proveedor de subtítulos ocupado. Inténtalo de nuevo.");
        }
    }
    private static void readSubtitles(Context app,Uri uri,SubtitleLoad load,
                                      WeakReference<NativePlayerActivity> receiver){
        load.io.enter();
        String display=null;
        SubtitleCues parsed=null;
        String error=null;
        try{
            try(Cursor c=app.getContentResolver().query(uri,
                new String[]{OpenableColumns.DISPLAY_NAME},null,null,null,load.signal)){
                if(c!=null&&c.moveToFirst())display=c.getString(0);
            }catch(RuntimeException ignored){
                if(load.signal.isCanceled()||Thread.currentThread().isInterrupted())
                    throw new IOException("Carga cancelada");
            }
            if(display==null)display=uri.getLastPathSegment();
            String lower=display==null?"":display.toLowerCase(java.util.Locale.ROOT);
            if(!lower.endsWith(".srt")&&!lower.endsWith(".vtt"))
                throw new IOException("Selecciona un archivo .srt o .vtt");
            if(Thread.currentThread().isInterrupted()||load.signal.isCanceled())
                throw new IOException("Carga cancelada");
            AssetFileDescriptor descriptor=app.getContentResolver().openAssetFileDescriptor(uri,"r",load.signal);
            if(descriptor==null)throw new IOException("Archivo no disponible");
            InputStream input;
            try{input=descriptor.createInputStream();}
            catch(IOException|RuntimeException failure){try{descriptor.close();}catch(IOException ignored){}throw failure;}
            try(InputStream stream=input){
                load.io.attach(stream);
                try{parsed=SubtitleCues.parse(stream);}
                finally{load.io.detach(stream);}
            }
            if(parsed.size()==0)throw new IOException("El archivo no contiene cues compatibles");
        }catch(Exception failure){
            error="No se pudieron cargar los subtítulos: "+failure.getMessage();
        }finally{load.io.exit();load.cleanup.close();}
        final String filename=display,message=error;
        final SubtitleCues result=parsed;
        new Handler(Looper.getMainLooper()).post(()->{
            NativePlayerActivity activity=receiver.get();
            if(activity!=null)activity.finishSubtitleLoad(load,result,filename,message);
        });
    }
    private void finishSubtitleLoad(SubtitleLoad load,SubtitleCues parsed,String filename,String error){
        if(subtitleLoad!=load||isFinishing()||isDestroyed()||player==null)return;
        subtitleLoad=null;
        if(error!=null){status.setText(error);return;}
        externalCues=parsed;showExternal=true;subtitleSourceName=filename;
        player.setTrackSelectionParameters(player.getTrackSelectionParameters().buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT,true)
            .clearOverridesOfType(C.TRACK_TYPE_TEXT).build());
        subtitlesButton.setText("SRT / VTT ("+parsed.size()+")");
        status.setText("Subtítulos externos: "+filename);
        updateSubtitlePlacement();
        updateSubtitleOverlay();
        if(resumed){
            ui.removeCallbacks(refreshSubtitles);
            ui.postDelayed(refreshSubtitles,125);
        }
        showControls();
    }
    private void showSubtitleOffset(){
        // Offset applies to external SRT/VTT loaded in this native player.
        if(!showExternal||externalCues==null){
            status.setText("La sincronización manual es para subtítulos externos SRT/VTT");
            return;
        }
        new CinemaDialog.Builder(this).setTitle("Sincronizar subtítulos")
            .setMessage("Tiempo actual: "+subtitleOffsetMs+" ms. Positivo retrasa el subtítulo.")
            .setItems(new String[]{"Adelantar 250 ms","Retrasar 250 ms","Restablecer sincronía"},(d,n)->{
                if(n==0)subtitleOffsetMs=Math.max(-10000,subtitleOffsetMs-250);
                if(n==1)subtitleOffsetMs=Math.min(10000,subtitleOffsetMs+250);
                if(n==2)subtitleOffsetMs=0;
                updateSubtitleOverlay();
                status.setText("Desfase subtítulos: "+subtitleOffsetMs+" ms");
            }).show();
    }
    private void showSubtitleSize(){
        int[] sizes={16,20,24,28,32,38};
        String[] labels={"16 sp · compactos","20 sp","24 sp · normal","28 sp","32 sp","38 sp · grandes"};
        new CinemaDialog.Builder(this).setTitle("Tamaño de subtítulos").setItems(labels,(d,i)->{
            subtitleSizeSp=sizes[i];
            subtitleOverlay.setTextSize(TypedValue.COMPLEX_UNIT_SP,subtitleSizeSp);
            applyEmbeddedSubtitleStyle();
            status.setText("Subtítulos: "+subtitleSizeSp+" sp");
        }).show();
    }
    private void showSubtitlePosition(){
        final float[] margins={.07f,.12f,.19f,.26f};
        String[] labels={"Muy abajo · 7%","Normal · 12%","Más arriba · 19%","Alto · 26%"};
        new CinemaDialog.Builder(this).setTitle("Posición de subtítulos").setItems(labels,(d,i)->{
            subtitleBottomFraction=margins[i];
            applyEmbeddedSubtitleStyle();updateSubtitlePlacement();
        }).show();
    }
    private void applyEmbeddedSubtitleStyle(){
        SubtitleView captions=video==null?null:video.getSubtitleView();
        if(captions!=null){
            captions.setFixedTextSize(TypedValue.COMPLEX_UNIT_SP,subtitleSizeSp);
            captions.setBottomPaddingFraction(subtitleBottomFraction);
        }
    }
    private void updateSubtitlePlacement(){
        if(root==null||subtitleOverlay==null)return;
        FrameLayout.LayoutParams p=(FrameLayout.LayoutParams)subtitleOverlay.getLayoutParams();
        int height=root.getHeight();
        int margin=height>0?Math.round(height*subtitleBottomFraction):dp(72);
        int bottomMargin=Math.max(dp(24),margin)+(controlsVisible?dp(18):0);
        if(p.bottomMargin==bottomMargin)return;
        p.bottomMargin=bottomMargin;
        subtitleOverlay.setLayoutParams(p);
    }
    private void updateSubtitleOverlay(){
        if(subtitleOverlay==null||player==null)return;
        if(!showExternal||externalCues==null){
            if(subtitleOverlay.getVisibility()!=View.GONE)subtitleOverlay.setVisibility(View.GONE);
            return;
        }
        String cue=externalCues.at(Math.max(0,player.getCurrentPosition()),subtitleOffsetMs);
        if(cue.isEmpty()){
            if(subtitleOverlay.getVisibility()!=View.GONE)subtitleOverlay.setVisibility(View.GONE);
        }else{
            if(!cue.contentEquals(subtitleOverlay.getText()))subtitleOverlay.setText(cue);
            if(subtitleOverlay.getVisibility()!=View.VISIBLE)subtitleOverlay.setVisibility(View.VISIBLE);
        }
    }

    private void jump(int deltaSeconds){
        if(player==null)return;
        long d=player.getDuration(),target=Math.max(0,player.getCurrentPosition()+deltaSeconds*1000L);
        if(d>0)target=Math.min(target,d);
        player.seekTo(target);scheduleHide();
    }
    private void updateProgress(){
        if(player==null||!controlsVisible||dragging)return;
        long duration=player.getDuration(),current=player.getCurrentPosition();
        long currentSeconds=current<0?-1:current/1000,durationSeconds=duration<0?-1:duration/1000;
        if(currentSeconds!=displayedPositionSeconds||durationSeconds!=displayedDurationSeconds){
            clock.setText(stamp(current)+" / "+stamp(duration));
            displayedPositionSeconds=currentSeconds;
            displayedDurationSeconds=durationSeconds;
        }
        boolean seekable=duration>0;
        if(seekBar.isEnabled()!=seekable)seekBar.setEnabled(seekable);
        if(seekable){
            int progress=(int)Math.min(1000,1000L*current/duration);
            if(seekBar.getProgress()!=progress)seekBar.setProgress(progress);
        }
    }
    private void setControlsVisible(boolean visible){
        if(locked&&visible)return;
        if(controlsVisible!=visible){
            controlsVisible=visible;
            CinemaMotion.visible(controls,visible);
            CinemaMotion.visible(header,visible);
            updateSubtitlePlacement();
            ui.removeCallbacks(refresh);
            if(visible&&resumed)refresh.run();
        }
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
    @Override protected void onPause(){
        resumed=false;
        if(player!=null)player.pause();
        ui.removeCallbacks(refresh);
        ui.removeCallbacks(refreshSubtitles);
        ui.removeCallbacks(autoHide);
        super.onPause();
    }
    @Override protected void onResume(){
        super.onResume();
        resumed=true;
        enterSystemImmersive();
        if(player!=null){
            if(controlsVisible)ui.post(refresh);
            if(showExternal&&externalCues!=null)ui.post(refreshSubtitles);
        }
    }
    @Override protected void onDestroy(){
        ui.removeCallbacks(refresh);ui.removeCallbacks(refreshSubtitles);ui.removeCallbacks(autoHide);
        if(subtitleLoad!=null){subtitleLoad.cancel();subtitleLoad=null;}
        if(video!=null)video.setPlayer(null);
        if(player!=null){player.release();player=null;}
        getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        super.onDestroy();
    }
}
