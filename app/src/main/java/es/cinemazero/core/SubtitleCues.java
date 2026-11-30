package es.cinemazero.core;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Bounded, dependency-free parser and fast time lookup for external SRT/WebVTT. */
public final class SubtitleCues {
    public static final int MAX_BYTES = 2 * 1024 * 1024;
    public static final int MAX_CUES = 16000;
    private static final Pattern TIMECODE =
        Pattern.compile("(?:(\\d{1,3}):)?(\\d{1,2}):(\\d{2})[.,](\\d{3})");
    public static final class Cue {
        public final long startMs, endMs;
        public final String content;
        private Cue(long start, long end, String text) {
            startMs=start;endMs=end;content=text;
        }
    }
    private final List<Cue> cues;
    private SubtitleCues(List<Cue> cues){this.cues=Collections.unmodifiableList(cues);}
    public int size(){return cues.size();}
    public List<Cue> all(){return cues;}

    public static SubtitleCues parse(InputStream source) throws IOException {
        if(source==null)throw new IOException("Archivo de subtítulos no disponible");
        ByteArrayOutputStream buffer=new ByteArrayOutputStream();
        byte[] block=new byte[8192];
        int n;
        while(true){
            if(Thread.currentThread().isInterrupted())throw new IOException("Carga cancelada");
            n=source.read(block);
            if(n==-1)break;
            if(buffer.size()+n>MAX_BYTES)throw new IOException("Subtítulos demasiado grandes (máximo 2 MB)");
            buffer.write(block,0,n);
        }
        String input=buffer.toString(StandardCharsets.UTF_8.name())
            .replace("\uFEFF","").replace("\r\n","\n").replace('\r','\n');
        String[] blocks=input.split("\n\\s*\n");
        List<Cue> parsed=new ArrayList<>();
        for(String chunk:blocks){
            if(Thread.currentThread().isInterrupted())throw new IOException("Carga cancelada");
            String[] lines=chunk.split("\n",-1);
            int timing=-1;
            for(int i=0;i<Math.min(lines.length,4);i++){
                if(lines[i].contains("-->")){timing=i;break;}
            }
            if(timing<0)continue; // WEBVTT header, NOTE, STYLE, REGION, blank chunks
            String[] parts=lines[timing].split("-->",2);
            if(parts.length!=2)continue;
            String endPart=parts[1].trim().split("\\s+",2)[0];
            long start=timecode(parts[0].trim()),end=timecode(endPart);
            if(start<0||end<=start)continue;
            StringBuilder text=new StringBuilder();
            for(int i=timing+1;i<lines.length;i++){
                String line=lines[i].replaceAll("<[^>]{0,160}>","")
                    .replaceAll("[\\u0000-\\u0008\\u000B-\\u001F]","")
                    .trim();
                if(line.isEmpty())continue;
                if(text.length()>0)text.append('\n');
                text.append(line);
                if(text.length()>1800)break;
            }
            if(text.length()==0)continue;
            if(parsed.size()>=MAX_CUES)throw new IOException("Demasiadas líneas de subtítulos");
            parsed.add(new Cue(start,end,text.toString()));
        }
        parsed.sort(Comparator.comparingLong(c->c.startMs));
        return new SubtitleCues(parsed);
    }
    private static long timecode(String value){
        Matcher m=TIMECODE.matcher(value);
        if(!m.matches())return -1;
        try{
            long h=m.group(1)==null?0:Long.parseLong(m.group(1));
            long min=Long.parseLong(m.group(2));
            long sec=Long.parseLong(m.group(3));
            long milli=Long.parseLong(m.group(4));
            if(min>59||sec>59||h>100)return -1;
            return ((h*60+min)*60+sec)*1000+milli;
        }catch(NumberFormatException error){return -1;}
    }
    /** Positive offset = show captions later, negative = show earlier. */
    public String at(long playheadMs,long offsetMs){
        long t=playheadMs-offsetMs;
        if(t<0||cues.isEmpty())return "";
        int lo=0,hi=cues.size();
        while(lo<hi){
            int mid=(lo+hi)>>>1;
            if(cues.get(mid).startMs<=t)lo=mid+1;else hi=mid;
        }
        int count=0;
        StringBuilder result=new StringBuilder();
        for(int i=lo-1;i>=0&&count<6;i--){
            Cue c=cues.get(i);
            if(c.startMs<t-300000L)break; // avoid scanning historical entries
            if(t<c.endMs){
                if(result.length()>0)result.insert(0,'\n');
                result.insert(0,c.content);
                count++;
            }
        }
        return result.toString();
    }
}
