package es.cinemazero.core;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** HTTP framing, bounded input, form parsing and origin checks. */
final class RoomHttpProtocol {
    private RoomHttpProtocol(){}
    /** Commit exactly one HTTP response; a failure afterwards only closes its socket. */
    static final class ResponseOutput extends FilterOutputStream {
        boolean committed;
        ResponseOutput(OutputStream out){super(out);}
        @Override public void write(int value)throws IOException{committed=true;out.write(value);}
        @Override public void write(byte[] data,int offset,int length)throws IOException{
            if(length>0)committed=true;
            out.write(data,offset,length);
        }
    }

    static boolean validLiveId(String id){
        return id!=null&&id.matches("[a-zA-Z0-9_-]{16,64}");
    }
    static String decodeLive(String base64,int maxBytes){
        if(base64==null)throw new IllegalArgumentException("Datos ausentes");
        byte[] bytes;
        try{bytes=Base64.getDecoder().decode(base64);}
        catch(IllegalArgumentException bad){throw new IllegalArgumentException("Base64 inválido");}
        if(bytes.length==0||bytes.length>maxBytes)throw new IllegalArgumentException("Datos excesivos");
        return new String(bytes,StandardCharsets.UTF_8);
    }
    static boolean sameOriginControl(Map<String,String> headers){
        if(!"1".equals(headers.get("x-cinema-control")))return false;
        String origin=headers.get("origin");
        return origin==null||originMatches(origin,headers.get("host"));
    }
    static Map<String,String> readFormBody(InputStream in,Map<String,String> headers,int max)
            throws IOException {
        int length;
        try{length=Integer.parseInt(headers.getOrDefault("content-length","-1"));}
        catch(NumberFormatException invalid){return null;}
        if(length<=0||length>max)return null;
        byte[] data=new byte[length];
        int got=0;
        while(got<length){
            int count=in.read(data,got,length-got);
            if(count<0)throw new EOFException("Formulario incompleto");
            got+=count;
        }
        return parseForm(new String(data,StandardCharsets.UTF_8));
    }

