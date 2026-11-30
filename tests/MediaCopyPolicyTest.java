import es.cinemazero.core.MediaCopyPolicy;
import java.io.*;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;

public final class MediaCopyPolicyTest {
    private static void check(boolean value,String label){if(!value)throw new AssertionError(label);}
    private static void rejects(RunnableWithIO task,String message)throws Exception{
        try{task.run();throw new AssertionError("Expected "+message);}
        catch(IOException expected){check(expected.getMessage().contains(message),expected.getMessage());}
    }
    interface RunnableWithIO{void run()throws IOException;}
    public static void main(String[] args)throws Exception{
        try{verifyCopy();}
        catch(IOException unexpected){throw new AssertionError("A valid copy must complete without IOException",unexpected);}
    }
    private static void verifyCopy()throws Exception{
        byte[] data={1,2,3,4};
        for(long[] limits:new long[][]{{0,0},{-1,0},{4,-1}}){
            try{MediaCopyPolicy.copy(new ByteArrayInputStream(data),new ByteArrayOutputStream(),limits[0],limits[1],()->false,()->10);throw new AssertionError("invalid limits accepted");}
            catch(IllegalArgumentException expected){}
        }
        InputStream zeroAtEof=new ByteArrayInputStream(new byte[0]){
            @Override public synchronized int read(byte[] b,int off,int len){return 0;}
        };
        rejects(()->MediaCopyPolicy.copy(zeroAtEof,new ByteArrayOutputStream(),4,0,()->false,()->10),"vacío");
        ByteArrayOutputStream out=new ByteArrayOutputStream();
        check(MediaCopyPolicy.copy(new ByteArrayInputStream(data),out,4,10,()->false,()->10)==4,"exact boundary");
        check(Arrays.equals(data,out.toByteArray()),"bytes preserved");
        out.reset();
        rejects(()->MediaCopyPolicy.copy(new ByteArrayInputStream(data),out,3,0,()->false,()->10),"superior");
        check(out.size()==0,"over-limit block must not be written");
        rejects(()->MediaCopyPolicy.copy(new ByteArrayInputStream(data),out,4,11,()->false,()->10),"Espacio");
        rejects(()->MediaCopyPolicy.copy(new ByteArrayInputStream(new byte[0]),out,4,0,()->false,()->10),"vacío");
        rejects(()->MediaCopyPolicy.copy(null,out,4,0,()->false,()->10),"leer");
        AtomicBoolean cancelled=new AtomicBoolean();
        InputStream slow=new ByteArrayInputStream(data){
            @Override public synchronized int read(byte[] b,int off,int len){int n=super.read(b,off,len);cancelled.set(true);return n;}
        };
        rejects(()->MediaCopyPolicy.copy(slow,out,4,0,cancelled::get,()->10),"cancelada");
        check(out.size()==0,"cancel during read must not publish bytes");
        InputStream partial=new ByteArrayInputStream(data){
            private boolean first=true;
            @Override public synchronized int read(byte[] b,int off,int len){
                if(first){first=false;return 0;}return super.read(b,off,Math.min(1,len));
            }
        };
        check(MediaCopyPolicy.copy(partial,out,4,0,()->false,()->10)==4,"zero and fragmented reads");
        check(Arrays.equals(data,out.toByteArray()),"fragmented data intact");
        Thread.currentThread().interrupt();
        try{rejects(()->MediaCopyPolicy.copy(new ByteArrayInputStream(data),out,4,0,()->false,()->10),"cancelada");}
        finally{Thread.interrupted();}
        java.io.File dir=java.nio.file.Files.createTempDirectory("cinema-staging-test").toFile();
        try{
            long now=System.currentTimeMillis();
            java.io.File stale=new java.io.File(dir,"cinema-partial-123.mp4"),ready=new java.io.File(dir,"cinema-video-123.mp4");
            java.nio.file.Files.write(stale.toPath(),data);java.nio.file.Files.write(ready.toPath(),data);
            check(stale.setLastModified(now-90_000_000L)&&ready.setLastModified(now-90_000_000L),"fixture age");
            java.io.File active=es.cinemazero.core.MediaStaging.create(dir,".mp4",now);
            check(!stale.exists()&&ready.exists(),"remove only old unpublished copies");
            check(active.setLastModified(now-90_000_000L),"active fixture age");
            es.cinemazero.core.MediaStaging.clean(dir,now);
            check(active.exists(),"never delete an active copy");
            java.nio.file.Files.write(active.toPath(),data);
            java.io.File published=es.cinemazero.core.MediaStaging.publish(active,false);
            check(!active.exists()&&published.getName().startsWith("cinema-video-")&&published.length()==4,"publish atomically named media");
            es.cinemazero.core.MediaStaging.clean(dir,now);
            check(published.exists(),"never delete published media");
            java.io.File cancelledFile=es.cinemazero.core.MediaStaging.create(dir,".webm",now);
            es.cinemazero.core.MediaStaging.abandon(cancelledFile);
            check(!cancelledFile.exists(),"discard cancelled partial");
            java.io.File first=es.cinemazero.core.MediaStaging.create(dir,".mp4",now,1000,0);
            java.io.File second=es.cinemazero.core.MediaStaging.reserveConversion(dir,2000,0);
            try{
                check(!second.exists(),"Media3 output must not already exist");
                check(es.cinemazero.core.MediaStaging.availableFor(dir,first,10_000)==8000,"conversion reservation protected from import");
                java.nio.file.Files.write(second.toPath(),new byte[500]);
                check(es.cinemazero.core.MediaStaging.availableFor(dir,first,10_000)==8500,"written bytes are not reserved twice");
                check(es.cinemazero.core.MediaStaging.availableFor(dir,second,10_000)==9000,"import reservation protected from conversion");
                java.io.File converted=es.cinemazero.core.MediaStaging.publishCompatible(second);
                check(converted.getName().startsWith("cinema-video-compatible-")&&converted.length()==500,"compatible media published with legacy prefix");
                check(es.cinemazero.core.MediaStaging.availableFor(dir,first,10_000)==10_000,"completed file releases reservation");
            }finally{
                es.cinemazero.core.MediaStaging.abandon(first);
                es.cinemazero.core.MediaStaging.abandon(second);
            }
        }finally{for(java.io.File file:dir.listFiles())file.delete();dir.delete();}
        System.out.println("PASS MediaCopyPolicyTest: bounded size, storage, cancellation, EOF and fragmented reads");
    }
}
