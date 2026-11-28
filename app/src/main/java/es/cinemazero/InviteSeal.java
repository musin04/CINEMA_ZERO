package es.cinemazero;

import android.view.View;
    /** Reference-specific vector surface. The check means the create request was
     * accepted (preparing) or completed (active); only an active room exposes its PIN. */
    final class InviteSeal extends View {
        private final android.graphics.Paint paint=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Path mark=new android.graphics.Path();
        private int state=0;
        InviteSeal(android.content.Context context){super(context);}
        void setState(int next){if(state!=next){state=next;invalidate();}}
        @Override protected void onDraw(android.graphics.Canvas canvas){
            super.onDraw(canvas);
            float unit=Math.min(getWidth()/180f,getHeight()/148f);
            if(unit<=0)return;
            canvas.save();canvas.translate(getWidth()/2f,getHeight()/2f);canvas.scale(unit,unit);
            boolean checked=state==1||state==2;
            int bright=state==3?0xffFF9EAF:0xffF0B9FF;
            int middle=state==3?0xffC04A71:0xffB25BFA;
            paint.setStyle(android.graphics.Paint.Style.FILL);
            paint.setShader(new android.graphics.RadialGradient(0,0,73,
                new int[]{0x884A236C,0x553F2263,0x2C4E286F,0x003F2263},
                new float[]{0f,.5f,.82f,1f},android.graphics.Shader.TileMode.CLAMP));
            canvas.drawCircle(0,0,73,paint);
            paint.setShader(null);paint.setStyle(android.graphics.Paint.Style.STROKE);
            paint.setColor(0x424F2B70);paint.setStrokeWidth(.8f);canvas.drawCircle(0,0,72,paint);
            paint.setStyle(android.graphics.Paint.Style.FILL);
            paint.setShader(new android.graphics.RadialGradient(0,0,66,
                new int[]{0x004B286B,0x0A7B34D3,0xB29F40FF,0x4C8C32E7,0x004C246B},
                new float[]{0f,.55f,.70f,.79f,1f},android.graphics.Shader.TileMode.CLAMP));
            canvas.drawCircle(0,0,66,paint);
            paint.setShader(new android.graphics.RadialGradient(-13,-19,74,
                new int[]{0xff57317C,0xff3A1D59,0xff20132F},new float[]{0f,.48f,1f},android.graphics.Shader.TileMode.CLAMP));
            canvas.drawCircle(0,0,46,paint);
            paint.setStyle(android.graphics.Paint.Style.STROKE);paint.setStrokeWidth(1.8f);
            paint.setShader(new android.graphics.LinearGradient(-26,-45,26,45,
                new int[]{bright,middle,bright},null,android.graphics.Shader.TileMode.CLAMP));
            canvas.drawCircle(0,0,46,paint);
            paint.setShader(null);paint.setStrokeCap(android.graphics.Paint.Cap.ROUND);
            paint.setStrokeJoin(android.graphics.Paint.Join.ROUND);
            paint.setColor(bright);paint.setStrokeWidth(8f);
            mark.reset();
            if(checked){mark.moveTo(-15,1);mark.lineTo(-5,12);mark.lineTo(17,-15);canvas.drawPath(mark,paint);}
            else if(state==3){canvas.drawLine(0,-15,0,5,paint);canvas.drawPoint(0,17,paint);}
            else{paint.setStrokeWidth(3.5f);canvas.drawCircle(0,0,15,paint);}
            canvas.restore();
        }
    }
}
