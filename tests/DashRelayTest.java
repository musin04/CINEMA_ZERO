import es.cinemazero.core.DashRelay;
import java.io.IOException;
import java.net.URI;

public final class DashRelayTest {
    static int count;
    static void check(boolean ok,String label){count++;if(!ok)throw new AssertionError(label);}
    static void fail(Runnable task,String label){
        boolean rejected=false;
        try{task.run();}catch(RuntimeException expected){rejected=true;}
        check(rejected,label);
    }
    private static String xml(String suffix){
        return "<?xml version=\"1.0\"?><MPD xmlns=\"urn:mpeg:dash:schema:mpd:2011\" type=\"static\" "+
          "mediaPresentationDuration=\"PT5M\" minBufferTime=\"PT2S\"><Period><AdaptationSet mimeType=\"video/mp4\">"+
          "<Representation id=\"v1\" bandwidth=\"1100000\"><SegmentTemplate timescale=\"1\" duration=\"5\" "+
          "media=\""+suffix+"\" initialization=\"init-$RepresentationID$.mp4\"/></Representation>"+
          "</AdaptationSet></Period></MPD>";
    }
    static void rejected(DashRelay relay,String mpd){
        boolean denied=false;
        try{relay.rewrite(mpd,new URI("https://example.com/media/manifest.mpd"));}
        catch(Exception expected){denied=true;}
        check(denied,"unsupported MPD should fail closed: "+mpd.substring(0,Math.min(60,mpd.length())));
    }
    public static void main(String[] args)throws Exception{
        DashRelay relay=new DashRelay("012345678901234567890123456789abcdef0123",
            "private-test-signing-secret-0123456789",1L);
        URI remote=new URI("https://example.com/media/master.mpd");
        String rewritten=relay.rewrite(xml("segment-$Number$.m4s"),remote);
        check(rewritten.contains("/dash/012345678901234567890123456789abcdef0123/item/"),
              "local origin relay injected");
        check(rewritten.contains("segment-$Number$.m4s"),"native DASH template tokens preserved");
        int pos=rewritten.indexOf("/dash/");
        int slash=rewritten.indexOf('/',rewritten.indexOf("/item/",pos)+6);
        String signed=rewritten.substring(rewritten.indexOf("/item/",pos)+6,slash);
        URI segment=relay.parseItem(signed+"/segment-7.m4s");
        check(segment.equals(new URI("https://example.com/media/segment-7.m4s")),
              "signed dynamic segment path resolves original HTTPS CDN");
        check(relay.parseItem(signed+"/init-v1.mp4").toString().endsWith("init-v1.mp4"),
              "initialization segment routed");
        check(relay.parseItem(signed+"/segment-2.m4s?auth=x").getRawQuery().equals("auth=x"),
              "segment query preserved");
        boolean invalid=false;
        try{relay.parseItem(signed+"/../private.mp4");}catch(IOException expected){invalid=true;}
        check(invalid,"signed relay cannot escape origin directory");
        invalid=false;
        try{relay.parseItem(signed.replaceFirst(".$","0")+"/segment-1.m4s");}
        catch(IOException expected){invalid=true;}
        check(invalid,"forged HMAC blocked");
        invalid=false;
        try{new DashRelay("012345678901234567890123456789abcdef0123",
            "DIFFERENT-PRIVATE-SECRET-0123456789",1L)
            .parseItem(signed+"/segment-7.m4s");}
        catch(IOException expected){invalid=true;}
        check(invalid,"guest cannot forge segments using the public room URL token");
        invalid=false;
        try{relay.parseItem(signed+"/%2e%2e/secret");}catch(IOException expected){invalid=true;}
        check(invalid,"encoded traversal blocked");
        rejected(relay,xml("../seg-$Number$.m4s"));
        rejected(relay,xml("https://evil.example/a.m4s"));
        rejected(relay,xml("segment-$Number$.m4s").replace("type=\"static\"","type=\"dynamic\""));
        rejected(relay,xml("segment-$Number$.m4s").replace("</AdaptationSet>",
            "<ContentProtection schemeIdUri=\"urn:mpeg:dash:mp4protection:2011\"/></AdaptationSet>"));
        rejected(relay,"<!DOCTYPE MPD [<!ENTITY leak SYSTEM \"file:///etc/passwd\">]>"+
            "<MPD type=\"static\">&leak;</MPD>");
        rejected(relay,xml("segment-$Number$.m4s").replace("</Period>",
            "<UTCTiming schemeIdUri=\"urn:mpeg:dash:utc:http-iso:2014\" value=\"https://evil/\"/></Period>"));
        String custom=xml("segment-$Number$.m4s").replace("<Period>",
            "<BaseURL>v1/</BaseURL><Period>");
        String rewrittenCustom=relay.rewrite(custom,remote);
        check(rewrittenCustom.contains("segment-$Number$.m4s"),"nested directory BaseURL supported");
        check(!rewrittenCustom.contains("<BaseURL>v1/</BaseURL>"),"private remote base hidden");
        System.out.println("PASS DashRelayTest: "+count+" checks");
    }
}
