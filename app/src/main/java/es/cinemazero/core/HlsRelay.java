package es.cinemazero.core;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * HTTPS-only HLS proxy. Links in playlists are session-signed, so guests cannot
 * turn the relay into an arbitrary network proxy. Not a DRM decrypter.
 */
public final class HlsRelay {
    private static final int MAX_URL = 4096;
    private static final int MAX_PLAYLIST = 2 * 1024 * 1024;
    private static final Pattern URI_ATTRIBUTE =
        Pattern.compile("URI=\\\"([^\\\"]+)\\\"");
    private static final Pattern KEY_METHOD =
        Pattern.compile("(?:^|,)METHOD=([^,]+)");
    private final String token, signingKey;
    private static String generateSecret(){
        byte[] secret=new byte[32];new java.security.SecureRandom().nextBytes(secret);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(secret);
    }
    public HlsRelay(String token){this(token,generateSecret());}
    public HlsRelay(String token,String secret){
        this.token=java.util.Objects.requireNonNull(token);
        if(secret==null||secret.length()<32)throw new IllegalArgumentException("Clave de segmentos inválida");
        this.signingKey=secret;
    }

    public static boolean isPlaylist(String url) {
        try {
            String path = new URI(url).getPath();
            return path != null && path.toLowerCase(Locale.ROOT).endsWith(".m3u8");
        } catch (URISyntaxException e) { return false; }
    }

