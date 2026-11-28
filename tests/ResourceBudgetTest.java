import es.cinemazero.core.ResourceBudget;
import java.util.Random;

public final class ResourceBudgetTest {
    static int checks;
    static void check(boolean ok,String message){checks++;if(!ok)throw new AssertionError(message);}
    public static void main(String[] args){
        int[] fps={15,24,30},bitrate={700000,1800000,3500000};
        for(int p=0;p<fps.length;p++){
            ResourceBudget policy=new ResourceBudget(fps[p],bitrate[p]);
            check(policy.current().tier==0,"starts at selected ceiling");
            check(policy.sample(4,90,false,false,1).tier==3,"thermal severity takes precedence");
            for(int i=0;i<20;i++)check(policy.sample(-1,-1,false,false,0).tier==3,"missing telemetry cannot unlock");
            for(int tier=3;tier>0;tier--){
                for(int i=0;i<5;i++)check(policy.sample(0,90,false,false,1).tier==tier,"no premature recovery");
                check(policy.sample(0,90,false,false,1).tier==tier-1,"one-tier recovery");
            }
            check(policy.sample(0,7,false,false,1).tier==2,"battery critical");
            check(policy.sample(0,90,false,true,1).tier==2,"memory pressure");
            policy=new ResourceBudget(fps[p],bitrate[p]);
            check(policy.sample(0,90,false,false,3).tier==1,"viewer fan-out");
            int ceiling=policy.current(1).bitrate;
            for(int viewers=1;viewers<=4;viewers++){
                int limit=policy.current(viewers).bitrate;
                check(limit<=ceiling,"per-peer ceiling");
                check((long)limit*viewers<=2L*ceiling,"aggregate video ceiling");
            }
            check(policy.current(4).bitrate<=ceiling/2,"four viewers share the budget immediately");
            check(policy.sample(0,90,true,false,0).tier==1,"power saver");
            Random random=new Random(20261125L+p);
            for(int n=0;n<20000;n++){
                int previous=policy.current().tier;
                ResourceBudget.Decision result=policy.sample(random.nextInt(8)-1,random.nextInt(102)-1,
                    random.nextBoolean(),random.nextInt(10)==0,random.nextInt(5));
                check(result.tier>=0&&result.tier<=3,"bounded tier");
                check(result.fps>=1&&result.fps<=fps[p]&&result.bitrate>=1&&result.bitrate<=bitrate[p],"never exceed user ceiling");
                check(result.tier>=previous-1,"no abrupt upward quality jump");
            }
        }
        System.out.println("PASS ResourceBudgetTest: "+checks+" checks");
    }
}
