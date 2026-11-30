import es.cinemazero.core.RoomHttpServer;
import es.cinemazero.core.SharedRoom;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Real raw-socket WebSocket handshake and RFC6455 read-only push tests. */
public final class RoomWebSocketTest {
    static int checks=0;
    static void eq(boolean cond,String message){checks++;if(!cond)throw new AssertionError(message);}
    static String responseHead(InputStream in)throws IOException {
        ByteArrayOutputStream buffer=new ByteArrayOutputStream();
        int[] tail={0,0,0,0};
        for(int i=0;i<8192;i++){
            int b=in.read();
            if(b<0)break;
            buffer.write(b);
            tail[0]=tail[1];tail[1]=tail[2];tail[2]=tail[3];tail[3]=b;
            if(tail[0]=='\r'&&tail[1]=='\n'&&tail[2]=='\r'&&tail[3]=='\n')break;
        }
        return buffer.toString(StandardCharsets.US_ASCII);
    }
    static void request(Socket s,int port,String token,String cookie,String origin)throws IOException{
        String raw="GET /ws/"+token+" HTTP/1.1\r\n"+
            "Host: 127.0.0.1:"+port+"\r\n"+
            "Origin: "+origin+"\r\n"+
            "Upgrade: websocket\r\n"+
            "Connection: Upgrade\r\n"+
            "Sec-WebSocket-Version: 13\r\n"+
            "Sec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\n"+
            (cookie.isEmpty()?"":"Cookie: "+cookie+"\r\n")+
            "\r\n";
        s.getOutputStream().write(raw.getBytes(StandardCharsets.US_ASCII));
        s.getOutputStream().flush();
    }
    static String textFrame(InputStream in)throws IOException{
        int lead=in.read(),len=in.read();
        if(lead<0||len<0)throw new EOFException();
        eq((lead&15)==1,"server pushes text frames");
        eq((len&128)==0,"server frames must not be masked");
        int length=len&127;
        if(length==126){
            int upper=in.read(),lower=in.read();
            if(upper<0||lower<0)throw new EOFException();
            length=(upper<<8)|lower;
        }else if(length==127)throw new IOException("Test oversized frame");
        byte[] payload=in.readNBytes(length);
        eq(payload.length==length,"complete WS frame received");
        return new String(payload,StandardCharsets.UTF_8);
    }
    static void ping(Socket s,String value)throws IOException{
        byte[] text=("ping:"+value).getBytes(StandardCharsets.US_ASCII);
        byte[] mask={4,6,3,1};
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        out.write(0x81);out.write(0x80|text.length);out.write(mask);
        for(int i=0;i<text.length;i++)out.write(text[i]^mask[i&3]);
        s.getOutputStream().write(out.toByteArray());s.getOutputStream().flush();
    }
    // Exercise the actual frame decoder with partial reads and premature EOF.
    // The test stream deliberately fails if a Java 9+ readNBytes API is used.
    static void legacyFrameReads()throws Exception{
        java.lang.reflect.Method method=es.cinemazero.core.RoomSocketBridge.class.getDeclaredMethod("readFrame",InputStream.class);
        method.setAccessible(true);
        byte[] wire={(byte)0x81,(byte)0x82,1,2,3,4,(byte)('o'^1),(byte)('k'^2)};
        for(int size=2;size<=wire.length;size++){
            final byte[] bytes=Arrays.copyOf(wire,size);
            InputStream input=new ByteArrayInputStream(bytes){
                @Override public synchronized int read(byte[] b,int off,int len){return super.read(b,off,Math.min(1,len));}
                @Override public byte[] readNBytes(int len){throw new AssertionError("Android API 33 required");}
            };
            try{
                Object frame=method.invoke(null,input);
                eq(size==wire.length,"truncated frame must throw EOFException");
                java.lang.reflect.Field body=frame.getClass().getDeclaredField("body");
                body.setAccessible(true);
                eq(Arrays.equals((byte[])body.get(frame),new byte[]{'o','k'}),"partial legacy reads decode exact payload");
            }catch(java.lang.reflect.InvocationTargetException ex){
                eq(size<wire.length&&ex.getCause() instanceof EOFException,"only incomplete frames may fail with EOF");
            }
        }
    }
    public static void main(String[] args)throws Exception{
        legacyFrameReads();
        Path file=Files.createTempFile("cinema-ws-", ".mp4");
        try{
            Files.write(file,new byte[]{1,2,3});
            SharedRoom room=new SharedRoom("Live",file.toFile(),null);
            String html="<html>__ROOM_TITLE__</html>";
            try(RoomHttpServer server=new RoomHttpServer(room,0,html)){
                server.start();int port=server.port();
                String origin="http://127.0.0.1:"+port;
                String cookie="cz_session="+room.access.join(room.access.pin,"127.0.0.1");
                try(Socket missing=new Socket("127.0.0.1",port)){
                    missing.setSoTimeout(3500);
                    request(missing,port,room.token,"",origin);
                    eq(responseHead(missing.getInputStream()).startsWith("HTTP/1.1 401"),
                        "WS rejects viewers without PIN session");
                }
                try(Socket foreign=new Socket("127.0.0.1",port)){
                    foreign.setSoTimeout(3500);
                    request(foreign,port,room.token,cookie,"http://foreign.example");
                    eq(responseHead(foreign.getInputStream()).startsWith("HTTP/1.1 403"),
                        "WS rejects cross-origin cookie use");
                }
                try(Socket socket=new Socket("127.0.0.1",port)){
                    socket.setSoTimeout(4200);
                    request(socket,port,room.token,cookie,origin);
                    String headers=responseHead(socket.getInputStream());
                    eq(headers.startsWith("HTTP/1.1 101"),"WebSocket upgrade accepted");
                    eq(headers.toLowerCase(Locale.ROOT).contains("sec-websocket-accept: s3pplmbitxaq9kygzzhzrbk+xoo="),
                        "RFC 6455 SHA-1 handshake correct");
                    String first=textFrame(socket.getInputStream());
                    eq(first.contains("\"kind\":\"state\""),"first frame sends room state");
                    eq(first.contains("\"sourceEpoch\":1"),"source epoch included in WS state");
                    eq(first.contains("\"queueIndex\":0"),"queue index included in WS state");
                    // Queue mutations are *not* supported over WebSocket.
                    // They remain owner-authenticated HTTP POST requests.
                    room.queueCommand("add","https://cdn.example.com/video.mp4","Next",0);
                    boolean observed=false;
                    for(int attempt=0;attempt<10;attempt++){
                        String update=textFrame(socket.getInputStream());
                        if(update.contains("\"title\":\"Next\"")){
                            observed=true;break;
                        }
                    }
                    eq(observed,"queue change pushed without HTTP polling");
                    room.heartbeat("wsSocialGuest001","ready","Persona",false);
                    room.socialEvent("ws-cookie","wsSocialGuest001","chat","¡Qué escena!");
                    boolean socialObserved=false;
                    for(int attempt=0;attempt<15;attempt++){
                        String next=textFrame(socket.getInputStream());
                        if(next.contains("\"socialRevision\":"+room.social.snapshot().revision)&&
                            next.contains("¡Qué escena!")){
                            socialObserved=true;break;
                        }
                    }
                    eq(socialObserved,"social chat pushed by WebSocket without changing playback");
                    // TV designation must push even when playback is unchanged.
                    final String tv="tvWebSocketDevice12345";
                    room.heartbeat(tv,"ready","Android TV",false,"engine=media3,device=tv");
                    long playbackRevision=room.snapshot().revision;
                    room.selectPrimaryDisplay(tv);
                    boolean handoffObserved=false;
                    for(int attempt=0;attempt<15;attempt++){
                        String next=textFrame(socket.getInputStream());
                        if(next.contains("\"primaryDisplayId\":\""+tv+"\"")&&
                           next.contains("\"deviceRevision\":1")){
                            handoffObserved=true;break;
                        }
                    }
                    eq(handoffObserved,"TV handoff broadcasts over WebSocket without HTTP fallback");
                    eq(room.snapshot().revision==playbackRevision,
                        "device handoff never fakes a playback revision");
                    room.setGuestControls(true,true);
                    boolean permissionsObserved=false;
                    for(int attempt=0;attempt<10;attempt++){
                        String update=textFrame(socket.getInputStream());
                        if(update.contains("\"guestControls\":true")){
                            permissionsObserved=true;break;
                        }
                    }
                    eq(permissionsObserved,"guest permission change is pushed to browser");
                    room.setGuestControls(false,true);
                    boolean revokedObserved=false;
                    for(int attempt=0;attempt<10;attempt++){
                        String update=textFrame(socket.getInputStream());
                        if(update.contains("\"guestControls\":false")){
                            revokedObserved=true;break;
                        }
                    }
                    eq(revokedObserved,"guest permission revocation is pushed to browser");
                    ping(socket,"123456");
                    boolean pong=false;
                    for(int attempt=0;attempt<10;attempt++){
                        String update=textFrame(socket.getInputStream());
                        if(update.equals("pong:123456")){pong=true;break;}
                    }
                    eq(pong,"masked client ping round trip echoes via WS");
                }
            }
        }finally{Files.deleteIfExists(file);}
        System.out.println("PASS RoomWebSocketTest: "+checks+" checks");
    }
}
