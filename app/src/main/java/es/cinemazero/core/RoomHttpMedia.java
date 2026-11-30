package es.cinemazero.core;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static es.cinemazero.core.RoomHttpProtocol.*;

/** Media transport only: no room authorization, route dispatch or socket lifecycle. */
final class RoomHttpMedia {
    private final String token,relaySigningSecret;
    private final HlsRelay.RelayTransport transport;
    RoomHttpMedia(String token,String relaySigningSecret,HlsRelay.RelayTransport transport){
        this.token=token;this.relaySigningSecret=relaySigningSecret;this.transport=Objects.requireNonNull(transport);
    }
    private static Map<String,String> castCors(){
        Map<String,String> extra=new LinkedHashMap<>();
        extra.put("Access-Control-Allow-Origin","*");
        extra.put("Access-Control-Allow-Private-Network","true");
        extra.put("Access-Control-Expose-Headers","Content-Range, Accept-Ranges");
        return extra;
    }
    private static Map<String,String> rangeHeaders(boolean forCast){
        Map<String,String> headers=forCast?castCors():new LinkedHashMap<>();
        headers.put("Accept-Ranges","bytes");
        return headers;
    }
    private static void rangeUnavailable(OutputStream out,String extent,boolean forCast)throws IOException{
        Map<String,String> headers=rangeHeaders(forCast);
        if(extent!=null&&extent.matches("(?i)bytes \\*/[0-9]{1,19}"))headers.put("Content-Range",extent);
        head(out,416,"Range Not Satisfiable","text/plain",0,headers);
    }
    void relayDashManifest(OutputStream out,URI source,boolean headOnly,long epoch)throws IOException{
        relayDashManifest(out,source,headOnly,epoch,null);
    }
    void relayDashManifest(OutputStream out,URI source,boolean headOnly,long epoch,
                                   String castItemBase)throws IOException{
        HlsRelay.RelayResponse remote=null;
        try{
            remote=transport.open(source,"GET",null);
            if(remote.getResponseCode()!=200){
                respondText(out,502,"Bad Gateway","Manifiesto DASH no disponible");return;
            }
            byte[] original;
            try(InputStream body=remote.getInputStream()){
                original=HlsRelay.readPlaylist(body); // 2 MiB strict limit
            }
            URI effective=HlsRelay.validateUri(remote.uri().toString());
            String rewritten;
            try{
                rewritten=new DashRelay(token,relaySigningSecret,epoch).rewrite(
                    new String(original,StandardCharsets.UTF_8),effective);
            }catch(IOException unsupported){
                respondText(out,415,"Unsupported Media Type",unsupported.getMessage());return;
            }
            if(castItemBase!=null)rewritten=rewritten.replace(
                "/dash/"+token+"/item/",castItemBase);
            byte[] payload=rewritten.getBytes(StandardCharsets.UTF_8);
            head(out,200,"OK","application/dash+xml; charset=utf-8",payload.length,
                castItemBase==null?Collections.emptyMap():castCors());
            if(!headOnly)out.write(payload);
        }finally{if(remote!=null)remote.close();}
    }

