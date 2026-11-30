import org.junit.Test;
import static org.junit.Assert.*;
import es.cinemazero.core.PlaybackControlPolicy;
import es.cinemazero.core.ResourceBudget;
import es.cinemazero.core.RoomRecoveryPolicy;

public final class CorePolicyCoverageTest {
    @Test public void actualPlaybackPolicy(){PlaybackControlPolicyTest.main(new String[0]);}
    @Test public void actualBudget(){ResourceBudgetTest.main(new String[0]);}
    @Test public void actualRecovery(){RoomRecoveryPolicyTest.main(new String[0]);}
    @Test public void invalidCeilings(){
        assertThrows(IllegalArgumentException.class,()->new ResourceBudget(0,100));
        assertThrows(IllegalArgumentException.class,()->new ResourceBudget(30,0));
        assertEquals(1,new ResourceBudget(1,1).current(4).bitrate);
    }
    @Test public void recoveryBoundary(){
        assertTrue(RoomRecoveryPolicy.resetWindow(0,0));
        assertFalse(RoomRecoveryPolicy.resetWindow(91000,1000));
        assertTrue(RoomRecoveryPolicy.resetWindow(91001,1000));
        assertEquals(1,RoomRecoveryPolicy.nextAttempt(1000,1000,-1));
    }
}
