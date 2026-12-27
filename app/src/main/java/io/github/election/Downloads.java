package io.github.election;

import android.app.Activity;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.webkit.MimeTypeMap;
import android.webkit.URLUtil;
import android.widget.Toast;

import org.mozilla.geckoview.GeckoRuntime;
import org.mozilla.geckoview.GeckoWebExecutor;
import org.mozilla.geckoview.WebRequest;
import org.mozilla.geckoview.WebResponse;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Map;

/** Menyimpan file ke folder Unduhan. */
class Downloads {
    private final Activity activity;
    private final GeckoRuntime runtime;
    private final Handler main = new Handler(Looper.getMainLooper());
    final Store store;

    Downloads(Activity activity, GeckoRuntime runtime) {
        this.activity = activity;
        this.runtime = runtime;
        store = new Store(activity, "downloads", 200);
    }

    /** Unduh lewat engine, supaya cookie dan status masuk ikut terbawa. */
    void fetch(String url) {
        new GeckoWebExecutor(runtime).fetch(new WebRequest(url)).accept(this::save,
                error -> toast(activity.getString(R.string.download_failed)));
    }

    void save(WebResponse response) {
        String type = header(response, "content-type");
        if (type != null) type = type.split(";")[0].trim();
        String name = URLUtil.guessFileName(response.uri,
                header(response, "content-disposition"), type);
        save(response.body, name, type, true);
    }

    void save(InputStream body, String name, String type, boolean announce) {
        if (body == null) {
            toast(activity.getString(R.string.download_failed));
            return;
        }
        if (announce) toast(activity.getString(R.string.download_start, name));
        String extension = MimeTypeMap.getFileExtensionFromUrl(Uri.encode(name));
        String mime = type != null ? type
                : MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension);
        new Thread(() -> {
            try (InputStream in = body) {
                Uri saved = write(in, name, mime == null ? "application/octet-stream" : mime);
                main.post(() -> {
                    store.put(name, saved.toString());
                    store.save();
                    toast(activity.getString(R.string.download_done, name));
                });
            } catch (IOException | RuntimeException e) {
                main.post(() -> toast(activity.getString(R.string.download_failed)));
            }
        }).start();
    }

    private Uri write(InputStream in, String name, String mime) throws IOException {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            File file = new File(activity.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), name);
            try (OutputStream out = new FileOutputStream(file)) {
                copy(in, out);
            }
            return Uri.fromFile(file);
        }
        ContentResolver resolver = activity.getContentResolver();
        ContentValues values = new ContentValues();
        values.put(MediaStore.Downloads.DISPLAY_NAME, name);
        values.put(MediaStore.Downloads.MIME_TYPE, mime);
        values.put(MediaStore.Downloads.IS_PENDING, 1);
        Uri uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
        if (uri == null) throw new IOException("insert");
        try (OutputStream out = resolver.openOutputStream(uri)) {
            copy(in, out);
        } catch (IOException e) {
            resolver.delete(uri, null, null);
            throw e;
        }
        values.clear();
        values.put(MediaStore.Downloads.IS_PENDING, 0);
        resolver.update(uri, values, null, null);
        return uri;
    }

    private static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buffer = new byte[64 * 1024];
        int read;
        while ((read = in.read(buffer)) != -1) out.write(buffer, 0, read);
    }

    void open(String uri) {
        try {
            Uri data = Uri.parse(uri);
            String type = activity.getContentResolver().getType(data);
            activity.startActivity(new Intent(Intent.ACTION_VIEW)
                    .setDataAndType(data, type)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
        } catch (RuntimeException e) {
            toast(activity.getString(R.string.open_failed));
        }
    }

    private static String header(WebResponse response, String name) {
        for (Map.Entry<String, String> h : response.headers.entrySet()) {
            if (h.getKey().equalsIgnoreCase(name)) return h.getValue();
        }
        return null;
    }

    private void toast(String message) {
        Toast.makeText(activity, message, Toast.LENGTH_SHORT).show();
    }
}
