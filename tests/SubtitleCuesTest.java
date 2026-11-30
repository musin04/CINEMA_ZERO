import es.cinemazero.core.SubtitleCues;
import java.io.*;
import java.nio.charset.StandardCharsets;
public class SubtitleCuesTest {
    static int checks=0;
    static void eq(boolean b,String m){checks++;if(!b)throw new AssertionError(m);}
    static SubtitleCues parse(String text)throws Exception{
        return SubtitleCues.parse(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));
    }
    public static void main(String[] args)throws Exception{
        SubtitleCues s=parse("\uFEFF1\n00:00:01,000 --> 00:00:03,500\nHola mundo\n\n2\n00:00:04,000 --> 00:00:06,000\nSegunda línea\n");
        eq(s.size()==2,"two SRT cues");
        eq(s.at(1000,0).equals("Hola mundo"),"caption at start");
        eq(s.at(3499,0).equals("Hola mundo"),"caption before end");
        eq(s.at(3500,0).isEmpty(),"end exclusive");
        eq(s.at(4000,0).equals("Segunda línea"),"second caption");
        eq(s.at(5000,1000).equals("Segunda línea"),"positive offset delays subtitle");
        eq(s.at(1000,-3000).equals("Segunda línea"),"negative offset advances subtitle");
        eq(s.at(200,0).isEmpty(),"no premature cues");
        SubtitleCues v=parse("WEBVTT\n\nNOTE example\ntext\n\nid-1\n00:00:00.000 --> 00:00:01.250 align:middle\n<i>Text</i>\n\n00:00:03.250 --> 00:00:03.750\nÚltima");
        eq(v.size()==2,"VTT header and cue settings");
        eq(v.at(400,0).equals("Text"),"inline tags removed");
        eq(v.at(3250,0).equals("Última"),"VTT cue recognized");
        eq(parse("WEBVTT\n\nSTYLE\n::cue {color:red}").size()==0,"style ignored");
        boolean rejected=false;
        byte[] huge=new byte[SubtitleCues.MAX_BYTES+1];
        try{SubtitleCues.parse(new ByteArrayInputStream(huge));}catch(IOException e){rejected=true;}
        eq(rejected,"large file denied");
        Thread.currentThread().interrupt();
        try{
            boolean cancelled=false;
            try{parse("WEBVTT");}catch(IOException expected){cancelled=true;}
            eq(cancelled,"interrupted parser stops before reading");
        }finally{Thread.interrupted();}
        System.out.println("PASS SubtitleCuesTest: "+checks+" checks");
    }
}
