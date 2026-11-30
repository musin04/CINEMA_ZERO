import es.cinemazero.core.HlsRelay;
import es.cinemazero.core.RoomHttpServer;
import es.cinemazero.core.SharedRoom;
import java.io.*;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;

/** Real LAN and Cast requests with a deterministic origin. No public CDN is needed. */
public final class MediaRangeHttpTest {
    private static final byte[] MOVIE={10,11,12,13};
    private static final byte[] PLAYLIST="#EXTM3U\n#EXT-X-TARGETDURATION:3\n#EXTINF:3,\nclip.ts\n#EXT-X-ENDLIST\n".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] MPD=("<MPD xmlns=\"urn:mpeg:dash:schema:mpd:2011\" type=\"static\"><Period>"+
        "<AdaptationSet><Representation id=\"video\" bandwidth=\"100\"><SegmentTemplate duration=\"3\" "+
        "media=\"clip-$Number$.m4s\"/></Representation></AdaptationSet></Period></MPD>").getBytes(StandardCharsets.US_ASCII);

    private static void check(boolean condition,String label){if(!condition)throw new AssertionError(label);}

    private static void exercise(String format)throws Exception{
        boolean hls=format.equals("hls"),dash=format.equals("dash");
        String source="https://media.example.org/"+(hls?"master.m3u8":dash?"master.mpd":"clip.mp4");
        SharedRoom room=new SharedRoom("Range",null,source);
        AtomicInteger opened=new AtomicInteger(),closed=new AtomicInteger();
        HlsRelay.RelayTransport origin=(uri,method,range)->{
            if(range!=null&&range.equals("bytes=3-3"))throw new IOException("Origin unavailable");
            opened.incrementAndGet();
            boolean manifest=uri.getPath().endsWith(".m3u8")||uri.getPath().endsWith(".mpd");
            int code=range==null?200:range.equals("bytes=1-2")?206:416;
            byte[] content=manifest?(dash?MPD:PLAYLIST):code==206?new byte[]{11,12}:MOVIE;
            return new HlsRelay.RelayResponse(){
                public URI uri(){return uri;}
                public int getResponseCode(){return code;}
                public String getHeaderField(String name){
                    if(name.equalsIgnoreCase("Content-Range"))return code==206?"bytes 1-2/4":code==416?"bytes */4":null;
                    if(name.equalsIgnoreCase("Content-Type"))return manifest?"application/vnd.apple.mpegurl":"application/octet-stream";
                    // Full responses exercise a chunked origin. Partial responses have a fixed length.
                    return name.equalsIgnoreCase("Content-Length")&&code==206?"2":null;
                }
                public InputStream getInputStream(){
                    check(!method.equals("HEAD")&&code!=416,"unexpected upstream body read");
                    return new ByteArrayInputStream(content);
                }
                public void close(){closed.incrementAndGet();}
            };
        };
        try(RoomHttpServer server=new RoomHttpServer(room,0,"<html></html>",new byte[0],origin)){
            server.start();
            String base="http://127.0.0.1:"+server.port();
            CastHttpTest.Reply joined=CastHttpTest.request(base,"/api/join/"+room.token,"POST","code="+room.access.pin,null,room.access.ownerSecret,null);
            check(joined.status==200,"fixture join");
            for(boolean cast:new boolean[]{false,true}){
                String cookie=cast?null:joined.cookie;
                String path=hls?"/hls/"+room.token+"/master.m3u8":"/media/"+room.token;
                if(cast){
                    CastHttpTest.Reply ticket=CastHttpTest.request(base,"/api/cast/"+room.token,"POST","action=issue",joined.cookie,room.access.ownerSecret,null);
                    check(ticket.status==200,"Cast ticket");
                    path=CastHttpTest.value(ticket.body,"path");
                }
                if(hls){
                    CastHttpTest.Reply master=CastHttpTest.request(base,path,"GET",null,cookie,null,null);
                    check(master.status==200,"HLS master");
                    String segment=master.body.lines().filter(s->!s.isEmpty()&&!s.startsWith("#")).findFirst().orElseThrow();
                    path=URI.create(segment).getRawPath();
                }else if(dash){
                    String mpd=cast?path:"/dash/"+room.token+"/master.mpd";
                    CastHttpTest.Reply master=CastHttpTest.request(base,mpd,"GET",null,cookie,null,null);
                    check(master.status==200,"DASH master");
                    java.util.regex.Matcher baseUrl=java.util.regex.Pattern.compile("<BaseURL>([^<]+)</BaseURL>").matcher(master.body);
                    check(baseUrl.find(),"rewritten DASH segment base");
                    path=URI.create(baseUrl.group(1)+"clip-1.m4s").getRawPath();
                }
                CastHttpTest.Reply full=CastHttpTest.request(base,path,"GET",null,cookie,null,null);
                check(full.status==200&&Arrays.equals(full.bytes,MOVIE),"chunked movie");
                CastHttpTest.Reply part=CastHttpTest.request(base,path,"GET",null,cookie,null,"bytes=1-2");
                check(part.status==206&&"bytes 1-2/4".equals(part.range)&&Arrays.equals(part.bytes,new byte[]{11,12}),"partial movie");
                for(String method:new String[]{"GET","HEAD"}){
                    CastHttpTest.Reply end=CastHttpTest.request(base,path,method,null,cookie,null,"bytes=4-");
                    check(end.status==416,"end-of-file seek expected HTTP 416, received "+end.status);
                    check("bytes */4".equals(end.range)&&end.bytes.length==0,"empty range response with actual length");
                    check(cast?"*".equals(end.cors):end.cors==null,"range response follows route CORS");
                }
                CastHttpTest.Reply offline=CastHttpTest.request(base,path,"GET",null,cookie,null,"bytes=3-3");
                check(offline.status==502,"origin connection failure returned "+offline.status);
            }
        }
        check(opened.get()==closed.get(),"every upstream response is closed");
    }
    public static void main(String[] args)throws Exception{
        exercise("mp4");exercise("hls");exercise("dash");
        System.out.println("PASS byte ranges, chunked media and origin failures over LAN/Cast with MP4, HLS and DASH");
    }
}
