package io.github.election;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.widget.ImageView;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Mengambil ikon asli dari situsnya, lalu menyimpannya agar tetap ada saat offline. */
class Icons {
    private static final Pattern LINK = Pattern.compile("<link\\b[^>]*>", Pattern.CASE_INSENSITIVE);
    private static final Pattern REL = Pattern.compile(
            "\\brel\\s*=\\s*[\"']?[^\"'>]*icon", Pattern.CASE_INSENSITIVE);
    private static final Pattern HREF = Pattern.compile(
            "\\bhref\\s*=\\s*[\"']?([^\"'\\s>]+)", Pattern.CASE_INSENSITIVE);

    private final File dir;
    private final ExecutorService pool = Executors.newFixedThreadPool(3);
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Map<String, Bitmap> memory = new HashMap<>();
    private final Set<String> missing = new HashSet<>();

    Icons(Context context) {
        dir = new File(context.getFilesDir(), "icons");
        dir.mkdirs();
    }

    /** Huruf depan dipakai dulu, lalu diganti ikon asli begitu tersedia. */
    void into(ImageView view, String page, String name) {
        view.setImageBitmap(letter(name));
        load(view, page);
    }

    /** Sama, tetapi memakai gambar pengganti selama ikon belum ada. */
    void into(ImageView view, String page, int placeholder) {
        view.setImageResource(placeholder);
        // Gambar pengganti diwarnai sesuai tema; ikon asli situs dibiarkan apa adanya.
        view.setColorFilter(Theme.current(view.getContext()).dim);
        load(view, page);
    }

    private void load(ImageView view, String page) {
        String host = Uri.parse(page).getHost();
        if (host == null) host = page;
        String key = host.replaceAll("[^A-Za-z0-9.-]", "_");
        view.setTag(key);
        Bitmap known = memory.get(key);
        if (known != null) {
            view.clearColorFilter();
            view.setImageBitmap(known);
            return;
        }
        // Situs tanpa ikon tidak dicoba lagi sampai aplikasi dibuka ulang.
        if (missing.contains(key)) return;
        pool.execute(() -> {
            File file = new File(dir, key + ".png");
            Bitmap icon = BitmapFactory.decodeFile(file.getPath());
            if (icon == null) {
                icon = fetch(page);
                if (icon != null) save(icon, file);
            }
            Bitmap found = icon;
            main.post(() -> {
                if (found == null) {
                    missing.add(key);
                    return;
                }
                memory.put(key, found);
                // Tampilan yang sudah dipakai untuk situs lain tidak ditimpa.
                if (key.equals(view.getTag())) {
                    view.clearColorFilter();
                    view.setImageBitmap(found);
                }
            });
        });
    }

    private static Bitmap letter(String name) {
        Bitmap bitmap = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(0xFF8C8FA3);
        paint.setTextSize(46);
        paint.setTextAlign(Paint.Align.CENTER);
        String first = name.isEmpty() ? "?" : name.substring(0, 1).toUpperCase();
        canvas.drawText(first, 32, 48, paint);
        return bitmap;
    }

    private static Bitmap fetch(String page) {
        Uri uri = Uri.parse(page);
        if (uri.getHost() == null) return null;
        // Gmail mengalihkan ke halaman masuk, jadi ikonnya diambil langsung.
        if ("mail.google.com".equals(uri.getHost())) {
            return image("https://ssl.gstatic.com/ui/v1/icons/mail/rfr/gmail.ico");
        }
        String root = "https://" + uri.getEncodedAuthority();
        Bitmap icon = image(root + "/apple-touch-icon.png");
        if (icon != null) return icon;
        for (String link : declared(root + "/")) {
            icon = image(link);
            if (icon != null) return icon;
        }
        return image(root + "/favicon.ico");
    }

    /** Ikon yang disebut di halaman depan situs. */
    private static List<String> declared(String page) {
        List<String> links = new ArrayList<>();
        byte[] data = download(page, 600_000);
        if (data == null) return links;
        Matcher tags = LINK.matcher(new String(data, StandardCharsets.UTF_8));
        while (tags.find() && links.size() < 4) {
            String tag = tags.group();
            Matcher href = HREF.matcher(tag);
            if (!REL.matcher(tag).find() || !href.find()) continue;
            try {
                URL link = new URL(new URL(page), href.group(1));
                if (link.getPath().endsWith(".svg")) continue;
                links.add(link.toString());
            } catch (IOException ignored) {
            }
        }
        return links;
    }

    static Bitmap image(String url) {
        byte[] data = download(url, 1_000_000);
        if (data == null) return null;
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeByteArray(data, 0, data.length, options);
        if (options.outWidth <= 0 || options.outWidth > 2048 || options.outHeight > 2048) return null;
        options.inSampleSize = Math.max(1, options.outWidth / 128);
        options.inJustDecodeBounds = false;
        return BitmapFactory.decodeByteArray(data, 0, data.length, options);
    }

    private static byte[] download(String url, int limit) {
        HttpURLConnection connection = null;
        try {
            if (!url.startsWith("https://")) return null;
            connection = (HttpURLConnection) new URL(url).openConnection();
            connection.setConnectTimeout(8000);
            connection.setReadTimeout(8000);
            connection.setRequestProperty("User-Agent",
                    "Mozilla/5.0 (X11; Linux x86_64; rv:140.0) Gecko/20100101 Firefox/140.0");
            if (connection.getResponseCode() != 200) return null;
            try (InputStream in = connection.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                int read;
                while (out.size() < limit && (read = in.read(buffer)) != -1) {
                    out.write(buffer, 0, read);
                }
                return out.toByteArray();
            }
        } catch (Exception e) {
            return null;
        } finally {
            if (connection != null) connection.disconnect();
        }
    }

    private static void save(Bitmap icon, File file) {
        try (OutputStream out = new FileOutputStream(file)) {
            icon.compress(Bitmap.CompressFormat.PNG, 100, out);
        } catch (IOException ignored) {
        }
    }
}
