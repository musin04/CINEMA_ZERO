package es.cinemazero;

import android.animation.StateListAnimator;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.Manifest;
import android.os.Build;
import android.widget.FrameLayout;
import androidx.test.core.app.ActivityScenario;
import android.content.Context;
import android.view.View;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Actual Android widgets: visual feedback must never gate a user action. */
@RunWith(AndroidJUnit4.class)
public final class CinemaMotionInstrumentedTest {
    private static Bitmap drawSeal(InviteSeal seal,int state){
        seal.setState(state);
        Bitmap frame=Bitmap.createBitmap(seal.getWidth(),seal.getHeight(),Bitmap.Config.ARGB_8888);
        seal.draw(new Canvas(frame));
        return frame;
    }

    @Test public void invitationSealKeepsItsColorsAndStatesAcrossRedraws(){
        InstrumentationRegistry.getInstrumentation().runOnMainSync(()->{
            InviteSeal seal=new InviteSeal(ApplicationProvider.getApplicationContext());
            for(int scale:new int[]{1,2}){
                seal.layout(0,0,180*scale,148*scale);
                Bitmap idle=drawSeal(seal,0),preparing=drawSeal(seal,1),active=drawSeal(seal,2);
                Bitmap failed=drawSeal(seal,3),restored=drawSeal(seal,0);
                try{
                    assertEquals(0,idle.getPixel(0,0));
                    assertEquals(0xffF0B9FF,preparing.getPixel(85*scale,86*scale));
                    assertEquals(0xffFF9EAF,failed.getPixel(90*scale,74*scale));
                    assertFalse(idle.sameAs(preparing));
                    assertTrue(preparing.sameAs(active));
                    assertFalse(active.sameAs(failed));
                    assertTrue(idle.sameAs(restored));
                }finally{
                    idle.recycle();preparing.recycle();active.recycle();failed.recycle();restored.recycle();
                }
            }
        });
    }

    @Test public void visibilityAndClicksRemainSynchronous(){
        InstrumentationRegistry.getInstrumentation().runOnMainSync(()->{
            Context context=ApplicationProvider.getApplicationContext();
            View view=new View(context);
            int[] clicks={0};
            view.setOnClickListener(v->clicks[0]++);
            CinemaMotion.pressFeedback(view);
            if(CinemaMotion.enabled())assertNotNull(view.getStateListAnimator());
            assertTrue(view.performClick());
            assertEquals(1,clicks[0]);
            for(int i=0;i<20;i++){
                view.setAlpha(.5f);
                CinemaMotion.visible(view,false);
                assertEquals(View.GONE,view.getVisibility());
                assertEquals(1f,view.getAlpha(),0f);
                CinemaMotion.visible(view,true);
                assertEquals(View.VISIBLE,view.getVisibility());
                // A detached view never begins a decorative animation.
                assertEquals(1f,view.getAlpha(),0f);
            }
            CinemaMotion.tvFocus(view,true);
            assertEquals(1f,view.getScaleX(),0f);
            assertEquals(1f,view.getScaleY(),0f);
            assertTrue(view.performClick());
            assertEquals(2,clicks[0]);
        });
    }

    @Test public void rapidAttachedVisibilityNeverLeavesStaleOutgoingContent(){
        Context context=ApplicationProvider.getApplicationContext();
        if(Build.VERSION.SDK_INT>=33){
            InstrumentationRegistry.getInstrumentation().getUiAutomation()
                .grantRuntimePermission(context.getPackageName(),Manifest.permission.POST_NOTIFICATIONS);
        }
        try(ActivityScenario<MainActivity> scenario=ActivityScenario.launch(MainActivity.class)){
            scenario.onActivity(activity->{
                FrameLayout content=activity.findViewById(android.R.id.content);
                View panel=new View(activity);
                content.addView(panel,new FrameLayout.LayoutParams(1,1));
                try{
                    for(int i=0;i<20;i++){
                        CinemaMotion.visible(panel,false);
                        assertEquals(View.GONE,panel.getVisibility());
                        assertEquals(1f,panel.getAlpha(),0f);
                        CinemaMotion.visible(panel,true);
                        assertEquals(View.VISIBLE,panel.getVisibility());
                        if(!CinemaMotion.enabled())assertEquals(1f,panel.getAlpha(),0f);
                    }
                    CinemaMotion.visible(panel,false);
                    assertEquals(View.GONE,panel.getVisibility());
                    assertEquals(1f,panel.getAlpha(),0f);
                }finally{content.removeView(panel);}
            });
        }
    }

    @Test public void existingStateAnimatorIsNeverOverwritten(){
        InstrumentationRegistry.getInstrumentation().runOnMainSync(()->{
            View view=new View(ApplicationProvider.getApplicationContext());
            StateListAnimator existing=new StateListAnimator();
            view.setStateListAnimator(existing);
            CinemaMotion.pressFeedback(view);
            assertSame(existing,view.getStateListAnimator());
        });
    }
}
