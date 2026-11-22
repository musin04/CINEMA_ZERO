package es.cinemazero;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.View;

/**
 * Original offline cinema illustration for the ONE TAP hero. Drawn as lightweight
 * vectors: no network request, movie poster license, bitmap decoding or animations.
 * The design scales uniformly from a 360x196 artboard to small and large screens.
 */
public final class CinemaArtworkView extends View {
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG | Paint.DITHER_FLAG);
    private static final int BG=0xff0c071a;
    public CinemaArtworkView(Context context){
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }
    private void color(int value){paint.reset();paint.setAntiAlias(true);paint.setDither(true);paint.setColor(value);}
    private void box(Canvas canvas,float x,float y,float right,float bottom,float corner,int fill){
        color(fill);canvas.drawRoundRect(x,y,right,bottom,corner,corner,paint);
    }
    private void gradient(Canvas canvas,float x,float y,float right,float bottom,float corner,
                          int top,int low){
        color(top);
        paint.setShader(new LinearGradient(x,y,x,bottom,top,low,Shader.TileMode.CLAMP));
        canvas.drawRoundRect(x,y,right,bottom,corner,corner,paint);
        paint.setShader(null);
    }
    @Override protected void onDraw(Canvas real){
        super.onDraw(real);
        float w=getWidth(),h=getHeight();
        if(w<=0||h<=0)return;
        int save=real.save();
        real.scale(w/360f,h/196f);
        // Backdrop and soft violet ambient lighting, with a gently illuminated screen.
        gradient(real,0,0,360,196,0,0xff1f0d37,BG);
        gradient(real,45,8,315,131,16,0x335d28b3,0x00211238);
        box(real,63,14,297,121,10,0x274c2497);
        box(real,73,18,287,113,8,0x3e863ff5);
        gradient(real,82,24,278,107,5,0xff7038bf,0xff240f56);
        gradient(real,100,25,260,101,3,0x995b30c4,0x00432a8b);
        // Inner screen light and triangular play mark.
        Path play=new Path();
        play.moveTo(166,48);play.lineTo(166,88);play.lineTo(201,68);play.close();
        color(0xfff4e5ff);real.drawPath(play,paint);
        // Projection wash, drawn behind the seats rather than animating glow shaders.
        Path floor=new Path();floor.moveTo(75,104);floor.lineTo(285,104);
        floor.lineTo(360,189);floor.lineTo(0,189);floor.close();
        color(0x182d1688);real.drawPath(floor,paint);
        // Cinema seats in five perspective rows; deterministic and cheap on redraw.
        for(int row=0;row<5;row++){
            float seatW=20+row*6,seatH=19+row*5;
            float baseline=112+row*18;
            float step=seatW+4;
            int count=(int)(360/step)+2;
            float start=(360-(count-1)*step)/2;
            for(int i=0;i<count;i++){
                float x=start+i*step;
                float y=baseline+(float)Math.abs(x-180)/180f*(row+2);
                float sideFade=Math.abs(x-180)/180f;
                int top=row<2?0xff32192e:0xff421831;
                if(sideFade>.70f)top=0xff240d21;
                box(real,x-1,y-1,x+seatW+1,y+seatH+2,7,0x9d9b438d);
                gradient(real,x,y,x+seatW,y+seatH,6,top,0xff120b1b);
                box(real,x+2,y+seatH-3,x+seatW-2,y+seatH+2,3,0xff1d0b1e);
            }
        }
        // Vignette around the theater and clean dimensional border.
        gradient(real,0,0,22,196,0,0x9b070612,0x11070612);
        gradient(real,338,0,360,196,0,0x9b070612,0x11070612);
        color(0x7aab57f2);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(1.3f);
        real.drawRoundRect(1,1,359,195,17,17,paint);
        real.restoreToCount(save);
    }
}
