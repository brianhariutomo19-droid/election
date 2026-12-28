package io.github.election;

import android.app.AlertDialog;
import android.app.Dialog;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import android.view.inputmethod.EditorInfo;

import org.json.JSONArray;
import org.json.JSONObject;
import org.mozilla.geckoview.AllowOrDeny;
import org.mozilla.geckoview.GeckoResult;
import org.mozilla.geckoview.GeckoRuntime;
import org.mozilla.geckoview.GeckoSession;
import org.mozilla.geckoview.GeckoView;
import org.mozilla.geckoview.WebExtension;
import org.mozilla.geckoview.WebExtensionController;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Toko ekstensi khusus Android dan pengelola ekstensi terpasang. */
class Extensions implements WebExtensionController.PromptDelegate {
    /** Ekstensi yang terbukti bermasalah di Election disembunyikan dari toko. */
    private static final Set<String> HIDDEN = new HashSet<>(Arrays.asList());

    interface Tabs {
        /** Buat tab untuk ekstensi. Sesinya dibuka oleh GeckoView. */
        GeckoSession tabForExtension(String url);
        void openTab(String url);
    }

    private final Ui ui;
    private final GeckoRuntime runtime;
    private final Tabs tabs;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Map<String, WebExtension.Action> actions = new HashMap<>();
    private final List<WebExtension> installed = new ArrayList<>();
    /** Pemasangan hanya diterima kalau berasal dari toko ini. */
    private boolean fromStore;

    Extensions(Ui ui, GeckoRuntime runtime, Tabs tabs) {
        this.ui = ui;
        this.runtime = runtime;
        this.tabs = tabs;
        runtime.getWebExtensionController().setPromptDelegate(this);
        refresh(null);
    }

    private void refresh(Runnable then) {
        runtime.getWebExtensionController().list().accept(list -> {
            installed.clear();
            if (list != null) {
                for (WebExtension e : list) {
                    if (e.isBuiltIn) continue;
                    installed.add(e);
                    attach(e);
                }
            }
            if (then != null) then.run();
        }, error -> toast(ui.text(R.string.load_failed)));
    }

    private void attach(WebExtension extension) {
        extension.setActionDelegate(new WebExtension.ActionDelegate() {
            @Override
            public void onBrowserAction(WebExtension e, GeckoSession s, WebExtension.Action action) {
                if (s == null) actions.put(e.id, action);
            }

            @Override
            public GeckoResult<GeckoSession> onTogglePopup(WebExtension e, WebExtension.Action a) {
                return popup(e);
            }

            @Override
            public GeckoResult<GeckoSession> onOpenPopup(WebExtension e, WebExtension.Action a) {
                return popup(e);
            }
        });
        extension.setTabDelegate(new WebExtension.TabDelegate() {
            @Override
            public GeckoResult<GeckoSession> onNewTab(WebExtension source,
                    WebExtension.CreateTabDetails details) {
                return GeckoResult.fromValue(tabs.tabForExtension(details.url));
            }

            @Override
            public void onOpenOptionsPage(WebExtension source) {
                if (source.metaData.optionsPageUrl != null) {
                    tabs.openTab(source.metaData.optionsPageUrl);
                }
            }
        });
    }

    /** Panel kecil milik ekstensi, seperti ikon di toolbar PC. */
    private GeckoResult<GeckoSession> popup(WebExtension extension) {
        GeckoSession session = new GeckoSession();
        session.open(runtime);
        GeckoView view = new GeckoView(ui.activity);
        view.setSession(session);
        Dialog dialog = new Dialog(ui.activity);
        dialog.setTitle(extension.metaData.name);
        dialog.setContentView(view, new ViewGroup.LayoutParams(ui.dp(418), ui.dp(380)));
        session.setContentDelegate(new GeckoSession.ContentDelegate() {
            @Override
            public void onCloseRequest(GeckoSession s) {
                dialog.dismiss();
            }
        });
        dialog.setOnDismissListener(d -> {
            view.releaseSession();
            session.close();
        });
        MainActivity.keyboardFlag(dialog.getWindow(), ui.activity.getResources().getConfiguration());
        dialog.show();
        Ui.dock(dialog.getWindow(), ui.activity, ui.dp(424));
        return GeckoResult.fromValue(session);
    }

