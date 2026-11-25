package es.cinemazero;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;

/** One 36-unit coordinate system for the mirrored arc and the numeral. */
final class SkipGlyph extends Drawable {
    private final Drawable arc;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path digits = new Path();
    private final float sizePx;
    SkipGlyph(Context context, int arcResource, int seconds) {
        arc = context.getDrawable(arcResource).mutate();
        sizePx = 36f * context.getResources().getDisplayMetrics().density;
        paint.setColor(0xffE7D7F7);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.85f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        if (seconds == 5) {
            digits.moveTo(21,13);digits.lineTo(15,13);digits.lineTo(15,18);
            digits.lineTo(19,18);digits.quadTo(21,18,21,20.5f);
            digits.quadTo(21,23,19,23);digits.lineTo(15,23);
        } else {
            if (seconds == 10 || seconds == 15) {
                digits.moveTo(11,15);digits.lineTo(14,13);digits.lineTo(14,23);
                digits.moveTo(11,23);digits.lineTo(17,23);
            } else {
                digits.moveTo(11,13);digits.lineTo(15,13);
                digits.quadTo(17,13,17,15.5f);digits.quadTo(17,18,15,18);
                digits.lineTo(13,18);digits.moveTo(15,18);
                digits.quadTo(17,18,17,20.5f);digits.quadTo(17,23,15,23);digits.lineTo(11,23);
            }
            if (seconds == 15) {
                digits.moveTo(25,13);digits.lineTo(19,13);digits.lineTo(19,18);
                digits.lineTo(23,18);digits.quadTo(25,18,25,20.5f);
                digits.quadTo(25,23,23,23);digits.lineTo(19,23);
            } else {
                digits.moveTo(22,13);digits.quadTo(25,13,25,16);digits.lineTo(25,20);
                digits.quadTo(25,23,22,23);digits.quadTo(19,23,19,20);
                digits.lineTo(19,16);digits.quadTo(19,13,22,13);digits.close();
            }
        }
        arc.setBounds(0,0,36,36);
    }
    @Override public void draw(Canvas canvas) {
        Rect bounds = getBounds();
        float size = Math.min(sizePx,Math.min(bounds.width(),bounds.height()));
        if (size <= 0) return;
        int saved = canvas.save();
        canvas.translate(bounds.exactCenterX()-size/2f,bounds.exactCenterY()-size/2f);
        canvas.scale(size/36f,size/36f);
        arc.draw(canvas);
        canvas.drawPath(digits,paint);
        canvas.restoreToCount(saved);
    }
    @Override public void setAlpha(int alpha) {arc.setAlpha(alpha);paint.setAlpha(alpha);invalidateSelf();}
    @Override public void setColorFilter(ColorFilter filter) {arc.setColorFilter(filter);paint.setColorFilter(filter);invalidateSelf();}
    @Override public int getOpacity() {return PixelFormat.TRANSLUCENT;}
}
