package es.cinemazero;

import android.app.Activity;
import android.app.Dialog;
import android.content.DialogInterface;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Cinema Pro Obsidian: app-owned dialogs. System consent and Cast SDK UI remain native. */
final class CinemaDialog {
    static final int BG=0xff0C0918, SURFACE=0xff14102E, CARD=0xff211836,
        BORDER=0xff352848, TEXT=0xffFAF6FF, MUTED=0xffC6BBD6,
        ACCENT=0xffB174FF, DANGER=0xffFDA4AF, INK=0xff190D29;
    private CinemaDialog(){}
    static final class Builder {
        private final Activity activity;
        private CharSequence title, message, positive, negative, neutral;
        private CharSequence[] items;
        private DialogInterface.OnClickListener itemAction, posAction, negAction, neuAction;
        private View custom;
        private int selected=-1;
        private boolean single, sources, destructive, warning;
        Builder(Activity activity){this.activity=activity;}
        Builder setTitle(CharSequence value){title=value;return this;}
        Builder setMessage(CharSequence value){message=value;return this;}
        Builder setView(View value){custom=value;return this;}
        Builder setItems(CharSequence[] value,DialogInterface.OnClickListener action){items=value;itemAction=action;single=false;return this;}
        Builder setSingleChoiceItems(CharSequence[] value,int checked,DialogInterface.OnClickListener action){items=value;itemAction=action;single=true;selected=checked;return this;}
        Builder setPositiveButton(CharSequence value,DialogInterface.OnClickListener action){positive=value;posAction=action;return this;}
        Builder setNegativeButton(CharSequence value,DialogInterface.OnClickListener action){negative=value;negAction=action;return this;}
        Builder setNeutralButton(CharSequence value,DialogInterface.OnClickListener action){neutral=value;neuAction=action;return this;}
        Builder sourcePicker(){sources=true;return this;}
        Builder destructive(){destructive=true;return this;}
        Builder warning(){warning=true;return this;}
        private int dp(float n){return Math.round(n*activity.getResources().getDisplayMetrics().density);}
        private TextView text(CharSequence value,int size,int color,boolean medium){
            TextView t=new TextView(activity);t.setText(value);t.setTextSize(size);t.setTextColor(color);
            t.setTypeface(Typeface.create(medium?"sans-serif-medium":"sans-serif",Typeface.NORMAL));
            t.setIncludeFontPadding(false);t.setLineSpacing(dp(3),1f);return t;
        }
        private GradientDrawable shape(int color,int stroke,int radius){
            GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));
            if(stroke!=0)d.setStroke(dp(1),stroke);return d;
        }
        private GradientDrawable glass(int[] colors,int stroke,int radius){
            GradientDrawable d=new GradientDrawable(GradientDrawable.Orientation.TL_BR,colors);
            d.setCornerRadius(dp(radius));if(stroke!=0)d.setStroke(dp(1),stroke);return d;
        }
        private RippleDrawable interactive(int fill,int stroke,int radius){
            StateListDrawable states=new StateListDrawable();
            states.addState(new int[]{android.R.attr.state_focused},shape(fill,fill==ACCENT||fill==DANGER?Color.WHITE:ACCENT,radius));
            states.addState(new int[]{android.R.attr.state_hovered},shape(fill==ACCENT?0xffC4B5FD:fill==DANGER?0xffFECDD3:0xff302342,stroke,radius));
            states.addState(new int[]{},shape(fill,stroke,radius));
            return new RippleDrawable(ColorStateList.valueOf(0x30A78BFA),states,shape(Color.WHITE,0,radius));
        }
        private LinearLayout column(){LinearLayout l=new LinearLayout(activity);l.setOrientation(LinearLayout.VERTICAL);return l;}
        private void add(LinearLayout parent,View child,int top){
            LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);p.topMargin=dp(top);parent.addView(child,p);
        }
        private Button button(CharSequence label,boolean primary){
            Button b=new Button(activity);b.setText(label);b.setAllCaps(false);b.setTextSize(15);
            b.setTypeface(Typeface.create("sans-serif-medium",Typeface.NORMAL));
            b.setTextColor(TEXT);b.setMinHeight(dp(48));b.setMinimumHeight(dp(48));
            b.setPadding(dp(14),dp(10),dp(14),dp(10));b.setGravity(Gravity.CENTER);
            b.setBackground(primary?new RippleDrawable(ColorStateList.valueOf(0x44FFFFFF),glass(destructive?new int[]{0xffD44460,0xff9B213C}:new int[]{0xffB755FA,0xff7825D4},destructive?0xffF07891:0xffC483FF,11),shape(Color.WHITE,0,11)):interactive(CARD,BORDER,11));
            b.setFocusable(true);CinemaMotion.pressFeedback(b);return b;
        }
        private void action(LinearLayout box,Dialog dialog,CharSequence label,boolean primary,int which,DialogInterface.OnClickListener listener){
            if(label==null)return;
            Button b=button(label,primary);add(box,b,8);
            b.setOnClickListener(v->{dialog.dismiss();if(listener!=null)listener.onClick(dialog,which);});
        }
        private void styleCustom(View v){
            if(v instanceof EditText){
                EditText e=(EditText)v;e.setTextColor(TEXT);e.setHintTextColor(MUTED);
                e.setBackground(interactive(CARD,BORDER,12));
                e.setPadding(dp(14),dp(12),dp(14),dp(12));
            }else if(v instanceof CheckBox){
                CheckBox c=(CheckBox)v;c.setTextColor(MUTED);c.setMinHeight(dp(48));
                c.setButtonTintList(new ColorStateList(new int[][]{{-android.R.attr.state_enabled},{android.R.attr.state_checked},{}},new int[]{0xff666A75,ACCENT,MUTED}));
            }
            if(v instanceof ViewGroup){ViewGroup g=(ViewGroup)v;for(int i=0;i<g.getChildCount();i++)styleCustom(g.getChildAt(i));}
        }
        private View row(Dialog dialog,int index){
            final String[] names={"Vídeo en este dispositivo","Enlace de vídeo o YouTube","Vídeo de ejemplo","Compartir mi pantalla (directo)"};
            final String[] details={"Reproduce un vídeo guardado en tu móvil.","Pega una URL y mírala en la sala.","Prueba la experiencia sin conexión.","Emite tu pantalla en tiempo real."};
            boolean rich=sources&&index<names.length;
            LinearLayout r=new LinearLayout(activity);r.setOrientation(LinearLayout.HORIZONTAL);r.setGravity(Gravity.CENTER_VERTICAL);
            r.setPadding(dp(10),dp(11),dp(10),dp(11));r.setMinimumHeight(dp(rich?72:52));
            r.setBackground(rich?new RippleDrawable(ColorStateList.valueOf(0x30B174FF),glass(new int[]{0xff2B1D43,0xff161129},0xff514064,14),shape(Color.WHITE,0,14)):interactive(single&&selected==index?0xff252137:CARD,single&&selected==index?ACCENT:BORDER,12));
            r.setFocusable(true);r.setClickable(true);
            if(rich){
                SourceIcon icon=new SourceIcon(activity,index);icon.setBackground(glass(new int[]{0xff653280,0xff342048},0xff694488,24));
                LinearLayout.LayoutParams ip=new LinearLayout.LayoutParams(dp(42),dp(42));ip.rightMargin=dp(12);r.addView(icon,ip);
                icon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            }
            LinearLayout labels=column();TextView name=text(rich?names[index]:items[index],15,TEXT,true);labels.addView(name);
            if(rich)add(labels,text(details[index],12,MUTED,false),5);
            r.addView(labels,new LinearLayout.LayoutParams(0,-2,1));
            TextView mark=text(single?(selected==index?"●":"○"):"›",22,single&&selected==index?ACCENT:MUTED,false);
            LinearLayout.LayoutParams mp=new LinearLayout.LayoutParams(-2,-2);mp.leftMargin=dp(10);r.addView(mark,mp);
            mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            r.setContentDescription(rich?names[index]+". "+details[index]:items[index]);
            if(!single)r.setAccessibilityDelegate(new View.AccessibilityDelegate(){
                @Override public void onInitializeAccessibilityNodeInfo(View host,android.view.accessibility.AccessibilityNodeInfo info){
                    super.onInitializeAccessibilityNodeInfo(host,info);info.setClassName("android.widget.Button");
                }
            });
            r.setSelected(single&&selected==index);
            if(single)r.setAccessibilityDelegate(new View.AccessibilityDelegate(){
                @Override public void onInitializeAccessibilityNodeInfo(View host,android.view.accessibility.AccessibilityNodeInfo info){
                    super.onInitializeAccessibilityNodeInfo(host,info);info.setClassName("android.widget.RadioButton");info.setCheckable(true);info.setChecked(selected==index);
                }
            });
            r.setOnClickListener(v->{
                if(single){
                    selected=index;
                    ViewGroup parent=(ViewGroup)r.getParent();
                    for(int i=0;i<parent.getChildCount();i++){
                        LinearLayout option=(LinearLayout)parent.getChildAt(i);boolean checked=i==index;
                        option.setSelected(checked);option.setBackground(interactive(checked?0xff252137:CARD,checked?ACCENT:BORDER,12));
                        TextView indicator=(TextView)option.getChildAt(option.getChildCount()-1);indicator.setText(checked?"●":"○");indicator.setTextColor(checked?ACCENT:MUTED);
                    }
                }else dialog.dismiss();
                if(itemAction!=null)itemAction.onClick(dialog,index);
            });
            return r;
        }
        Dialog show(){
            Dialog dialog=new Dialog(activity);
            if(activity.isFinishing()||activity.isDestroyed())return dialog;
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
            boolean bottom=sources&&activity.getResources().getConfiguration().screenWidthDp<600 &&
                activity.getResources().getConfiguration().orientation!=android.content.res.Configuration.ORIENTATION_LANDSCAPE;
            LinearLayout panel=column();panel.setPadding(dp(20),dp(bottom?12:20),dp(20),dp(20));
            panel.setBackground(glass(new int[]{0xff241732,0xff14102E,0xff100B20},0xff9871BC,24));
            if(bottom){
                View grip=new View(activity);grip.setBackground(shape(0xff454853,0,4));
                LinearLayout.LayoutParams gp=new LinearLayout.LayoutParams(dp(32),dp(4));gp.gravity=Gravity.CENTER_HORIZONTAL;gp.bottomMargin=dp(16);panel.addView(grip,gp);
                grip.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            }
            LinearLayout header=new LinearLayout(activity);header.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout headings=column();
            TextView eyebrow=text(sources?"Ver juntos":destructive?"CONFIRMACIÓN":warning?"ATENCIÓN":items!=null?"SELECCIONAR":custom!=null?"CONFIGURACIÓN":"CINEMA PRO",11,destructive||warning?DANGER:ACCENT,true);
            eyebrow.setLetterSpacing(sources?0f:.10f);headings.addView(eyebrow);
            TextView heading=text(sources?"¿Qué quieres ver?":title==null?"Información":title,24,TEXT,true);
            if(android.os.Build.VERSION.SDK_INT>=28)heading.setAccessibilityHeading(true);add(headings,heading,7);
            header.addView(headings,new LinearLayout.LayoutParams(0,-2,1));
            Button close=button("×",false);close.setTextSize(22);close.setContentDescription("Cerrar diálogo");
            close.setPadding(0,0,0,0);close.setMinWidth(0);close.setMinimumWidth(0);
            LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(dp(48),dp(48));cp.leftMargin=dp(8);header.addView(close,cp);
            close.setOnClickListener(v->dialog.cancel());panel.addView(header);
            if(sources)add(panel,text("Elige cómo empezar tu sesión de cine.",14,MUTED,false),12);
            if(message!=null)add(panel,text(message,14,MUTED,false),12);
            if(items!=null){
                LinearLayout list=column();add(panel,list,12);
                for(int i=0;i<items.length;i++)add(list,row(dialog,i),i==0?0:8);
            }
            if(custom!=null){styleCustom(custom);add(panel,custom,12);}
            if(sources){
                FrameLayout footer=new FrameLayout(activity);
                footer.setBackground(glass(new int[]{0xff14102E,0xff24103F,0xff4D1D75},0,14));
                android.widget.ImageView mark=new android.widget.ImageView(activity);
                mark.setImageResource(R.drawable.cz_pro_mark);
                FrameLayout.LayoutParams logo=new FrameLayout.LayoutParams(dp(70),dp(70),Gravity.CENTER);
                footer.addView(mark,logo);
                footer.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
                LinearLayout.LayoutParams fp=new LinearLayout.LayoutParams(-1,dp(100));fp.topMargin=dp(16);panel.addView(footer,fp);
            }
            if(positive!=null||negative!=null||neutral!=null){
                LinearLayout actions=column();add(panel,actions,10);
                action(actions,dialog,positive,true,DialogInterface.BUTTON_POSITIVE,posAction);
                action(actions,dialog,neutral,false,DialogInterface.BUTTON_NEUTRAL,neuAction);
                action(actions,dialog,negative,false,DialogInterface.BUTTON_NEGATIVE,negAction);
            }
            ScrollView scroll=new ScrollView(activity);scroll.setFillViewport(false);scroll.setClipToPadding(false);
            scroll.setVerticalScrollBarEnabled(false);scroll.addView(panel,new ScrollView.LayoutParams(-1,-2));
            FrameLayout root=new FrameLayout(activity);root.setPadding(dp(12),dp(8),dp(12),dp(12));root.addView(scroll,new FrameLayout.LayoutParams(-1,-2));
            dialog.setContentView(root);dialog.setCancelable(true);dialog.setCanceledOnTouchOutside(true);
            Window w=dialog.getWindow();
            if(w!=null){
                w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
                w.setDimAmount(.68f);w.setGravity(bottom?Gravity.BOTTOM:Gravity.CENTER);
                w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE|WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
                w.setWindowAnimations(CinemaMotion.enabled()?(bottom?R.style.CinemaObsidianSheetAnimation:R.style.CinemaObsidianDialogAnimation):0);
            }
            dialog.show();
            if(w!=null){
                int width=Math.min(activity.getResources().getDisplayMetrics().widthPixels,dp(bottom?600:520));
                w.setLayout(width,WindowManager.LayoutParams.WRAP_CONTENT);
            }
            return dialog;
        }
    }
    private static final class SourceIcon extends View {
        private final int kind;
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path outline=new Path();
        SourceIcon(Activity activity,int kind){
            super(activity);this.kind=kind;
            p.setColor(ACCENT);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(1.8f);
            p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);
            if(kind==0){
                outline.moveTo(-12,-7);outline.lineTo(-4,-7);outline.lineTo(-1,-4);
                outline.lineTo(12,-4);outline.lineTo(12,9);outline.lineTo(-12,9);outline.close();
            }else if(kind==2){
                outline.moveTo(-3,-1);outline.lineTo(4,3);outline.lineTo(-3,7);outline.close();
            }
        }
        @Override protected void onDraw(Canvas c){
            super.onDraw(c);c.save();c.translate(getWidth()/2f,getHeight()/2f);
            float s=Math.min(getWidth(),getHeight())/42f;c.scale(s,s);
            if(kind==0)c.drawPath(outline,p);
            else if(kind==1){c.save();c.rotate(-40);c.drawRoundRect(-13,-5,-1,5,5,5,p);c.drawRoundRect(1,-5,13,5,5,5,p);c.drawLine(-5,0,5,0,p);c.restore();}
            else if(kind==2){c.drawRoundRect(-12,-5,12,10,2,2,p);c.drawLine(-12,-5,11,-11,p);c.drawLine(-5,-7,-7,-12,p);c.drawLine(3,-9,1,-13,p);c.drawPath(outline,p);}
            else{c.drawRoundRect(-12,-9,12,6,2,2,p);c.drawLine(0,6,0,10,p);c.drawLine(-6,10,6,10,p);c.drawCircle(0,-1,3,p);}
            c.restore();
        }
    }
}
