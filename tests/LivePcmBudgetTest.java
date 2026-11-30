import es.cinemazero.core.LivePcmBudget;
public final class LivePcmBudgetTest {
    public static void main(String[] args){
        int checks=0;
        for(long queued:new long[]{-1,0,1,15000,15104,15105,19198,19199,19200,19201,Long.MAX_VALUE})
            for(int next:new int[]{-1,0,1,2,1920,4096,4097,Integer.MAX_VALUE}){
                boolean expected=queued>=0&&queued<=19200&&next>0&&next<=4096&&next%2==0&&next<=19200-queued;
                if(LivePcmBudget.canEnqueue(queued,next)!=expected)throw new AssertionError("Unsafe PCM budget "+queued+"/"+next);
                checks++;
            }
        System.out.println("PASS LivePcmBudgetTest: "+checks+" checks; bounded 200ms sender audio backlog");
    }
}
