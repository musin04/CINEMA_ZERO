import es.cinemazero.core.SharedRoom;
import es.cinemazero.core.RoomHttpServer;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.regex.*;

/** End-to-end Cast capability: PIN guest forbidden, Range, CORS and revocation. */
public final class CastHttpTest {
    static int assertions=0;
    static void check(boolean ok,String msg){assertions++;if(!ok)throw new AssertionError(msg);}
    static class Reply {
        final int status;final String body,cookie;
        final byte[] bytes;
        final String cors,range;
        Reply(int status,byte[] bytes,String cookie,String cors,String range){
            this.status=status;this.bytes=bytes;this.body=new String(bytes,StandardCharsets.UTF_8);
            this.cookie=cookie;this.cors=cors;this.range=range;
        }
    }
    static Reply request(String base,String url,String method,String data,
                         String cookie,String owner,String range)throws Exception{
        HttpURLConnection c=(HttpURLConnection)new URL(base+url).openConnection();
        c.setConnectTimeout(3000);c.setReadTimeout(4000);c.setRequestMethod(method);
        c.setInstanceFollowRedirects(false);
        if(cookie!=null)c.setRequestProperty("Cookie",cookie);
        if(owner!=null)c.setRequestProperty("X-Cinema-Owner",owner);
        if(range!=null)c.setRequestProperty("Range",range);
        if("POST".equals(method)){
            byte[] b=data.getBytes(StandardCharsets.UTF_8);
            c.setRequestProperty("X-Cinema-Control","1");
            c.setRequestProperty("Content-Type","application/x-www-form-urlencoded");
            c.setFixedLengthStreamingMode(b.length);c.setDoOutput(true);
            try(OutputStream out=c.getOutputStream()){out.write(b);}
        }
        int status=c.getResponseCode();
        String setCookie=c.getHeaderField("Set-Cookie");
        String cors=c.getHeaderField("Access-Control-Allow-Origin");
        String contentRange=c.getHeaderField("Content-Range");
        InputStream input=status<400?c.getInputStream():c.getErrorStream();
        byte[] bytes=input==null?new byte[0]:input.readAllBytes();
        c.disconnect();
        return new Reply(status,bytes,setCookie==null?"":setCookie.split(";")[0],cors,contentRange);
    }
    static String value(String json,String field){
        Matcher m=Pattern.compile("\\\""+field+"\\\":\\\"([^\\\"]+)\\\"").matcher(json);
        check(m.find(),"JSON response includes "+field);
        return m.group(1);
    }
    public static void main(String[] args)throws Exception{
        Path file=Files.createTempFile("cinema-cast-", ".mp4");
        byte[] content=new byte[4096];
        for(int i=0;i<content.length;i++)content[i]=(byte)(i%211);
        Files.write(file,content);
        try {
            SharedRoom room=new SharedRoom("Video for Cast",file.toFile(),null);
            try(RoomHttpServer server=new RoomHttpServer(room,0,"<html></html>")){
                server.start();
                String base="http://127.0.0.1:"+server.port();
                String castApi="/api/cast/"+room.token;
                check(request(base,castApi,"POST","action=issue",null,null,null).status==401,
                    "anonymous cannot issue Cast ticket");
                Reply guest=request(base,"/api/join/"+room.token,"POST",
                    "code="+room.access.pin,null,null,null);
                check(guest.status==200,"guest joined normally");
                check(request(base,castApi,"POST","action=issue",
                    guest.cookie,null,null).status==403,"PIN guest cannot issue");
                Reply owner=request(base,"/api/join/"+room.token,"POST",
                    "code="+room.access.pin,null,room.access.ownerSecret,null);
                check(owner.status==200,"owner session accepted");
                check(request(base,castApi,"POST","action=bad",
                    owner.cookie,room.access.ownerSecret,null).status==400,
                    "unrecognized Cast action rejected");
                Reply issued=request(base,castApi,"POST","action=issue",
                    owner.cookie,room.access.ownerSecret,null);
                check(issued.status==200,"owner authorized to issue Cast ticket");
                String path=value(issued.body,"path");
                check(path.startsWith("/cast/"+room.token+"?ticket=")&&path.contains("&source=1"),
                    "media path source-bound and opaque");
                check(!issued.body.contains(room.access.ownerSecret)&&
                    !issued.body.contains(room.access.pin),"no PIN or owner key in Cast grant");
                Reply open=request(base,path,"GET",null,null,null,null);
                check(open.status==200,"external receiver can stream without a PIN cookie");
                check(open.cors!=null&&open.cors.equals("*"),"Cast media has CORS");
                check(java.util.Arrays.equals(open.bytes,content),"Cast GET returns exact video bytes");
                Reply partial=request(base,path,"GET",null,null,null,"bytes=128-255");
                check(partial.status==206,"Cast byte range supported");
                check("bytes 128-255/4096".equals(partial.range),"Cast Range metadata valid");
                check(java.util.Arrays.equals(partial.bytes,java.util.Arrays.copyOfRange(content,128,256)),
                    "Cast partial bytes correct");
                Reply head=request(base,path,"HEAD",null,null,null,"bytes=128-255");
                check(head.status==206&&head.bytes.length==0,"Cast HEAD has no body");
                Reply pastEnd=request(base,path,"GET",null,null,null,"bytes=4096-");
                check(pastEnd.status==416&&"bytes */4096".equals(pastEnd.range)&&"*".equals(pastEnd.cors),
                    "Cast can read the length after seeking past a local file");
                Reply preflight=request(base,path,"OPTIONS",null,null,null,null);
                check(preflight.status==204&&"*".equals(preflight.cors),
                    "Cast receiver CORS preflight allowed only with valid bearer");
                check(request(base,path.replaceFirst("ticket=[A-Za-z0-9_-]+","ticket=forged"),
                    "GET",null,null,null,null).status==403,
                    "Cast token cannot be forged");
                check(request(base,path.replace("&source=1","&source=9000"),
                    "GET",null,null,null,null).status==403,
                    "cast bearer cannot be replayed for another source id");
                check(request(base,castApi,"POST","action=revoke",
                    guest.cookie,null,null).status==403,
                    "guest cannot revoke host Cast stream");
                check(request(base,castApi,"POST","action=revoke",
                    owner.cookie,room.access.ownerSecret,null).status==200,
                    "owner can revoke Cast stream");
                check(request(base,path,"GET",null,null,null,null).status==403,
                    "revoked Cast media becomes inaccessible");
                Reply issued2=request(base,castApi,"POST","action=issue",
                    owner.cookie,room.access.ownerSecret,null);
                String nextPath=value(issued2.body,"path");
                room.queueCommand("add","https://cdn.example.com/next.mp4","Next",0);
                room.queueCommand("next",null,null,0);
                check(request(base,nextPath,"GET",null,null,null,null).status==403,
                    "source handoff invalidates old Cast stream");
                check(request(base,castApi,"POST","action=issue",
                    owner.cookie,room.access.ownerSecret,null).status==200,
                    "host can issue a new ticket for next compatible video");
            }
        }finally{Files.deleteIfExists(file);}
        System.out.println("PASS CastHttpTest: "+assertions+" assertions");
    }
}
