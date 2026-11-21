import es.cinemazero.core.FormatSupport;
import java.io.File;
import java.net.URLEncoder;

/** Pure-JDK compatibility boundaries; file extensions do not imply video codec support. */
public final class FormatSupportTest {
    static int checks=0;
    static void ok(boolean p,String name){checks++;if(!p)throw new AssertionError(name);}
    static void matches(String name,FormatSupport.Kind expected){
        ok(FormatSupport.detect(name)==expected,name+" is "+expected);
    }
    public static void main(String[] args)throws Exception{
        matches("movie.mp4",FormatSupport.Kind.MP4);
        matches("sample.M4V",FormatSupport.Kind.MP4);
        matches("film.mov",FormatSupport.Kind.MP4);
        matches("clip.webm",FormatSupport.Kind.WEBM);
        matches("film.mkv",FormatSupport.Kind.MATROSKA);
        matches("transport.ts",FormatSupport.Kind.MPEG_TS);
        matches("recording.m2ts",FormatSupport.Kind.MPEG_TS);
        matches("https://media.example/watch/playlist.m3u8?sig=xx",FormatSupport.Kind.HLS);
        matches("https://media.example/watch/manifest.mpd?sig=123",FormatSupport.Kind.DASH);
        matches("https://cdn.example/movie.webm?token=cc",FormatSupport.Kind.WEBM);
        matches("https://www.youtube.com/watch?v=M7lc1UVf-VE",FormatSupport.Kind.YOUTUBE);
        matches("https://unknown.example.com/watch",FormatSupport.Kind.UNKNOWN);
        for(FormatSupport.Kind k:new FormatSupport.Kind[]{FormatSupport.Kind.MP4,FormatSupport.Kind.WEBM}){
            ok(FormatSupport.canImportLocal(k),"import "+k);
            ok(FormatSupport.browserGuestCandidate(k),"browser candidate "+k);
            ok(FormatSupport.nativePreviewCandidate(k),"native preview "+k);
        }
        for(FormatSupport.Kind k:new FormatSupport.Kind[]{FormatSupport.Kind.MATROSKA,FormatSupport.Kind.MPEG_TS}){
            ok(FormatSupport.canImportLocal(k),"host can import "+k);
            ok(!FormatSupport.browserGuestCandidate(k),"never claim "+k+" web compatibility");
            ok(FormatSupport.nativePreviewCandidate(k),"native "+k);
        }
        ok(FormatSupport.nativePreviewCandidate(FormatSupport.Kind.DASH),"DASH host Media3");
        ok(FormatSupport.browserGuestCandidate(FormatSupport.Kind.DASH),"DASH candidate via signed VOD relay; requires MSE and codecs");
        ok(FormatSupport.browserGuestCandidate(FormatSupport.Kind.HLS),"HLS existing browser relay");
        ok(!FormatSupport.nativePreviewCandidate(FormatSupport.Kind.YOUTUBE),"YouTube never Media3 extraction");
        ok(FormatSupport.mime(FormatSupport.Kind.WEBM).equals("video/webm"),"HTTP WebM MIME");
        ok(FormatSupport.mime(FormatSupport.Kind.MP4).equals("video/mp4"),"HTTP MP4 MIME");
        ok(FormatSupport.fromMime("video/x-matroska")==FormatSupport.Kind.MATROSKA,"MKV content URI MIME");
        ok(FormatSupport.fromMime("video/mp2t")==FormatSupport.Kind.MPEG_TS,"MPEG-TS share MIME");
        ok(FormatSupport.fromMime("video/mp4; codecs=avc1")==FormatSupport.Kind.MP4,"provider MIME parameters");
        ok(FormatSupport.fromMime("application/octet-stream")==FormatSupport.Kind.UNKNOWN,"generic MIME is not a codec proof");
        System.out.println("PASS FormatSupportTest: "+checks+" checks");
    }
}