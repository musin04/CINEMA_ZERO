package es.cinemazero;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.view.Gravity;
import android.widget.*;

/** Native Cinema Pro visual primitives; no service, playback or room state. */
final class CinemaUiFactory {
    private final Context context;
    CinemaUiFactory(Context context){this.context=context;}
    static final int CZ_BG=0xff0C0918;
    static final int CZ_HEADER=0xff100B20;
    static final int CZ_SURFACE=0xff14102E;
    static final int CZ_RAISED=0xff211836;
    static final int CZ_INPUT=0xff161129;
    static final int CZ_BORDER=0xff42305F;
    static final int CZ_BORDER_SOFT=0xff352848;
    static final int CZ_TEXT=0xffFAF6FF;
    static final int CZ_MUTED=0xffC6BBD6;
    static final int CZ_ACCENT=0xffB174FF;
    static final int CZ_SUCCESS=0xff59E09F;
    static final int CZ_ERROR=0xffFF9EAF;
    static final int CZ_PRIMARY_INK=0xff190D29;
    static final int CZ_QR_BORDER=0xffE4D7F6;
    static final int CZ_GOLD=0xffFFCC82;
    static final int CZ_MINT=0xff82E9BA;
    static final int CZ_LILAC=0xffD99AFF;
    static final int CZ_CORAL=0xffFF9EBF;
    static final int CZ_BLUE=0xffC597FF;
    int dp(float number) { return Math.round(number * context.getResources().getDisplayMetrics().density); }
    TextView text(String content, int size, int color) {
        TextView v = new TextView(context);
        v.setText(content); v.setTextSize(size); v.setTextColor(color);
        v.setPadding(0, dp(5), 0, dp(5));
        return v;
    }
    Button button(String title) {
        Button b = new Button(context); b.setText(title); b.setAllCaps(false);
        b.setMinWidth(0);b.setMinimumWidth(0);b.setMinHeight(dp(48));b.setMinimumHeight(dp(48));
        b.setGravity(Gravity.CENTER);b.setBreakStrategy(android.graphics.text.LineBreaker.BREAK_STRATEGY_SIMPLE);
        return b;
    }