    @Override
    public GeckoResult<WebExtension.PermissionPromptResponse> onInstallPromptRequest(
            WebExtension extension, String[] permissions, String[] origins, String[] data) {
        GeckoResult<WebExtension.PermissionPromptResponse> result = new GeckoResult<>();
        if (!fromStore) {
            toast(ui.text(R.string.install_from_store));
            result.complete(new WebExtension.PermissionPromptResponse(false, false, false));
            return result;
        }
        StringBuilder message = new StringBuilder(ui.text(R.string.permissions));
        for (String p : permissions) message.append("\n\u2022 ").append(p);
        if (origins.length > 0) message.append("\n\u2022 ").append(ui.text(R.string.all_sites));
        for (String p : data) message.append("\n\u2022 ").append(p);
        boolean[] answered = new boolean[1];
        ui.show(new AlertDialog.Builder(ui.activity)
                .setTitle(ui.text(R.string.install_ask, extension.metaData.name))
                .setMessage(message)
                .setPositiveButton(R.string.install, (d, w) -> {
                    answered[0] = true;
                    result.complete(new WebExtension.PermissionPromptResponse(true, false, false));
                })
                .setNegativeButton(R.string.cancel, null)
                .setOnDismissListener(d -> {
                    if (!answered[0]) {
                        result.complete(
                                new WebExtension.PermissionPromptResponse(false, false, false));
                    }
                }));
        return result;
    }

    @Override
    public GeckoResult<AllowOrDeny> onUpdatePrompt(WebExtension extension, String[] permissions,
            String[] origins, String[] data) {
        return GeckoResult.fromValue(AllowOrDeny.DENY);
    }

    /** Daftar ekstensi terpasang. */
    void show() {
        refresh(() -> {
            Ui.Menu menu = new Ui.Menu();
            menu.add("+ " + ui.text(R.string.store), this::store);
            for (WebExtension e : installed) {
                menu.add(e.metaData.name,
                        ui.text(e.metaData.enabled ? R.string.on : R.string.off), () -> manage(e));
            }
            choose(ui.text(R.string.extensions), menu);
        });
    }

    private void choose(String title, Ui.Menu menu) {
        String[] labels = new String[menu.items.size()];
        for (int i = 0; i < labels.length; i++) {
            Ui.Item item = menu.items.get(i);
            labels[i] = item.hint.isEmpty() ? item.label : item.label + "  \u00B7  " + item.hint;
        }
        ui.show(new AlertDialog.Builder(ui.activity).setTitle(title)
                .setItems(labels, (d, i) -> menu.items.get(i).action.run())
                .setNegativeButton(R.string.close, null));
    }

    private void manage(WebExtension extension) {
        WebExtensionController controller = runtime.getWebExtensionController();
        Ui.Menu menu = new Ui.Menu();
        boolean enabled = extension.metaData.enabled;
        if (enabled && actions.containsKey(extension.id)) {
            menu.add(ui.text(R.string.open_panel), () -> actions.get(extension.id).click());
        }
        if (enabled && extension.metaData.optionsPageUrl != null) {
            menu.add(ui.text(R.string.options),
                    () -> tabs.openTab(extension.metaData.optionsPageUrl));
        }
        menu.add(ui.text(enabled ? R.string.disable : R.string.enable), () ->
                (enabled ? controller.disable(extension, WebExtensionController.EnableSource.USER)
                        : controller.enable(extension, WebExtensionController.EnableSource.USER))
                        .accept(e -> show(), error -> toast(ui.text(R.string.load_failed))));
        menu.add(ui.text(R.string.remove), () -> controller.uninstall(extension).accept(v -> {
            actions.remove(extension.id);
            show();
        }, error -> toast(ui.text(R.string.load_failed))));
        choose(extension.metaData.name, menu);
    }

    /** Katalog resmi Mozilla, disaring hanya yang menyatakan mendukung Android. */
    private void store() {
        LinearLayout content = new LinearLayout(ui.activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(ui.dp(16), 0, ui.dp(16), 0);
        EditText search = new EditText(ui.activity);
        search.setHint(R.string.search);
        search.setSingleLine(true);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        search.setInputType(EditorInfo.TYPE_CLASS_TEXT);
        content.addView(search);
        ScrollView scroll = new ScrollView(ui.activity);
        LinearLayout list = new LinearLayout(ui.activity);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);
        content.setMinimumHeight(10000);
        content.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        ui.showWide(new AlertDialog.Builder(ui.activity).setTitle(R.string.store).setView(content)
                .setPositiveButton(R.string.close, null));
        search.setOnEditorActionListener((v, action, event) -> {
            if (event == null || event.getAction() == android.view.KeyEvent.ACTION_DOWN) {
                query(list, search.getText().toString().trim());
            }
            return true;
        });
        query(list, "");
    }

