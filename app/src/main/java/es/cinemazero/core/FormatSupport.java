package es.cinemazero.core;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Locale;

/**
 * UI-facing format capabilities. Container/extension alone never guarantees
 * codec support. Media3 host preview and browser guests are separate decoders.
 */
public final class FormatSupport {
    public enum Kind { MP4, WEBM, MATROSKA, MPEG_TS, HLS, DASH, YOUTUBE, UNKNOWN }
    private FormatSupport() {}

    public static Kind detect(String nameOrUrl) {
        if (nameOrUrl == null || nameOrUrl.trim().isEmpty()) return Kind.UNKNOWN;
        if (YouTubeSource.parseVideoId(nameOrUrl) != null) return Kind.YOUTUBE;
        String path=nameOrUrl.trim().toLowerCase(Locale.ROOT);
        try {
            URI uri=new URI(path);
            if (uri.getScheme()!=null && uri.getPath()!=null) path=uri.getPath();
        } catch (URISyntaxException ignored) {}
        int query=path.indexOf('?');
        if (query>=0) path=path.substring(0,query);
        if (path.endsWith(".mp4")||path.endsWith(".m4v")||path.endsWith(".mov")) return Kind.MP4;
        if (path.endsWith(".webm")) return Kind.WEBM;
        if (path.endsWith(".mkv")||path.endsWith(".mka")) return Kind.MATROSKA;
        if (path.endsWith(".ts")||path.endsWith(".mts")||path.endsWith(".m2ts")) return Kind.MPEG_TS;
        if (path.endsWith(".m3u8")) return Kind.HLS;
        if (path.endsWith(".mpd")) return Kind.DASH;
        return Kind.UNKNOWN;
    }
    /** Provider MIME is only a fallback when the shared filename has no extension. */
    public static Kind fromMime(String raw){
        if(raw==null)return Kind.UNKNOWN;
        String mime=raw.toLowerCase(Locale.ROOT).split(";",2)[0].trim();
        switch(mime){
            case "video/mp4":case "video/x-m4v":case "video/quicktime":return Kind.MP4;
            case "video/webm":return Kind.WEBM;
            case "video/x-matroska":case "application/x-matroska":return Kind.MATROSKA;
            case "video/mp2t":case "video/mpeg2":return Kind.MPEG_TS;
            case "application/vnd.apple.mpegurl":case "application/x-mpegurl":return Kind.HLS;
            case "application/dash+xml":return Kind.DASH;
            default:return Kind.UNKNOWN;
        }
    }
    public static boolean canImportLocal(Kind kind) {
        return kind==Kind.MP4||kind==Kind.WEBM||kind==Kind.MATROSKA||kind==Kind.MPEG_TS;
    }
    public static boolean browserGuestCandidate(Kind kind) {
        return kind==Kind.MP4||kind==Kind.WEBM||kind==Kind.HLS||kind==Kind.DASH||kind==Kind.YOUTUBE;
    }
    public static boolean nativePreviewCandidate(Kind kind) {
        return kind!=Kind.YOUTUBE&&kind!=Kind.UNKNOWN;
    }
    public static String mime(Kind kind) {
        switch (kind) {
            case MP4: return "video/mp4";
            case WEBM: return "video/webm";
            case MATROSKA: return "video/x-matroska";
            case MPEG_TS: return "video/mp2t";
            case HLS: return "application/vnd.apple.mpegurl";
            case DASH: return "application/dash+xml";
            default: return "application/octet-stream";
        }
    }
    public static String label(Kind kind) {
        switch(kind){
            case MP4: return "MP4 / MOV";
            case WEBM: return "WebM";
            case MATROSKA: return "MKV";
            case MPEG_TS: return "MPEG-TS";
            case HLS: return "HLS";
            case DASH: return "DASH";
            case YOUTUBE: return "YouTube";
            default: return "Formato no identificado";
        }
    }
}