    // Bind browser URLs to the current source epoch, separately from Cast tickets.
    HlsRelay webHlsSigner(long epoch){
        return new HlsRelay(token,relaySigningSecret+":web:"+epoch);
    }
    void relayHlsItem(OutputStream out,String item,String range,boolean head,String castBase,long epoch)throws IOException{
        HlsRelay signer=castBase==null?webHlsSigner(epoch):new HlsRelay(token,relaySigningSecret+":"+epoch);
        URI target;
        try{target=signer.parseItem(item);}
        catch(IOException invalid){respondText(out,403,"Forbidden","Segmento HLS no autorizado");return;}
        relayHls(out,target,range,head,HlsRelay.isPlaylist(target.toString()),castBase,epoch);
    }
    void relayDashItem(OutputStream out,String item,String range,boolean head,boolean forCast,long epoch)throws IOException{
        URI target;
        try{target=new DashRelay(token,relaySigningSecret,epoch).parseItem(item);}
        catch(IOException invalid){respondText(out,403,"Forbidden","Segmento DASH no autorizado");return;}
        streamRemote(out,target.toString(),range,head,forCast);
    }
    void relayHls(OutputStream out,URI uri,String range,boolean headOnly,
                          boolean playlist,String castItemBase,long sourceEpoch)throws IOException{
        HlsRelay.RelayResponse remote = null;
        try {
            remote = transport.open(uri, headOnly ? "HEAD" : "GET", playlist ? null : range);
            int code = remote.getResponseCode();
            if(code==416&&!playlist){
                rangeUnavailable(out,remote.getHeaderField("Content-Range"),castItemBase!=null);return;
            }
            if (code != 200 && code != 206) {
                respondText(out, 502, "Bad Gateway", "Fuente HLS no disponible (HTTP " + code + ")");
                return;
            }
            // Some CDNs use generic MIME types. The extension is more reliable for HLS manifests.
            String mime = remote.getContentType();
            boolean manifest = playlist || (mime != null && (
                mime.toLowerCase(Locale.ROOT).contains("mpegurl") ||
                mime.toLowerCase(Locale.ROOT).contains("vnd.apple.mpegurl")));
            if (manifest) {
                if (headOnly) {
                    head(out, 200, "OK", "application/vnd.apple.mpegurl; charset=utf-8", -1L,
                         castItemBase==null?Collections.emptyMap():castCors());
                    return;
                }
                byte[] input;
                try (InputStream stream = remote.getInputStream()) {
                    input = HlsRelay.readPlaylist(stream);
                }
                String rewritten;
                try {
                    URI effective = HlsRelay.validateUri(remote.uri().toString());
                    // Preserve the source epoch captured before remote I/O, even
                    // if the queue changes while the manifest is downloading.
                    HlsRelay signer=castItemBase==null?webHlsSigner(sourceEpoch):
                        new HlsRelay(token,relaySigningSecret+":"+sourceEpoch);
                    rewritten=signer.rewritePlaylist(
                        new String(input,StandardCharsets.UTF_8),effective);
                } catch (IOException error) {
                    respondText(out, 415, "Unsupported Media Type", error.getMessage());
                    return;
                }
                if(castItemBase!=null)rewritten=rewritten.replace(
                    "/hls/"+token+"/item/",castItemBase);
                byte[] payload=rewritten.getBytes(StandardCharsets.UTF_8);
                head(out,200,"OK","application/vnd.apple.mpegurl; charset=utf-8",
                    payload.length,castItemBase==null?Collections.emptyMap():castCors());
                out.write(payload);
                return;
            }
            String path = uri.getPath().toLowerCase(Locale.ROOT);
            String type = path.endsWith(".ts") ? "video/mp2t" :
                (path.endsWith(".m4s") || path.endsWith(".mp4") || path.endsWith(".cmfv")) ?
                "video/mp4" : "application/octet-stream";
            Map<String, String> extra = castItemBase==null?new LinkedHashMap<>():castCors();
            extra.put("Accept-Ranges", remote.getHeaderField("Accept-Ranges") == null ? "bytes" :
                            remote.getHeaderField("Accept-Ranges"));
            String contentRange = remote.getHeaderField("Content-Range");
            if (contentRange != null && code == 206) extra.put("Content-Range", contentRange);
            long size = remote.getContentLengthLong();
            head(out, code, code == 206 ? "Partial Content" : "OK", type, size, extra);
            if (headOnly) return;
            try (InputStream stream = remote.getInputStream()) {
                transferRemote(out, stream, size);
            }
        } catch (IOException error) {
            // This response is only possible before headers were written.
            // IOException after response start will simply close the socket.
            if (remote == null) respondText(out, 502, "Bad Gateway", "No se pudo conectar con fuente HTTPS");
            else throw error;
        } finally {
            if (remote != null) remote.close();
        }
    }

