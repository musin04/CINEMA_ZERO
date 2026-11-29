package es.cinemazero;

import es.cinemazero.core.HlsRelay;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.Proxy;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.List;
import java.util.concurrent.TimeUnit;
import okhttp3.Dns;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/** Only public HTTPS media. Do not resolve once to validate and again to connect.
 * OkHttp consumes the checked address list directly, retaining hostname TLS/SNI. */
final class CinemaRelayTransport {
    private CinemaRelayTransport(){}
    private static List<InetAddress> checkedDns(String host)throws UnknownHostException{
        try{return HlsRelay.checkedPublicAddresses(Dns.SYSTEM.lookup(host));}
        catch(IOException denied){
            UnknownHostException failure=new UnknownHostException("Destino multimedia no autorizado");
            failure.initCause(denied);throw failure;
        }
    }
    private static final OkHttpClient CLIENT=new OkHttpClient.Builder()
        .dns(CinemaRelayTransport::checkedDns)
        .proxy(Proxy.NO_PROXY)
        .followRedirects(false).followSslRedirects(false)
        .connectTimeout(10,TimeUnit.SECONDS).readTimeout(20,TimeUnit.SECONDS)
        .build();
    static HlsRelay.RelayResponse open(URI uri,String method,String range)throws IOException{
        return HlsRelay.fetch(uri,method,range,CinemaRelayTransport::singleHop);
    }
    private static HlsRelay.RelayResponse singleHop(URI uri,String method,String range)throws IOException{
        Request.Builder request=new Request.Builder().url(uri.toString()).method(method,null)
            .header("Accept-Encoding","identity").header("User-Agent","CinemaZero/0.3");
        if(range!=null&&range.startsWith("bytes=")&&range.length()<160)request.header("Range",range);
        Request ready=request.build();
        // Clients may skip DNS callbacks for literal IPs. Check the canonical
        // literal before any socket is opened, including IPv6 forms.
        String host=ready.url().host();
        if(host.indexOf(':')>=0||host.matches("[0-9.]+"))checkedDns(host);
        Response response=CLIENT.newCall(ready).execute();
        if(response.priorResponse()!=null||!response.request().url().equals(ready.url())){
            response.close();throw new IOException("Redirección automática no permitida");
        }
        return new HlsRelay.RelayResponse(){
            public int getResponseCode(){return response.code();}
            // Automatic redirects are disabled; the original URI is used for
            // relative HLS/DASH references, preserving signed query encoding.
            public URI uri(){return uri;}
            public String getHeaderField(String name){return response.header(name);}
            public InputStream getInputStream()throws IOException{
                if(response.body()==null)throw new IOException("Respuesta multimedia vacía");
                return response.body().byteStream();
            }
            public void close(){response.close();}
        };
    }
}
