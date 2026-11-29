package es.cinemazero;

import android.Manifest;
import android.content.Context;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.List;

/** Real view construction and callback routing, independent of room/network services. */
@RunWith(AndroidJUnit4.class)
public final class HomeViewInstrumentedTest {
    private static View findDescription(View view,String prefix){
        CharSequence description=view.getContentDescription();
        if(description!=null&&description.toString().startsWith(prefix))return view;
        if(view instanceof ViewGroup){
            ViewGroup group=(ViewGroup)view;
            for(int i=0;i<group.getChildCount();i++){
                View found=findDescription(group.getChildAt(i),prefix);
                if(found!=null)return found;
            }
        }
        return null;
    }
    @Test public void actualHomeViewRoutesActionsAndRetainsStructure(){
        if(Build.VERSION.SDK_INT>=33){
            Context context=ApplicationProvider.getApplicationContext();
            InstrumentationRegistry.getInstrumentation().getUiAutomation()
                .grantRuntimePermission(context.getPackageName(),Manifest.permission.POST_NOTIFICATIONS);
        }
        try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class)){
            scenario.onActivity(activity->{
                List<String> events=new ArrayList<>();
                CinemaHomeView home=new CinemaHomeView(activity,new CinemaUiFactory(activity),new CinemaHomeView.Actions(){
                    public void showTab(int selected){events.add("tab:"+selected);}
                    public void showSession(int step){events.add("session:"+step);}
                    public void showOneTapSources(){events.add("sources");}
                    public boolean isActiveRoom(){return false;}
                    public void openSalaViva(){events.add("social");}
                    public void openEcosystem(){events.add("ecosystem");}
                    public void startOneTap(){events.add("one-tap");}
                    public void startGuidedScreenShare(){events.add("live");}
                    public void quickSource(int mode){events.add("source:"+mode);}
                    public void joinTv(){events.add("join-tv");}
                });
                LinearLayout body=new LinearLayout(activity);body.setOrientation(LinearLayout.VERTICAL);
                CinemaHomeView.Feature feature=home.buildFeature(body);
                View gap=new View(activity);body.addView(gap);
                CinemaHomeView.Overview overview=home.buildOverview(body,feature.root);
                assertSame(feature.root,body.getChildAt(0));
                assertSame(overview.status.getParent(),body.getChildAt(1));
                assertSame(gap,body.getChildAt(2));
                assertEquals(View.GONE,feature.continueCard.getVisibility());
                assertTrue(feature.primary.performClick());
                for(String label:new String[]{"Vídeo local.","Enlace.","Demostración.","LIVE Share."}){
                    View action=findDescription(feature.root,label);
                    assertNotNull(label,action);
                    assertTrue(action.performClick());
                }
                assertEquals(java.util.Arrays.asList("one-tap","source:0","source:1","source:2","live"),events);
            });
        }
    }
}
