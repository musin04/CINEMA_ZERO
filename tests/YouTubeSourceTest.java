import es.cinemazero.core.YouTubeSource;
import es.cinemazero.core.SharedRoom;
import es.cinemazero.core.RoomHttpServer;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;

/** Offline integration tests: only URL parsing and local HTTP; no YouTube network dependency. */
public final class YouTubeSourceTest {
    private static final String ID="M7lc1UVf-VE";
    private static int checks=0;
    static void eq(boolean pass,String what){
        checks++;if(!pass)throw new AssertionError(what);
    }
    static void bad(String url){
        boolean rejected=false;
        try{YouTubeSource.parseVideoId(url);}catch(IllegalArgumentException e){rejected=true;}
        eq(rejected,"must reject YouTube URL: "+url);
    }
    static String read(HttpURLConnection c)throws IOException {
        return new String(c.getInputStream().readAllBytes(),StandardCharsets.UTF_8);
    }
    static HttpURLConnection open(String link)throws Exception {
        HttpURLConnection c=(HttpURLConnection)new URL(link).openConnection();
        c.setConnectTimeout(3000);c.setReadTimeout(5000);
        return c;
    }
    public static void main(String[] args)throws Exception {
        String[] valid={
            "https://www.youtube.com/watch?v="+ID,
            "https://www.youtube.com/watch?v="+ID+"&t=20",
            "https://youtu.be/"+ID+"?si=abc",
            "https://m.youtube.com/watch?v="+ID,
            "https://music.youtube.com/watch?v="+ID,
            "https://youtube.com/shorts/"+ID,
            "https://www.youtube.com/live/"+ID+"?feature=share",
            "https://www.youtube-nocookie.com/embed/"+ID
        };
        for(String url:valid)eq(ID.equals(YouTubeSource.parseVideoId(url)),"accepted "+url);
        eq(YouTubeSource.parseVideoId("https://youtube.com.attacker.example/watch?v="+ID)==null,"host confusion");
        eq(YouTubeSource.parseVideoId("https://example.com/vid.mp4")==null,"unrelated video source");
        bad("http://www.youtube.com/watch?v="+ID);
        bad("https://guest:secret@www.youtube.com/watch?v="+ID);
        bad("https://www.youtube.com:444/watch?v="+ID);
        bad("https://youtu.be/truncated");
        bad("https://www.youtube.com/watch?v=abcdefghijkl;alert(1)");
        bad("https://www.youtube.com/playlist?list=PL000000");
        eq(("https://youtu.be/"+ID+"?si=abc").equals(YouTubeSource.findSharedUrl(
            "Te comparto este vídeo: https://youtu.be/"+ID+"?si=abc")), "sharing URL with tracking query is parsed");
        eq(YouTubeSource.findSharedUrl("Mira esto: https://example.com/vid.mp4")==null,
            "sharing unrelated links does not activate YouTube");
        eq(YouTubeSource.findSharedUrl("https://youtu.be/truncated")==null,
            "invalid shared video ID rejected");
        String youtube="https://www.youtube.com/watch?v="+ID;
        SharedRoom room=new SharedRoom("YouTube test",null,youtube);
        eq(ID.equals(room.youtubeId),"YouTube room identified");
        String html="<html><body>__ROOM_FORMAT__ __YOUTUBE_ID__ __ROOM_TOKEN__</body></html>";
        try(RoomHttpServer server=new RoomHttpServer(room,0,html)){
            server.start();String base="http://127.0.0.1:"+server.port();
            HttpURLConnection page=open(base+server.path());
            eq(page.getResponseCode()==200,"YouTube room HTML");
            String body=read(page);page.disconnect();
            eq(body.contains("youtube "+ID),"format and ID passed");
            HttpURLConnection ref=open(base+server.path());
            eq("strict-origin-when-cross-origin".equals(ref.getHeaderField("Referrer-Policy")),"YouTube referer policy");
            String csp=ref.getHeaderField("Content-Security-Policy");
            eq(csp!=null&&csp.contains("frame-src https://www.youtube.com"),"allowed YouTube player frame");
            ref.disconnect();
            HttpURLConnection unauthMedia=open(base+"/media/"+room.token);
            eq(unauthMedia.getResponseCode()==401,"private YouTube room requires PIN");
            unauthMedia.disconnect();
            byte[] pass=("code="+room.access.pin).getBytes(StandardCharsets.UTF_8);
            HttpURLConnection join=open(base+"/api/join/"+room.token);
            join.setRequestMethod("POST");
            join.setDoOutput(true);join.setFixedLengthStreamingMode(pass.length);
            join.setRequestProperty("X-Cinema-Control","1");
            try(OutputStream out=join.getOutputStream()){out.write(pass);}
            eq(join.getResponseCode()==200,"YouTube invited viewer can authenticate");
            String cookie=join.getHeaderField("Set-Cookie").split(";")[0];
            join.disconnect();
            HttpURLConnection media=open(base+"/media/"+room.token);
            media.setRequestProperty("Cookie",cookie);
            eq(media.getResponseCode()==404,"never proxy a YouTube video");
            media.disconnect();
            HttpURLConnection falseRoom=open(base+"/room/nonexistent");
            eq(falseRoom.getResponseCode()==404,"token boundary");
            falseRoom.disconnect();
        }
        System.out.println("PASS YouTubeSourceTest: "+checks+" checks");
    }
}
