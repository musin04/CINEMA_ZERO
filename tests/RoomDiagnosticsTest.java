import es.cinemazero.core.RoomDiagnostics;
import es.cinemazero.core.RoomDiagnostics.Code;
import java.util.concurrent.atomic.AtomicLong;

public final class RoomDiagnosticsTest {
    private static int checks;
    private static void check(boolean condition,String label){
        checks++;if(!condition)throw new AssertionError(label);
    }
    public static void main(String[] args){
        AtomicLong time=new AtomicLong();
        RoomDiagnostics d=new RoomDiagnostics(time::get);
        check(d.probableCause()==null,"empty evidence");
        d.record(Code.LIVE_FAILURE);
        d.record(Code.STORAGE_FAILURE);
        d.record(Code.HTTP_SATURATED);
        check(d.probableCause()==Code.STORAGE_FAILURE,"higher severity before symptom");
        d.record(Code.LISTENER_EXHAUSTED);
        d.recovered(Code.STORAGE_FAILURE,Code.STORAGE_RECOVERED);
        check(d.probableCause()==Code.LISTENER_EXHAUSTED,"independent recovery");
        d.record(Code.LISTENER_RECOVERED);
        check(d.probableCause()==Code.HTTP_SATURATED,"latest equal severity");
        d.recovered(Code.LIVE_FAILURE,Code.LIVE_RECOVERED);
        time.set(60_000_000_000L);
        check(d.probableCause()==null,"exact expiry of transient evidence");
        d.record(Code.STORAGE_ROLLBACK_FAILED);
        time.addAndGet(600_000_000_000L);
        check(d.probableCause()==Code.STORAGE_ROLLBACK_FAILED,"critical evidence survives transient window");
        for(int i=0;i<10000;i++)d.record(Code.MEDIA_SATURATED);
        String json=d.toJson();
        check(json.contains("\"MEDIA_SATURATED\":10000"),"cumulative count survives eviction");
        check(json.split("\"elapsedMs\"",-1).length-1==64,"bounded history");
        check(d.probableCause()==Code.STORAGE_ROLLBACK_FAILED,"noise cannot erase critical evidence");
        check(json.length()<16000,"bounded diagnostic payload");
        check(!json.contains("cookie")&&!json.contains("ownerSecret"),"no credential fields");
        System.out.println("PASS RoomDiagnosticsTest: "+checks+" checks");
    }
}
