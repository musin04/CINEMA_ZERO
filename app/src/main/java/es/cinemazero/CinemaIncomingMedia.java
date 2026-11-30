package es.cinemazero;

import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import es.cinemazero.core.FormatSupport;
import es.cinemazero.core.HlsRelay;
import java.io.IOException;
import es.cinemazero.core.MediaShareLink;
import es.cinemazero.core.YouTubeSource;

/** Parses untrusted Android share intents without Activity, storage or navigation side effects. */
final class CinemaIncomingMedia {
    private CinemaIncomingMedia() {}
    static final class Result {
        final String link,message;
        final Uri file;
        private Result(String link,Uri file,String message){
            this.link=link;this.file=file;this.message=message;
        }
    }

    @SuppressWarnings("deprecation") // Typed Parcelable retrieval requires API 33.
    static Result parse(Intent intent){
        if(intent==null)return null;
        final Uri incoming;
        final boolean browser;
        try{
            String action=intent.getAction();
            browser=intent.hasCategory(Intent.CATEGORY_BROWSABLE);
            if(browser&&!Intent.ACTION_VIEW.equals(action))return rejected();
            if(Intent.ACTION_SEND.equals(action)){
                if("text/plain".equals(intent.getType())){
                    CharSequence text=intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
                    String raw=text==null?null:text.toString();
                    String youtube=YouTubeSource.findSharedUrl(raw);
                    String candidate=youtube!=null?youtube:MediaShareLink.findSupportedLink(raw);
                    if(candidate!=null)return new Result(candidate,null,"✓ Enlace recibido desde Compartir · "+
                        FormatSupport.label(FormatSupport.detect(candidate)));
                }
                Object extra=Build.VERSION.SDK_INT>=33?intent.getParcelableExtra(Intent.EXTRA_STREAM,Uri.class):
                    intent.getParcelableExtra(Intent.EXTRA_STREAM);
                if(extra!=null&&!(extra instanceof Uri))return rejected();
                incoming=(Uri)extra;
            }else if(Intent.ACTION_VIEW.equals(action)){
                incoming=intent.getData();
            }else return null;
        }catch(RuntimeException malformed){
            // A foreign application can supply a wrong Parcelable or malformed Bundle.
            // Never disclose the exception (which can include private intent data).
            return rejected();
        }
        if(incoming==null)return null;
        String scheme=incoming.getScheme();
        // BROWSABLE is a new HTTPS-only entry point; never accept local files or
        // non-VIEW intents through it. Ordinary Android shares retain their flow.
        if(browser&&!"https".equalsIgnoreCase(scheme))return rejected();
        if("https".equalsIgnoreCase(scheme)){
            String raw=incoming.toString();
            try{
                if(browser)HlsRelay.validateUri(raw);
                FormatSupport.Kind kind=FormatSupport.detect(raw);
                if(kind!=FormatSupport.Kind.UNKNOWN)return new Result(raw,null,"✓ Enlace multimedia abierto · "+FormatSupport.label(kind));
            }catch(IOException|IllegalArgumentException invalid){
                return new Result(null,null,"Enlace externo rechazado: "+invalid.getMessage());
            }
        }else if("content".equalsIgnoreCase(scheme)||"file".equalsIgnoreCase(scheme)){
            return new Result(null,incoming,null);
        }
        return rejected();
    }

    private static Result rejected(){
        return new Result(null,null,"No se reconoce este tipo de contenido. Comparte un archivo local o enlace HTTPS directo.");
    }
}
