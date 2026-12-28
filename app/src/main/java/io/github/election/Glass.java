package io.github.election;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.view.View;

/** Latar kotak pencarian dan pintasan: bisa tembus pandang dan memburamkan wallpaper. */
class Glass extends Drawable {
    private final View owner;
    private final Backdrop backdrop;
    private final Theme theme;
    private final float radius;
    private final int border;
    private final float borderWidth;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Matrix place = new Matrix();

    Glass(View owner, Backdrop backdrop, Theme theme, int radius, int border) {
        this.owner = owner;
        this.backdrop = backdrop;
        this.theme = theme;
        float density = owner.getResources().getDisplayMetrics().density;
        this.radius = radius * density;
        borderWidth = density;
        this.border = border;
    }

    @Override
    public void draw(Canvas canvas) {
        RectF box = new RectF(getBounds());
        if (backdrop.hasWallpaper() && Wallpaper.blur(owner.getContext()) > 0) {
            Bitmap small = backdrop.blurred();
            if (small != null) {
                int[] here = new int[2];
                int[] there = new int[2];
                owner.getLocationInWindow(here);
                backdrop.getLocationInWindow(there);
                BitmapShader shader = new BitmapShader(small, Shader.TileMode.CLAMP,
                        Shader.TileMode.CLAMP);
                place.setScale((float) backdrop.getWidth() / small.getWidth(),
                        (float) backdrop.getHeight() / small.getHeight());
                place.postTranslate(there[0] - here[0], there[1] - here[1]);
                shader.setLocalMatrix(place);
                fill.setColor(0xFF000000);
                fill.setShader(shader);
                canvas.drawRoundRect(box, radius, radius, fill);
                fill.setShader(null);
            }
        }
        int solid = (100 - Wallpaper.clear(owner.getContext())) * 255 / 100;
        fill.setStyle(Paint.Style.FILL);
        fill.setColor(theme.card & 0x00FFFFFF | solid << 24);
        canvas.drawRoundRect(box, radius, radius, fill);
        if (border != 0) {
            box.inset(borderWidth / 2, borderWidth / 2);
            fill.setStyle(Paint.Style.STROKE);
            fill.setStrokeWidth(borderWidth);
            fill.setColor(border);
            canvas.drawRoundRect(box, radius, radius, fill);
            fill.setStyle(Paint.Style.FILL);
        }
    }

    @Override
    public void setAlpha(int alpha) {
    }

    @Override
    public void setColorFilter(ColorFilter filter) {
    }

    @Override
    public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
