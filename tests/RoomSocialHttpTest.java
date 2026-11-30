import es.cinemazero.core.RoomHttpServer;
import es.cinemazero.core.SharedRoom;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;

/** Real HTTP integration: the chat is private, moderated and rate-limited. */
public final class RoomSocialHttpTest {
    static int checks;
    static void eq(boolean condition,String message){
        checks++;if(!condition)throw new AssertionError(message);
    }
    static final class Reply{
        final int code;final String content,cookie;
        Reply(int code,String content,String cookie){
            this.code=code;this.content=content;this.cookie=cookie;
        }
    }
    static Reply post(String base,String route,String body,String session,String owner)throws Exception{
        byte[] bytes=body.getBytes(StandardCharsets.UTF_8);
        HttpURLConnection c=(HttpURLConnection)new URL(base+route).openConnection();
        c.setConnectTimeout(3000);c.setReadTimeout(4000);
        c.setRequestMethod("POST");c.setDoOutput(true);
        c.setFixedLengthStreamingMode(bytes.length);
        c.setRequestProperty("Content-Type","application/x-www-form-urlencoded");
        c.setRequestProperty("X-Cinema-Control","1");
        if(session!=null)c.setRequestProperty("Cookie",session);
        if(owner!=null)c.setRequestProperty("X-Cinema-Owner",owner);
        try(OutputStream out=c.getOutputStream()){out.write(bytes);}
        int status=c.getResponseCode();
        String cookie=c.getHeaderField("Set-Cookie");
        InputStream in=status<400?c.getInputStream():c.getErrorStream();
        String payload=in==null?"":new String(in.readAllBytes(),StandardCharsets.UTF_8);
        c.disconnect();
        return new Reply(status,payload,cookie==null?"":cookie.split(";")[0]);
    }
    public static void main(String[] args)throws Exception{
        Path file=Files.createTempFile("cinema-social-test-", ".mp4");
        try{
            Files.write(file,new byte[]{1,2,3,4});
            SharedRoom room=new SharedRoom("Social",file.toFile(),null);
            try(RoomHttpServer server=new RoomHttpServer(room,0,"<html></html>")){
                server.start();
                String base="http://127.0.0.1:"+server.port();
                String path="/api/social/"+room.token;
                String presence="/api/presence/"+room.token;
                String form="action=send&id=memberGuest1234&kind=chat&text=Hola";
                eq(post(base,path,form,null,null).code==401,"PIN cookie required");
                Reply guest=post(base,"/api/join/"+room.token,
                    "code="+room.access.pin,null,null);
                eq(guest.code==200&&!guest.cookie.isEmpty(),"guest joins with PIN");
                Reply host=post(base,"/api/join/"+room.token,
                    "code="+room.access.pin,null,room.access.ownerSecret);
                eq(host.code==200&&!host.cookie.isEmpty(),"host joins separately");
                eq(post(base,path,form,guest.cookie,null).code==403,
                    "unbound identity cannot send chat");
                eq(post(base,presence,
                    "id=memberGuest1234&status=ready&name=Invitado",guest.cookie,null).code==200,
                    "guest presence bound to PIN session");
                eq(post(base,presence,
                    "id=memberHost12345&status=ready&name=Anfitrion",host.cookie,
                    room.access.ownerSecret).code==200,"host presence bound");
                eq(post(base,path,
                    "action=send&id=memberHost12345&kind=chat&text=Suplantacion",
                    guest.cookie,null).code==403,"guest cannot impersonate host identity");
                Reply message=post(base,path,form,guest.cookie,null);
                eq(message.code==200&&message.content.contains("\"text\":\"Hola\""),
                    "chat delivered as JSON to whole room");
                eq(message.content.contains("\"socialRevision\":"+room.social.snapshot().revision),
                    "social revisions independent of playback clock");
                eq(message.content.contains("\"kind\":\"join\"")&&
                   message.content.contains("\"name\":\"Invitado\""),
                    "first authenticated guest produces a named join notice");
                eq(post(base,path,form,guest.cookie,null).code==429,
                    "rapid messages throttled by server");
                eq(post(base,presence,
                    "id=guestAlternate1234&status=ready&name=Otro",guest.cookie,null).code==200,
                    "same PIN cookie can announce another local tab");
                eq(post(base,path,
                    "action=send&id=guestAlternate1234&kind=chat&text=Bypass",
                    guest.cookie,null).code==429,
                    "changing participant ID cannot bypass cookie rate limiting");
                eq(post(base,path,
                    "action=send&id=memberGuest1234&kind=reaction&text=%F0%9F%94%A5",
                    guest.cookie,null).code==200,"allowed emoji reaction");
                eq(post(base,path,
                    "action=send&id=memberGuest1234&kind=reaction&text=%F0%9F%92%A3",
                    guest.cookie,null).code==400,"unapproved reaction rejected");
                Reply moment=post(base,path,"action=send&id=memberGuest1234&kind=moment&text=1",guest.cookie,null);
                eq(moment.code==200&&moment.content.contains("\"kind\":\"moment\"")&&moment.content.contains("\"sourceId\":1"),"authenticated moment stamped by room");
                eq(moment.content.contains("\"positionSeconds\":0"),"paused room clock is authoritative");
                eq(post(base,path,"action=send&id=guestAlternate1234&kind=moment&text=1",guest.cookie,null).code==429,"moment cooldown is per authenticated cookie");
                eq(post(base,path,"action=send&id=memberGuest1234&kind=moment&text=9999",guest.cookie,null).code==400,"stale source epoch rejected");
                eq(post(base,path,"action=send&id=memberHost12345&kind=moment&text=1",guest.cookie,null).code==403,"moment cannot impersonate host");
                eq(post(base,path,"action=clear",guest.cookie,null).code==403,
                    "guest cannot erase chat");
                eq(post(base,path,"action=disable",guest.cookie,null).code==403,
                    "guest cannot disable discussion");
                Reply disabled=post(base,path,"action=disable",host.cookie,room.access.ownerSecret);
                eq(disabled.code==200&&disabled.content.contains("\"enabled\":false"),
                    "owner can mute Sala Viva");
                eq(post(base,path,
                    "action=send&id=memberGuest1234&kind=chat&text=Muted",
                    guest.cookie,null).code==403,"mute applies to guests");
                eq(post(base,path,"action=enable",host.cookie,room.access.ownerSecret).code==200,
                    "owner can unmute");
                Reply cleared=post(base,path,"action=clear",host.cookie,room.access.ownerSecret);
                eq(cleared.code==200&&cleared.content.contains("\"events\":[]"),
                    "owner can empty all ephemeral events");
                room.access.revokeParticipant("memberGuest1234");
                eq(post(base,path,form,guest.cookie,null).code==401,
                    "revoked guest cookie cannot post after being expelled");
            }
        }finally{Files.deleteIfExists(file);}
        System.out.println("PASS RoomSocialHttpTest: "+checks+" checks");
    }
}
