package es.cinemazero;

import android.animation.StateListAnimator;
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
