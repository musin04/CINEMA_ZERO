package es.cinemazero.core;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;

/** Bounded, cancellation-aware copy shared by native import and demo preparation. */
public final class MediaCopyPolicy {
    private MediaCopyPolicy(){}
    private static void checkCancellation(BooleanSupplier cancelled)throws IOException{
        if(cancelled.getAsBoolean()||Thread.currentThread().isInterrupted())
            throw new IOException("Importación cancelada");
    }
    public static long copy(InputStream input,OutputStream output,long maximum,long reserve,
            BooleanSupplier cancelled,LongSupplier freeBytes)throws IOException{
        if(input==null)throw new IOException("No se pudo leer el archivo compartido");
        if(maximum<=0||reserve<0)throw new IllegalArgumentException("Invalid copy limits");
        byte[] block=new byte[128*1024];
        long total=0;
        for(;;){
            checkCancellation(cancelled);
            int n=input.read(block);
            checkCancellation(cancelled);
            if(n<0)break;
            if(n==0){
                int one=input.read();
                checkCancellation(cancelled);
                if(one<0)break;
                block[0]=(byte)one;n=1;
            }
            if(n>maximum-total)throw new IOException("Archivo superior a 1,5 GB");
            if(freeBytes.getAsLong()<reserve)throw new IOException("Espacio insuficiente; copia detenida de forma segura");
            output.write(block,0,n);total+=n;
        }
        checkCancellation(cancelled);
        if(total==0)throw new IOException("Archivo vacío");
        return total;
    }
}