    android.graphics.drawable.GradientDrawable rounded(int fill, int border, int radius) {
        android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(dp(radius));
        if(border != 0) d.setStroke(dp(1),border);
        return d;
    }
    TextView kicker(String label) {
        TextView t=text(label,11,CZ_MUTED);
        t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);
        t.setLetterSpacing(.14f);
        return t;
    }
    TextView headline(String label,int size) {
        TextView t=text(label,size,CZ_TEXT);
        t.setTypeface(Typeface.create("sans-serif-medium",Typeface.BOLD));
        t.setLineSpacing(dp(2),1.04f);
        return t;
    }
    void gap(LinearLayout parent, int amount) {
        Space space=new Space(context);
        parent.addView(space,new LinearLayout.LayoutParams(1,dp(amount)));
    }
    LinearLayout panel(LinearLayout parent) {
        LinearLayout card=new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(20),dp(18),dp(20),dp(20));
        card.setBackground(gradient(new int[]{0xff211731,CZ_SURFACE},16,CZ_BORDER_SOFT));
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,-2);
        params.bottomMargin=dp(14);
        parent.addView(card,params);
        return card;
    }
    void styleButton(Button b, boolean accent) {
        b.setAllCaps(false);
        b.setTypeface(Typeface.create("sans-serif-medium",Typeface.BOLD));
        b.setTextSize(accent?15:14);
        b.setTextColor(new android.content.res.ColorStateList(
            new int[][]{new int[]{-android.R.attr.state_enabled},new int[]{}},
            new int[]{CZ_MUTED,CZ_TEXT}));
        b.setMinHeight(dp(accent?56:52));
        b.setPadding(dp(14),dp(10),dp(14),dp(10));
        android.graphics.drawable.StateListDrawable background=new android.graphics.drawable.StateListDrawable();
        background.addState(new int[]{-android.R.attr.state_enabled},rounded(CZ_INPUT,CZ_BORDER_SOFT,15));
        background.addState(new int[]{},accent?gradient(new int[]{0xff812EED,0xff5314CB},12,0):
            rounded(CZ_RAISED,CZ_BORDER_SOFT,11));
        b.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x44C896FF),
            background,null));
        b.setElevation(0);
        b.setStateListAnimator(null);
        CinemaMotion.pressFeedback(b);
    }
    void addButton(LinearLayout card,Button b,boolean accent) {
        styleButton(b,accent);
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(-1,-2);
        params.topMargin=dp(8);
        card.addView(b,params);
    }
    void styleRoomAction(Button b,boolean primary,int height){
        styleButton(b,primary);b.setMinHeight(dp(height));b.setMinimumHeight(dp(height));
        b.setTextSize(primary?15:14);b.setPadding(dp(10),dp(9),dp(10),dp(9));
        android.graphics.drawable.StateListDrawable colors=new android.graphics.drawable.StateListDrawable();
        colors.addState(new int[]{-android.R.attr.state_enabled},rounded(0xff191624,0xff3E344A,14));
        colors.addState(new int[]{},primary?
            gradient(new int[]{0xffCF80FC,0xffA046ED,0xff6815CE},14,0xffC17DFA):
            gradient(new int[]{0xff292337,0xff1A1725},14,0xff41354D));
        b.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x44FFFFFF),colors,null));
    }
    void styleInviteAction(Button b,boolean primary,int height,int icon){
        styleRoomAction(b,primary,height);
        b.setTextSize(primary?14:13);b.setGravity(Gravity.CENTER);
        b.setMinHeight(dp(height));b.setMinimumHeight(dp(height));
        b.setPadding(dp(10),dp(7),dp(10),dp(7));
        b.setIncludeFontPadding(false);
        String original=b.getText().toString();
        String label=original.substring(original.indexOf("  ")+2);
        b.setContentDescription(label);
        android.graphics.drawable.Drawable art=context.getDrawable(icon).mutate();
        art.setBounds(0,0,dp(primary?23:20),dp(primary?23:20));
        art.setTintList(new android.content.res.ColorStateList(
            new int[][]{new int[]{-android.R.attr.state_enabled},new int[]{}},
            new int[]{0xffA99BBB,primary?Color.WHITE:0xffD7C9E7}));
        android.text.SpannableString inline=new android.text.SpannableString("■   "+label);
        inline.setSpan(new android.text.style.ImageSpan(art,android.text.style.DynamicDrawableSpan.ALIGN_CENTER),
            0,1,android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        b.setText(inline);
        android.graphics.drawable.StateListDrawable states=new android.graphics.drawable.StateListDrawable();
        states.addState(new int[]{-android.R.attr.state_enabled},gradient(
            primary?new int[]{0xff654080,0xff4B246E}:new int[]{0xff251D31,0xff191521},16,0xff594367));
        states.addState(new int[]{},primary?
            gradient(new int[]{0xffCF81FA,0xffA13BE7,0xff6810C9},16,0xffC57CFA):
            gradient(new int[]{0xff2B2538,0xff1A1625},16,0xff45374F));
        b.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x44FFFFFF),states,null));
        LinearLayout.LayoutParams lp=(LinearLayout.LayoutParams)b.getLayoutParams();
        lp.topMargin=dp(7);b.setLayoutParams(lp);
    }
    int mixColor(int base,int accent,float weight){
        float a=Math.max(0,Math.min(1,weight)),b=1-a;
        return Color.rgb(Math.round(Color.red(base)*b+Color.red(accent)*a),
            Math.round(Color.green(base)*b+Color.green(accent)*a),
            Math.round(Color.blue(base)*b+Color.blue(accent)*a));
    }
    /** Local vector illustration with color-coded background; no online images. */
    FrameLayout iconArt(int vector,int accent,int size){
        FrameLayout badge=new FrameLayout(context);
        badge.setBackground(rounded(mixColor(CZ_RAISED,accent,.16f),
            mixColor(CZ_BORDER,accent,.42f),15));
        ImageView image=new ImageView(context);
        image.setImageResource(vector);
        image.setImageTintList(android.content.res.ColorStateList.valueOf(accent));
        image.setScaleType(ImageView.ScaleType.FIT_CENTER);
        FrameLayout.LayoutParams picture=new FrameLayout.LayoutParams(dp(size-21),dp(size-21),Gravity.CENTER);
        badge.addView(image,picture);
        badge.setContentDescription(null);
        return badge;
    }
    /** One recognizable pictogram, one clear purpose, one touch target. */
    LinearLayout actionTile(int vector,String title,String description,
                                    int accent,Runnable action){
        LinearLayout tile=new LinearLayout(context);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.TOP);
        tile.setPadding(dp(15),dp(14),dp(13),dp(15));
        tile.setMinimumHeight(dp(148));
        tile.setBackground(new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x44BB69FF),
            gradient(new int[]{mixColor(CZ_SURFACE,accent,.11f),
                CZ_SURFACE},18,mixColor(CZ_BORDER_SOFT,accent,.25f)),null));
        tile.addView(iconArt(vector,accent,49),new LinearLayout.LayoutParams(dp(49),dp(49)));
        gap(tile,9);
        TextView name=headline(title,15);
        name.setPadding(0,0,0,dp(2));
        tile.addView(name);
        TextView sub=text(description,12,CZ_MUTED);
        sub.setMaxLines(3);
        sub.setLineSpacing(0,1.03f);
        tile.addView(sub);
        tile.setClickable(true);tile.setFocusable(true);
        CinemaMotion.pressFeedback(tile);
        tile.setContentDescription(title+". "+description);
        tile.setOnClickListener(v->action.run());
        return tile;
    }
    void sectionLead(LinearLayout parent,int art,String overline,
                             String title,String subtitle,int accent){
        LinearLayout row=new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        FrameLayout illustration=iconArt(art,accent,52);
        LinearLayout.LayoutParams artParams=new LinearLayout.LayoutParams(dp(52),dp(52));
        artParams.setMargins(0,0,dp(13),0);
        row.addView(illustration,artParams);
        LinearLayout info=new LinearLayout(context);
        info.setOrientation(LinearLayout.VERTICAL);
        TextView eyebrow=kicker(overline);
        eyebrow.setTextColor(accent);
        info.addView(eyebrow);
        info.addView(headline(title,20));
        row.addView(info,new LinearLayout.LayoutParams(0,-2,1));
        parent.addView(row);
        if(subtitle!=null&&!subtitle.isEmpty()){
            gap(parent,7);
            parent.addView(text(subtitle,13,CZ_MUTED));
        }
        gap(parent,9);
    }
    void tilePair(LinearLayout parent,LinearLayout first,LinearLayout second){
        LinearLayout row=new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams left=new LinearLayout.LayoutParams(0,-2,1);
        LinearLayout.LayoutParams right=new LinearLayout.LayoutParams(0,-2,1);
        left.setMargins(0,0,dp(6),0);
        right.setMargins(dp(6),0,0,0);
        row.addView(first,left);
        row.addView(second,right);
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);
        p.bottomMargin=dp(12);
        parent.addView(row,p);
    }
    android.graphics.drawable.GradientDrawable gradient(int[] colors, int radius, int border) {
        android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TL_BR, colors);
        d.setCornerRadius(dp(radius));
        if (border != 0) d.setStroke(dp(1), border);
        return d;
    }
}
