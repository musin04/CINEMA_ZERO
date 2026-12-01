package es.cinemazero;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;

/** Preparing and active rooms share a check. Only an active room exposes its PIN. */
final class InviteSeal extends View {
    private static final int MAGENTA=0xffF0B9FF, ERROR=0xffFF9EAF;
    private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint symbol=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path mark=new Path();
    // All coordinates are in the seal's local space. The canvas handles resizing.
    private final RadialGradient halo=new RadialGradient(0,0,73,
        new int[]{0x884A236C,0x553F2263,0x2C4E286F,0x003F2263},
        new float[]{0f,.5f,.82f,1f},Shader.TileMode.CLAMP);
    private final RadialGradient glow=new RadialGradient(0,0,66,
        new int[]{0x004B286B,0x0A7B34D3,0xB29F40FF,0x4C8C32E7,0x004C246B},
        new float[]{0f,.55f,.70f,.79f,1f},Shader.TileMode.CLAMP);
    private final RadialGradient face=new RadialGradient(-13,-19,74,
        new int[]{0xff57317C,0xff3A1D59,0xff20132F},new float[]{0f,.48f,1f},Shader.TileMode.CLAMP);
    private final LinearGradient rim=new LinearGradient(-26,-45,26,45,
        new int[]{MAGENTA,0xffB25BFA,MAGENTA},null,Shader.TileMode.CLAMP);
    private final LinearGradient errorRim=new LinearGradient(-26,-45,26,45,
        new int[]{ERROR,0xffC04A71,ERROR},null,Shader.TileMode.CLAMP);
    private int state;

    InviteSeal(Context context){
        super(context);
        symbol.setStyle(Paint.Style.STROKE);
        symbol.setStrokeCap(Paint.Cap.ROUND);
        symbol.setStrokeJoin(Paint.Join.ROUND);
        mark.moveTo(-15,1);mark.lineTo(-5,12);mark.lineTo(17,-15);
    }
    void setState(int next){if(state!=next){state=next;invalidate();}}

    @Override protected void onDraw(Canvas canvas){
        super.onDraw(canvas);
        float unit=Math.min(getWidth()/180f,getHeight()/148f);
        if(unit<=0)return;
        canvas.save();canvas.translate(getWidth()/2f,getHeight()/2f);canvas.scale(unit,unit);
        boolean checked=state==1||state==2;
        // The translucent border and the previous state's symbol must not tint the halo.
        paint.setColor(Color.BLACK);
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(halo);
        canvas.drawCircle(0,0,73,paint);
        paint.setShader(null);paint.setStyle(Paint.Style.STROKE);
        paint.setColor(0x424F2B70);paint.setStrokeWidth(.8f);canvas.drawCircle(0,0,72,paint);
        paint.setStyle(Paint.Style.FILL);
        paint.setShader(glow);canvas.drawCircle(0,0,66,paint);
        paint.setShader(face);canvas.drawCircle(0,0,46,paint);
        paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(1.8f);
        paint.setShader(state==3?errorRim:rim);canvas.drawCircle(0,0,46,paint);
        symbol.setColor(state==3?ERROR:MAGENTA);
        symbol.setStrokeWidth(checked||state==3?8f:3.5f);
        if(checked)canvas.drawPath(mark,symbol);
        else if(state==3){canvas.drawLine(0,-15,0,5,symbol);canvas.drawPoint(0,17,symbol);}
        else canvas.drawCircle(0,0,15,symbol);
        canvas.restore();
    }
}
