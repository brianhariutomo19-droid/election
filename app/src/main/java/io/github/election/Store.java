package io.github.election;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/** Daftar tersimpan: bookmark, riwayat, dan unduhan. Terbaru di urutan pertama. */
class Store {
    static class Entry {
        String title;
        String url;
        long time;

        Entry(String title, String url, long time) {
            this.title = title;
            this.url = url;
            this.time = time;
        }
    }

    final List<Entry> entries = new ArrayList<>();
    private final File file;
    private final int limit;

    Store(Context context, String name, int limit) {
        file = new File(context.getFilesDir(), name + ".json");
        this.limit = limit;
        if (!file.exists()) return;
        try {
            JSONArray array = new JSONArray(
                    new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));
            for (int i = 0; i < array.length(); i++) {
                JSONObject o = array.getJSONObject(i);
                entries.add(new Entry(o.optString("title"), o.getString("url"), o.optLong("time")));
            }
        } catch (IOException | JSONException e) {
            entries.clear();
        }
    }

    Entry find(String url) {
        for (Entry e : entries) {
            if (e.url.equals(url)) return e;
        }
        return null;
    }

    /** Tambah atau pindahkan ke paling atas. */
    void put(String title, String url) {
        Entry old = find(url);
        if (old != null) entries.remove(old);
        entries.add(0, new Entry(title, url, System.currentTimeMillis()));
        while (entries.size() > limit) entries.remove(entries.size() - 1);
    }

    void save() {
        JSONArray array = new JSONArray();
        try {
            for (Entry e : entries) {
                array.put(new JSONObject().put("title", e.title).put("url", e.url)
                        .put("time", e.time));
            }
            File temp = new File(file.getPath() + ".tmp");
            try (FileOutputStream out = new FileOutputStream(temp)) {
                out.write(array.toString().getBytes(StandardCharsets.UTF_8));
            }
            temp.renameTo(file);
        } catch (IOException | JSONException ignored) {
        }
    }
}