    private static void transferRemote(OutputStream out, InputStream source, long size) throws IOException {
        byte[] data = new byte[64 * 1024];
        int got;
        if (size < 0) {
            while ((got = source.read(data)) != -1) {
                out.write(Integer.toHexString(got).getBytes(StandardCharsets.US_ASCII));
                out.write("\r\n".getBytes(StandardCharsets.US_ASCII));
                out.write(data, 0, got);
                out.write("\r\n".getBytes(StandardCharsets.US_ASCII));
            }
            out.write("0\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
        } else {
            long left = size;
            while (left > 0 && (got = source.read(data, 0, (int)Math.min(data.length, left))) != -1) {
                out.write(data, 0, got);
                left -= got;
            }
        }
    }

    void streamLocal(OutputStream out,File file,String range,boolean head) throws IOException {
        streamLocal(out,file,range,head,false);
    }
    void streamLocal(OutputStream out,File file,String range,boolean head,boolean forCast) throws IOException {
        long length = file.length();
        if (length <= 0) { respondText(out, 404, "Not Found", "Vídeo vacío"); return; }
        long first = 0, last = length - 1;
        boolean partial = range != null && range.startsWith("bytes=");
        if (partial) {
            try {
                String spec = range.substring(6).trim();
                if (spec.contains(",")) throw new IllegalArgumentException();
                String[] fields = spec.split("-", -1);
                if (fields.length != 2) throw new IllegalArgumentException();
                if (fields[0].isEmpty()) {
                    long suffix = Long.parseLong(fields[1]);
                    if (suffix <= 0) throw new IllegalArgumentException();
                    first = Math.max(0L, length - suffix);
                } else {
                    first = Long.parseLong(fields[0]);
                    if (!fields[1].isEmpty()) last = Math.min(last, Long.parseLong(fields[1]));
                }
                if (first < 0 || first >= length || first > last) throw new IllegalArgumentException();
            } catch (RuntimeException e) {
                rangeUnavailable(out,"bytes */"+length,forCast);
                return;
            }
        }
        Map<String,String> extra=rangeHeaders(forCast);
        if (partial) extra.put("Content-Range", "bytes " + first + "-" + last + "/" + length);
        // Keep the correct container MIME: Chrome can decode WebM only if the
        // video codecs and the Content-Type agree. MKV/TS remain host-preview only.
        String mediaType=FormatSupport.mime(FormatSupport.detect(file.getName()));
        head(out, partial ? 206 : 200, partial ? "Partial Content" : "OK", mediaType, last - first + 1, extra);
        if (head) return;
        try (RandomAccessFile raf = new RandomAccessFile(file, "r")) {
            raf.seek(first);
            long left = last - first + 1;
            byte[] block = new byte[64 * 1024];
            while (left > 0) {
                int count = raf.read(block, 0, (int)Math.min(block.length, left));
                if (count < 0) break;
                out.write(block, 0, count);
                left -= count;
            }
        }
    }

    void streamRemote(OutputStream out,String sourceUrl,String range,boolean headOnly) throws IOException {
        streamRemote(out,sourceUrl,range,headOnly,false);
    }
    void streamRemote(OutputStream out,String sourceUrl,String range,boolean headOnly,boolean forCast) throws IOException {
        HlsRelay.RelayResponse remote = null;
        try {
            URL url = new URL(sourceUrl);
            if (!"https".equalsIgnoreCase(url.getProtocol()) || url.getUserInfo() != null) {
                respondText(out, 400, "Bad Request", "El origen debe ser HTTPS"); return;
            }
            remote = transport.open(HlsRelay.validateUri(url.toString()), headOnly ? "HEAD" : "GET", range);
            int status = remote.getResponseCode();
            if(status==416){
                rangeUnavailable(out,remote.getHeaderField("Content-Range"),forCast);return;
            }
            if (status != 200 && status != 206) {
                respondText(out, 502, "Bad Gateway", "El origen no ofrece un MP4 directo reproducible (HTTP " + status + ")");
                return;
            }
            String type = remote.getContentType();
            if (type == null || type.trim().isEmpty()) type = "video/mp4";
            Map<String,String> extra=rangeHeaders(forCast);
            String contentRange = remote.getHeaderField("Content-Range");
            if (contentRange != null && status == 206) extra.put("Content-Range", contentRange);
            long size = remote.getContentLengthLong();
            head(out, status, status == 206 ? "Partial Content" : "OK", type, size, extra);
            if (!headOnly) {
                try (InputStream source = remote.getInputStream()) {
                    transferRemote(out,source,size);
                }
            }
        } finally {
            if (remote != null) remote.close();
        }
    }

}
