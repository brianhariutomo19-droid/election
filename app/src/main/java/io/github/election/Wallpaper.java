package io.github.election;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.ImageDecoder;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;

/** Wallpaper halaman tab baru: warna bawaan atau foto dari galeri. */
class Wallpaper {
    static final String NONE = "";
    static final String CUSTOM = "custom";
    static final String[] KEYS = {"sunset", "ocean", "forest", "purple", "night"};
    static final int[] NAMES = {R.string.wallpaper_sunset, R.string.wallpaper_ocean,
            R.string.wallpaper_forest, R.string.wallpaper_purple, R.string.wallpaper_night};
    private static final int[][] COLORS = {
            {0xFF3A1C71, 0xFFD76D77, 0xFFFFAF7B},
            {0xFF0F2027, 0xFF205375, 0xFF4CA1AF},
            {0xFF0B2E24, 0xFF1D6F4E, 0xFF7BB661},
            {0xFF00003A, 0xFF2A2A8A, 0xFF9999FF},
            {0xFF000000, 0xFF1B1B3A, 0xFF4B3A6E}};

    /** Foto yang sudah dibaca, supaya menggeser pengatur gelap tidak membaca file berulang. */
    private static Bitmap cached;

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("settings", Context.MODE_PRIVATE);
    }

    private static File file(Context context) {
        return new File(context.getFilesDir(), "wallpaper.jpg");
    }

    static boolean hasPhoto(Context context) {
        return file(context).length() > 0;
    }

    static String selected(Context context) {
        return prefs(context).getString("wallpaper", NONE);
    }

    static void select(Context context, String key) {
        prefs(context).edit().putString("wallpaper", key).apply();
    }

    /** Persentase penggelapan supaya tulisan tetap terbaca. */
    static int dim(Context context) {
        return prefs(context).getInt("wallpaperDim", 25);
    }

    static void setDim(Context context, int value) {
        prefs(context).edit().putInt("wallpaperDim", value).apply();
    }

    static GradientDrawable gradient(int index) {
        return new GradientDrawable(GradientDrawable.Orientation.TL_BR, COLORS[index]);
    }

    static Bitmap photo(Context context, int sample) {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = sample;
        return hasPhoto(context)
                ? BitmapFactory.decodeFile(file(context).getPath(), options) : null;
    }

    /** Latar yang dipilih, atau null bila tanpa wallpaper. */
    static Drawable current(Context context) {
        String key = selected(context);
        if (key.equals(CUSTOM)) {
            if (cached == null) cached = photo(context, 1);
            return cached == null ? null : new Cropped(cached, dim(context));
        }
        for (int i = 0; i < KEYS.length; i++) {
            if (KEYS[i].equals(key)) return new Shaded(gradient(i), dim(context));
        }
        return null;
    }

    /** Salin foto pilihan ke penyimpanan aplikasi dalam ukuran secukupnya. */
    static void save(Context context, Uri uri) throws IOException {
        int limit = 1920;
        Bitmap bitmap;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            bitmap = ImageDecoder.decodeBitmap(
                    ImageDecoder.createSource(context.getContentResolver(), uri),
                    (decoder, info, source) -> {
                        decoder.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
                        int side = Math.max(info.getSize().getWidth(), info.getSize().getHeight());
                        if (side > limit) {
                            decoder.setTargetSize(
                                    Math.max(1, info.getSize().getWidth() * limit / side),
                                    Math.max(1, info.getSize().getHeight() * limit / side));
                        }
                    });
        } else {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            try (InputStream in = context.getContentResolver().openInputStream(uri)) {
                BitmapFactory.decodeStream(in, null, options);
            }
            options.inSampleSize = 1;
            while (Math.max(options.outWidth, options.outHeight) / options.inSampleSize > limit) {
                options.inSampleSize *= 2;
            }
            options.inJustDecodeBounds = false;
            try (InputStream in = context.getContentResolver().openInputStream(uri)) {
                bitmap = BitmapFactory.decodeStream(in, null, options);
            }
        }
        if (bitmap == null) throw new IOException("bukan gambar");
        File temporary = new File(context.getFilesDir(), "wallpaper.tmp");
        try (FileOutputStream out = new FileOutputStream(temporary)) {
            bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out);
        }
        if (!temporary.renameTo(file(context))) throw new IOException("gagal menyimpan");
        cached = null;
    }

    /** Foto memenuhi halaman tanpa gepeng: diskala lalu dipotong di tengah. */
    private static class Cropped extends Drawable {
        private final Bitmap bitmap;
        private final int shade;
        private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG);
        private final Rect source = new Rect();

        Cropped(Bitmap bitmap, int dim) {
            this.bitmap = bitmap;
            shade = dim * 255 / 100 << 24;
        }

        @Override
        public void draw(Canvas canvas) {
            Rect to = getBounds();
            if (to.isEmpty()) return;
            float scale = Math.max((float) to.width() / bitmap.getWidth(),
                    (float) to.height() / bitmap.getHeight());
            int width = Math.round(to.width() / scale);
            int height = Math.round(to.height() / scale);
            int left = (bitmap.getWidth() - width) / 2;
            int top = (bitmap.getHeight() - height) / 2;
            source.set(left, top, left + width, top + height);
            canvas.drawBitmap(bitmap, source, to, paint);
            canvas.drawColor(shade);
        }

        @Override
        public void setAlpha(int alpha) {
            paint.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(ColorFilter filter) {
            paint.setColorFilter(filter);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.OPAQUE;
        }
    }

    /** Gradasi bawaan dengan lapisan penggelap yang sama seperti foto. */
    private static class Shaded extends Drawable {
        private final Drawable base;
        private final int shade;

        Shaded(Drawable base, int dim) {
            this.base = base;
            shade = dim * 255 / 100 << 24;
        }

        @Override
        public void draw(Canvas canvas) {
            base.setBounds(getBounds());
            base.draw(canvas);
            canvas.drawColor(shade);
        }

        @Override
        public void setAlpha(int alpha) {
            base.setAlpha(alpha);
        }

        @Override
        public void setColorFilter(ColorFilter filter) {
            base.setColorFilter(filter);
        }

        @Override
        public int getOpacity() {
            return PixelFormat.OPAQUE;
        }
    }
}
