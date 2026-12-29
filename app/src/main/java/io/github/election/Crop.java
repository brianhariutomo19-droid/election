package io.github.election;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

/** Panel untuk mengatur potongan foto atau video wallpaper. */
class Crop {
    private static final float MAX_ZOOM = 5f;

    /** Bingkai seukuran halaman: geser untuk memindahkan, cubit atau roda untuk memperbesar. */
    private static class Frame extends View {
        private final Bitmap picture;
        private final float[] crop;
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Paint lines = new Paint();
        private final ScaleGestureDetector pinch;
        private float lastX;
        private float lastY;
        Runnable zoomed;

        Frame(Context context, Bitmap picture, float[] crop) {
            super(context);
            this.picture = picture;
            this.crop = crop;
            lines.setColor(0x66FFFFFF);
            lines.setStrokeWidth(1);
            pinch = new ScaleGestureDetector(context,
                    new ScaleGestureDetector.SimpleOnScaleGestureListener() {
                        @Override
                        public boolean onScale(ScaleGestureDetector detector) {
                            zoom(crop[0] * detector.getScaleFactor());
                            return true;
                        }
                    });
        }

        void zoom(float value) {
            crop[0] = Math.max(1f, Math.min(MAX_ZOOM, value));
            invalidate();
            zoomed.run();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            RectF part = Wallpaper.visible(picture.getWidth(), picture.getHeight(), getWidth(),
                    getHeight(), crop);
            Rect source = new Rect();
            part.round(source);
            canvas.drawBitmap(picture, source, new Rect(0, 0, getWidth(), getHeight()), paint);
            for (int i = 1; i < 3; i++) {
                float x = getWidth() * i / 3f;
                float y = getHeight() * i / 3f;
                canvas.drawLine(x, 0, x, getHeight(), lines);
                canvas.drawLine(0, y, getWidth(), y, lines);
            }
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            getParent().requestDisallowInterceptTouchEvent(true);
            pinch.onTouchEvent(event);
            // Rata-rata semua jari, supaya gambar tidak melompat saat satu jari diangkat.
            int skip = event.getActionMasked() == MotionEvent.ACTION_POINTER_UP
                    ? event.getActionIndex() : -1;
            float x = 0;
            float y = 0;
            int count = 0;
            for (int i = 0; i < event.getPointerCount(); i++) {
                if (i == skip) continue;
                x += event.getX(i);
                y += event.getY(i);
                count++;
            }
            x /= count;
            y /= count;
            if (event.getActionMasked() == MotionEvent.ACTION_MOVE) {
                RectF part = Wallpaper.visible(picture.getWidth(), picture.getHeight(),
                        getWidth(), getHeight(), crop);
                crop[1] -= (x - lastX) * part.width() / getWidth() / picture.getWidth();
                crop[2] -= (y - lastY) * part.height() / getHeight() / picture.getHeight();
                invalidate();
            }
            lastX = x;
            lastY = y;
            return true;
        }

        @Override
        public boolean onGenericMotionEvent(MotionEvent event) {
            if (event.isFromSource(InputDevice.SOURCE_CLASS_POINTER)
                    && event.getActionMasked() == MotionEvent.ACTION_SCROLL) {
                zoom(crop[0] * (float) Math.pow(1.1,
                        event.getAxisValue(MotionEvent.AXIS_VSCROLL)));
                return true;
            }
            return super.onGenericMotionEvent(event);
        }
    }

    /** aspect adalah lebar dibagi tinggi halaman tab baru. */
    static void show(Ui ui, String key, float aspect, Runnable saved, Runnable closed) {
        Context context = ui.activity;
        Bitmap picture = key.equals(Wallpaper.VIDEO)
                ? Wallpaper.frame(Wallpaper.videoFile(context), 1920) : Wallpaper.photo(context, 1);
        if (picture == null) {
            closed.run();
            return;
        }
        float[] crop = Wallpaper.crop(context, key);

        DisplayMetrics screen = context.getResources().getDisplayMetrics();
        int panel = Math.min(screen.widthPixels, Math.max(ui.dp(520), screen.widthPixels / 2));
        int width = panel - ui.dp(40);
        int limit = Math.max(ui.dp(120),
                Ui.screenHeight.getAsInt() - Ui.panelTop.getAsInt() - ui.dp(170));
        int height = Math.min(limit, Math.round(width / aspect));
        width = Math.min(width, Math.round(height * aspect));

        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER_HORIZONTAL);
        content.setPadding(ui.dp(16), ui.dp(4), ui.dp(16), 0);
        Frame frame = new Frame(context, picture, crop);
        content.addView(frame, new LinearLayout.LayoutParams(width, height));
        TextView hint = new TextView(context);
        hint.setText(R.string.crop_hint);
        hint.setTextSize(11);
        hint.setTextColor(ui.theme.dim);
        hint.setPadding(0, ui.dp(6), 0, ui.dp(2));
        content.addView(hint);
        SeekBar zoom = new SeekBar(context);
        zoom.setContentDescription(ui.text(R.string.crop_zoom));
        zoom.setMax(Math.round((MAX_ZOOM - 1) * 100));
        zoom.setProgress(Math.round((crop[0] - 1) * 100));
        zoom.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                if (fromUser) frame.zoom(1 + value / 100f);
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
            }
        });
        frame.zoomed = () -> zoom.setProgress(Math.round((crop[0] - 1) * 100));
        content.addView(zoom, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        AlertDialog dialog = ui.show(new AlertDialog.Builder(context).setTitle(R.string.crop)
                .setView(content)
                .setPositiveButton(R.string.save, (d, w) -> {
                    Wallpaper.setCrop(context, key, crop);
                    saved.run();
                })
                .setNegativeButton(R.string.cancel, null)
                .setNeutralButton(R.string.reset, null));
        dialog.setOnDismissListener(d -> {
            if (!ui.activity.isDestroyed()) closed.run();
        });
        dialog.getWindow().setLayout(panel, ViewGroup.LayoutParams.WRAP_CONTENT);
        // Reset tidak menutup panel.
        dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
            crop[1] = 0.5f;
            crop[2] = 0.5f;
            frame.zoom(1f);
        });
    }
}