    private void query(LinearLayout list, String words) {
        message(list, ui.text(R.string.loading));
        list.setTag(words);
        String url = "https://addons.mozilla.org/api/v5/addons/search/?app=android&type=extension"
                + "&page_size=40" + (words.isEmpty() ? "&promoted=recommended&sort=users"
                : "&q=" + Uri.encode(words));
        new Thread(() -> {
            JSONArray results = null;
            try {
                HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
                c.setConnectTimeout(10000);
                c.setReadTimeout(15000);
                StringBuilder body = new StringBuilder();
                try (BufferedReader in = new BufferedReader(
                        new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = in.readLine()) != null) body.append(line);
                }
                results = new JSONObject(body.toString()).getJSONArray("results");
            } catch (Exception ignored) {
            }
            JSONArray found = results;
            main.post(() -> {
                if (!words.equals(list.getTag())) return;
                fill(list, found, words);
            });
        }).start();
    }

    private void fill(LinearLayout list, JSONArray results, String words) {
        if (results == null) {
            message(list, ui.text(R.string.load_failed));
            return;
        }
        list.removeAllViews();
        if (words.isEmpty()) message(list, ui.text(R.string.recommended));
        for (int i = 0; i < results.length(); i++) {
            JSONObject addon = results.optJSONObject(i);
            if (addon == null || HIDDEN.contains(addon.optString("guid"))) continue;
            JSONObject version = addon.optJSONObject("current_version");
            JSONObject file = version == null ? null : version.optJSONObject("file");
            if (file == null) continue;
            list.addView(row(addon, file.optString("url")));
        }
    }

    private View row(JSONObject addon, String download) {
        LinearLayout line = new LinearLayout(ui.activity);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setPadding(0, ui.dp(6), 0, ui.dp(6));
        ImageView icon = new ImageView(ui.activity);
        icon.setImageResource(R.drawable.ic_globe);
        String iconUrl = addon.optString("icon_url");
        new Thread(() -> {
            android.graphics.Bitmap bitmap = Icons.image(iconUrl);
            if (bitmap != null) main.post(() -> icon.setImageBitmap(bitmap));
        }).start();
        line.addView(icon, new LinearLayout.LayoutParams(ui.dp(32), ui.dp(32)));
        LinearLayout texts = new LinearLayout(ui.activity);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(ui.dp(10), 0, ui.dp(8), 0);
        String name = translated(addon.opt("name"));
        TextView title = new TextView(ui.activity);
        title.setText(name);
        title.setTextColor(ui.theme.text);
        texts.addView(title);
        TextView summary = new TextView(ui.activity);
        summary.setText(translated(addon.opt("summary")) + "\n"
                + ui.text(R.string.users, String.valueOf(addon.optInt("average_daily_users"))));
        summary.setTextSize(11);
        summary.setMaxLines(3);
        summary.setTextColor(ui.theme.dim);
        texts.addView(summary);
        line.addView(texts, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        Button install = new Button(ui.activity);
        install.setAllCaps(false);
        boolean have = false;
        for (WebExtension e : installed) have |= e.id.equals(addon.optString("guid"));
        install.setText(have ? R.string.installed : R.string.install);
        install.setEnabled(!have);
        install.setOnClickListener(v -> {
            if (!download.startsWith("https://addons.mozilla.org/")) return;
            install.setEnabled(false);
            fromStore = true;
            runtime.getWebExtensionController().install(download).accept(extension -> {
                fromStore = false;
                if (extension != null) {
                    attach(extension);
                    installed.add(extension);
                    install.setText(R.string.installed);
                    toast(ui.text(R.string.installed_ok, name));
                }
            }, error -> {
                fromStore = false;
                install.setEnabled(true);
                toast(ui.text(R.string.install_failed));
            });
        });
        line.addView(install);
        return line;
    }

    /** Teks katalog bisa berupa string atau objek per bahasa. */
    private static String translated(Object value) {
        if (value instanceof String) return (String) value;
        if (!(value instanceof JSONObject)) return "";
        JSONObject o = (JSONObject) value;
        for (String key : new String[] {java.util.Locale.getDefault().toLanguageTag(),
                "id", "en-US"}) {
            if (!o.isNull(key)) return o.optString(key);
        }
        java.util.Iterator<String> keys = o.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            if (!o.isNull(key) && !key.startsWith("_")) return o.optString(key);
        }
        return "";
    }

    private void message(LinearLayout list, String text) {
        list.removeAllViews();
        TextView view = new TextView(ui.activity);
        view.setText(text);
        view.setTextColor(ui.theme.dim);
        view.setPadding(0, ui.dp(8), 0, ui.dp(8));
        list.addView(view);
    }

    private void toast(String text) {
        Toast.makeText(ui.activity, text, Toast.LENGTH_SHORT).show();
    }
}