    public static URI validateUri(String value) throws IOException {
        try {
            if (value == null || value.length() > MAX_URL) throw new IOException("URL excesiva");
            URI uri = new URI(value).normalize();
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null ||
                uri.getRawUserInfo() != null || uri.getPort() < -1 ||
                obviousPrivateHost(uri.getHost())) {
                throw new IOException("Solo se permiten destinos HTTPS publicos");
            }
            // Preserve percent-encoded HLS signatures and query values byte for byte.
            return uri.getRawFragment() == null ? uri :
                new URI(uri.toString().substring(0, uri.toString().lastIndexOf('#')));
        } catch (URISyntaxException | IllegalArgumentException e) {
            throw new IOException("URL HTTPS invalida", e);
        }
    }

    private static boolean obviousPrivateHost(String host){
        if(host==null)return true;
        String lower=host.toLowerCase(Locale.ROOT);
        if(lower.equals("localhost")||lower.endsWith(".localhost")||
            lower.endsWith(".local")||lower.endsWith(".internal")||
            lower.endsWith(".test"))return true;
        if(!lower.matches("(?:[0-9]{1,3}\\.){3}[0-9]{1,3}"))return false;
        String[] octets=lower.split("\\.");
        int a,b,c;
        try{a=Integer.parseInt(octets[0]);b=Integer.parseInt(octets[1]);c=Integer.parseInt(octets[2]);}
        catch(NumberFormatException invalid){return true;}
        return a==0||a==10||a==127||a>=224||
            (a==100&&b>=64&&b<=127)||(a==169&&b==254)||
            (a==172&&b>=16&&b<=31)||(a==192&&(b==168||b==0))||
            (a==198&&(b==18||b==19||b==51))||(a==203&&b==0&&c==113);
    }

    public static void rejectPrivateNetwork(URI uri) throws IOException {
        String host = uri.getHost();
        if (host == null || host.equalsIgnoreCase("localhost") || host.endsWith(".local")) {
            throw new IOException("Destino local no permitido");
        }
        InetAddress[] addresses = InetAddress.getAllByName(host);
        if (addresses.length == 0) throw new IOException("Host sin DNS");
        for (InetAddress ip : addresses) {
            byte[] b = ip.getAddress();
            if (ip.isAnyLocalAddress() || ip.isLoopbackAddress() ||
                ip.isLinkLocalAddress() || ip.isSiteLocalAddress() ||
                ip.isMulticastAddress()) throw new IOException("IP privada no permitida");
            if (b.length == 4) {
                int a=b[0]&255, c=b[1]&255, d=b[2]&255;
                if (a==0 || a==10 || a==127 || a>=224 ||
                    (a==100 && c>=64 && c<=127) ||
                    (a==169 && c==254) ||
                    (a==172 && c>=16 && c<=31) ||
                    (a==192 && (c==168 || (c==0 && d==0))) ||
                    (a==198 && (c==18 || c==19)) ||
                    (a==192 && c==0 && d==2) ||
                    (a==198 && c==51 && d==100) ||
                    (a==203 && c==0 && d==113)) {
                    throw new IOException("IP restringida no permitida");
                }
            } else if (b.length == 16) {
                int a=b[0]&255;
                if ((a&254)==252 || a==0 || (a==32 && (b[1]&255)==1 && b[2]==13 && (b[3]&255)==184))
                    throw new IOException("IPv6 restringida no permitida");
            }
        }
    }

    public static HttpURLConnection open(URI start, String method, String range) throws IOException {
        return open(start,method,range,HlsRelay::rejectPrivateNetwork,
            target->(HttpURLConnection)target.toURL().openConnection());
    }
    @FunctionalInterface private interface NetworkCheck{void check(URI target)throws IOException;}
    @FunctionalInterface private interface ConnectionFactory{HttpURLConnection open(URI target)throws IOException;}
    private static HttpURLConnection open(URI start,String method,String range,
                                          NetworkCheck check,ConnectionFactory factory)throws IOException{
        URI target=start;
        for (int hop=0; hop<4; hop++) {
            target=validateUri(target.toString());
            check.check(target);
            HttpURLConnection conn=factory.open(target);
            boolean handedOff=false;
            try{
                int code=prepareConnection(conn,method,range);
                if (code==301 || code==302 || code==303 || code==307 || code==308) {
                    String location=conn.getHeaderField("Location");
                    if (location==null) throw new IOException("Redireccion sin Location");
                    target=validateUri(target.resolve(location).toString());
                    continue;
                }
                handedOff=true;
                return conn;
            }finally{
                if(!handedOff)conn.disconnect();
            }
        }
        throw new IOException("Demasiadas redirecciones HTTPS");
    }

    private static int prepareConnection(HttpURLConnection conn,String method,String range)throws IOException{
        conn.setInstanceFollowRedirects(false);
        conn.setRequestMethod(method);
        conn.setConnectTimeout(10000);
        conn.setReadTimeout(20000);
        conn.setRequestProperty("Accept-Encoding", "identity");
        conn.setRequestProperty("User-Agent", "CinemaZero/0.3");
        if(range!=null&&range.startsWith("bytes=")&&range.length()<160)
            conn.setRequestProperty("Range",range);
        return conn.getResponseCode();
    }

    public String itemPath(URI uri) throws IOException {
        URI safe=validateUri(uri.toString());
        String encoded=Base64.getUrlEncoder().withoutPadding().encodeToString(
                safe.toString().getBytes(StandardCharsets.UTF_8));
        if (encoded.length()>6000) throw new IOException("URL de segmento excesiva");
        return "/hls/"+token+"/item/"+encoded+"."+sign(encoded);
    }

    public URI parseItem(String value) throws IOException {
        int dot=value.lastIndexOf('.');
        if (dot<1 || dot==value.length()-1) throw new IOException("Firma incompleta");
        String encoded=value.substring(0,dot), signature=value.substring(dot+1);
        String correct=sign(encoded);
        if (!MessageDigest.isEqual(signature.getBytes(StandardCharsets.US_ASCII),
                    correct.getBytes(StandardCharsets.US_ASCII))) {
            throw new IOException("Firma HLS incorrecta");
        }
        try {
            String decoded=new String(Base64.getUrlDecoder().decode(encoded),StandardCharsets.UTF_8);
            return validateUri(decoded);
        } catch (IllegalArgumentException e) { throw new IOException("Segmento mal formado", e); }
    }

    private String sign(String encoded) throws IOException {
        try {
            Mac hmac=Mac.getInstance("HmacSHA256");
            hmac.init(new SecretKeySpec(signingKey.getBytes(StandardCharsets.US_ASCII),"HmacSHA256"));
            byte[] digest=hmac.doFinal(encoded.getBytes(StandardCharsets.US_ASCII));
            StringBuilder hex=new StringBuilder();
            for(int i=0;i<16;i++) hex.append(String.format(Locale.ROOT,"%02x",digest[i]&255));
            return hex.toString();
        } catch (GeneralSecurityException e) { throw new IOException("HMAC no disponible",e); }
    }

    public String rewritePlaylist(String source, URI base) throws IOException {
        if (source==null || source.length()>MAX_PLAYLIST) throw new IOException("Playlist demasiado grande");
        String[] lines=source.replace("\r\n","\n").split("\n",-1);
        if (lines.length==0 || !lines[0].trim().equals("#EXTM3U")) {
            throw new IOException("La respuesta no es una playlist HLS");
        }
        StringBuilder result=new StringBuilder(source.length()+512);
        for (String line : lines) {
            String trimmed=line.trim();
            if (trimmed.startsWith("#EXT-X-KEY:") || trimmed.startsWith("#EXT-X-SESSION-KEY:")) {
                Matcher method=KEY_METHOD.matcher(trimmed.substring(trimmed.indexOf(':')+1));
                if (!method.find() || !"NONE".equalsIgnoreCase(method.group(1).trim())) {
                    throw new IOException("HLS cifrado/DRM no soportado");
                }
            }
            if (!trimmed.isEmpty() && !trimmed.startsWith("#")) {
                result.append(itemPath(validateUri(base.resolve(trimmed).toString())));
            } else if (trimmed.startsWith("#") && trimmed.contains("URI=\"")) {
                Matcher m=URI_ATTRIBUTE.matcher(line);
                StringBuffer rewritten=new StringBuffer();
                while (m.find()) {
                    String rel=m.group(1);
                    String link=itemPath(validateUri(base.resolve(rel).toString()));
                    m.appendReplacement(rewritten,Matcher.quoteReplacement("URI=\""+link+"\""));
                }
                m.appendTail(rewritten);result.append(rewritten);
            } else result.append(line);
            result.append('\n');
        }
        return result.toString();
    }

    public static byte[] readPlaylist(InputStream input) throws IOException {
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        byte[] buf=new byte[16384];int n;
        while ((n=input.read(buf))!=-1) {
            if(out.size()+n>MAX_PLAYLIST)throw new IOException("Playlist demasiado grande");
            out.write(buf,0,n);
        }
        return out.toByteArray();
    }
}
