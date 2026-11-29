package es.cinemazero;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.*;
import android.view.*;
import android.widget.*;

/** Native remote design primitives, independent of room and Cast state. */
final class CinemaOwnerDesign {
    static final int TEXT=0xffFAF6FF,RAISED=0xff211836,BORDER=0xff42305F;
    private final Activity activity;
    CinemaOwnerDesign(Activity activity){this.activity=activity;}
    int dp(int value){return Math.round(value*activity.getResources().getDisplayMetrics().density);}
    GradientDrawable bg(int color,int stroke,int radius){
        GradientDrawable draw=new GradientDrawable();
        draw.setColor(color);draw.setCornerRadius(dp(radius));
        if(stroke!=0)draw.setStroke(dp(1),stroke);
        return draw;
    }
    GradientDrawable linear(int top,int bottom,int stroke,int radius){
        GradientDrawable draw=new GradientDrawable(
            GradientDrawable.Orientation.TL_BR,new int[]{top,bottom});
        draw.setCornerRadius(dp(radius));
        if(stroke!=0)draw.setStroke(dp(1),stroke);
        return draw;
    }
    TextView text(String value,int size,int color,boolean bold){
        TextView v=new TextView(activity);v.setText(value);v.setTextSize(size);v.setTextColor(color);
        if(bold)v.setTypeface(Typeface.create("sans-serif-medium",Typeface.BOLD));
        v.setPadding(0,dp(5),0,dp(5));return v;
    }
    Button button(String value,boolean prominent){
        Button b=new Button(activity);b.setText(value);b.setAllCaps(false);b.setTextSize(14);
        b.setTextColor(TEXT);
        b.setTypeface(Typeface.create("sans-serif-medium",Typeface.BOLD));
        b.setMinHeight(dp(46));b.setMinimumHeight(dp(46));b.setMinWidth(0);b.setMinimumWidth(0);
        b.setPadding(dp(10),dp(8),dp(10),dp(8));b.setGravity(Gravity.CENTER);
        b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x55CF81FF),
            prominent?linear(0xffC56EFF,0xff8024D5,0xffBD6AFE,23):
                linear(RAISED,0xff171024,BORDER,17),null));
        b.setStateListAnimator(null);
        CinemaMotion.pressFeedback(b);
        return b;
    }
    LinearLayout group(LinearLayout parent){
        LinearLayout card=new LinearLayout(activity);card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(13),dp(13),dp(13),dp(14));
        card.setBackground(linear(0xff271A38,0xff15111E,0xff614481,22));
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,-2);
        params.bottomMargin=dp(13);parent.addView(card,params);return card;
    }
    void add(LinearLayout parent,View child,int margin){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);
        p.bottomMargin=dp(margin);parent.addView(child,p);
    }
    void pair(LinearLayout parent,Button a,Button b){
        LinearLayout row=new LinearLayout(activity);
        row.setOrientation(LinearLayout.HORIZONTAL);
        // Match the tallest wrapped label, never clip text to a fixed height.
        LinearLayout.LayoutParams left=new LinearLayout.LayoutParams(0,-1,1);
        LinearLayout.LayoutParams right=new LinearLayout.LayoutParams(0,-1,1);
        a.setMinHeight(dp(48));a.setMinimumHeight(dp(48));
        b.setMinHeight(dp(48));b.setMinimumHeight(dp(48));
        a.setTextSize(13);b.setTextSize(13);
        row.setBaselineAligned(false);
        left.rightMargin=dp(5);right.leftMargin=dp(5);
        row.addView(a,left);row.addView(b,right);
        add(parent,row,10);
    }
}
