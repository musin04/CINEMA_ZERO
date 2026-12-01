package es.cinemazero.core;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class RoomHttpProtocolChecks {
    private static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    public static void run()throws Exception{
        check(RoomHttpProtocol.parseForm("q=hola+amigos").get("q").equals("hola amigos"),"form decoding");
        for(String bad:new String[]{"x=1&x=2","x=1&%78=2","=a","x=%ZZ"})
            check(RoomHttpProtocol.parseForm(bad)==null,"ambiguous form accepted");
        StringJoiner many=new StringJoiner("&");
        for(int i=0;i<33;i++)many.add("k"+i+"=v");
        check(RoomHttpProtocol.parseForm(many.toString())==null,"form limit");
        check(RoomHttpProtocol.sameOriginControl(Map.of("x-cinema-control","1","origin","http://192.168.1.1:8765","host","192.168.1.1:8765")),"same origin");
        check(!RoomHttpProtocol.sameOriginControl(Map.of("x-cinema-control","1","origin","http://evil.example","host","192.168.1.1:8765")),"cross origin");
        check(!RoomHttpProtocol.sameOriginControl(Map.of()),"control marker absent");
        check(RoomHttpProtocol.matchesRequestedSource("/media?source=2&epoch=3",2,3),"source epoch");
        check(!RoomHttpProtocol.matchesRequestedSource("/media?source=2&epoch=2",2,3),"stale epoch accepted");
        check(RoomHttpProtocol.readLine(new ByteArrayInputStream("truncated".getBytes(StandardCharsets.UTF_8)),100)==null,"unterminated line");
        try{RoomHttpProtocol.readFormBody(new ByteArrayInputStream(new byte[1]),Map.of("content-length","2"),8);throw new AssertionError("truncated body");}catch(EOFException expected){}
        ByteArrayInputStream framed=new ByteArrayInputStream(new byte[]{1,2,3,4,5});
        RoomHttpProtocol.RequestBodyInput body=RoomHttpProtocol.RequestBodyInput.forPost(framed,Map.of("content-length","3"));
        check(body!=null&&body.read()==1&&body.pending(),"partially consumed body");
        body.discard();
        check(!body.pending()&&body.read()==-1&&framed.read()==4,"drain stops at exact body boundary");
        check(RoomHttpProtocol.RequestBodyInput.forPost(framed,Map.of("content-length","18001"))==null,"oversized body not drained");
        check(RoomHttpProtocol.RequestBodyInput.forPost(framed,Map.of("content-length","bad"))==null,"invalid body not drained");
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();
        RoomHttpProtocol.ResponseOutput response=new RoomHttpProtocol.ResponseOutput(bytes);
        RoomHttpProtocol.respondBytes(response,200,"OK","text/plain",new byte[]{65},true);
        String raw=bytes.toString("UTF-8");
        check(raw.endsWith("\r\n\r\n")&&raw.contains("Content-Length: 1")&&raw.contains("X-Frame-Options: DENY"),"HEAD framing/security");
        try{RoomHttpProtocol.respondText(response,500,"Error","duplicate");throw new AssertionError("second response accepted");}catch(IOException expected){}
        check(bytes.toString("UTF-8").equals(raw),"response overwritten");
        for(String ip:new String[]{"127.0.0.1","192.168.1.1","10.0.0.1","172.16.0.1","169.254.1.1","::1","fd00::1","fe80::1"})
            check(TransportPolicy.allowLanPeer(java.net.InetAddress.getByName(ip)),"LAN peer rejected: "+ip);
        for(String ip:new String[]{"0.0.0.0","8.8.8.8","100.64.0.1","224.0.0.1","2606:4700::1111"})
            check(!TransportPolicy.allowLanPeer(java.net.InetAddress.getByName(ip)),"non-LAN peer admitted: "+ip);
        System.out.println("PASS RoomHttpProtocolTest: bounded forms, origins, media epochs, truncated input and single committed response");
    }
}
