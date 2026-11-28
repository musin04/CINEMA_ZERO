package es.cinemazero;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.view.ViewGroup;
import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Real Activity lifecycle smoke tests on an emulator. No remote media or production services. */
@RunWith(AndroidJUnit4.class)
public final class ActivityLifecycleInstrumentedTest {
    private static void grantNotifications(){
        if(Build.VERSION.SDK_INT>=33){
            Context context=ApplicationProvider.getApplicationContext();
            InstrumentationRegistry.getInstrumentation().getUiAutomation()
                .grantRuntimePermission(context.getPackageName(),Manifest.permission.POST_NOTIFICATIONS);
        }
    }
    private static void assertContent(android.app.Activity activity){
        assertFalse(activity.isFinishing());
        ViewGroup content=activity.findViewById(android.R.id.content);
        assertNotNull(content);
        assertTrue(content.getChildCount()>0);
    }
    @Test public void mainSurvivesRecreation(){
        grantNotifications();
        try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class)){
            scenario.onActivity(ActivityLifecycleInstrumentedTest::assertContent);
            scenario.recreate();
            scenario.onActivity(ActivityLifecycleInstrumentedTest::assertContent);
        }
    }
    @Test public void tvReceiverSurvivesRecreation(){
        try(ActivityScenario<TvRoomActivity> scenario=ActivityScenario.launch(TvRoomActivity.class)){
            scenario.onActivity(ActivityLifecycleInstrumentedTest::assertContent);
            scenario.recreate();
            scenario.onActivity(ActivityLifecycleInstrumentedTest::assertContent);
        }
    }
}
