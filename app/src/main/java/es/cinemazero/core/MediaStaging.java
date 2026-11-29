package es.cinemazero.core;

import java.io.File;
import java.io.IOException;
import java.util.HashSet;
import java.util.Set;

/** Staging for private media copies. Completed files retain the legacy name.
 * Only our own inactive, old partials may be removed; queue/draft references
 * can never point at a staging name. */
public final class MediaStaging {
    private static final String PREFIX="cinema-partial-";
    private static final long STALE_MS=24*60*60*1000L;
    private static final Set<String> ACTIVE=new HashSet<>();
    private MediaStaging(){}
    public static synchronized File create(File dir,String suffix,long now)throws IOException{
        if(!suffix.matches("\\.(mp4|webm|mkv|ts)"))throw new IOException("Formato temporal no válido");
        clean(dir,now);
        File file=File.createTempFile(PREFIX,suffix,dir);
        ACTIVE.add(file.getAbsolutePath());
        return file;
    }
    public static synchronized File publish(File staging,boolean demo)throws IOException{
        String path=staging.getAbsolutePath(),name=staging.getName();
        if(!ACTIVE.contains(path)||!name.startsWith(PREFIX))throw new IOException("Copia temporal no reconocida");
        File ready=new File(staging.getParentFile(),(demo?"cinema-video-demo-":"cinema-video-")+name.substring(PREFIX.length()));
        if(ready.exists()||!staging.renameTo(ready))throw new IOException("No se pudo finalizar la copia");
        ACTIVE.remove(path);
        return ready;
    }
    public static synchronized void abandon(File file){
        if(file==null)return;
        if(ACTIVE.remove(file.getAbsolutePath()))file.delete();
    }
    public static synchronized void clean(File dir,long now){
        File[] files=dir.listFiles();
        if(files==null)return;
        for(File f:files){
            if(f.getName().startsWith(PREFIX)&&f.getName().matches("cinema-partial-[0-9]+\\.(mp4|webm|mkv|ts)")&&
                f.isFile()&&!ACTIVE.contains(f.getAbsolutePath())&&f.lastModified()>0&&now-f.lastModified()>STALE_MS){
                f.delete();
            }
        }
    }
}
