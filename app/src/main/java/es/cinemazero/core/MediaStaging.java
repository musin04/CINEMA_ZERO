package es.cinemazero.core;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Staging for private media copies. Completed files retain the legacy name.
 * Only our own inactive, old partials may be removed; queue/draft references
 * can never point at a staging name. */
public final class MediaStaging {
    private static final String PREFIX="cinema-partial-";
    private static final long STALE_MS=24*60*60*1000L;
    private static final Map<File,Long> ACTIVE=new HashMap<>();
    private MediaStaging(){}
    /** Disk space minus the unwritten reservations of other active copies.
     * Completed videos already count against actual disk free space. */
    public static synchronized long availableFor(File dir,File current,long free){
        long available=Math.max(0,free);
        File parent=dir.getAbsoluteFile(),own=current==null?null:current.getAbsoluteFile();
        for(Map.Entry<File,Long> item:ACTIVE.entrySet()){
            File file=item.getKey();
            if(file.equals(own)||!parent.equals(file.getParentFile()))continue;
            long remaining=Math.max(0,item.getValue()-file.length());
            available=Math.max(0,available-remaining);
        }
        return available;
    }
    private static File reserve(File dir,String suffix,long expected,long reserve)throws IOException{
        if(!suffix.matches("\\.(mp4|webm|mkv|ts)")||expected<0||reserve<0)
            throw new IOException("Reserva temporal no válida");
        long available=availableFor(dir,null,dir.getUsableSpace());
        if(available<reserve||expected>available-reserve)
            throw new IOException("Espacio insuficiente para las copias multimedia activas");
        File file=new File(dir,PREFIX+UUID.randomUUID()+suffix).getAbsoluteFile();
        if(file.exists()||ACTIVE.containsKey(file))throw new IOException("Copia temporal ya existente");
        ACTIVE.put(file,expected);
        return file;
    }
    public static synchronized File create(File dir,String suffix,long now)throws IOException{
        return create(dir,suffix,now,0,0);
    }
    public static synchronized File create(File dir,String suffix,long now,long expected,long reserve)throws IOException{
        clean(dir,now);
        File file=reserve(dir,suffix,expected,reserve);
        try{
            if(!file.createNewFile())throw new IOException("Copia temporal ya existente");
            return file;
        }catch(IOException|RuntimeException failure){ACTIVE.remove(file);throw failure;}
    }
    /** Media3 requires a destination path that does not yet exist. */
    public static synchronized File reserveConversion(File dir,long expected,long reserve)throws IOException{
        return reserve(dir,".mp4",expected,reserve);
    }
    public static synchronized File publish(File staging,boolean demo)throws IOException{
        return publish(staging,demo?"cinema-video-demo-":"cinema-video-");
    }
    public static synchronized File publishCompatible(File staging)throws IOException{
        return publish(staging,"cinema-video-compatible-");
    }
    private static File publish(File staging,String readyPrefix)throws IOException{
        File path=staging.getAbsoluteFile();
        String name=staging.getName();
        if(!ACTIVE.containsKey(path)||!name.startsWith(PREFIX))throw new IOException("Copia temporal no reconocida");
        File ready=new File(staging.getParentFile(),readyPrefix+name.substring(PREFIX.length()));
        if(ready.exists()||!staging.renameTo(ready))throw new IOException("No se pudo finalizar la copia");
        ACTIVE.remove(path);
        return ready;
    }
    public static synchronized void abandon(File file){
        if(file==null)return;
        if(ACTIVE.remove(file.getAbsoluteFile())!=null)file.delete();
    }
    public static synchronized void clean(File dir,long now){
        File[] files=dir.listFiles();
        if(files==null)return;
        for(File f:files){
            if(f.getName().startsWith(PREFIX)&&f.getName().matches("cinema-partial-(?:[0-9]+|[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})\\.(mp4|webm|mkv|ts)")&&
                f.isFile()&&!ACTIVE.containsKey(f.getAbsoluteFile())&&f.lastModified()>0&&now-f.lastModified()>STALE_MS){
                f.delete();
            }
        }
    }
}
