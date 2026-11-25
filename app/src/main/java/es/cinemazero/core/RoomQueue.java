package es.cinemazero.core;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * LAN-only, owner-managed watch queue. Sources are immutable; the active item
 * is identified by a monotonically increasing ID so stale END is never replayed.
 * Additional entries are direct HTTPS/YouTube only. Imported local files
 * remain the initial item until a future import UI supports copying more.
 */
public final class RoomQueue {
    public static final int MAX_ITEMS=24;
    public static final class Item {
        public final long id;
        public final String title, url, youtubeId, format;
        public final File file;
        private Item(long id,String title,File file,String url,String youtubeId,String format){
            this.id=id;this.title=title;this.file=file;this.url=url;
            this.youtubeId=youtubeId;this.format=format;
        }
        public String toJson(boolean active){
            return "{\"id\":"+id+",\"title\":"+quote(title)+",\"format\":"+quote(format)+
                ",\"current\":"+active+"}";
        }
        public String sourceJson(){
            return "{\"id\":"+id+",\"title\":"+quote(title)+",\"format\":"+quote(format)+
                ",\"youtubeId\":"+quote(youtubeId==null?"":youtubeId)+
                ",\"mime\":"+quote(FormatSupport.mime(FormatSupport.detect(file!=null?file.getName():url)))+"}";
        }
    }
    private final List<Item> entries=new ArrayList<>();
    private int index=0;
    private long nextId=1,epoch=1,revision=1;
    private boolean autoNext=true;
    private long cachedJsonRevision=-1;
    private String cachedJson;

    public RoomQueue(String title,File file,String url){
        if((file==null)==(url==null))throw new IllegalArgumentException("Fuente inicial incorrecta");
        String youtube=url==null?null:YouTubeSource.parseVideoId(url);
        String format=file!=null?webFormat(file.getName()):youtube!=null?"youtube":webFormat(url);
        if(format.equals("unknown"))format="mp4"; // legacy initial direct links
        entries.add(new Item(nextId++,cleanTitle(title),file,url,youtube,format));
    }
    private static String webFormat(String source){
        switch(FormatSupport.detect(source)){
            case WEBM:return "webm";
            case HLS:return "hls";
            case DASH:return "dash";
            case MATROSKA:return "mkv";
            case MPEG_TS:return "ts";
            case MP4:return "mp4";
            default:return "unknown";
        }
    }
    private static String cleanTitle(String text){
        if(text==null||text.isBlank())return "Vídeo compartido";
        String t=text.replaceAll("[\\p{Cntrl}]"," ").trim();
        if(t.isEmpty())return "Vídeo compartido";
        return t.codePointCount(0,t.length())>72?t.substring(0,t.offsetByCodePoints(0,72)):t;
    }
    /** One immutable observation: no mixed source/index/epoch under concurrent edits. */
    public static final class View {
        public final Item source;
        public final int index;
        public final long epoch,revision;
        public final boolean autoNext;
        public final String json;
        private View(Item source,int index,long epoch,long revision,boolean autoNext,String json){
            this.source=source;this.index=index;this.epoch=epoch;this.revision=revision;
            this.autoNext=autoNext;this.json=json;
        }
    }
    private View cachedView;
    public synchronized View view(){
        if(cachedView==null||cachedView.revision!=revision)
            cachedView=new View(current(),index,epoch,revision,autoNext,toJson());
        return cachedView;
    }
    public synchronized Item current(){return entries.get(index);}
    public synchronized long epoch(){return epoch;}
    public synchronized long revision(){return revision;}
    public synchronized boolean autoNext(){return autoNext;}
    public synchronized int index(){return index;}
    public synchronized int size(){return entries.size();}
    public synchronized boolean hasNext(){return index+1<entries.size();}
    public synchronized void setAutoNext(boolean value){if(autoNext!=value){autoNext=value;revision++;}}
    public synchronized long add(String title,String url){
        if(entries.size()>=MAX_ITEMS)throw new IllegalArgumentException("Cola llena (24 vídeos)");
        if(url==null||url.length()>1800)throw new IllegalArgumentException("Enlace excesivo");
        String youtube=YouTubeSource.parseVideoId(url);
        String format=youtube==null?webFormat(url):"youtube";
        if(format.equals("unknown"))throw new IllegalArgumentException("Solo enlaces YouTube, MP4, WebM, MKV, TS, HLS o DASH");
        if(youtube==null){
            try{
                URI safe=HlsRelay.validateUri(url);
                if(!"https".equalsIgnoreCase(safe.getScheme()))throw new IOException("HTTPS requerido");
            }catch(IOException e){throw new IllegalArgumentException("Enlace HTTPS no válido",e);}
        }
        long id=nextId++;
        entries.add(new Item(id,cleanTitle(title),null,url,youtube,format));
        revision++;
        return id;
    }
    public synchronized boolean move(long id,int direction){
        if(direction!=1&&direction!=-1)throw new IllegalArgumentException("Dirección incorrecta");
        int from=find(id),to=from+direction;
        if(to<0||to>=entries.size())return false;
        Item playing=current();
        Item selected=entries.remove(from);
        entries.add(to,selected);
        index=entries.indexOf(playing);revision++;
        return true;
    }
    public synchronized boolean remove(long id){
        int from=find(id);
        if(entries.size()==1)throw new IllegalArgumentException("No puedes eliminar el único vídeo");
        Item active=current();
        entries.remove(from);
        if(active.id==id){
            index=Math.min(from,entries.size()-1);
            epoch++;revision++;
            return true;
        }
        index=entries.indexOf(active);revision++;
        return false;
    }
    public synchronized boolean next(){
        if(!hasNext())return false;
        index++;epoch++;revision++;return true;
    }
    public synchronized boolean previous(){
        if(index==0)return false;
        index--;epoch++;revision++;return true;
    }
    private int find(long id){
        for(int i=0;i<entries.size();i++)if(entries.get(i).id==id)return i;
        throw new IllegalArgumentException("Vídeo no encontrado");
    }
    public synchronized String toJson(){
        if(cachedJsonRevision==revision&&cachedJson!=null)return cachedJson;
        StringBuilder json=new StringBuilder("[");
        for(int i=0;i<entries.size();i++){
            if(i>0)json.append(',');
            json.append(entries.get(i).toJson(i==index));
        }
        cachedJson=json.append(']').toString();cachedJsonRevision=revision;
        return cachedJson;
    }
    public static String quote(String raw){
        StringBuilder s=new StringBuilder("\"");
        for(int i=0;i<raw.length();i++){
            char c=raw.charAt(i);
            if(c=='\"'||c=='\\')s.append('\\');
            if(c<32){s.append(' ');continue;}
            s.append(c);
        }
        return s.append('"').toString();
    }
}
