import es.cinemazero.core.HlsRelay;
import java.io.IOException;
import java.net.URI;

/** HLS URL rewriting and security tests: pure JDK, no network services. */
public final class HlsRelayTest {
    private static int assertions;
    private static void ok(boolean yes,String name) {
        assertions++;
        if(!yes)throw new AssertionError(name);
    }
    private static void rejects(RunnableIo action,String name)throws Exception {
        boolean denied=false;try{action.run();}catch(IOException e){denied=true;}
        ok(denied,name);
    }
    @FunctionalInterface private interface RunnableIo { void run() throws Exception; }
    public static void main(String[] args)throws Exception {
        HlsRelay relay=new HlsRelay("00112233445566778899aabbccddeeff00112233");
        String master="#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-STREAM-INF:BANDWIDTH=2200000,RESOLUTION=1280x720\n720/playlist.m3u8\n#EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID=\"audio\",NAME=\"es\",URI=\"audio/es.m3u8\"\n";
        String base="https://cdn.example.org/path/master.m3u8?token=abc%2F123";
        String rewritten=relay.rewritePlaylist(master,URI.create(base));
        ok(rewritten.startsWith("#EXTM3U"),"valid HLS marker preserved");
        ok(rewritten.contains("URI=\"/hls/00112233"),"attribute URI proxied");
        ok(!rewritten.contains("720/playlist.m3u8"),"variant URL rewritten");
        String[] lines=rewritten.split("\n");
        String variant=null;
        for(String line:lines)if(line.startsWith("/hls/"))variant=line;
        ok(variant!=null,"variant path exists");
        String signed=variant.substring(variant.indexOf("/item/")+6);
        URI remote=relay.parseItem(signed);
        ok("https://cdn.example.org/path/720/playlist.m3u8".equals(remote.toString()),"variant is resolved against base");
        ok(relay.itemPath(remote).equals(variant),"signed href round trip");
        rejects(()->relay.parseItem(signed+"f"),"tampered HLS signature rejected");
        rejects(()->relay.parseItem("not-a-valid-signature"),"unsigned path rejected");
        String media="#EXTM3U\n#EXT-X-TARGETDURATION:6\n#EXTINF:6.0,\nsegment%201.ts?auth=x%2Fy\n#EXT-X-ENDLIST\n";
        String out=relay.rewritePlaylist(media,URI.create("https://cdn.example.org/season/list.m3u8"));
        ok(out.contains("/item/"),"signed segment included");
        String item=out.split("\n")[3];
        URI segment=relay.parseItem(item.substring(item.indexOf("/item/")+6));
        ok(segment.toString().equals("https://cdn.example.org/season/segment%201.ts?auth=x%2Fy"),
            "percent-encoding and query preserved");
        rejects(()->relay.rewritePlaylist("#EXTM3U\n#EXT-X-KEY:METHOD=AES-128,URI=\"key\"\nsegment.ts\n",
            URI.create(base)),"encrypted HLS not relayed");
        rejects(()->relay.rewritePlaylist("<html>Access Denied</html>",URI.create(base)),
            "fake HLS manifest rejected");
        rejects(()->HlsRelay.validateUri("http://cdn.example.org/movie.m3u8"),"http forbidden");
        rejects(()->HlsRelay.validateUri("https://user:pass@cdn.example.org/secret"),"credentials forbidden");
        rejects(()->HlsRelay.rejectPrivateNetwork(URI.create("https://127.0.0.1/secret")),"loopback forbidden");
        rejects(()->HlsRelay.rejectPrivateNetwork(URI.create("https://192.168.1.1/secret")),"LAN forbidden");
        rejects(()->HlsRelay.rejectPrivateNetwork(URI.create("https://localhost/secret")),"localhost forbidden");
        ok(HlsRelay.isPlaylist("https://example.org/video/master.m3u8?token=abc"),"HLS detection with query");
        ok(!HlsRelay.isPlaylist("https://example.org/video/clip.mp4"),"MP4 detection");
        // Isolated fake transport: no DNS or internet, but the actual redirect and
        // handoff loop runs. Every failed attempt must disconnect its connection.
        Class<?> check=Class.forName("es.cinemazero.core.HlsRelay$NetworkCheck");
        Class<?> factory=Class.forName("es.cinemazero.core.HlsRelay$ConnectionFactory");
        java.lang.reflect.Method open=HlsRelay.class.getDeclaredMethod("open",URI.class,String.class,String.class,check,factory);
        open.setAccessible(true);
        Object checker=java.lang.reflect.Proxy.newProxyInstance(check.getClassLoader(),new Class<?>[]{check},(o,m,a)->null);
        for(int code:new int[]{-1,302,200}){
            final boolean[] disconnected={false};
            java.net.HttpURLConnection fake=new java.net.HttpURLConnection(new java.net.URL("https://cdn.example.org/")){
                public void connect(){}
                public boolean usingProxy(){return false;}
                public void disconnect(){disconnected[0]=true;}
                public int getResponseCode()throws IOException{if(code<0)throw new IOException("fixture read failure");return code;}
                public String getHeaderField(String name){return null;}
            };
            Object maker=java.lang.reflect.Proxy.newProxyInstance(factory.getClassLoader(),new Class<?>[]{factory},(o,m,a)->fake);
            try{
                Object result=open.invoke(null,URI.create(base),"GET",null,checker,maker);
                ok(code==200&&result==fake&&!disconnected[0],"successful connection handed to caller");
            }catch(java.lang.reflect.InvocationTargetException failure){
                ok(code!=200&&failure.getCause() instanceof IOException&&disconnected[0],"failed response or redirect disconnected");
            }
        }
        // The production transport receives the exact, immutable DNS snapshot.
        java.net.InetAddress publicIp=java.net.InetAddress.getByAddress(new byte[]{8,8,8,8});
        java.net.InetAddress privateIp=java.net.InetAddress.getByAddress(new byte[]{10,0,0,1});
        java.util.List<java.net.InetAddress> addresses=new java.util.ArrayList<>();addresses.add(publicIp);
        java.util.List<java.net.InetAddress> approved=HlsRelay.checkedPublicAddresses(addresses);
        addresses.add(privateIp);
        ok(approved.size()==1&&approved.get(0)==publicIp,"approved address list is the exact snapshot");
        rejects(()->HlsRelay.checkedPublicAddresses(addresses),"mixed public and private DNS rejected");
        rejects(()->HlsRelay.checkedPublicAddresses(java.util.Collections.emptyList()),"empty DNS rejected");
        rejects(()->HlsRelay.checkedPublicAddresses(java.util.Collections.singletonList(java.net.InetAddress.getByName("fd00::1"))),"private IPv6 rejected");
        rejects(()->HlsRelay.checkedPublicAddresses(java.util.Collections.singletonList(java.net.InetAddress.getByName("64:ff9b::a00:1"))),"translation prefix rejected");
        ok(HlsRelay.checkedPublicAddresses(java.util.Collections.singletonList(java.net.InetAddress.getByName("2606:4700::1111"))).size()==1,"public IPv6 accepted");
        java.util.List<URI> hops=new java.util.ArrayList<>();
        java.util.concurrent.atomic.AtomicInteger closedHops=new java.util.concurrent.atomic.AtomicInteger();
        HlsRelay.RelayTransport fakeHop=(uri,method,range)->{
            hops.add(uri);boolean redirect=hops.size()==1;
            return new HlsRelay.RelayResponse(){
                public int getResponseCode(){return redirect?302:206;}
                public URI uri(){return uri;}
                public String getHeaderField(String name){return redirect&&name.equals("Location")?"next.ts?x=%2F":null;}
                public java.io.InputStream getInputStream(){return new java.io.ByteArrayInputStream(new byte[]{1});}
                public void close(){closedHops.incrementAndGet();}
            };
        };
        try(HlsRelay.RelayResponse response=HlsRelay.fetch(URI.create(base),"GET","bytes=0-1",fakeHop)){
            ok(response.getResponseCode()==206&&hops.size()==2&&closedHops.get()==1,"checked redirect and response ownership");
            ok(hops.get(1).toString().endsWith("next.ts?x=%2F"),"signed redirect bytes preserved");
        }
        ok(closedHops.get()==2,"final response closed");
        System.out.println("PASS HlsRelayTest: "+assertions+" assertions");
    }
}
