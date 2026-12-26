package io.github.election;

import android.app.Activity;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.Toast;

import org.mozilla.geckoview.AllowOrDeny;
import org.mozilla.geckoview.GeckoResult;
import org.mozilla.geckoview.GeckoRuntime;
import org.mozilla.geckoview.GeckoSession;
import org.mozilla.geckoview.GeckoSessionSettings;
import org.mozilla.geckoview.GeckoView;
import org.mozilla.geckoview.WebResponse;

import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {
    private static final String HOME = "https://www.google.com/";
    private static GeckoRuntime runtime;

    private static class Tab {
        GeckoSession session;
        String url = "";
        String title = "Tab baru";
        boolean back;
        boolean forward;
    }

    private final List<Tab> tabs = new ArrayList<>();
    private Tab current;
    private GeckoView view;
    private LinearLayout tabBar;
    private LinearLayout chrome;
    private EditText address;
    private Prompts prompts;
    private boolean fullScreen;

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        if (runtime == null) runtime = GeckoRuntime.create(getApplicationContext());
        prompts = new Prompts(this);
        buildLayout();
        restoreTabs();
        openIntent(getIntent());
        if (tabs.isEmpty()) newTab(HOME);
        useHardwareKeyboard(getResources().getConfiguration());
    }

    private void buildLayout() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.parseColor("#06231F"));

        chrome = new LinearLayout(this);
        chrome.setOrientation(LinearLayout.VERTICAL);

        HorizontalScrollView scroll = new HorizontalScrollView(this);
        tabBar = new LinearLayout(this);
        scroll.addView(tabBar);
        chrome.addView(scroll);

        LinearLayout bar = new LinearLayout(this);
        bar.addView(button("\u2190", v -> goBack()));
        bar.addView(button("\u2192", v -> goForward()));
        bar.addView(button("\u21BB", v -> current.session.reload()));
        address = new EditText(this);
        address.setSingleLine(true);
        address.setTextSize(14);
        address.setTextColor(Color.WHITE);
        address.setHint("Cari atau ketik alamat");
        address.setHintTextColor(Color.GRAY);
        address.setSelectAllOnFocus(true);
        address.setImeOptions(EditorInfo.IME_ACTION_GO);
        address.setInputType(EditorInfo.TYPE_CLASS_TEXT | EditorInfo.TYPE_TEXT_VARIATION_URI);
        address.setOnEditorActionListener((v, action, event) -> {
            if (event != null && event.getAction() != KeyEvent.ACTION_DOWN) return true;
            load(address.getText().toString());
            return true;
        });
        bar.addView(address, new LinearLayout.LayoutParams(0, dp(40), 1));
        chrome.addView(bar);

        view = new GeckoView(this);
        root.addView(chrome);
        root.addView(view, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(root);
        root.getViewTreeObserver().addOnGlobalLayoutListener(() -> avoidKeyboard(root));
    }

    /** Pada layar penuh, ruang untuk keyboard layar harus diberikan sendiri. */
    private void avoidKeyboard(View root) {
        Rect visible = new Rect();
        root.getWindowVisibleDisplayFrame(visible);
        int[] position = new int[2];
        root.getLocationOnScreen(position);
        int covered = position[1] + root.getHeight() - visible.bottom;
        int padding = covered > root.getHeight() / 5 ? covered : 0;
        if (root.getPaddingBottom() != padding) root.setPadding(0, 0, 0, padding);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private Button button(String label, View.OnClickListener click) {
        Button b = new Button(this, null, android.R.attr.borderlessButtonStyle);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(Color.parseColor("#5EEAD4"));
        b.setMinWidth(dp(40));
        b.setMinimumWidth(dp(40));
        b.setMinHeight(dp(32));
        b.setMinimumHeight(dp(32));
        b.setFocusable(false);
        b.setOnClickListener(click);
        return b;
    }

    private void drawTabs() {
        tabBar.removeAllViews();
        for (Tab tab : tabs) {
            Button b = button(tab.title, v -> select(tab));
            b.setSingleLine(true);
            b.setEllipsize(TextUtils.TruncateAt.END);
            b.setMaxWidth(dp(160));
            if (tab == current) b.setBackgroundColor(Color.parseColor("#134E45"));
            tabBar.addView(b, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(36)));
            tabBar.addView(button("\u00D7", v -> close(tab)),
                    new LinearLayout.LayoutParams(dp(32), dp(36)));
        }
        tabBar.addView(button("+", v -> newTab(HOME)),
                new LinearLayout.LayoutParams(dp(40), dp(36)));
    }

    /** Membuat tab tanpa membuka sesinya. */
    private Tab createTab(String url) {
        Tab tab = new Tab();
        tab.url = url;
        tab.session = new GeckoSession(new GeckoSessionSettings.Builder()
                .userAgentMode(GeckoSessionSettings.USER_AGENT_MODE_DESKTOP)
                .viewportMode(GeckoSessionSettings.VIEWPORT_MODE_DESKTOP)
                .build());
        attach(tab);
        tabs.add(tab);
        return tab;
    }

    private void newTab(String url) {
        Tab tab = createTab(url);
        tab.session.open(runtime);
        tab.session.loadUri(url);
        select(tab);
        if (HOME.equals(url)) focusAddress();
    }

    private void select(Tab tab) {
        if (current != tab) {
            if (current != null) {
                current.session.setActive(false);
                view.releaseSession();
            }
            current = tab;
            // Tab hasil pemulihan baru dimuat saat pertama dibuka, supaya hemat RAM.
            if (!tab.session.isOpen() && !tab.url.isEmpty()) {
                tab.session.open(runtime);
                tab.session.loadUri(tab.url);
            }
            if (tab.session.isOpen()) show(tab);
        }
        address.setText(tab.url);
        drawTabs();
    }

    private void show(Tab tab) {
        view.setSession(tab.session);
        tab.session.setActive(true);
        view.requestFocus();
    }

    private void close(Tab tab) {
        int index = tabs.indexOf(tab);
        if (index < 0) return;
        tabs.remove(index);
        if (tab == current) {
            view.releaseSession();
            current = null;
        }
        tab.session.close();
        if (tabs.isEmpty()) newTab(HOME);
        else if (current == null) select(tabs.get(Math.min(index, tabs.size() - 1)));
        else drawTabs();
    }

    private void attach(Tab tab) {
        tab.session.setPromptDelegate(prompts);
        tab.session.setNavigationDelegate(new GeckoSession.NavigationDelegate() {
            @Override
            public void onLocationChange(GeckoSession s, String url,
                    List<GeckoSession.PermissionDelegate.ContentPermission> permissions,
                    Boolean gesture) {
                if (url == null || "about:blank".equals(url)) return;
                tab.url = url;
                if (tab == current && !address.hasFocus()) address.setText(url);
            }

            @Override
            public void onCanGoBack(GeckoSession s, boolean can) {
                tab.back = can;
            }

            @Override
            public void onCanGoForward(GeckoSession s, boolean can) {
                tab.forward = can;
            }

            /** Link tetap di Election. Perintah membuka aplikasi lain ditolak. */
            @Override
            public GeckoResult<AllowOrDeny> onLoadRequest(GeckoSession s, LoadRequest request) {
                String scheme = Uri.parse(request.uri).getScheme();
                boolean web = scheme != null
                        && scheme.matches("(?i)https?|about|data|blob");
                return GeckoResult.fromValue(web ? AllowOrDeny.ALLOW : AllowOrDeny.DENY);
            }

            /** Jendela baru dibuka sebagai tab baru. GeckoView yang membuka sesinya. */
            @Override
            public GeckoResult<GeckoSession> onNewSession(GeckoSession s, String uri) {
                Tab child = createTab(uri);
                view.post(() -> waitAndSelect(child, 0));
                return GeckoResult.fromValue(child.session);
            }
        });
        tab.session.setContentDelegate(new GeckoSession.ContentDelegate() {
            @Override
            public void onTitleChange(GeckoSession s, String title) {
                tab.title = title == null || title.isEmpty() ? "Tab" : title;
                if (tabs.contains(tab)) drawTabs();
            }

            @Override
            public void onCloseRequest(GeckoSession s) {
                close(tab);
            }

            @Override
            public void onFullScreen(GeckoSession s, boolean full) {
                fullScreen = full;
                chrome.setVisibility(full ? View.GONE : View.VISIBLE);
            }

            @Override
            public void onExternalResponse(GeckoSession s, WebResponse response) {
                Toast.makeText(MainActivity.this, "Unduhan belum didukung di versi ini",
                        Toast.LENGTH_SHORT).show();
            }

            @Override
            public void onCrash(GeckoSession s) {
                revive(tab);
            }

            @Override
            public void onKill(GeckoSession s) {
                revive(tab);
            }
        });
    }

    /** Sesi dari onNewSession belum langsung terbuka, jadi ditunggu sebentar. */
    private void waitAndSelect(Tab tab, int tries) {
        if (!tabs.contains(tab)) return;
        if (tab.session.isOpen()) {
            select(tab);
        } else if (tries < 50) {
            view.postDelayed(() -> waitAndSelect(tab, tries + 1), 100);
        }
    }

    private void revive(Tab tab) {
        if (tab == current) {
            view.releaseSession();
            tab.session.open(runtime);
            tab.session.loadUri(tab.url);
            show(tab);
        }
        // Tab lain dibuka lagi saat dipilih.
    }

    private void load(String text) {
        String input = text.trim();
        if (input.isEmpty()) return;
        String url;
        if (input.matches("(?i)(https?://|about:).*")) {
            url = input;
        } else if (!input.contains(" ")
                && input.matches("(?i)(localhost|[^/]+\\.[a-z0-9-]{2,})(:\\d+)?(/.*)?")) {
            url = "https://" + input;
        } else {
            url = "https://www.google.com/search?q=" + Uri.encode(input);
        }
        current.url = url;
        current.session.loadUri(url);
        address.setText(url);
        address.clearFocus();
        view.requestFocus();
    }

    private void goBack() {
        if (current.back) current.session.goBack();
    }

    private void goForward() {
        if (current.forward) current.session.goForward();
    }

    private void focusAddress() {
        address.requestFocus();
        address.selectAll();
    }

    /** Pintasan seperti browser PC. */
    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        Runnable action = shortcut(event);
        if (action == null) return super.dispatchKeyEvent(event);
        if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) action.run();
        return true;
    }

    private Runnable shortcut(KeyEvent event) {
        int key = event.getKeyCode();
        if (key == KeyEvent.KEYCODE_F5) return () -> current.session.reload();
        if (event.isAltPressed() && !event.isCtrlPressed()) {
            if (key == KeyEvent.KEYCODE_DPAD_LEFT) return this::goBack;
            if (key == KeyEvent.KEYCODE_DPAD_RIGHT) return this::goForward;
        }
        // AltGr terbaca sebagai Ctrl+Alt di sebagian keyboard, jangan diambil.
        if (!event.isCtrlPressed() || event.isAltPressed()) return null;
        if (key == KeyEvent.KEYCODE_T) return () -> newTab(HOME);
        if (key == KeyEvent.KEYCODE_W) return () -> close(current);
        if (key == KeyEvent.KEYCODE_L) return this::focusAddress;
        if (key == KeyEvent.KEYCODE_R) return () -> current.session.reload();
        if (key == KeyEvent.KEYCODE_TAB) {
            int step = event.isShiftPressed() ? -1 : 1;
            return () -> select(tabs.get(
                    Math.floorMod(tabs.indexOf(current) + step, tabs.size())));
        }
        return null;
    }

    @Override
    public void onBackPressed() {
        if (fullScreen) current.session.exitFullScreen();
        else if (current.back) current.session.goBack();
        else moveTaskToBack(true);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        openIntent(intent);
    }

    private void openIntent(Intent intent) {
        Uri data = intent.getData();
        if (!Intent.ACTION_VIEW.equals(intent.getAction()) || data == null) return;
        intent.setData(null);
        String scheme = data.getScheme();
        if ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme)) {
            newTab(data.toString());
        }
    }

    private void restoreTabs() {
        String saved = getPreferences(MODE_PRIVATE).getString("tabs", "");
        for (String url : saved.split("\n")) {
            if (!url.isEmpty()) createTab(url).title = Uri.parse(url).getHost();
        }
        if (tabs.isEmpty()) return;
        int index = getPreferences(MODE_PRIVATE).getInt("current", 0);
        select(tabs.get(Math.max(0, Math.min(index, tabs.size() - 1))));
    }

    @Override
    protected void onPause() {
        super.onPause();
        StringBuilder urls = new StringBuilder();
        for (Tab tab : tabs) urls.append(tab.url).append('\n');
        getPreferences(MODE_PRIVATE).edit()
                .putString("tabs", urls.toString())
                .putInt("current", tabs.indexOf(current))
                .apply();
    }

    @Override
    protected void onDestroy() {
        view.releaseSession();
        for (Tab tab : tabs) tab.session.close();
        super.onDestroy();
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        if (request == Prompts.PICK_FILE) {
            prompts.onFilePicked(result == RESULT_OK ? data : null);
        }
    }

    /** Sembunyikan bar status dan navigasi; geser dari tepi untuk memunculkannya. */
    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (!hasFocus) return;
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    @Override
    public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        useHardwareKeyboard(config);
    }

    private static boolean hasHardwareKeyboard(Configuration config) {
        return config.keyboard == Configuration.KEYBOARD_QWERTY
                && config.hardKeyboardHidden != Configuration.HARDKEYBOARDHIDDEN_YES;
    }

    /** Selama keyboard fisik terpasang, jangan panggil keyboard layar beserta barnya. */
    static void keyboardFlag(Window window, Configuration config) {
        int flag = WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM;
        if (hasHardwareKeyboard(config)) window.addFlags(flag);
        else window.clearFlags(flag);
    }

    private void useHardwareKeyboard(Configuration config) {
        InputMethodManager input = getSystemService(InputMethodManager.class);
        if (hasHardwareKeyboard(config)) {
            input.hideSoftInputFromWindow(view.getWindowToken(), 0);
        }
        keyboardFlag(getWindow(), config);
        input.restartInput(view);
    }
}
