package io.github.election;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.ImageDecoder;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.media.MediaMetadataRetriever;
import android.net.Uri;
import android.os.Build;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Locale;

/** Pilihan wallpaper, berkasnya, potongannya, dan tampilan kotak di atasnya. */
class Wallpaper {
    static final String NONE = "";
    static final String PHOTO = "custom";
    static final String VIDEO = "video";
    static final String[] KEYS = {"sunset", "ocean", "forest", "purple", "night"};
    static final int[] NAMES = {R.string.wallpaper_sunset, R.string.wallpaper_ocean,
            R.string.wallpaper_forest, R.string.wallpaper_purple, R.string.wallpaper_night};
    private static final int[][] COLORS = {
            {0xFF3A1C71, 0xFFD76D77, 0xFFFFAF7B},
            {0xFF0F2027, 0xFF205375, 0xFF4CA1AF},
            {0xFF0B2E24, 0xFF1D6F4E, 0xFF7BB661},
            {0xFF00003A, 0xFF2A2A8A, 0xFF9999FF},
            {0xFF000000, 0xFF1B1B3A, 0xFF4B3A6E}};
    private static final long MAX_VIDEO = 200L * 1024 * 1024;

    static class TooBig extends IOException {
    }

    private static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("settings", Context.MODE_PRIVATE);
    }

    static File photoFile(Context context) {
        return new File(context.getFilesDir(), "wallpaper.jpg");
    }

    static File videoFile(Context context) {
        return new File(context.getFilesDir(), "wallpaper.video");
    }

    /** Wallpaper yang dipakai; kosong bila berkasnya sudah tidak ada. */
    static String selected(Context context) {
        String key = prefs(context).getString("wallpaper", NONE);
        if (key.equals(PHOTO) && photoFile(context).length() == 0) return NONE;
        if (key.equals(VIDEO) && videoFile(context).length() == 0) return NONE;
        return key;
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

    /** Transparansi latar kolom pencarian dan pintasan, 0 (pekat) sampai 100 (bening). */
    static int clear(Context context) {
        return prefs(context).getInt("tileClear", 0);
    }

    static void setClear(Context context, int value) {
        prefs(context).edit().putInt("tileClear", value).apply();
    }

    static int blur(Context context) {
        return prefs(context).getInt("tileBlur", 0);
    }

    static void setBlur(Context context, int value) {
        prefs(context).edit().putInt("tileBlur", value).apply();
    }

    /** Potongan foto atau video: perbesaran, lalu titik tengah sebagai pecahan lebar dan tinggi. */
    static float[] crop(Context context, String key) {
        float[] crop = {1f, 0.5f, 0.5f};
        String[] saved = prefs(context).getString("crop_" + key, "").split(";");
        if (saved.length == 3) {
            try {
                for (int i = 0; i < 3; i++) crop[i] = Float.parseFloat(saved[i]);
            } catch (NumberFormatException e) {
                return new float[] {1f, 0.5f, 0.5f};
            }
        }
        return crop;
    }

    static void setCrop(Context context, String key, float[] crop) {
        prefs(context).edit().putString("crop_" + key,
                String.format(Locale.US, "%f;%f;%f", crop[0], crop[1], crop[2])).apply();
    }

    /**
     * Bagian sumber (sw x sh) yang tampil pada bidang (vw x vh). Sumber selalu memenuhi bidang
     * tanpa gepeng. Titik tengah pada crop ikut dirapikan supaya tidak keluar dari sumber.
     */
    static RectF visible(int sw, int sh, int vw, int vh, float[] crop) {
        float scale = Math.max((float) vw / sw, (float) vh / sh) * Math.max(1f, crop[0]);
        float width = vw / scale;
        float height = vh / scale;
        float x = Math.max(width / 2, Math.min(sw - width / 2, crop[1] * sw));
        float y = Math.max(height / 2, Math.min(sh - height / 2, crop[2] * sh));
        crop[1] = x / sw;
        crop[2] = y / sh;
        return new RectF(x - width / 2, y - height / 2, x + width / 2, y + height / 2);
    }

    static GradientDrawable gradient(int index) {
        return new GradientDrawable(GradientDrawable.Orientation.TL_BR, COLORS[index]);
    }

    static Bitmap photo(Context context, int sample) {
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inSampleSize = sample;
        File file = photoFile(context);
        return file.length() > 0 ? BitmapFactory.decodeFile(file.getPath(), options) : null;
    }

    /** Gambar pertama video, dengan sisi terpanjang paling besar side piksel. */
    static Bitmap frame(File video, int side) {
        MediaMetadataRetriever reader = new MediaMetadataRetriever();
        try {
            reader.setDataSource(video.getPath());
            Bitmap frame = reader.getFrameAtTime(0);
            if (frame == null) return null;
            int longest = Math.max(frame.getWidth(), frame.getHeight());
            if (longest <= side) return frame;
            return Bitmap.createScaledBitmap(frame, Math.max(1, frame.getWidth() * side / longest),
                    Math.max(1, frame.getHeight() * side / longest), true);
        } catch (RuntimeException e) {
            return null;
        } finally {
            try {
                reader.release();
            } catch (IOException | RuntimeException ignored) {
            }
        }
    }

    /** Salin foto pilihan ke penyimpanan aplikasi dalam ukuran secukupnya. */
    static void savePhoto(Context context, Uri uri) throws IOException {
        int limit = 2560;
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
        if (!temporary.renameTo(photoFile(context))) throw new IOException("gagal menyimpan");
        prefs(context).edit().remove("crop_" + PHOTO).apply();
    }

    static void saveVideo(Context context, Uri uri) throws IOException {
        File temporary = new File(context.getFilesDir(), "video.tmp");
        try {
            try (InputStream in = context.getContentResolver().openInputStream(uri);
                    OutputStream out = new FileOutputStream(temporary)) {
                if (in == null) throw new IOException("tidak bisa dibuka");
                byte[] buffer = new byte[64 * 1024];
                long total = 0;
                int read;
                while ((read = in.read(buffer)) != -1) {
                    total += read;
                    if (total > MAX_VIDEO) throw new TooBig();
                    out.write(buffer, 0, read);
                }
            }
            if (frame(temporary, 64) == null) throw new IOException("bukan video");
            if (!temporary.renameTo(videoFile(context))) throw new IOException("gagal menyimpan");
            prefs(context).edit().remove("crop_" + VIDEO).apply();
        } finally {
            temporary.delete();
        }
    }
}
