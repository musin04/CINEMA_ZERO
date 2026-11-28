package es.cinemazero;

import java.io.File;
import java.io.IOException;
import android.media.MediaExtractor;
import android.media.MediaFormat;

/** Media inspection and compatibility, independent of Activity lifecycle. */
final class CinemaMediaInspector {
    private CinemaMediaInspector(){}
    static String inspectLocalMedia(File file){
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
    static boolean compatibleMp4(File file) throws IOException {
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

}
