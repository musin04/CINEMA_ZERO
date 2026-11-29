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
        System.out.println("PASS MediaCopyPolicyTest: bounded size, storage, cancellation, EOF and fragmented reads");
    }
}
