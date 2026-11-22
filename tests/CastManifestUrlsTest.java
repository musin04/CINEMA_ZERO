import es.cinemazero.core.CastManifestUrls;
import es.cinemazero.core.HlsRelay;
import es.cinemazero.core.DashRelay;
import java.net.URI;

public final class CastManifestUrlsTest {
    private static int checks=0;
    private static void check(boolean yes,String message){checks++;if(!yes)throw new AssertionError(message);}
    private static void fails(Runnable run,String message){
        boolean invalid=false;try{run.run();}catch(IllegalArgumentException e){invalid=true;}
        check(invalid,message);
    }
    public static void main(String[] args)throws Exception {
        String room="0123456789abcdef0123456789abcdef01234567";
        String ticket="A".repeat(43),origin="http://192.168.1.77:8617";
        HlsRelay hls=new HlsRelay(room,"exampleSecretWithMoreThan32Characters123");
        String source="#EXTM3U\n#EXTINF:3,\npart-1.ts\n#EXT-X-ENDLIST\n";
        String local=hls.rewritePlaylist(source,new URI("https://cdn.example.com/movies/video.m3u8"));
        String cast=CastManifestUrls.rewrite(local,origin,room,ticket,1,"hls");
        check(!cast.contains("/hls/"+room+"/item/"),"original cookie-only media URLs removed");
        check(cast.contains(origin+"/cast/"+room+"/"+ticket+"/1/hls/item/"),
            "HLS segments carry bearer and source, absolute to receiver");
        String signed=local.substring(local.indexOf("/hls/"+room+"/item/")+
            ("/hls/"+room+"/item/").length()).split("\n")[0];
        check(hls.parseItem(signed).toString().equals("https://cdn.example.com/movies/part-1.ts"),
            "HLS HMAC still covers source path");
        String mpd="<?xml version=\"1.0\"?><MPD xmlns=\"urn:mpeg:dash:schema:mpd:2011\" type=\"static\">"+
            "<Period><AdaptationSet><Representation id=\"v\" bandwidth=\"100000\">"+
            "<SegmentTemplate media=\"part-$Number$.m4s\" initialization=\"init.mp4\" duration=\"2\"/>"+
            "</Representation></AdaptationSet></Period></MPD>";
        DashRelay dash=new DashRelay(room,"exampleSecretWithMoreThan32Characters123",1);
        String localDash=dash.rewrite(mpd,new URI("https://cdn.example.com/video/master.mpd"));
        String castDash=CastManifestUrls.rewrite(localDash,origin,room,ticket,1,"dash");
        check(castDash.contains(origin+"/cast/"+room+"/"+ticket+"/1/dash/item/"),
            "DASH XML BaseURL points to absolute bearer-scoped LAN relay");
        check(!castDash.contains("/dash/"+room+"/item/"),"DASH cookie-only bases removed");
        String hlsBase=CastManifestUrls.itemBase(origin,room,ticket,1,"hls");
        check(hlsBase.endsWith("/hls/item/"),"valid base URL is stable");
        fails(()->CastManifestUrls.itemBase("https://evil.example",room,ticket,1,"hls"),
            "untrusted HTTPS host cannot be inserted as LAN origin");
        fails(()->CastManifestUrls.itemBase(origin,room,"forged",1,"hls"),
            "malformed bearer rejected");
        fails(()->CastManifestUrls.itemBase(origin,room,ticket,-1,"hls"),
            "invalid source rejected");
        HlsRelay firstEpoch=new HlsRelay(room,"exampleSecretWithMoreThan32Characters123:1");
        HlsRelay nextEpoch=new HlsRelay(room,"exampleSecretWithMoreThan32Characters123:2");
        String firstSigned=firstEpoch.itemPath(new URI("https://cdn.example.com/movie1.ts"))
            .substring(("/hls/"+room+"/item/").length());
        boolean rejected=false;
        try{nextEpoch.parseItem(firstSigned);}catch(java.io.IOException expected){rejected=true;}
        check(rejected,"HLS source epoch rotation invalidates old signed segments");
        System.out.println("PASS CastManifestUrlsTest: "+checks+" checks");
    }
}
