package es.cinemazero;

import android.app.Activity;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** Lightweight foreground notices; Android owns the fallback when no Activity is visible. */
final class CinemaNotice {
    private static final String TAG="cinema.obsidian.notice";
    private final Activity activity;
    private final CharSequence message;
    private final int duration;
    private CinemaNotice(Activity a,CharSequence m,int d){activity=a;message=m;duration=d;}
    static CinemaNotice makeText(Activity a,CharSequence m,int d){return new CinemaNotice(a,m,d);}
    private static int toneFor(CharSequence message){String s=message.toString().toLowerCase(java.util.Locale.ROOT);return s.startsWith("no se")||s.startsWith("no hay")||s.contains("denegado")?0xffA64B65:s.contains("copiado")?0xff2A9B76:0xff7751A4;}
    private int dp(int n){return Math.round(n*activity.getResources().getDisplayMetrics().density);}
    void show(){
        if(Looper.myLooper()!=Looper.getMainLooper()){activity.runOnUiThread(this::show);return;}
        if(activity.isFinishing()||activity.isDestroyed())return;
        View content=activity.findViewById(android.R.id.content);
        if(!(content instanceof FrameLayout)||!activity.hasWindowFocus()||!content.isAttachedToWindow()){
            Toast.makeText(activity,message,duration).show();return;
        }
        FrameLayout root=(FrameLayout)content;
        View previous=root.findViewWithTag(TAG);if(previous!=null)root.removeView(previous);
        LinearLayout notice=new LinearLayout(activity);notice.setTag(TAG);notice.setOrientation(LinearLayout.HORIZONTAL);
        notice.setGravity(Gravity.CENTER_VERTICAL);notice.setPadding(dp(14),dp(12),dp(14),dp(12));notice.setElevation(dp(8));
        GradientDrawable bg=new GradientDrawable(GradientDrawable.Orientation.TL_BR,new int[]{CinemaDialog.CARD,CinemaDialog.SURFACE});bg.setCornerRadius(dp(14));bg.setStroke(dp(1),toneFor(message));notice.setBackground(bg);
        String lower=message.toString().toLowerCase(java.util.Locale.ROOT);
        boolean error=lower.startsWith("no se")||lower.startsWith("no hay")||lower.contains("denegado");
        boolean success=lower.contains("copiado");
        int tone=error?0xffFA5879:success?0xff28CE83:CinemaDialog.ACCENT;
        View bar=new View(activity);GradientDrawable stripe=new GradientDrawable();stripe.setColor(tone);stripe.setCornerRadius(dp(2));bar.setBackground(stripe);
        LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(dp(3),dp(28));bp.rightMargin=dp(12);notice.addView(bar,bp);
        bar.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        TextView label=new TextView(activity);label.setText(message);label.setTextColor(CinemaDialog.TEXT);label.setTextSize(14);
        label.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));label.setLineSpacing(dp(3),1f);
        notice.addView(label,new LinearLayout.LayoutParams(0,-2,1));
        notice.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        int available=root.getWidth()>0?root.getWidth():activity.getResources().getDisplayMetrics().widthPixels;
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(Math.min(dp(440),Math.max(dp(120),available-dp(32))),-2,Gravity.TOP|Gravity.CENTER_HORIZONTAL);
        WindowInsets insets=root.getRootWindowInsets();lp.topMargin=dp(12)+(insets==null?0:insets.getSystemWindowInsetTop());
        root.addView(notice,lp);
        if(android.animation.ValueAnimator.areAnimatorsEnabled()){
            notice.setAlpha(0f);notice.setTranslationY(-dp(8));notice.animate().alpha(1f).translationY(0).setDuration(140).start();
        }
        int delay=duration==Toast.LENGTH_LONG?3500:2200;
        if(android.os.Build.VERSION.SDK_INT>=29){
            android.view.accessibility.AccessibilityManager am=activity.getSystemService(android.view.accessibility.AccessibilityManager.class);
            if(am!=null)delay=am.getRecommendedTimeoutMillis(delay,android.view.accessibility.AccessibilityManager.FLAG_CONTENT_TEXT);
        }
        notice.postDelayed(()->{if(notice.getParent()==root)root.removeView(notice);},delay);
    }
}
