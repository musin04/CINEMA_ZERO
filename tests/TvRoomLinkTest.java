import es.cinemazero.core.TvRoomLink;
import es.cinemazero.core.TransportPolicy;

/** No Android SDK required: TV remote invitation parsing and LAN guardrails. */
public final class TvRoomLinkTest {
    private static int tests;
    private static void check(boolean value,String reason){
        tests++;if(!value)throw new AssertionError(reason);
    }
    private static void rejected(String url){
        boolean failed=false;
        try{TvRoomLink.parse(url);}catch(IllegalArgumentException expected){failed=true;}
        check(failed,"unsafe/invalid TV address accepted: "+url);
    }
    private static void transport(String url,boolean owner,boolean allowed){
        boolean accepted;
        try{TransportPolicy.requireLan(url,owner);accepted=true;}
        catch(java.io.IOException denied){accepted=false;}
        check(accepted==allowed,"LAN policy mismatch: "+url);
    }
    private static void https(String url,boolean allowed){
        boolean accepted;
        try{TransportPolicy.requireHttps(url);accepted=true;}
        catch(java.io.IOException denied){accepted=false;}
        check(accepted==allowed,"HTTPS policy mismatch: "+url);
    }
    public static void main(String[] args){
        for(String host:new String[]{"192.168.1.2","10.0.0.2","172.16.0.2","169.254.1.2"}){
            transport("http://"+host+":8765/api/state/a",false,true);
            transport("http://"+host+":8765/api/state/a",true,false);
        }
        transport("http://127.0.0.1:8765/api/state/a",true,true);
        transport("http://127.0.0.1:8765/api/state/a",false,false);
        for(String bad:new String[]{"http://8.8.8.8:8765/x","http://192.168.01.2:8765/x","http://192.168.1.2:80/x","http://user@192.168.1.2:8765/x","http://192.168.1.2:8765/x#secret","http://evil.local:8765/x","https://192.168.1.2:8765/x","http://[::1]:8765/x","http://2130706433:8765/x","http://192.168.1.2:8765@evil.example/x"})
            transport(bad,false,false);
        https("https://cinema.example/api",true);
        https("https://cinema.example:443/api?x=1",true);
        for(String bad:new String[]{"http://cinema.example/api","https://cinema.example:80/api","https://user@cinema.example/api","https://cinema.example/api#token","https:opaque","file:///tmp/file"})
            https(bad,false);
        String token="a".repeat(40);
        TvRoomLink.Endpoint invite=TvRoomLink.parse(
            "http://192.168.43.1:8765/room/"+token+"#pin=123456&owner=must-not-be-used");
        check(invite.host.equals("192.168.43.1"),"host parsed");
        check(invite.port==8765&&invite.token.equals(token),"room route parsed");
        check(invite.pin.equals("123456"),"private PIN read from invitation");
        check(invite.roomUrl().equals("http://192.168.43.1:8765/room/"+token),
            "owner secret and PIN never forwarded in HTTP path");
        check(invite.mediaUrl(15).endsWith("/media/"+token+"?source=15"),"range-pinned local source");
        check(invite.hlsUrl(19).endsWith("/master.m3u8?source=19"),"HLS source identity");
        check(TvRoomLink.privateIpv4("10.23.10.10"),"10 LAN");
        check(TvRoomLink.privateIpv4("172.31.0.1"),"172 LAN");
        check(TvRoomLink.privateIpv4("192.168.1.255"),"192 LAN");
        check(TvRoomLink.privateIpv4("169.254.1.5"),"link-local LAN");
        check(!TvRoomLink.privateIpv4("8.8.8.8"),"reject public IPv4");
        check(!TvRoomLink.privateIpv4("127.0.0.1"),"reject loopback");
        check(!TvRoomLink.privateIpv4("192.168.1.999"),"reject invalid IPv4");
        check(!TvRoomLink.privateIpv4("192.168.01.1"),"reject octal ambiguity");
        check(!TvRoomLink.privateIpv4("evil.local"),"reject names and DNS rebinding");
        TvRoomLink.Endpoint discover=TvRoomLink.fromDiscovery("172.20.10.1",8765,token);
        check(discover.pin.isEmpty(),"discovery NEVER exposes PIN");
        check(TvRoomLink.validPin("000000")&&!TvRoomLink.validPin("12345"),"six digit PIN");
        rejected("https://192.168.1.2:8765/room/"+token);
        rejected("http://8.8.8.8:8765/room/"+token);
        rejected("http://evil.local:8765/room/"+token);
        rejected("http://127.0.0.1:8765/room/"+token);
        rejected("http://192.168.1.2:8766/room/"+token);
        rejected("http://192.168.1.2:8765/room/short");
        rejected("http://192.168.1.2:8765/room/"+token+"?other=1");
        rejected("http://192.168.1.2:8765/room/"+token+"#pin=12345");
        rejected("http://user:pass@192.168.1.2:8765/room/"+token);
        rejected("http://192.168.1.2:8765/other/"+token);
        rejected("http://192.168.1.2:8765/room/"+token+"/evil");
        rejected("http://192.168.1.2:8765/room/"+token+"/");
        rejected("http:opaque");
        rejected("http://192.168.1.2:8765/room/"+token+"#pin=123456&pin=654321");
        System.out.println("PASS TvRoomLinkTest: "+tests+" checks");
    }
}