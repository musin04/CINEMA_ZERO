package es.cinemazero;

import android.Manifest;
import android.content.Context;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import androidx.test.core.app.ActivityScenario;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import java.util.ArrayList;
import java.util.List;

/** Exercise extracted native views with real Android widgets and isolated action callbacks. */
@RunWith(AndroidJUnit4.class)
public final class ExtractedViewsInstrumentedTest {
    private static void grantNotifications(){
        if(Build.VERSION.SDK_INT>=33){
            Context context=ApplicationProvider.getApplicationContext();
            InstrumentationRegistry.getInstrumentation().getUiAutomation()
                .grantRuntimePermission(context.getPackageName(),Manifest.permission.POST_NOTIFICATIONS);
        }
    }
    private static View findText(View view,String text){
        if(view instanceof TextView&&text.contentEquals(((TextView)view).getText()))return view;
        if(view instanceof ViewGroup){
            ViewGroup group=(ViewGroup)view;
            for(int i=0;i<group.getChildCount();i++){
                View found=findText(group.getChildAt(i),text);
                if(found!=null)return found;
            }
        }
        return null;
    }
    private static View findDescription(View view,String description){
        if(description.contentEquals(view.getContentDescription()==null?"":view.getContentDescription()))return view;
        if(view instanceof ViewGroup){
            ViewGroup group=(ViewGroup)view;
            for(int i=0;i<group.getChildCount();i++){
                View found=findDescription(group.getChildAt(i),description);
                if(found!=null)return found;
            }
        }
        return null;
    }
    @Test public void settingsKeepExactlyOneCategoryVisible(){
        grantNotifications();
        try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class)){
            scenario.onActivity(activity->{
                List<String> events=new ArrayList<>();
                CinemaSettingsView settings=new CinemaSettingsView(activity,new CinemaUiFactory(activity),new CinemaSettingsView.Actions(){
                    public String currentRoomUrl(){return null;}
                    public String ownerRoomUrl(){return null;}
                    public boolean isActiveRoom(){return false;}
                    public void showSession(int step){events.add("session:"+step);}
                    public void withReachableRoom(Runnable action){fail("No room must not request an invite probe");}
                    public void openEcosystem(){events.add("ecosystem");}
                    public void shareTabletLink(){events.add("tablet-link");}
                    public void openTabletCompanion(){events.add("tablet");}
                    public void scrollToTop(){events.add("scroll");}
                });
                LinearLayout root=new LinearLayout(activity);
                settings.build(root);
                View hub=root.getChildAt(0);
                LinearLayout details=(LinearLayout)root.getChildAt(1);
                assertEquals(-1,settings.category());
                assertEquals(View.VISIBLE,hub.getVisibility());
                assertEquals(View.GONE,details.getVisibility());
                for(int category=0;category<4;category++){
                    settings.showCategory(category);
                    assertEquals(category,settings.category());
                    assertEquals(View.GONE,hub.getVisibility());
                    assertEquals(View.VISIBLE,details.getVisibility());
                    for(int i=0;i<4;i++)assertEquals(i==category?View.VISIBLE:View.GONE,details.getChildAt(i+1).getVisibility());
                }
                View pin=findText(details,"▶  Revisar PIN e invitaciones");
                assertNotNull(pin);assertTrue(pin.performClick());assertTrue(events.contains("session:2"));
                settings.showCategory(99);assertEquals(3,settings.category());
                assertTrue(details.getChildAt(0).performClick());
                assertEquals(-1,settings.category());assertEquals(View.VISIBLE,hub.getVisibility());
            });
        }
    }
    @Test public void sourcePickerKeepsControlsAndRoutesActions(){
        grantNotifications();
        try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class)){
            scenario.onActivity(activity->{
                List<String> events=new ArrayList<>();
                CinemaSourceView source=new CinemaSourceView(activity,new CinemaUiFactory(activity),new CinemaSourceView.Actions(){
                    public void chooseVideo(){events.add("choose");}
                    public void cancelImportOrConversion(){events.add("cancel");}
                    public void openNativePreview(){events.add("preview");}
                    public void convertLocalVideo(boolean startAfter){events.add("convert:"+startAfter);}
                    public void loadDemo(){events.add("demo");}
                    public void showSourcePicker(int mode){events.add("mode:"+mode);}
                    public void updateSourceMode(){events.add("update");}
                });
                LinearLayout root=new LinearLayout(activity);
                source.build(root);
                source.select(0);
                View files=(View)source.browseButton().getParent(),links=(View)source.urlInput().getParent();
                assertEquals(View.VISIBLE,files.getVisibility());assertEquals(View.GONE,links.getVisibility());
                assertTrue(source.browseButton().performClick());
                assertEquals(View.GONE,source.cancelButton().getVisibility());
                source.select(1);
                assertEquals(View.GONE,files.getVisibility());assertEquals(View.VISIBLE,links.getVisibility());
                source.urlInput().setText("https://example.org/movie.mp4");
                source.toolsToggle().performClick();
                assertTrue(source.convertButton().performClick());
                assertTrue(events.contains("choose"));assertTrue(events.contains("update"));assertTrue(events.contains("convert:false"));
            });
        }
    }
    @Test public void invitationsDoNotExposeOwnerActionsBeforeCredentials(){
        grantNotifications();
        try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class)){
            scenario.onActivity(activity->{
                List<String> events=new ArrayList<>();
                String[] urls={null,null};boolean[] active={false};
                CinemaInvitationView invitation=new CinemaInvitationView(activity,new CinemaUiFactory(activity),new CinemaInvitationView.Actions(){
                    public String currentRoomUrl(){return urls[0];}
                    public String ownerRoomUrl(){return urls[1];}
                    public boolean isActiveRoom(){return active[0];}
                    public void openEcosystem(){events.add("owner");}
                    public void showSessionStep(int step){events.add("step:"+step);}
                    public void startGuidedScreenShare(){events.add("live");}
                });
                LinearLayout root=new LinearLayout(activity),staging=new LinearLayout(activity),drawer=new LinearLayout(activity);
                TextView link=new TextView(activity),pin=new TextView(activity),notice=new TextView(activity);
                Button qr=new Button(activity),copy=new Button(activity),share=new Button(activity),open=new Button(activity);
                ImageView image=new ImageView(activity);drawer.addView(image);
                for(View control:new View[]{link,pin,notice,qr,drawer,copy,share,open})staging.addView(control);
                invitation.build(root,link,pin,notice,qr,drawer,image,copy,share,open);
                View owner=findDescription(root,"Abrir el mando del anfitrión para reproducir o pausar la sala");
                assertNotNull("Playback action must remain discoverable by its accessible label",owner);
                assertTrue(owner instanceof Button);
                invitation.render("DETENIDO",false,false,false,"",null,null);
                assertEquals("—",pin.getText().toString());assertEquals(View.GONE,share.getVisibility());assertEquals(View.GONE,owner.getVisibility());
                active[0]=true;
                invitation.render("EMITIENDO",true,false,false,"123456",null,null);
                assertEquals("123456",pin.getText().toString());assertEquals(View.GONE,share.getVisibility());assertEquals(View.GONE,owner.getVisibility());
                urls[0]="http://192.0.2.1/room/fixture#pin=123456";
                invitation.render("EMITIENDO",true,false,false,"123456",urls[0],null);
                assertEquals(View.VISIBLE,share.getVisibility());assertTrue(share.isEnabled());assertEquals(View.GONE,owner.getVisibility());assertFalse(owner.isEnabled());
                urls[1]=urls[0]+"&owner=fixture";
                invitation.render("EMITIENDO",true,false,false,"123456",urls[0],urls[1]);
                assertEquals(View.VISIBLE,owner.getVisibility());assertTrue(owner.isEnabled());assertTrue(owner.performClick());
                assertEquals(java.util.Collections.singletonList("owner"),events);
                active[0]=false;urls[0]=null;urls[1]=null;
                invitation.render("DETENIDO",false,false,false,"",null,null);
                assertEquals("—",pin.getText().toString());assertFalse(copy.isEnabled());assertFalse(owner.isEnabled());assertEquals(View.GONE,drawer.getVisibility());
            });
        }
    }
}
