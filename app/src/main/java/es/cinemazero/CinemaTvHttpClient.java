package es.cinemazero;

import es.cinemazero.core.TvRoomLink;
import es.cinemazero.core.TransportPolicy;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Guest transport: bounded responses, no redirects and unconditional connection cleanup. */
final class CinemaTvHttpClient {
    private CinemaTvHttpClient(){}
    static String read(HttpURLConnection connection,int max)throws IOException{
        try(InputStream input=connection.getInputStream();ByteArrayOutputStream output=new ByteArrayOutputStream()){
            byte[] data=new byte[4096];int n;
            while((n=input.read(data))!=-1){
                if(output.size()+n>max)throw new IOException("Respuesta demasiado larga");
                output.write(data,0,n);
            }
            return output.toString(StandardCharsets.UTF_8.name());
        }
    }
    static HttpURLConnection request(String url,String cookie)throws IOException{
        HttpURLConnection c=TransportPolicy.openLan(url,false);
        c.setConnectTimeout(2500);c.setReadTimeout(3500);
        c.setUseCaches(false);c.setInstanceFollowRedirects(false);
        if(cookie!=null)c.setRequestProperty("Cookie",cookie);
        return c;
    }
    static String form(Map<String,String> data)throws IOException{
        StringBuilder b=new StringBuilder();
        for(Map.Entry<String,String> field:data.entrySet()){
            if(b.length()>0)b.append('&');
            b.append(URLEncoder.encode(field.getKey(),"UTF-8"));
            b.append('=').append(URLEncoder.encode(field.getValue(),"UTF-8"));
        }
        return b.toString();
    }
    static String post(String url,String cookie,Map<String,String> fields)throws IOException{
        String body=form(fields);
        HttpURLConnection c=request(url,cookie);c.setRequestMethod("POST");
        c.setDoOutput(true);c.setRequestProperty("X-Cinema-Control","1");
        c.setRequestProperty("Content-Type","application/x-www-form-urlencoded");
        byte[] bytes=body.getBytes(StandardCharsets.UTF_8);
        c.setFixedLengthStreamingMode(bytes.length);
        try{
            try(OutputStream output=c.getOutputStream()){output.write(bytes);}
            if(c.getResponseCode()!=200)throw new IOException("HTTP "+c.getResponseCode());
            return read(c,65536);
        }finally{c.disconnect();}
    }
    static final class JoinResult{
        final String cookie;final JSONObject state;
        JoinResult(String c,JSONObject state){cookie=c;this.state=state;}
    }
    static final class SessionExpired extends IOException {
        SessionExpired(){super("Sesión caducada. Vuelve a entrar con el PIN de la sala.");}
    }
    static JoinResult join(TvRoomLink.Endpoint target,String pin)throws Exception{
        String body=form(Collections.singletonMap("code",pin));
        HttpURLConnection conn=request(target.joinUrl(),null);
        String safe;
        try{
            conn.setRequestMethod("POST");conn.setDoOutput(true);
            conn.setRequestProperty("X-Cinema-Control","1");
            conn.setRequestProperty("Content-Type","application/x-www-form-urlencoded");
            byte[] bytes=body.getBytes(StandardCharsets.UTF_8);
            conn.setFixedLengthStreamingMode(bytes.length);
            try(OutputStream output=conn.getOutputStream()){output.write(bytes);}
            int code=conn.getResponseCode();
            if(code!=200)throw new IOException(code==403?"PIN incorrecto o demasiados intentos":"HTTP "+code);
            String set=conn.getHeaderField("Set-Cookie");
            safe=set==null?"":set.split(";",2)[0];
            if(!safe.matches("cz_session=[A-Za-z0-9_-]{16,256}"))throw new IOException("El servidor no devolvió sesión segura");
            read(conn,4096);
        }finally{conn.disconnect();}
        return new JoinResult(safe,state(target,safe));
    }
    static JSONObject state(TvRoomLink.Endpoint target,String cookie)throws Exception{
        HttpURLConnection connection=request(target.stateUrl(),cookie);
        try{
            int code=connection.getResponseCode();
            if(code==401)throw new SessionExpired();
            if(code!=200)throw new IOException("HTTP "+code);
            return new JSONObject(read(connection,65536));
        }finally{connection.disconnect();}
    }
    static Boolean live(TvRoomLink.Endpoint target,String cookie)throws Exception{
        HttpURLConnection connection=request(target.baseUrl()+"/api/live/"+target.token,cookie);
        try{
            if(connection.getResponseCode()!=200)return null;
            return new JSONObject(read(connection,4096)).optBoolean("active",false);
        }finally{connection.disconnect();}
    }
}
