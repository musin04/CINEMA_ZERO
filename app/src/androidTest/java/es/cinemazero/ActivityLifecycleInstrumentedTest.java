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
    @Test public void onlyTheCurrentLanProbeAdvancesRoomCreation()throws Exception{
        grantNotifications();
        try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class)){
            java.util.concurrent.CountDownLatch completed=new java.util.concurrent.CountDownLatch(1);
            java.util.concurrent.atomic.AtomicInteger stale=new java.util.concurrent.atomic.AtomicInteger();
            java.util.concurrent.atomic.AtomicBoolean readyOnMain=new java.util.concurrent.atomic.AtomicBoolean();
            CinemaRoomReachability[] probe=new CinemaRoomReachability[1];
            try{
                scenario.onActivity(activity->{
                    probe[0]=new CinemaRoomReachability(activity,new android.os.Handler(android.os.Looper.getMainLooper()),
                        ()->0,()->0,()->"",()->"",token->false,()->{});
                    probe[0].beforeRoomStart(stale::incrementAndGet,stale::incrementAndGet);
                    probe[0].invalidate();
                    probe[0].beforeRoomStart(()->{
                        readyOnMain.set(android.os.Looper.myLooper()==android.os.Looper.getMainLooper());
                        completed.countDown();
                    },completed::countDown);
                });
                assertTrue("The current LAN probe must finish",completed.await(10,java.util.concurrent.TimeUnit.SECONDS));
                assertTrue("The emulator LAN was ready on the UI thread",readyOnMain.get());
                assertEquals(0,stale.get());
            }finally{scenario.onActivity(activity->{if(probe[0]!=null)probe[0].close();});}
        }
    }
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
    @Test public void ownerControllerSurvivesRecreation()throws Exception{
        Context context=ApplicationProvider.getApplicationContext();
        String address=NetAddresses.localAddress();
        assertNotNull("Test device must expose a private LAN address",address);
        java.io.File media=java.io.File.createTempFile("controller-fixture",".mp4",context.getCacheDir());
        try{
            try(java.io.FileOutputStream out=new java.io.FileOutputStream(media)){out.write(new byte[]{1,2,3,4});}
            es.cinemazero.core.SharedRoom room=new es.cinemazero.core.SharedRoom("Controller fixture",media,null);
            try(es.cinemazero.core.RoomHttpServer server=new es.cinemazero.core.RoomHttpServer(room,8765,"<html></html>")){
                server.start();
                String invite="http://"+address+":8765"+server.path()+"#pin="+room.access.pin+"&owner="+room.access.ownerSecret;
                Intent intent=new Intent(context,RemoteControlActivity.class).putExtra(RemoteControlActivity.EXTRA_OWNER_INVITE,invite);
                try(ActivityScenario<RemoteControlActivity> scenario=ActivityScenario.launch(intent)){
                    scenario.onActivity(ActivityLifecycleInstrumentedTest::assertContent);
                    scenario.recreate();
                    scenario.onActivity(ActivityLifecycleInstrumentedTest::assertContent);
                }
            }
        }finally{media.delete();}
    }
}
