package es.cinemazero.core;

import java.io.*;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Semaphore;

/**
 * RFC 6455 read-only LAN playback, queue and Sala Viva push.
 * Browser socket can only read authenticated room state; all mutations remain
 * protected by HTTP owner/guest authorization.
 */
public final class RoomSocketBridge {
    public static final int MAX_CLIENTS=8;
    private static final String MAGIC="258EAFA5-E914-47DA-95CA-C5AB0DC85B11";
    private final Semaphore slots=new Semaphore(MAX_CLIENTS);
    private final SharedRoom room;
    private volatile boolean running=true;
    public RoomSocketBridge(SharedRoom room){this.room=room;}
    public void close(){running=false;}

    public void handle(Socket socket,InputStream in,OutputStream out,Map<String,String> headers)
            throws IOException {
        if(!slots.tryAcquire()){
            reject(out,503,"WebSocket lleno, usa la sincronización HTTP");return;
        }
        try{
            String key=headers.get("sec-websocket-key");
            byte[] decoded;
            try{decoded=Base64.getDecoder().decode(key==null?"":key);}
            catch(IllegalArgumentException bad){decoded=new byte[0];}
            if(decoded.length!=16 || !"13".equals(headers.get("sec-websocket-version")) ||
               !"websocket".equalsIgnoreCase(headers.getOrDefault("upgrade","")) ||
               !headers.getOrDefault("connection","").toLowerCase(Locale.ROOT).contains("upgrade")){
                reject(out,400,"WebSocket incorrecto");return;
            }
            String accept=Base64.getEncoder().encodeToString(
                MessageDigest.getInstance("SHA-1").digest((key+MAGIC).getBytes(StandardCharsets.US_ASCII)));
            out.write(("HTTP/1.1 101 Switching Protocols\r\n"+
                "Upgrade: websocket\r\nConnection: Upgrade\r\n"+
                "Sec-WebSocket-Accept: "+accept+"\r\n"+
                "Cache-Control: no-store\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            out.flush();
            socket.setSoTimeout(1400);
            long lastRevision=Long.MIN_VALUE,lastQueue=Long.MIN_VALUE;
            long lastSocial=Long.MIN_VALUE,lastDevices=Long.MIN_VALUE,lastPush=0;
            long lastAuthCheck=0;
            boolean checkedAuth=false,lastGuestControls=false;
            String lastParticipants=null;
            final String cookie=headers.get("cookie");
            while(running && !socket.isClosed()){
                long now=System.nanoTime();
                if(!checkedAuth||now-lastAuthCheck>900_000_000L){
                    if(!room.access.authenticated(cookie)){
                        writeFrame(out,8,new byte[0]);break;
                    }
                    lastAuthCheck=now;checkedAuth=true;
                }
                SharedRoom.Snapshot state=room.snapshot();
                // Fast push on controls/queue changes; heartbeat while playing.
                if(state.revision!=lastRevision||state.queueRevision!=lastQueue||
                   state.socialRevision!=lastSocial||state.deviceRevision!=lastDevices||
                   state.guestControls!=lastGuestControls||
                   state.participantsJson!=lastParticipants||
                   now-lastPush>(state.playing?450_000_000L:1_400_000_000L)){
                    String json="{\"kind\":\"state\",\"sentAt\":"+System.currentTimeMillis()+",\"state\":"+state.toJson()+"}";
                    writeFrame(out,1,json.getBytes(StandardCharsets.UTF_8));
                    lastRevision=state.revision;
                    lastQueue=state.queueRevision;
                    lastSocial=state.socialRevision;
                    lastDevices=state.deviceRevision;
                    lastGuestControls=state.guestControls;
                    lastParticipants=state.participantsJson;
                    lastPush=now;
                }
                // Client text ping gets an immediate ping/pong RTT sample.
                // Socket.available() can be 0 even after EOF; scheduled writes
                // notice disconnects without a permanent blocking read.
                if(in.available()>0){
                    Frame frame=readFrame(in);
                    if(frame==null)break;
                    if(frame.opcode==8){
                        // Proper RFC6455 close handshake instead of leaving the
                        // browser waiting for a TCP timeout.
                        writeFrame(out,8,frame.body);
                        break;
                    }
                    if(frame.opcode==9)writeFrame(out,10,frame.body); // RFC ping
                    if(frame.opcode==1){
                        String message=new String(frame.body,StandardCharsets.UTF_8);
                        if(message.matches("ping:[0-9]{1,15}"))
                            writeFrame(out,1,("pong:"+message.substring(5)).getBytes(StandardCharsets.US_ASCII));
                    }
                }
                try{Thread.sleep(65);}catch(InterruptedException stopped){
                    Thread.currentThread().interrupt();break;
                }
            }
        }catch(java.security.NoSuchAlgorithmException impossible){
            throw new IOException("WebSocket handshake failed",impossible);
        }finally{slots.release();}
    }
    private static void reject(OutputStream out,int code,String reason)throws IOException{
        byte[] data=reason.getBytes(StandardCharsets.UTF_8);
        out.write(("HTTP/1.1 "+code+" Service Unavailable\r\n"+
            "Content-Type: text/plain; charset=utf-8\r\nConnection: close\r\n"+
            "Content-Length: "+data.length+"\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
        out.write(data);
    }
    private static void writeFrame(OutputStream out,int opcode,byte[] data)throws IOException{
        if(data.length>65535)throw new IOException("Frame grande");
        synchronized(out){
            out.write(0x80|opcode);
            if(data.length<=125)out.write(data.length);
            else{out.write(126);out.write((data.length>>>8)&255);out.write(data.length&255);}
            out.write(data);
            out.flush();
        }
    }
    private static final class Frame {
        final int opcode;final byte[] body;
        Frame(int opcode,byte[] body){this.opcode=opcode;this.body=body;}
    }
    private static Frame readFrame(InputStream in)throws IOException {
        int b0=in.read(),b1=in.read();
        if(b0<0||b1<0)return null;
        if((b0&0x70)!=0||(b0&0x80)==0||(b1&0x80)==0)
            throw new IOException("WebSocket masked frame required");
        int length=b1&0x7f;
        if(length==126){
            int high=in.read(),low=in.read();
            if(high<0||low<0)throw new EOFException();
            length=(high<<8)|low;
        }else if(length==127)throw new IOException("Frame demasiado grande");
        if(length>256)throw new IOException("Frame demasiado grande");
        // DataInputStream.readFully is available on API 26; readNBytes is not
        // available on Android until API 33. Preserve exact reads and EOF.
        DataInputStream data=new DataInputStream(in);
        byte[] mask=new byte[4];
        data.readFully(mask);
        byte[] body=new byte[length];
        data.readFully(body);
        for(int i=0;i<length;i++)body[i]^=mask[i%4];
        return new Frame(b0&15,body);
    }
}
