import es.cinemazero.core.RemoteIceDeliveryPolicy;

public final class RemoteIceDeliveryPolicyTest {
    private static void check(boolean value,String reason){if(!value)throw new AssertionError(reason);}
    public static void main(String[] args){
        int assertions=0;
        for(int queued=-1;queued<=129;queued++){
            for(int incoming=-1;incoming<=33;incoming++){
                boolean expected=queued>=0&&queued<=128&&incoming>=0&&incoming<=32&&queued+incoming<=128;
                check(RemoteIceDeliveryPolicy.canAppend(queued,incoming)==expected,"unsafe reservation");assertions++;
            }
            check(RemoteIceDeliveryPolicy.canDrainNative(queued)==(queued>=0&&queued<=96),"destructive poll lacks full reservation");assertions++;
            if(queued>=0&&queued<=128){
                int batch=RemoteIceDeliveryPolicy.httpBatch(queued);
                check(batch==Math.min(16,queued),"invalid HTTP batch");assertions++;
            }
        }
        for(int status=100;status<=599;status++){
            check(RemoteIceDeliveryPolicy.permanentRejection(status)==(status==400||status==409||status==413),"wrong HTTP retry classification");assertions++;
        }
        for(int invalid:new int[]{-1,129,Integer.MAX_VALUE}){
            try{RemoteIceDeliveryPolicy.httpBatch(invalid);throw new AssertionError("invalid queue accepted");}
            catch(IllegalArgumentException expected){assertions++;}
        }
        System.out.println("PASS RemoteIceDeliveryPolicyTest: "+assertions+" checks, full native reservations and bounded retry batches");
    }
}
