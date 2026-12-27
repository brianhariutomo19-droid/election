package io.github.election;

import android.app.Activity;
import org.mozilla.geckoview.GeckoRuntimeSettings;
import android.content.Context;
import android.content.pm.ActivityInfo;
import android.app.AlertDialog;
import android.widget.TextView;
import android.widget.ProgressBar;
import android.widget.PopupMenu;
import android.widget.ImageView;
import android.widget.ImageButton;
import android.view.MotionEvent;
import android.view.Gravity;
import android.graphics.drawable.StateListDrawable;
import android.graphics.drawable.GradientDrawable;
import android.content.res.ColorStateList;
import android.content.ClipboardManager;
import android.content.ClipData;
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
import android.widget.EditText;
import android.widget.FrameLayout;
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

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {
    private static final String HOME = "resource://android/assets/newtab.html";
    private static GeckoRuntime runtime;
    /** Tab, toolbar, dan menu diperkecil mendekati proporsi layar PC. */
    private static final float UI_SCALE = 0.825f;
    private static final int[] WIDTHS = {1024, 1280, 1366, 1600, 1920};
    private static final int DEFAULT_WIDTH = 1366;
    private static final int STRIP = 0xFF303540;
    private static final int TOOLBAR = 0xFF4F5561;
    private static final int FIELD = 0xFF3A404C;
    private static final int TEXT = 0xFFE8EAED;
    private static final int DIM = 0xFF9AA0A6;

    private static class Tab {
        GeckoSession session;
        String url = "";
        String title = "Tab baru";
        boolean back;
        boolean forward;
        boolean loading;
        boolean secure;
        int progress;
        TextView label;
    }

    private final List<Tab> tabs = new ArrayList<>();
    private Tab current;
    private GeckoView view;
    private LinearLayout tabBar;
    private LinearLayout chrome;
    private EditText address;
    private ImageButton backButton;
    private ImageButton forwardButton;
    private ImageButton reloadButton;
    private ImageView lock;
    private ImageView engineArrow;
    private HomePage home;
    private Icons icons;
    private Engine engine = Engine.GOOGLE;
    private View leftSpace;
    private View rightSpace;
    private ProgressBar progress;
    private Prompts prompts;
    private boolean fullScreen;

    @Override
    protected void attachBaseContext(Context base) {
        Configuration config = new Configuration(base.getResources().getConfiguration());
        config.densityDpi = Math.round(config.densityDpi * UI_SCALE);
        super.attachBaseContext(base.createConfigurationContext(config));
    }

    private int pageWidth() {
        return getSharedPreferences("settings", MODE_PRIVATE).getInt("width", DEFAULT_WIDTH);
    }

    /**
     * Mode desktop GeckoView selebar 980 px. Lebarnya diubah lewat preferensi Gecko,
     * yang hanya dibaca saat engine dinyalakan.
     */
    private GeckoRuntime createRuntime() {
        GeckoRuntimeSettings.Builder settings = new GeckoRuntimeSettings.Builder();
        // Halaman jangan membesar sendiri saat kolom isian diklik.
        settings.inputAutoZoomEnabled(false);
        File config = new File(getFilesDir(), "geckoview-config.yaml");
        try (FileOutputStream out = new FileOutputStream(config)) {
            out.write(("prefs:\n  browser.viewport.desktopWidth: " + pageWidth() + "\n")
                    .getBytes(StandardCharsets.UTF_8));
            settings.configFilePath(config.getAbsolutePath());
        } catch (IOException e) {
            Toast.makeText(this, "Ukuran halaman gagal diterapkan", Toast.LENGTH_SHORT).show();
        }
        return GeckoRuntime.create(getApplicationContext(), settings.build());
    }

    private void choosePageWidth() {
        String[] labels = new String[WIDTHS.length];
        int checked = 0;
        for (int i = 0; i < WIDTHS.length; i++) {
            labels[i] = WIDTHS[i] + " px";
            if (WIDTHS[i] == pageWidth()) checked = i;
        }
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Lebar halaman (makin besar, makin kecil tampilannya)")
                .setSingleChoiceItems(labels, checked, (d, i) -> {
                    d.dismiss();
                    if (WIDTHS[i] == pageWidth()) return;
                    getSharedPreferences("settings", MODE_PRIVATE).edit()
                            .putInt("width", WIDTHS[i]).commit();
                    restart();
                })
                .create();
        keyboardFlag(dialog.getWindow(), getResources().getConfiguration());
        dialog.show();
    }

    private static final String[] DISPLAY_NAMES = {"Otomatis (ikut putaran HP)",
            "Landscape kiri", "Landscape kanan", "Portrait", "Portrait terbalik"};
    private static final int[] DISPLAY_MODES = {
            ActivityInfo.SCREEN_ORIENTATION_FULL_USER,
            ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE,
            ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE,
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT,
            ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT};

    private int displayMode() {
        int mode = getSharedPreferences("settings", MODE_PRIVATE).getInt("display", 0);
        return mode >= 0 && mode < DISPLAY_MODES.length ? mode : 0;
    }

    private void chooseDisplayMode() {
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Pengaturan: mode tampilan")
                .setSingleChoiceItems(DISPLAY_NAMES, displayMode(), (d, i) -> {
                    d.dismiss();
                    getSharedPreferences("settings", MODE_PRIVATE).edit()
                            .putInt("display", i).apply();
                    setRequestedOrientation(DISPLAY_MODES[i]);
                })
                .create();
        keyboardFlag(dialog.getWindow(), getResources().getConfiguration());
        dialog.show();
    }

    private void restart() {
        saveTabs();
        startActivity(Intent.makeRestartActivityTask(getComponentName()));
        System.exit(0);
    }

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);
        setRequestedOrientation(DISPLAY_MODES[displayMode()]);
        if (runtime == null) runtime = createRuntime();
        prompts = new Prompts(this);
        icons = new Icons(getApplicationContext());
        int saved = getSharedPreferences("settings", MODE_PRIVATE).getInt("engine", 0);
        engine = Engine.values()[saved >= 0 && saved < Engine.values().length ? saved : 0];
        buildLayout();
        restoreTabs();
        openIntent(getIntent());
        if (tabs.isEmpty()) newTab(HOME);
        useHardwareKeyboard(getResources().getConfiguration());
    }

    private void buildLayout() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(STRIP);

        chrome = new LinearLayout(this);
        chrome.setOrientation(LinearLayout.VERTICAL);

        // Deretan tab, menempel di tepi atas seperti browser PC.
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        tabBar = new LinearLayout(this);
        tabBar.setGravity(Gravity.CENTER_VERTICAL);
        tabBar.setPadding(dp(8), dp(4), dp(4), dp(4));
        scroll.addView(tabBar);
        LinearLayout strip = new LinearLayout(this);
        strip.setGravity(Gravity.CENTER_VERTICAL);
        strip.addView(scroll, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        LinearLayout.LayoutParams list = new LinearLayout.LayoutParams(dp(32), dp(28));
        list.setMargins(0, 0, dp(8), 0);
        strip.addView(iconButton(R.drawable.ic_chevron, "Daftar tab", this::showTabList), list);
        chrome.addView(strip);

        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(TOOLBAR);
        bar.setPadding(dp(4), dp(3), dp(4), dp(3));
        backButton = iconButton(R.drawable.ic_back, "Kembali", v -> goBack());
        forwardButton = iconButton(R.drawable.ic_forward, "Maju", v -> goForward());
        reloadButton = iconButton(R.drawable.ic_reload, "Muat ulang", v -> reloadOrStop());
        for (ImageButton b : new ImageButton[] {backButton, forwardButton, reloadButton}) {
            bar.addView(b, new LinearLayout.LayoutParams(dp(32), dp(30)));
        }

        LinearLayout pill = new LinearLayout(this);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setBackground(rounded(FIELD, 4, 4));
        pill.setPadding(dp(12), 0, dp(12), 0);
        lock = new ImageView(this);
        lock.setScaleType(ImageView.ScaleType.FIT_CENTER);
        View.OnClickListener iconClick = v -> {
            if (engineArrow.getVisibility() == View.VISIBLE) chooseEngine(v);
            else focusAddress();
        };
        lock.setOnClickListener(iconClick);
        lock.setContentDescription("Mesin pencari");
        pill.addView(lock, new LinearLayout.LayoutParams(dp(16), dp(16)));
        engineArrow = new ImageView(this);
        engineArrow.setImageResource(R.drawable.ic_chevron);
        engineArrow.setOnClickListener(iconClick);
        pill.addView(engineArrow, new LinearLayout.LayoutParams(dp(14), dp(24)));
        address = new EditText(this);
        address.setBackground(null);
        address.setPadding(dp(8), 0, 0, 0);
        address.setSingleLine(true);
        address.setTextSize(13);
        address.setTextColor(TEXT);
        address.setHint("Cari dengan " + engine.label + " atau masukkan alamat");
        address.setOnFocusChangeListener((v, focused) -> updateToolbar());
        address.setHintTextColor(DIM);
        address.setSelectAllOnFocus(true);
        address.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        address.setInputType(EditorInfo.TYPE_CLASS_TEXT | EditorInfo.TYPE_TEXT_VARIATION_URI);
        address.setOnEditorActionListener((v, action, event) -> {
            if (event != null && event.getAction() != KeyEvent.ACTION_DOWN) return true;
            load(address.getText().toString());
            return true;
        });
        pill.addView(address, new LinearLayout.LayoutParams(0, dp(30), 1));
        LinearLayout.LayoutParams pillParams = new LinearLayout.LayoutParams(0, dp(30), 1);
        pillParams.setMargins(dp(6), 0, dp(6), 0);
        // Ruang kosong di kiri dan kanan kolom alamat seperti Firefox.
        leftSpace = new View(this);
        rightSpace = new View(this);
        bar.addView(leftSpace, new LinearLayout.LayoutParams(0, 1, 0.14f));
        bar.addView(pill, pillParams);
        bar.addView(rightSpace, new LinearLayout.LayoutParams(0, 1, 0.14f));
        adjustSpaces(getResources().getConfiguration());
        bar.addView(iconButton(R.drawable.ic_menu, "Menu", this::showMenu),
                new LinearLayout.LayoutParams(dp(32), dp(30)));
        chrome.addView(bar);

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setProgressTintList(ColorStateList.valueOf(0xFF8AB4F8));
        progress.setProgressBackgroundTintList(ColorStateList.valueOf(TOOLBAR));
        progress.setBackgroundColor(TOOLBAR);
        chrome.addView(progress, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(2)));

        view = new GeckoView(this);
        root.addView(chrome);
        FrameLayout pages = new FrameLayout(this);
        pages.addView(view);
        home = new HomePage(this, new HomePage.Host() {
            @Override
            public void open(String input) {
                load(input);
            }

            @Override
            public void openInNewTab(String url) {
                newTab(url);
            }

            @Override
            public void chooseEngine(View anchor) {
                MainActivity.this.chooseEngine(anchor);
            }

            @Override
            public Engine engine() {
                return engine;
            }
        }, icons);
        home.setVisibility(View.GONE);
        pages.addView(home);
        root.addView(pages, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(root);
        root.getViewTreeObserver().addOnGlobalLayoutListener(() -> avoidKeyboard(root));
    }

    /** Di layar tegak, kolom alamat memakai seluruh ruang. */
    private void adjustSpaces(Configuration config) {
        int visibility = config.orientation == Configuration.ORIENTATION_LANDSCAPE
                ? View.VISIBLE : View.GONE;
        leftSpace.setVisibility(visibility);
        rightSpace.setVisibility(visibility);
    }

    private void showTabList(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        for (int i = 0; i < tabs.size(); i++) menu.getMenu().add(0, i, i, tabs.get(i).title);
        menu.setOnMenuItemClickListener(item -> {
            select(tabs.get(item.getItemId()));
            return true;
        });
        menu.show();
    }

    private GradientDrawable rounded(int color, int top, int bottom) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        float t = dp(top);
        float b = dp(bottom);
        d.setCornerRadii(new float[] {t, t, t, t, b, b, b, b});
        return d;
    }

    /** Latar yang menyala saat disorot mouse atau ditekan. */
    private StateListDrawable hover(int normal, int active, int top, int bottom) {
        StateListDrawable d = new StateListDrawable();
        d.addState(new int[] {android.R.attr.state_pressed}, rounded(active, top, bottom));
        d.addState(new int[] {android.R.attr.state_hovered}, rounded(active, top, bottom));
        d.addState(new int[0], rounded(normal, top, bottom));
        return d;
    }

    private ImageButton iconButton(int icon, String name, View.OnClickListener click) {
        ImageButton b = new ImageButton(this);
        b.setImageResource(icon);
        b.setScaleType(ImageView.ScaleType.CENTER);
        b.setPadding(0, 0, 0, 0);
        b.setBackground(hover(Color.TRANSPARENT, 0x22FFFFFF, 6, 6));
        b.setContentDescription(name);
        b.setTooltipText(name);
        b.setFocusable(false);
        b.setOnClickListener(click);
        return b;
    }

    private void showMenu(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        String[] items = {"Tab baru\tCtrl+T", "Duplikat tab", "Tutup tab\tCtrl+W",
                "Muat ulang\tCtrl+R", "Salin alamat", "Ukuran halaman\u2026",
                "Tambahkan ke pintasan",
                "Pengaturan\u2026"};
        for (int i = 0; i < items.length; i++) menu.getMenu().add(0, i, i, items[i]);
        menu.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 0: newTab(HOME); break;
                case 1: newTab(current.url); break;
                case 2: close(current); break;
                case 3: current.session.reload(); break;
                case 5: choosePageWidth(); break;
                case 6:
                    if (isHome(current.url)) home.add("", "");
                    else home.add(current.title, current.url);
                    break;
                case 7: chooseDisplayMode(); break;
                default:
                    getSystemService(ClipboardManager.class)
                            .setPrimaryClip(ClipData.newPlainText("Alamat", shown(current.url)));
            }
            return true;
        });
        menu.show();
    }

    /** Klik kanan pada tab. */
    private void showTabMenu(View anchor, Tab tab) {
        PopupMenu menu = new PopupMenu(this, anchor);
        menu.getMenu().add(0, 0, 0, "Muat ulang");
        menu.getMenu().add(0, 1, 1, "Duplikat");
        menu.getMenu().add(0, 2, 2, "Tutup");
        menu.getMenu().add(0, 3, 3, "Tutup tab lain");
        menu.setOnMenuItemClickListener(item -> {
            switch (item.getItemId()) {
                case 0: select(tab); tab.session.reload(); break;
                case 1: newTab(tab.url); break;
                case 2: close(tab); break;
                default:
                    select(tab);
                    for (Tab other : new ArrayList<>(tabs)) {
                        if (other != tab) close(other);
                    }
            }
            return true;
        });
        menu.show();
    }

    private void chooseEngine(View anchor) {
        PopupMenu menu = new PopupMenu(this, anchor);
        for (Engine e : Engine.values()) {
            menu.getMenu().add(0, e.ordinal(), e.ordinal(),
                    (e == engine ? "\u2713  " : "     ") + e.label);
        }
        menu.setOnMenuItemClickListener(item -> {
            engine = Engine.values()[item.getItemId()];
            getSharedPreferences("settings", MODE_PRIVATE).edit()
                    .putInt("engine", engine.ordinal()).apply();
            address.setHint("Cari dengan " + engine.label + " atau masukkan alamat");
            home.refreshEngine();
            updateToolbar();
            return true;
        });
        menu.show();
    }

    private void reloadOrStop() {
        if (current.loading) current.session.stop();
        else current.session.reload();
    }

    /** Samakan tombol, gembok, dan garis muat dengan tab yang aktif. */
    private void updateToolbar() {
        if (current == null) return;
        backButton.setEnabled(current.back);
        backButton.setAlpha(current.back ? 1f : 0.35f);
        forwardButton.setEnabled(current.forward);
        forwardButton.setAlpha(current.forward ? 1f : 0.35f);
        reloadButton.setImageResource(current.loading ? R.drawable.ic_close : R.drawable.ic_reload);
        boolean padlock = current.secure && !isHome(current.url) && !address.hasFocus();
        if (padlock) {
            lock.setTag(null);
            lock.setImageResource(R.drawable.ic_lock);
        } else {
            icons.into(lock, engine.home, engine.label);
        }
        engineArrow.setVisibility(padlock ? View.GONE : View.VISIBLE);
        home.setVisibility(isHome(current.url) && !fullScreen ? View.VISIBLE : View.GONE);
        progress.setProgress(current.progress);
        progress.setAlpha(current.loading ? 1f : 0f);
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

    /** Lebar tab menyusut saat tab bertambah, seperti di PC. */
    private void drawTabs() {
        tabBar.removeAllViews();
        int available = getResources().getDisplayMetrics().widthPixels - dp(96);
        int width = Math.max(dp(110), Math.min(dp(220), available / Math.max(1, tabs.size())));
        View active = null;
        for (Tab tab : tabs) {
            LinearLayout item = new LinearLayout(this);
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(dp(8), 0, dp(6), 0);
            item.setBackground(tab == current ? rounded(TOOLBAR, 4, 4)
                    : hover(STRIP, 0xFF3D4350, 4, 4));
            item.setClickable(true);
            item.setOnClickListener(v -> select(tab));
            item.setOnLongClickListener(v -> {
                showTabMenu(v, tab);
                return true;
            });
            item.setOnContextClickListener(v -> {
                showTabMenu(v, tab);
                return true;
            });
            // Klik tengah menutup tab.
            item.setOnGenericMotionListener((v, event) -> {
                if (event.getActionMasked() != MotionEvent.ACTION_BUTTON_PRESS
                        || event.getActionButton() != MotionEvent.BUTTON_TERTIARY) return false;
                v.post(() -> close(tab));
                return true;
            });
            ImageView favicon = new ImageView(this);
            favicon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            if (isHome(tab.url)) favicon.setImageResource(R.drawable.ic_logo);
            else icons.into(favicon, tab.url, R.drawable.ic_globe);
            LinearLayout.LayoutParams iconSize = new LinearLayout.LayoutParams(dp(16), dp(16));
            iconSize.setMargins(0, 0, dp(7), 0);
            item.addView(favicon, iconSize);
            tab.label = new TextView(this);
            tab.label.setText(tab.title);
            tab.label.setTextSize(12);
            tab.label.setTextColor(tab == current ? TEXT : DIM);
            tab.label.setSingleLine(true);
            tab.label.setEllipsize(TextUtils.TruncateAt.END);
            item.addView(tab.label, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            item.addView(iconButton(R.drawable.ic_close, "Tutup tab", v -> close(tab)),
                    new LinearLayout.LayoutParams(dp(20), dp(20)));
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(width, dp(30));
            size.setMargins(0, 0, dp(3), 0);
            tabBar.addView(item, size);
            if (tab == current) active = item;
        }
        LinearLayout.LayoutParams plus = new LinearLayout.LayoutParams(dp(28), dp(26));
        plus.setMargins(dp(4), 0, 0, 0);
        tabBar.addView(iconButton(R.drawable.ic_plus, "Tab baru", v -> newTab(HOME)), plus);
        if (active != null) {
            View shown = active;
            shown.post(() -> shown.requestRectangleOnScreen(
                    new Rect(0, 0, shown.getWidth(), shown.getHeight())));
        }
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
        address.setText(shown(tab.url));
        drawTabs();
        updateToolbar();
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
        tab.session.setProgressDelegate(new GeckoSession.ProgressDelegate() {
            @Override
            public void onPageStart(GeckoSession s, String url) {
                tab.loading = true;
                tab.progress = 5;
                if (tab == current) updateToolbar();
            }

            @Override
            public void onProgressChange(GeckoSession s, int value) {
                tab.progress = value;
                if (tab == current) updateToolbar();
            }

            @Override
            public void onPageStop(GeckoSession s, boolean success) {
                tab.loading = false;
                if (tab == current) updateToolbar();
            }

            @Override
            public void onSecurityChange(GeckoSession s, SecurityInformation info) {
                tab.secure = info.isSecure;
                if (tab == current) updateToolbar();
            }
        });
        tab.session.setNavigationDelegate(new GeckoSession.NavigationDelegate() {
            @Override
            public void onLocationChange(GeckoSession s, String url,
                    List<GeckoSession.PermissionDelegate.ContentPermission> permissions,
                    Boolean gesture) {
                if (url == null || "about:blank".equals(url)) return;
                tab.url = url;
                if (tab == current) {
                    if (!address.hasFocus()) address.setText(shown(url));
                    drawTabs();
                    updateToolbar();
                }
            }

            @Override
            public void onCanGoBack(GeckoSession s, boolean can) {
                tab.back = can;
                if (tab == current) updateToolbar();
            }

            @Override
            public void onCanGoForward(GeckoSession s, boolean can) {
                tab.forward = can;
                if (tab == current) updateToolbar();
            }

            /** Link tetap di Election. Perintah membuka aplikasi lain ditolak. */
            @Override
            public GeckoResult<AllowOrDeny> onLoadRequest(GeckoSession s, LoadRequest request) {
                String scheme = Uri.parse(request.uri).getScheme();
                boolean web = scheme != null && scheme.matches("(?i)https?|about|data|blob")
                        || request.uri.startsWith("resource://android/assets/");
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
                if (tab.label != null) tab.label.setText(tab.title);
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
        if (input.matches("(?i)(https?://|about:|resource://android/).*")) {
            url = input;
        } else if (!input.contains(" ")
                && input.matches("(?i)(localhost|[^/]+\\.[a-z0-9-]{2,})(:\\d+)?(/.*)?")) {
            url = "https://" + input;
        } else {
            url = engine.search + Uri.encode(input);
        }
        current.url = url;
        current.session.loadUri(url);
        address.setText(shown(url));
        address.clearFocus();
        view.requestFocus();
        updateToolbar();
    }

    private void goBack() {
        if (current.back) current.session.goBack();
    }

    private void goForward() {
        if (current.forward) current.session.goForward();
    }

    private static boolean isHome(String url) {
        return HOME.equals(url);
    }

    /** Halaman tab baru tidak menampilkan alamat. */
    private static String shown(String url) {
        return isHome(url) ? "" : url;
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
            if (url.isEmpty()) continue;
            Tab tab = createTab(url);
            String host = Uri.parse(url).getHost();
            if (host != null && !isHome(url)) tab.title = host;
        }
        if (tabs.isEmpty()) return;
        int index = getPreferences(MODE_PRIVATE).getInt("current", 0);
        select(tabs.get(Math.max(0, Math.min(index, tabs.size() - 1))));
    }

    @Override
    protected void onPause() {
        super.onPause();
        saveTabs();
    }

    private void saveTabs() {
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
        tabBar.post(this::drawTabs);
        adjustSpaces(config);
        home.post(home::draw);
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
