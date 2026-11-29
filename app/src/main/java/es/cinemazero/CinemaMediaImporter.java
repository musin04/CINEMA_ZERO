package es.cinemazero;

import android.app.Activity;
import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.os.CancellationSignal;
import es.cinemazero.core.CancellableIo;
import es.cinemazero.core.ImportCancellationBudget;
import android.database.Cursor;
import android.net.Uri;
import android.os.Handler;
import android.provider.OpenableColumns;
import java.io.*;
import java.util.concurrent.atomic.AtomicBoolean;
import es.cinemazero.core.FormatSupport;
import es.cinemazero.core.MediaCopyPolicy;
import es.cinemazero.core.MediaStaging;

/** Owns provider metadata, bounded copies, codec inspection and import cancellation.
 * Host callbacks and active operation ownership are confined to the main thread.
 */
final class CinemaMediaImporter {
    interface Host {
        void started(boolean demo,boolean autoStart);
        void status(String message);
        void completed(File target,String title,String properties,boolean requiresAdaptation,boolean demo,boolean autoStart);
        void failed(String reason,boolean demo);
    }
    private static final long MAX_IMPORTED_BYTES=1_500_000_000L,RESERVE=64_000_000L;
    private static final class Operation {
        final boolean demo,autoStart;
        final AtomicBoolean cancelled=new AtomicBoolean();
        final CancellationSignal signal=new CancellationSignal();
        final CancellableIo io=new CancellableIo();
        final ImportCancellationBudget.Lease cleanup;
        Operation(boolean demo,boolean autoStart,ImportCancellationBudget.Lease cleanup){this.demo=demo;this.autoStart=autoStart;this.cleanup=cleanup;}
        void dispatch(Runnable task){
            if(!cleanup.submit(task))CrashDiagnostics.nonFatal(es.cinemazero.core.RoomDiagnostics.Code.CLEANUP_FAILURE);
        }
    }
    private Activity activity;
    private final Context context;
    private final Handler ui;
    private Host host;
    // Closing a foreign provider or cancelling a Binder call can itself block.
    // Bound the process-wide cancellation workers and never run them on the UI.
    private static final ImportCancellationBudget cancellation=new ImportCancellationBudget();
    private Operation active;
    private volatile boolean closed;
    CinemaMediaImporter(Activity activity,Handler ui,Host host){
        this.activity=activity;this.context=activity.getApplicationContext();this.ui=ui;this.host=host;
    }
    boolean isBusy(){return active!=null;}
    void cancel(){
        Operation operation=active;
        if(operation==null||!operation.cancelled.compareAndSet(false,true))return;
        operation.io.cancel(operation::dispatch);
        operation.dispatch(operation.signal::cancel);
        operation.cleanup.close();
        if(!closed&&host!=null)host.status("Cancelando importación…");
    }
    void close(){
        closed=true;cancel();active=null;
        // A provider that ignores cancellation must not retain a destroyed Activity.
        activity=null;host=null;
    }
    private boolean current(Operation operation){
        return !closed&&active==operation&&!activity.isFinishing()&&!activity.isDestroyed();
    }
    void importUri(Uri uri,boolean autoStart){
        if(uri==null||(!"content".equalsIgnoreCase(uri.getScheme())&&!"file".equalsIgnoreCase(uri.getScheme()))){
            host.status("Solo se aceptan archivos content:// o file:// compartidos.");return;
        }
        start(uri,false,autoStart);
    }
    void loadDemo(boolean autoStart){start(null,true,autoStart);}
    private void start(Uri uri,boolean demo,boolean autoStart){
        if(closed||active!=null||activity.isFinishing()||activity.isDestroyed())return;
        final ImportCancellationBudget.Lease cleanup=cancellation.tryReserve();
        if(cleanup==null){host.failed("Importación temporalmente no disponible: hay proveedores de archivos pendientes de cerrar. Inténtalo de nuevo cuando respondan.",demo);return;}
        final Operation operation=new Operation(demo,autoStart,cleanup);
        active=operation;host.started(demo,autoStart);
        host.status(demo?"Preparando vídeo de prueba...":"Importando vídeo · cancelar si necesitas…");
        if(!cancellation.tryStartImport(()->copy(operation,uri))){
            cleanup.close();active=null;
            host.failed("Importación temporalmente no disponible: hay proveedores de archivos ocupados. Inténtalo de nuevo cuando respondan.",demo);
        }
    }
    private static final class Source {
        final String title,suffix;
        final long expected;
        final FormatSupport.Kind kind;
        Source(String title,String suffix,long expected,FormatSupport.Kind kind){
            this.title=title;this.suffix=suffix;this.expected=expected;this.kind=kind;
        }
    }
    private Source describe(Operation operation,Uri uri)throws IOException{
        String name="vídeo";long hint=-1;
        try(Cursor cursor=context.getContentResolver().query(uri,null,null,null,null,operation.signal)){
            if(cursor!=null&&cursor.moveToFirst()){
                int n=cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME);
                int s=cursor.getColumnIndex(OpenableColumns.SIZE);
                if(n>=0&&!cursor.isNull(n))name=cursor.getString(n);
                if(s>=0&&!cursor.isNull(s))hint=cursor.getLong(s);
            }
        }catch(Exception ignored){CrashDiagnostics.nonFatal(es.cinemazero.core.RoomDiagnostics.Code.UI_FAILURE);}
        if(operation.cancelled.get())throw new IOException("Importación cancelada");
        if(name==null||"vídeo".equals(name))name=uri.getLastPathSegment();
        if(name==null)name="vídeo";
        name=name.replaceAll("[\\p{Cc}\\p{Cf}]"," ").trim();
        if(name.length()>100)name=name.substring(0,100);
        String mime=null;
        try{mime=context.getContentResolver().getType(uri);}catch(Exception ignored){CrashDiagnostics.nonFatal(es.cinemazero.core.RoomDiagnostics.Code.UI_FAILURE);}
        FormatSupport.Kind kind=FormatSupport.detect(name);
        if(!FormatSupport.canImportLocal(kind))kind=FormatSupport.fromMime(mime);
        if(!FormatSupport.canImportLocal(kind))throw new IOException("Formato local no admitido. Comparte MP4, WebM, MKV o MPEG-TS.");
        String suffix=kind==FormatSupport.Kind.WEBM?".webm":kind==FormatSupport.Kind.MATROSKA?".mkv":
            kind==FormatSupport.Kind.MPEG_TS?".ts":".mp4";
        return new Source(name,suffix,hint,kind);
    }
    private InputStream openSource(Operation operation,Uri uri)throws IOException{
        if(operation.demo)return context.getAssets().open("prueba-cinema-zero.mp4");
        AssetFileDescriptor descriptor=context.getContentResolver().openAssetFileDescriptor(uri,"r",operation.signal);
        if(descriptor==null)throw new IOException("No se pudo abrir el archivo compartido");
        try{return descriptor.createInputStream();}
        catch(IOException|RuntimeException failure){
            try{descriptor.close();}catch(IOException ignored){}
            throw failure;
        }
    }
    private void copy(Operation operation,Uri uri){
        File target=null;
        operation.io.enter();
        try{
            if(operation.cancelled.get())throw new IOException("Importación cancelada");
            Source source=operation.demo?new Source("Demostración CINEMA ZERO",".mp4",-1,FormatSupport.Kind.MP4):describe(operation,uri);
            File cache=context.getCacheDir();
            if(source.expected>MAX_IMPORTED_BYTES)throw new IOException("El archivo supera el límite local de 1,5 GB.");
            if(source.expected>0&&source.expected+RESERVE>cache.getUsableSpace())
                throw new IOException("Espacio insuficiente para importar sin agotar el almacenamiento.");
            if(closed||operation.cancelled.get())throw new IOException("Importación cancelada");
            if(!operation.demo)ui.post(()->{if(current(operation)&&!operation.cancelled.get())
                host.status("Importando "+source.title+" · cancelar si necesitas…");});
            target=MediaStaging.create(cache,source.suffix,System.currentTimeMillis(),Math.max(0,source.expected),RESERVE);
            final File staging=target;
            try(InputStream input=openSource(operation,uri);
                OutputStream output=new BufferedOutputStream(new FileOutputStream(target))){
                operation.io.attach(input);
                try{MediaCopyPolicy.copy(input,output,MAX_IMPORTED_BYTES,RESERVE,
                    ()->closed||operation.cancelled.get(),
                    ()->MediaStaging.availableFor(cache,staging,cache.getUsableSpace()));}
                finally{operation.io.detach(input);}
            }
            if(operation.cancelled.get())throw new IOException("Importación cancelada");
            String properties=operation.demo?"":CinemaMediaInspector.inspectLocalMedia(target);
            boolean adaptMp4=false;
            if(!operation.demo&&source.kind==FormatSupport.Kind.MP4){
                try{adaptMp4=!CinemaMediaInspector.compatibleMp4(target);}
                catch(IOException|RuntimeException inspectionUnavailable){properties+=" · comprueba la reproducción con tus invitados";}
            }
            final boolean requiresAdaptation=adaptMp4;
            final String mediaProperties=properties;
            if(closed||operation.cancelled.get())throw new IOException("Importación cancelada");
            target=MediaStaging.publish(target,operation.demo);
            final File ready=target;
            if(!ui.post(()->{
                operation.cleanup.close();
                if(!current(operation)||operation.cancelled.get()){
                    ready.delete();
                    if(current(operation)){active=null;host.failed("Importación detenida: Importación cancelada",operation.demo);}
                    return;
                }
                active=null;
                host.completed(ready,source.title,mediaProperties,requiresAdaptation,operation.demo,operation.autoStart);
            })){operation.cleanup.close();ready.delete();}
        }catch(Exception failure){
            if(target!=null){MediaStaging.abandon(target);target.delete();}
            if(!ui.post(()->{
                operation.cleanup.close();
                if(!current(operation))return;
                active=null;
                host.failed((operation.demo?"No se pudo cargar la demostración: ":"Importación detenida: ")+failure.getMessage(),operation.demo);
            }))operation.cleanup.close();
        }finally{operation.io.exit();}
    }
}
