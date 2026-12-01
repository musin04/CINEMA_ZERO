package es.cinemazero;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import androidx.media3.common.MediaItem;
import androidx.media3.common.Player;
import androidx.media3.ui.PlayerView;
import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import es.cinemazero.core.RoomHttpServer;
import es.cinemazero.core.SharedRoom;
import es.cinemazero.core.TvRoomLink;
import java.io.*;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

@RunWith(AndroidJUnit4.class)
@androidx.annotation.OptIn(markerClass=androidx.media3.common.util.UnstableApi.class)
public final class TvPlaybackInstrumentedTest {
    @Test public void installedTvReceiverAcceptsWiredDevicesWithoutMicrophones()throws Exception{
        Context context=ApplicationProvider.getApplicationContext();
        android.content.pm.PackageManager packages=context.getPackageManager();
        android.content.pm.FeatureInfo[] features=packages.getPackageInfo(context.getPackageName(),
            android.content.pm.PackageManager.GET_CONFIGURATIONS).reqFeatures;
        assertNotNull(features);
        for(String name:new String[]{android.content.pm.PackageManager.FEATURE_WIFI,android.content.pm.PackageManager.FEATURE_MICROPHONE}){
            boolean optional=false;
            for(android.content.pm.FeatureInfo feature:features){
                if(name.equals(feature.name))optional=(feature.flags&android.content.pm.FeatureInfo.FLAG_REQUIRED)==0;
            }
            assertTrue(name+" must be optional in the installed APK",optional);
        }
    }

    private static <T extends View> T find(View view,Class<T> type,String label){
        if(type.isInstance(view)&&(label==null||((Button)view).getText().toString().contains(label)))return type.cast(view);
        if(view instanceof ViewGroup){
            ViewGroup group=(ViewGroup)view;
            for(int i=0;i<group.getChildCount();i++){
                T match=find(group.getChildAt(i),type,label);
                if(match!=null)return match;
            }
        }
        return null;
    }
    private static Player awaitSource(ActivityScenario<TvRoomActivity> scenario,String expected){
        AtomicReference<Player> selected=new AtomicReference<>();
        long deadline=SystemClock.elapsedRealtime()+12_000;
        do{
            scenario.onActivity(activity->{
                Player player=find(activity.findViewById(android.R.id.content),PlayerView.class,null).getPlayer();
                MediaItem item=player==null?null:player.getCurrentMediaItem();
                if(item!=null&&item.localConfiguration!=null&&expected.equals(item.localConfiguration.uri.toString()))selected.set(player);
            });
            if(selected.get()!=null)return selected.get();
            SystemClock.sleep(80);
        }while(SystemClock.elapsedRealtime()<deadline);
        throw new AssertionError("The TV did not select the expected source");
    }
    @Test public void delayedDiscoveryResultsCannotResurrectLostRooms(){
        android.app.Instrumentation instrument=androidx.test.platform.app.InstrumentationRegistry.getInstrumentation();
        java.util.List<NsdManager.ResolveListener> calls=new java.util.ArrayList<>();
        java.util.List<String> published=new java.util.ArrayList<>();
        CinemaTvResolutionQueue queue=new CinemaTvResolutionQueue(new android.os.Handler(android.os.Looper.getMainLooper()),
            (service,callback)->calls.add(callback),service->published.add(service.getServiceName()));
        NsdServiceInfo a=new NsdServiceInfo(),b=new NsdServiceInfo(),c=new NsdServiceInfo();
        a.setServiceName("Sala A");b.setServiceName("Sala B");c.setServiceName("Sala C");
        instrument.runOnMainSync(()->{
            queue.found(a);queue.found(b);queue.found(b);
            assertEquals(1,calls.size());
            queue.lost(a.getServiceName());calls.get(0).onServiceResolved(a);
        });
        instrument.runOnMainSync(()->{
            assertTrue(published.isEmpty());assertEquals(2,calls.size());
            queue.clear();queue.found(c);
            assertEquals(2,calls.size());
            calls.get(1).onServiceResolved(b);
        });
        instrument.runOnMainSync(()->{
            assertTrue(published.isEmpty());assertEquals(3,calls.size());
            calls.get(2).onServiceResolved(c);
        });
        instrument.runOnMainSync(()->assertEquals(java.util.Collections.singletonList("Sala C"),published));
    }
    @Test public void selectingAnInvitationPreservesTheCurrentRoomAndPlayer()throws Exception{
        Context context=ApplicationProvider.getApplicationContext();
        String address=NetAddresses.localAddress();
        assertNotNull(address);
        File movie=File.createTempFile("tv-playback-",".mp4",context.getCacheDir());
        try{
            try(InputStream in=context.getAssets().open("prueba-cinema-zero.mp4");OutputStream out=new FileOutputStream(movie)){
                byte[] block=new byte[8192];int count;
                while((count=in.read(block))!=-1)out.write(block,0,count);
            }
            SharedRoom room=new SharedRoom("TV test",movie,null);
            long next=room.queue.add("Second","https://media.example.org/second.mp4");
            try(RoomHttpServer server=new RoomHttpServer(room,8765,"<html></html>",new byte[0],
                    (uri,method,range)->{throw new IOException("Fixture has no external media origin");})){
                server.start();
                TvRoomLink.Endpoint active=TvRoomLink.create(address,8765,room.token,room.access.pin);
                Intent intent=new Intent(context,TvRoomActivity.class).setData(Uri.parse(active.roomUrl()+"#pin="+active.pin));
                try(ActivityScenario<TvRoomActivity> scenario=ActivityScenario.launch(intent)){
                    scenario.onActivity(activity->assertTrue(find(activity.findViewById(android.R.id.content),Button.class,"Entrar en la sala").performClick()));
                    Player first=awaitSource(scenario,active.mediaUrl(1));
                    scenario.onActivity(activity->{
                        activity.roomFound("Segunda de prueba",TvRoomLink.fromDiscovery(address,8765,"aaaaaaaabbbbbbbbccccccccddddddddeeeeeeee"));
                        assertTrue(find(activity.findViewById(android.R.id.content),Button.class,"Segunda de prueba").performClick());
                    });
                    room.queueCommand("next",null,null,0);
                    assertSame(first,awaitSource(scenario,active.mediaUrl(next)));
                }
            }
        }finally{movie.delete();}
    }
}
