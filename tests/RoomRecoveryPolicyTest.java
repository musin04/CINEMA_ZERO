import es.cinemazero.core.RoomRecoveryPolicy;

/** Regression: Android may restart a crashed foreground service, but not forever. */
public final class RoomRecoveryPolicyTest {
    private static void check(boolean actual,String reason){
        if(!actual)throw new AssertionError(reason);
    }
    public static void main(String[] args){
        long start=1000;
        check(RoomRecoveryPolicy.canTry(start,start,0),"first recovery permitted");
        check(RoomRecoveryPolicy.canTry(start+250,start,2),"third recovery permitted");
        check(!RoomRecoveryPolicy.canTry(start+500,start,3),"fourth recovery blocked");
        check(RoomRecoveryPolicy.nextAttempt(start+500,start,2)==3,
            "recovery count must increment");
        check(RoomRecoveryPolicy.canTry(start+91_000,start,3),
            "attempt budget restored after long quiet window");
        check(RoomRecoveryPolicy.nextAttempt(start+91_000,start,3)==1,
            "new window must restart count");
        check(RoomRecoveryPolicy.canTry(100,1000,3),
            "Android reboot must reset elapsedRealtime window");
        check(RoomRecoveryPolicy.resetWindow(100,1000),"reboot detected");
        System.out.println("PASS RoomRecoveryPolicyTest: capped crash retries and reboot resets");
    }
}
