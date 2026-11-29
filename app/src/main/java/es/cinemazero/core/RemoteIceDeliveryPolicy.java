package es.cinemazero.core;

/** Reserve the whole destructive native poll batch before reading it. */
public final class RemoteIceDeliveryPolicy {
    private RemoteIceDeliveryPolicy(){}
    public static final int BUFFER_LIMIT=128;
    public static final int NATIVE_BATCH=32;
    public static final int HTTP_BATCH=16;
    public static boolean canDrainNative(int queued){
        return canAppend(queued,NATIVE_BATCH);
    }
    public static boolean canAppend(int queued,int incoming){
        return queued>=0&&queued<=BUFFER_LIMIT&&incoming>=0&&incoming<=NATIVE_BATCH&&
            incoming<=BUFFER_LIMIT-queued;
    }
    public static int httpBatch(int queued){
        if(queued<0||queued>BUFFER_LIMIT)throw new IllegalArgumentException("Invalid ICE queue size");
        return Math.min(HTTP_BATCH,queued);
    }
    public static boolean permanentRejection(int status){
        return status==400||status==409||status==413;
    }
}
