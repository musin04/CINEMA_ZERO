package es.cinemazero;

import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.animation.StateListAnimator;
import android.animation.ValueAnimator;
import android.view.View;
import android.view.animation.PathInterpolator;

/**
 * Imperial motion tokens. Visual feedback only: never defer a click, a
 * visibility change, media control, permission request or network operation.
 * No global listeners, repeating timers, bitmap copies or hardware layers.
 */
final class CinemaMotion {
    static final long ENTER_MS=190L, PRESS_MS=85L, RELEASE_MS=145L, FOCUS_MS=130L;
    static final float PRESSED_SCALE=.985f, TV_FOCUS_SCALE=1.025f;
    private static final PathInterpolator EASE=new PathInterpolator(.2f,.75f,.25f,1f);
    private CinemaMotion(){}

    static boolean enabled(){return ValueAnimator.areAnimatorsEnabled();}

    // Visibility is committed synchronously, including when a user taps again
    // mid-transition. The outgoing view cannot intercept clicks or focus.
    static void visible(View view,boolean visible){
        if(view==null)return;
        final int target=visible?View.VISIBLE:View.GONE;
        if(view.getVisibility()==target)return;
        view.animate().cancel();
        view.setAlpha(1f);
        view.setVisibility(target);
        if(visible)reveal(view);
    }

    static void reveal(View view){
        view.animate().cancel();
        view.setAlpha(1f);
        if(!enabled()||!view.isAttachedToWindow()||!view.isShown())return;
        view.setAlpha(.84f);
        view.animate().alpha(1f).setDuration(ENTER_MS).setInterpolator(EASE).start();
    }

    // Only install on primitives without another state animator; retain
    // existing elevation, focus, ripple and accessibility behavior.
    static void pressFeedback(View view){
        if(!enabled()||view.getStateListAnimator()!=null)return;
        StateListAnimator states=new StateListAnimator();
        states.addState(new int[]{-android.R.attr.state_enabled},scale(view,1f,0L));
        states.addState(new int[]{android.R.attr.state_pressed,android.R.attr.state_enabled},
            scale(view,PRESSED_SCALE,PRESS_MS));
        states.addState(new int[]{},scale(view,1f,RELEASE_MS));
        view.setStateListAnimator(states);
    }

    private static ObjectAnimator scale(View view,float value,long duration){
        ObjectAnimator animator=ObjectAnimator.ofPropertyValuesHolder(view,
            PropertyValuesHolder.ofFloat(View.SCALE_X,value),
            PropertyValuesHolder.ofFloat(View.SCALE_Y,value));
        animator.setDuration(duration);animator.setInterpolator(EASE);
        return animator;
    }

    // Keep TV's existing focused border and D-pad behavior. No scale in
    // reduced-motion mode and no competing press animator on this control.
    static void tvFocus(View view,boolean focused){
        view.animate().cancel();
        if(!enabled()||!view.isAttachedToWindow()||!view.isShown()){
            view.setScaleX(1f);view.setScaleY(1f);return;
        }
        float target=focused?TV_FOCUS_SCALE:1f;
        view.animate().scaleX(target).scaleY(target).setDuration(FOCUS_MS)
            .setInterpolator(EASE).start();
    }
}
