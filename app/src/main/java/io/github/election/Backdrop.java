package io.github.election;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.SurfaceTexture;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaPlayer;
import android.os.SystemClock;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import java.io.File;
import java.io.IOException;

/** Latar halaman tab baru: warna, gradasi, foto, atau video tanpa suara yang berulang. */
class Backdrop extends FrameLayout {
    private final Theme theme;
    private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
    /** Dipanggil saat isi latar berubah, supaya kotak buram di atasnya digambar ulang. */
    private final Runnable changed;

    private String key = Wallpaper.NONE;
    private long stamp;
    private Bitmap photo;
    private GradientDrawable gradient;

    private TextureView texture;
    private View shade;
    private MediaPlayer player;
    private Surface surface;
    private boolean prepared;
    private boolean showing;
    private int videoWidth;
    private int videoHeight;
    private long lastFrame;

    /** Salinan kecil latar yang sudah diburamkan. */
    private Bitmap small;
    private boolean stale = true;
    private int smallRadius;

    Backdrop(Context context, Runnable changed) {
        super(context);
        theme = Theme.current(context);
        this.changed = changed;
        setWillNotDraw(false);
    }

    boolean hasWallpaper() {
        return !key.isEmpty();
    }

    /** Terapkan pilihan terbaru. Video yang sama tidak diputar ulang dari awal. */
    void apply() {
        Context context = getContext();
        String next = Wallpaper.selected(context);
        File file = next.equals(Wallpaper.PHOTO) ? Wallpaper.photoFile(context)
                : next.equals(Wallpaper.VIDEO) ? Wallpaper.videoFile(context) : null;
        long modified = file == null ? 0 : file.lastModified();
        if (!next.equals(key) || modified != stamp) {
            releaseVideo();
            key = next;
            stamp = modified;
            photo = null;
            gradient = null;
            if (key.equals(Wallpaper.PHOTO)) photo = Wallpaper.photo(context, 1);
            if (key.equals(Wallpaper.VIDEO)) addVideo();
            for (int i = 0; i < Wallpaper.KEYS.length; i++) {
                if (Wallpaper.KEYS[i].equals(key)) gradient = Wallpaper.gradient(i);
            }
        }
        if (shade != null) shade.setBackgroundColor(shadeColor());
        applyCrop();
        refresh();
    }

    private void refresh() {
        stale = true;
        invalidate();
        changed.run();
    }

    private int shadeColor() {
        return Wallpaper.dim(getContext()) * 255 / 100 << 24;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        paintStill(canvas, getWidth(), getHeight());
    }

    /** Semua wallpaper selain video digambar di sini. */
    private void paintStill(Canvas canvas, int width, int height) {
        if (width <= 0 || height <= 0) return;
        if (gradient != null) {
            gradient.setBounds(0, 0, width, height);
            gradient.draw(canvas);
        } else if (photo != null) {
            RectF part = Wallpaper.visible(photo.getWidth(), photo.getHeight(), width, height,
                    Wallpaper.crop(getContext(), Wallpaper.PHOTO));
            Rect source = new Rect();
            part.round(source);
            canvas.drawBitmap(photo, source, new Rect(0, 0, width, height), paint);
        } else {
            canvas.drawColor(key.equals(Wallpaper.VIDEO) ? 0xFF000000 : theme.page);
            return;
        }
        canvas.drawColor(shadeColor());
    }

    // ------------------------------------------------------------------ video

