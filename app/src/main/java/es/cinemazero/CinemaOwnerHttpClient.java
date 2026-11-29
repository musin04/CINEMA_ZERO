package es.cinemazero;

import es.cinemazero.core.TvRoomLink;
import es.cinemazero.core.OwnerControlRoute;
import es.cinemazero.core.TransportPolicy;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/** Authenticated owner-only HTTP transport. No Android views or Cast state. */
final class CinemaOwnerHttpClient {
    private volatile String cookie="";
    private long sessionEpoch;
    boolean hasSession(){return !cookie.isEmpty();}
    synchronized void clearSession(){cookie="";sessionEpoch++;}
    private synchronized long epoch(){return sessionEpoch;}
    private synchronized void installSession(String session,long epoch)throws IOException{
        if(epoch!=sessionEpoch)throw new IOException("Sesión sustituida durante la autenticación");
        cookie=session;
    }
    private synchronized void expireSession(long epoch){
        if(epoch==sessionEpoch)clearSession();
    }
    private HttpURLConnection connection(TvRoomLink.Endpoint endpoint,String ownerSecret,String path,boolean post)throws IOException{
        // This Android device is the room owner: use loopback while our own
        // server is alive. The Wi-Fi/hotspot IP may change between screens
        // without affecting playback, PIN cookies or local owner controls.
        // Do NOT modify the guest invitation or authentication headers.
        boolean local=ShareService.isRoomServing(endpoint.token);
        String base=OwnerControlRoute.baseUrl(endpoint.host,endpoint.port,local);
        HttpURLConnection c=TransportPolicy.openLan(base+path+"/"+endpoint.token,true);
        c.setConnectTimeout(2500);c.setReadTimeout(3500);c.setInstanceFollowRedirects(false);
        c.setUseCaches(false);
        if(!cookie.isEmpty())c.setRequestProperty("Cookie",cookie);
        if(post){
            c.setRequestMethod("POST");c.setDoOutput(true);
            c.setRequestProperty("X-Cinema-Control","1");
            c.setRequestProperty("X-Cinema-Owner",ownerSecret);
            c.setRequestProperty("Content-Type","application/x-www-form-urlencoded");
        }
        return c;
    }
    private static String form(Map<String,String> data)throws IOException{
        StringBuilder out=new StringBuilder();
        for(Map.Entry<String,String> entry:data.entrySet()){
            if(out.length()>0)out.append('&');
            out.append(URLEncoder.encode(entry.getKey(),"UTF-8")).append('=')
               .append(URLEncoder.encode(entry.getValue(),"UTF-8"));
        }
        return out.toString();
    }
    JSONObject post(TvRoomLink.Endpoint endpoint,String ownerSecret,String path,Map<String,String> args)throws Exception{
        HttpURLConnection c=connection(endpoint,ownerSecret,path,true);
        byte[] body=form(args).getBytes(StandardCharsets.UTF_8);
        c.setFixedLengthStreamingMode(body.length);
        try{
            try(OutputStream out=c.getOutputStream()){out.write(body);}
            int response=c.getResponseCode();
            if(response!=200)throw new IOException("Control rechazado: HTTP "+response);
            return new JSONObject(read(c,65536));
        }finally{c.disconnect();}
    }
    private static String read(HttpURLConnection c,int limit)throws IOException{
        try(InputStream in=c.getInputStream()){
            byte[] block=new byte[2048];
            java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();
            for(int n;(n=in.read(block))!=-1;){
                if(out.size()+n>limit)throw new IOException("Respuesta excesiva");
                out.write(block,0,n);
            }
            return out.toString("UTF-8");
        }
    }
    void join(TvRoomLink.Endpoint endpoint,String ownerSecret)throws Exception{
        long epoch=epoch();
        HttpURLConnection c=connection(endpoint,ownerSecret,"/api/join",true);
        byte[] bytes=form(java.util.Collections.singletonMap("code",endpoint.pin))
            .getBytes(StandardCharsets.UTF_8);
        c.setFixedLengthStreamingMode(bytes.length);
        try{
            try(OutputStream out=c.getOutputStream()){out.write(bytes);}
            if(c.getResponseCode()!=200)throw new IOException("No autorizado: comprueba tu sala");
            String header=c.getHeaderField("Set-Cookie");
            String session=header==null?"":header.split(";",2)[0];
            if(!session.matches("cz_session=[A-Za-z0-9_-]{16,256}"))
                throw new IOException("Sesión de sala inválida");
            JSONObject response=new JSONObject(read(c,2048));
            if(!response.optBoolean("owner",false))
                throw new IOException("La sesión no tiene permisos de anfitrión");
            installSession(session,epoch);
        }finally{c.disconnect();}
    }
    JSONObject state(TvRoomLink.Endpoint endpoint,String ownerSecret)throws Exception{
        long epoch=epoch();
        HttpURLConnection c=connection(endpoint,ownerSecret,"/api/state",false);
        try{
            int code=c.getResponseCode();
            if(code==401){
                // Rejoin on the next poll instead of recursively retrying forever.
                expireSession(epoch);
                throw new IOException("Sesión caducada: reconectando de forma segura");
            }
            if(code!=200)throw new IOException("Estado HTTP "+code);
            return new JSONObject(read(c,65536));
        }finally{c.disconnect();}
    }
}
