package es.cinemazero.core;

import java.net.URI;
import java.net.URL;
import java.net.Proxy;
import java.net.HttpURLConnection;
import java.io.IOException;

/** Guard credential-bearing connections independently of the media playback policy. */
public final class TransportPolicy {
    private TransportPolicy(){}
    private static URI parse(String value)throws IOException{
        try{
            URI uri=new URI(value);
            if(uri.getHost()==null||uri.getRawUserInfo()!=null||uri.getRawFragment()!=null)
                throw new IOException("Destino no autorizado");
            return uri;
        }catch(java.net.URISyntaxException|NullPointerException bad){throw new IOException("Destino no autorizado",bad);}
    }
    public static URL requireHttps(String value)throws IOException{
        URI uri=parse(value);
        if(!"https".equalsIgnoreCase(uri.getScheme())||(uri.getPort()!=-1&&uri.getPort()!=443))
            throw new IOException("HTTPS obligatorio");
        return uri.toURL();
    }
    public static URL requireLan(String value,boolean owner)throws IOException{
        URI uri=parse(value);
        boolean allowed=owner?"127.0.0.1".equals(uri.getHost()):TvRoomLink.privateIpv4(uri.getHost());
        if(!"http".equalsIgnoreCase(uri.getScheme())||uri.getPort()!=8765||!allowed)
            throw new IOException("Destino LAN no autorizado");
        return uri.toURL();
    }
    /** Only private/link-local peers or loopback may access the plaintext LAN listener.
     * This is a network boundary, not encryption or a substitute for room authentication. */
    public static boolean allowLanPeer(java.net.InetAddress address){
        if(address==null||address.isAnyLocalAddress()||address.isMulticastAddress())return false;
        if(address.isLoopbackAddress()||address.isLinkLocalAddress())return true;
        byte[] bytes=address.getAddress();
        return bytes.length==4&&address.isSiteLocalAddress()||
            bytes.length==16&&(bytes[0]&254)==252;
    }
    public static HttpURLConnection openLan(String value,boolean owner)throws IOException{
        // A system HTTP proxy must never receive local room cookies, PINs or owner secrets.
        HttpURLConnection conn=(HttpURLConnection)requireLan(value,owner).openConnection(Proxy.NO_PROXY);
        conn.setInstanceFollowRedirects(false);
        return conn;
    }
}
