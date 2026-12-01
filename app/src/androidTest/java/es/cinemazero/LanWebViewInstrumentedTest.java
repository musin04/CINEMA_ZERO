package es.cinemazero;

import android.content.Context;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.io.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import es.cinemazero.core.RoomHttpServer;
import es.cinemazero.core.SharedRoom;
import static org.junit.Assert.*;

/** Actual Android WebView, actual generated HTML and authenticated JVM HTTP room. */
@RunWith(AndroidJUnit4.class)
public final class LanWebViewInstrumentedTest {
    private static String evaluate(WebView view,String script)throws Exception{
        CountDownLatch done=new CountDownLatch(1);
        AtomicReference<String> result=new AtomicReference<>();
        InstrumentationRegistry.getInstrumentation().runOnMainSync(()->view.evaluateJavascript(script,value->{result.set(value);done.countDown();}));
        assertTrue("WebView evaluation timed out",done.await(10,TimeUnit.SECONDS));
        return result.get();
    }
    private static void waitTrue(WebView view,String script)throws Exception{
        long until=android.os.SystemClock.elapsedRealtime()+20000L;
        while(android.os.SystemClock.elapsedRealtime()<until){
            if("true".equals(evaluate(view,script))){
                // A DOM change may precede the compositor's first room or sheet frame.
                CountDownLatch ready=new CountDownLatch(1);
                InstrumentationRegistry.getInstrumentation().runOnMainSync(()->view.postVisualStateCallback(0,
                    new WebView.VisualStateCallback(){
                        @Override public void onComplete(long requestId){ready.countDown();}
                    }));
                long remaining=Math.max(0L,until-android.os.SystemClock.elapsedRealtime());
                assertTrue("WebView state was not ready to draw",ready.await(remaining,TimeUnit.MILLISECONDS));
                return;
            }
            Thread.sleep(150);
        }
        fail("WebView did not reach expected state");
    }
    @Test public void actualRoomChatOpensAndCloses()throws Exception{
        Context context=ApplicationProvider.getApplicationContext();
        if(android.os.Build.VERSION.SDK_INT>=33)InstrumentationRegistry.getInstrumentation().getUiAutomation()
            .grantRuntimePermission(context.getPackageName(),android.Manifest.permission.POST_NOTIFICATIONS);
        File media=File.createTempFile("webview-fixture",".mp4",context.getCacheDir());
        try{
            try(InputStream in=context.getAssets().open("prueba-cinema-zero.mp4");OutputStream out=new FileOutputStream(media)){
                byte[] buffer=new byte[16384];int n;while((n=in.read(buffer))!=-1)out.write(buffer,0,n);
            }
            String html;
            try(InputStream in=context.getAssets().open("watch.html");ByteArrayOutputStream out=new ByteArrayOutputStream()){
                byte[] buffer=new byte[16384];int n;while((n=in.read(buffer))!=-1)out.write(buffer,0,n);
                html=out.toString("UTF-8");
            }
            SharedRoom room=new SharedRoom("WebView fixture",media,null);
            try(RoomHttpServer server=new RoomHttpServer(room,0,html);
                ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class)){
                server.start();
                AtomicReference<WebView> ref=new AtomicReference<>();
                CountDownLatch loaded=new CountDownLatch(1);
                scenario.onActivity(activity->{
                    WebView view=new WebView(activity);ref.set(view);
                    view.getSettings().setJavaScriptEnabled(true);
                    view.getSettings().setDomStorageEnabled(true);
                    view.setWebViewClient(new WebViewClient(){
                        @Override public void onPageFinished(WebView web,String url){loaded.countDown();}
                    });
                    activity.setContentView(view);
                    view.loadUrl("http://127.0.0.1:"+server.port()+server.path()+"#pin="+room.access.pin+"&owner="+room.access.ownerSecret);
                });
                WebView web=ref.get();
                try{
                    assertTrue("LAN room failed to load",loaded.await(20,TimeUnit.SECONDS));
                    evaluate(web,"if(!document.getElementById('accessGate').hidden&&!document.getElementById('enterRoom').disabled)document.getElementById('enterRoom').click()");
                    waitTrue(web,"typeof roomAuthorized!=='undefined'&&roomAuthorized");
                    evaluate(web,"document.getElementById('cinemaChat').click()");
                    waitTrue(web,"document.getElementById('cinemaSocialSheet').open&&document.body.classList.contains('cinema-social-open')");
                    evaluate(web,"document.getElementById('cinemaSideClose').click()");
                    waitTrue(web,"!document.getElementById('cinemaSocialSheet').open&&!document.body.classList.contains('cinema-social-open')");
                }finally{
                    scenario.onActivity(activity->{web.stopLoading();activity.setContentView(new android.widget.FrameLayout(activity));web.destroy();});
                }
            }
        }finally{media.delete();}
    }
}
