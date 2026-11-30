package es.cinemazero;

import android.app.Activity;
import android.net.Uri;
import android.os.Handler;
import android.os.SystemClock;
import java.io.File;
import java.io.IOException;
import es.cinemazero.core.FormatSupport;
import es.cinemazero.core.MediaStaging;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.transformer.Composition;
import androidx.media3.transformer.ExportException;
import androidx.media3.transformer.ExportResult;
import androidx.media3.transformer.ProgressHolder;
import androidx.media3.transformer.Transformer;

/** Owns one Media3 export and its progress callbacks. MainActivity supplies UI and room actions. */
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
final class CinemaVideoConversion {
    interface Host {
        boolean importing();
        String sourcePath();
        void setBusy(boolean busy);
        void status(String message);
        void alreadyBusy();
        void completed(File output,boolean startAfter);
        void failed(String reason,boolean startAfter);
    }
    private final Activity activity;
    private final Handler ui;
    private final Host host;
    private boolean converting;
    private File conversionOutput;
    private Transformer mediaTransformer;
    private long epoch;
    CinemaVideoConversion(Activity activity,Handler ui,Host host){
        this.activity=activity;this.ui=ui;this.host=host;
    }
    boolean isConverting(){return converting;}
    private final Runnable conversionProgress=new Runnable(){
        @Override public void run(){
            if(!converting||mediaTransformer==null)return;
            if(conversionOutput!=null&&(conversionOutput.length()>1_500_000_000L||
                MediaStaging.availableFor(activity.getCacheDir(),conversionOutput,activity.getCacheDir().getUsableSpace())<64_000_000L)){
                cancel();
                host.status("Conversión detenida: límite de 1,5 GB o reserva mínima de 64 MB alcanzados. Original conservado.");
                return;
            }
            ProgressHolder progress=new ProgressHolder();
            try{
                int state=mediaTransformer.getProgress(progress);
                if(state==Transformer.PROGRESS_STATE_AVAILABLE)
                    host.status("Adaptando vídeo para invitados: "+progress.progress+"% · cancelar disponible");
                else host.status("Adaptando vídeo para invitados · el tiempo depende del códec");
            }catch(RuntimeException ignored){CrashDiagnostics.nonFatal(es.cinemazero.core.RoomDiagnostics.Code.UI_FAILURE);}
            if(converting)ui.postDelayed(this,650);
        }
    };
    void cancel(){
        if(!converting)return;
        converting=false;epoch++;
        ui.removeCallbacks(conversionProgress);
        Transformer retired=mediaTransformer;mediaTransformer=null;
        File abandoned=conversionOutput;conversionOutput=null;
        try{if(retired!=null)retired.cancel();}
        catch(RuntimeException|LinkageError failure){
            CrashDiagnostics.nonFatal(es.cinemazero.core.RoomDiagnostics.Code.CLEANUP_FAILURE);
        }finally{
            if(abandoned!=null)MediaStaging.abandon(abandoned);
            host.setBusy(false);
            host.status("Conversión cancelada: se conserva el vídeo original.");
        }
    }
    private void fail(long attempt,String reason,boolean startAfter){
        if(!converting||attempt!=epoch)return;
        converting=false;epoch++;
        ui.removeCallbacks(conversionProgress);
        mediaTransformer=null;
        if(conversionOutput!=null){MediaStaging.abandon(conversionOutput);conversionOutput=null;}
        host.setBusy(false);host.failed(reason,startAfter);
    }
    void start(boolean startAfter){
        if(host.importing()||converting){host.alreadyBusy();return;}
        String path=host.sourcePath();
        if(path==null||!new File(path).isFile()){
            host.status("Importa primero un vídeo local para adaptarlo.");return;
        }
        final File input=new File(path);
        if(!FormatSupport.canImportLocal(FormatSupport.detect(input.getName()))){
            host.status("Este formato no admite la conversión local de archivos.");return;
        }
        final long attempt=++epoch;
        try{
            if(!input.getCanonicalFile().getParentFile().equals(activity.getCacheDir().getCanonicalFile()))
                throw new IOException("El archivo debe estar importado en la aplicación.");
            long expected=Math.max(64_000_000L,input.length());
            final File output=MediaStaging.reserveConversion(activity.getCacheDir(),expected,64_000_000L);
            conversionOutput=output;converting=true;
            host.setBusy(true);
            host.status("Preparando MP4 H.264/AAC · no cierres la aplicación durante el proceso");
            mediaTransformer=new Transformer.Builder(activity)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                .addListener(new Transformer.Listener(){
                    @Override public void onCompleted(Composition composition,ExportResult result){
                        if(!converting||attempt!=epoch)return;
                        try{
                            if(!output.isFile()||output.length()==0||output.length()>1_500_000_000L)
                                throw new IOException("Tamaño de MP4 incompatible o fuera de límite");
                            if(!CinemaMediaInspector.compatibleMp4(output))
                                throw new IOException("El resultado no tiene pistas H.264/AAC compatibles");
                            File ready=MediaStaging.publishCompatible(output);
                            converting=false;epoch++;
                            mediaTransformer=null;conversionOutput=null;
                            ui.removeCallbacks(conversionProgress);
                            host.setBusy(false);
                            host.completed(ready,startAfter);
                        }catch(IOException|RuntimeException bad){fail(attempt,bad.getMessage(),startAfter);}
                    }
                    @Override public void onError(Composition composition,ExportResult result,ExportException error){
                        fail(attempt,error.getMessage()==null?"Códec no compatible":error.getMessage(),startAfter);
                    }
                }).build();
            mediaTransformer.start(MediaItem.fromUri(Uri.fromFile(input)),output.getAbsolutePath());
            ui.post(conversionProgress);
        }catch(Exception error){
            if(converting)fail(attempt,error.getMessage(),startAfter);
            else host.status("Conversión no iniciada: "+error.getMessage());
        }
    }
    void close(){cancel();ui.removeCallbacks(conversionProgress);}
}