    static void respondText(OutputStream out, int code, String status, String message) throws IOException {
        respondBytes(out, code, status, "text/plain; charset=utf-8", message.getBytes(StandardCharsets.UTF_8), false);
    }
    static void respondBytes(OutputStream out, int code, String status, String contentType, byte[] data, boolean headOnly) throws IOException {
        head(out, code, status, contentType, (long)data.length, Collections.emptyMap());
        if (!headOnly) out.write(data);
    }
    static void head(OutputStream out, int status, String reason, String type, long size, Map<String,String> extra) throws IOException {
        if(out instanceof ResponseOutput&&((ResponseOutput)out).committed)
            throw new IOException("Respuesta HTTP ya iniciada");
        StringBuilder b = new StringBuilder();
        b.append("HTTP/1.1 ").append(status).append(' ').append(reason).append("\r\n")
         .append("Content-Type: ").append(type.replace("\r", "").replace("\n", "")).append("\r\n")
         .append("Connection: close\r\nCache-Control: no-store\r\n")
         .append("Referrer-Policy: strict-origin-when-cross-origin\r\n")
         .append("X-Content-Type-Options: nosniff\r\nX-Frame-Options: DENY\r\n")
         .append("Content-Security-Policy: default-src 'none'; connect-src 'self' ws:; media-src 'self' blob:; img-src 'self' data:; style-src 'unsafe-inline'; script-src 'self' 'unsafe-inline' https://www.youtube.com; frame-src https://www.youtube.com https://www.youtube-nocookie.com; base-uri 'none'; frame-ancestors 'none'\r\n")
         .append("Permissions-Policy: camera=(), microphone=(), geolocation=()\r\n");
        for (Map.Entry<String, String> item : extra.entrySet())
            b.append(item.getKey()).append(": ").append(item.getValue().replace("\r", "").replace("\n", "")).append("\r\n");
        if (size >= 0) b.append("Content-Length: ").append(size).append("\r\n");
        else b.append("Transfer-Encoding: chunked\r\n");
        b.append("\r\n");
        out.write(b.toString().getBytes(StandardCharsets.US_ASCII));
    }
    static boolean matchesRequestedSource(String rawPath,long id,long epoch){
        int index=rawPath.indexOf('?');
        if(index<0)return true; // Backward-compatible with previous room clients.
        Map<String,String> args=parseForm(rawPath.substring(index+1));
        if(args==null)return false;
        String expected=args.get("source"),generation=args.get("epoch");
        return (expected==null||expected.equals(Long.toString(id))||("initial".equals(expected)&&epoch==1))&&
            (generation==null||generation.equals(Long.toString(epoch)));
    }
    static boolean originMatches(String origin, String host) {
        try {
            URI uri = URI.create(origin);
            return host != null && ("http".equalsIgnoreCase(uri.getScheme()))
                && host.equalsIgnoreCase(uri.getRawAuthority());
        } catch (RuntimeException e) { return false; }
    }
    /** Absolute request read deadline: trickled bytes cannot reset the budget. */
    static final class RequestInput extends FilterInputStream {
        private final Socket socket;
        private final long started=System.nanoTime();
        private boolean http=true;
        private long budgetNanos=15_000_000_000L;
        RequestInput(Socket socket)throws IOException{super(socket.getInputStream());this.socket=socket;}
        void finishHttp(){http=false;}
        // Error replies must not hold a worker waiting for a rejected upload.
        void limitDrain(){budgetNanos=Math.min(budgetNanos,System.nanoTime()-started+1_000_000_000L);}
        private void beforeRead()throws IOException{
            if(!http)return;
            long remaining=budgetNanos-(System.nanoTime()-started);
            if(remaining<=0)throw new SocketTimeoutException("Tiempo de petición agotado");
            socket.setSoTimeout((int)Math.max(1,(remaining+999_999L)/1_000_000L));
        }
        @Override public int read()throws IOException{beforeRead();return in.read();}
        @Override public int read(byte[] b,int off,int len)throws IOException{beforeRead();return in.read(b,off,len);}
    }
    /** Track only a well-framed, small POST body; never drain an unbounded upload. */
    static final class RequestBodyInput extends FilterInputStream {
        private static final int MAX_DRAIN_BYTES=18000; // largest accepted LIVE form
        private int remaining;
        private RequestBodyInput(InputStream input,int length){super(input);remaining=length;}
        static RequestBodyInput forPost(InputStream input,Map<String,String> headers){
            String value=headers.get("content-length");
            if(value==null||!value.matches("[0-9]+"))return null;
            try{
                int length=Integer.parseInt(value);
                return length>0&&length<=MAX_DRAIN_BYTES?new RequestBodyInput(input,length):null;
            }catch(NumberFormatException invalid){return null;}
        }
        boolean pending(){return remaining>0;}
        @Override public int read()throws IOException{
            if(remaining==0)return -1;
            int value=in.read();
            if(value>=0)remaining--;
            return value;
        }
        @Override public int read(byte[] b,int off,int len)throws IOException{
            if(len==0)return 0;
            if(remaining==0)return -1;
            int count=in.read(b,off,Math.min(len,remaining));
            if(count>0)remaining-=count;
            return count;
        }
        void discard()throws IOException{
            byte[] buffer=new byte[512];
            while(pending()&&read(buffer,0,buffer.length)>0){}
        }
    }
    static String readLine(InputStream in, int limit) throws IOException {
        ByteArrayOutputStream b = new ByteArrayOutputStream(128);
        for (int i = 0; i < limit; i++) {
            int c = in.read();
            if (c == -1) return null; // Never interpret an unterminated line as a complete request.
            if (c == '\n') {
                byte[] data = b.toByteArray();
                int size = data.length;
                if (size > 0 && data[size - 1] == '\r') size--;
                return new String(data, 0, size, StandardCharsets.UTF_8);
            }
            b.write(c);
        }
        throw new IOException("Cabecera demasiado larga");
    }
    static Map<String, String> parseForm(String body) {
        Map<String, String> result = new HashMap<>();
        if(body.isEmpty())return result;
        for (String part : body.split("&",-1)) {
            String[] kv = part.split("=", 2);
            try {
                String key=URLDecoder.decode(kv[0],"UTF-8");
                String value=kv.length==2?URLDecoder.decode(kv[1],"UTF-8"):"";
                if(key.isEmpty()||result.size()>=32||result.putIfAbsent(key,value)!=null)return null;
            } catch (IllegalArgumentException malformed) { return null; }
            catch (UnsupportedEncodingException e) { throw new IllegalStateException(e); }
        }
        return result;
    }
    static String escapeHtml(String x) {
        return x.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
            .replace("\"", "&quot;").replace("'", "&#39;");
    }
}