    private void addVideo() {
        texture = new TextureView(getContext());
        texture.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            @Override
            public void onSurfaceTextureAvailable(SurfaceTexture st, int w, int h) {
                surface = new Surface(st);
                startPlayer();
            }

            @Override
            public void onSurfaceTextureSizeChanged(SurfaceTexture st, int w, int h) {
                applyCrop();
            }

            @Override
            public boolean onSurfaceTextureDestroyed(SurfaceTexture st) {
                releasePlayer();
                return true;
            }

            @Override
            public void onSurfaceTextureUpdated(SurfaceTexture st) {
                // Kotak buram cukup diperbarui sekitar 15 kali per detik.
                long now = SystemClock.uptimeMillis();
                if (Wallpaper.blur(getContext()) == 0 || now - lastFrame < 66) return;
                lastFrame = now;
                stale = true;
                changed.run();
            }
        });
        addView(texture, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        shade = new View(getContext());
        addView(shade, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
    }

    private void startPlayer() {
        releasePlayer();
        MediaPlayer media = new MediaPlayer();
        player = media;
        try {
            media.setDataSource(Wallpaper.videoFile(getContext()).getPath());
            media.setSurface(surface);
            media.setLooping(true);
            media.setVolume(0f, 0f);
            media.setOnVideoSizeChangedListener((p, w, h) -> {
                videoWidth = w;
                videoHeight = h;
                applyCrop();
            });
            media.setOnPreparedListener(p -> {
                prepared = true;
                if (showing) p.start();
                else p.seekTo(0);
            });
            media.setOnErrorListener((p, what, extra) -> {
                // Format yang tidak didukung: tampilkan gambar pertamanya saja.
                post(this::fallBack);
                return true;
            });
            media.prepareAsync();
        } catch (IOException | RuntimeException e) {
            post(this::fallBack);
        }
    }

    private void fallBack() {
        if (!key.equals(Wallpaper.VIDEO)) return;
        releaseVideo();
        photo = Wallpaper.frame(Wallpaper.videoFile(getContext()), 1920);
        refresh();
    }

    private void releasePlayer() {
        prepared = false;
        if (player != null) {
            player.release();
            player = null;
        }
    }

    private void releaseVideo() {
        releasePlayer();
        if (texture != null) {
            removeView(texture);
            removeView(shade);
            texture = null;
            shade = null;
        }
        videoWidth = 0;
        videoHeight = 0;
    }

    private void applyCrop() {
        int width = getWidth();
        int height = getHeight();
        if (texture == null || videoWidth == 0 || videoHeight == 0 || width == 0 || height == 0) {
            return;
        }
        RectF part = Wallpaper.visible(videoWidth, videoHeight, width, height,
                Wallpaper.crop(getContext(), Wallpaper.VIDEO));
        float scale = width / part.width();
        Matrix matrix = new Matrix();
        matrix.setScale(videoWidth * scale / width, videoHeight * scale / height);
        matrix.postTranslate(-part.left * scale, -part.top * scale);
        texture.setTransform(matrix);
        texture.invalidate();
    }

    /** Video berhenti saat halaman tab baru atau aplikasi tidak terlihat. */
    @Override
    public void onVisibilityAggregated(boolean visible) {
        super.onVisibilityAggregated(visible);
        showing = visible;
        if (player == null || !prepared) return;
        if (visible) player.start();
        else player.pause();
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldWidth, int oldHeight) {
        super.onSizeChanged(w, h, oldWidth, oldHeight);
        post(() -> {
            applyCrop();
            refresh();
        });
    }

    // ------------------------------------------------------------------ buram

    /** Latar versi seperempat ukuran yang diburamkan, atau null bila belum bisa dibuat. */
    Bitmap blurred() {
        int width = getWidth() / 4;
        int height = getHeight() / 4;
        if (width <= 0 || height <= 0) return null;
        int radius = Math.max(1, Math.round(Wallpaper.blur(getContext()) * 7 / 100f));
        if (small == null || small.getWidth() != width || small.getHeight() != height) {
            small = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            stale = true;
        }
        if (!stale && radius == smallRadius) return small;
        Canvas canvas = new Canvas(small);
        if (texture != null && videoWidth > 0) {
            Bitmap frame = texture.getBitmap(width, height);
            if (frame == null) return null;
            RectF part = Wallpaper.visible(videoWidth, videoHeight, getWidth(), getHeight(),
                    Wallpaper.crop(getContext(), Wallpaper.VIDEO));
            // getBitmap memberi seluruh gambar video yang diregangkan seukuran permintaan.
            Rect source = new Rect(Math.round(part.left * width / videoWidth),
                    Math.round(part.top * height / videoHeight),
                    Math.round(part.right * width / videoWidth),
                    Math.round(part.bottom * height / videoHeight));
            canvas.drawBitmap(frame, source, new Rect(0, 0, width, height), paint);
            canvas.drawColor(shadeColor());
            frame.recycle();
        } else {
            canvas.save();
            canvas.scale((float) width / getWidth(), (float) height / getHeight());
            paintStill(canvas, getWidth(), getHeight());
            canvas.restore();
        }
        blur(small, radius);
        smallRadius = radius;
        stale = false;
        return small;
    }

    /** Tiga kali rata-rata kotak, hasilnya mendekati blur Gaussian. */
    private static void blur(Bitmap bitmap, int radius) {
        int width = bitmap.getWidth();
        int height = bitmap.getHeight();
        int[] a = new int[width * height];
        int[] b = new int[a.length];
        bitmap.getPixels(a, 0, width, 0, 0, width, height);
        for (int pass = 0; pass < 3; pass++) {
            for (int y = 0; y < height; y++) average(a, b, y * width, 1, width, radius);
            for (int x = 0; x < width; x++) average(b, a, x, width, height, radius);
        }
        bitmap.setPixels(a, 0, width, 0, 0, width, height);
    }

    private static void average(int[] from, int[] to, int start, int step, int count, int radius) {
        int window = radius * 2 + 1;
        int red = 0;
        int green = 0;
        int blue = 0;
        for (int i = -radius; i <= radius; i++) {
            int c = from[start + Math.max(0, Math.min(count - 1, i)) * step];
            red += c >> 16 & 0xFF;
            green += c >> 8 & 0xFF;
            blue += c & 0xFF;
        }
        for (int i = 0; i < count; i++) {
            to[start + i * step] = 0xFF000000 | red / window << 16 | green / window << 8
                    | blue / window;
            int in = from[start + Math.min(count - 1, i + radius + 1) * step];
            int out = from[start + Math.max(0, i - radius) * step];
            red += (in >> 16 & 0xFF) - (out >> 16 & 0xFF);
            green += (in >> 8 & 0xFF) - (out >> 8 & 0xFF);
            blue += (in & 0xFF) - (out & 0xFF);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        releasePlayer();
        super.onDetachedFromWindow();
    }
}
