package io.github.election;

import android.content.ActivityNotFoundException;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.Html;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.format.DateUtils;
import android.view.DragEvent;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.ArrayAdapter;
import android.widget.AutoCompleteTextView;
import android.widget.EditText;
import android.widget.Filter;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import org.mozilla.geckoview.AllowOrDeny;
import org.mozilla.geckoview.Autocomplete;
import org.mozilla.geckoview.GeckoResult;
import org.mozilla.geckoview.GeckoRuntime;
import org.mozilla.geckoview.GeckoRuntimeSettings;
import org.mozilla.geckoview.GeckoSession;
import org.mozilla.geckoview.GeckoSessionSettings;
import org.mozilla.geckoview.GeckoView;
import org.mozilla.geckoview.StorageController;
import org.mozilla.geckoview.TranslationsController;
import org.mozilla.geckoview.WebResponse;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MainActivity extends Activity {
    private static final String HOME = "resource://android/assets/newtab.html";
    /** Tab, toolbar, dan menu diperkecil mendekati proporsi layar PC. */
    private static final float UI_SCALE = 0.825f;
    private static final int[] WIDTHS = {1024, 1280, 1366, 1600, 1920};
    private static final int DEFAULT_WIDTH = 1366;
    private static final String[] LANGUAGES = {"", "id", "en"};
    private static final int[] DISPLAY_NAMES = {R.string.display_auto, R.string.display_land_left,
            R.string.display_land_right, R.string.display_port, R.string.display_port_rev};
    private static final int[] DISPLAY_MODES = {
            ActivityInfo.SCREEN_ORIENTATION_FULL_USER,
            ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE,
            ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE,
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT,
            ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT};

    private static GeckoRuntime runtime;

    private static class Tab {
        GeckoSession session;
        String url = "";
        String title = "";
        String language;
        boolean privateMode;
        boolean pinned;
        boolean back;
        boolean forward;
        boolean loading;
        boolean secure;
        int progress;
        TextView label;
    }

    private final List<Tab> tabs = new ArrayList<>();
    private final List<String> closed = new ArrayList<>();
    private Tab current;

    private SharedPreferences prefs;
    private Theme theme;
    private Ui ui;
    private Icons icons;
    private Engine engine = Engine.GOOGLE;
    private Prompts prompts;
    private Passwords passwords;
    private Downloads downloads;
    private Extensions extensions;
    private Store bookmarks;
    private Store history;
    private boolean fullScreen;
    private float textSize;
    private static final int PICK_BOOKMARKS = 2;

    private LinearLayout chrome;
    private LinearLayout tabBar;
    private LinearLayout bookmarkBar;
    private View bookmarkScroll;
    private LinearLayout findBar;
    private EditText findInput;
    private TextView findCount;
    private AutoCompleteTextView address;
    private ImageButton backButton;
    private ImageButton forwardButton;
    private ImageButton reloadButton;
    private ImageButton starButton;
    private ImageButton downloadButton;
    private View tabScroll;
    private LinearLayout pill;
    private ImageView lock;
    private ImageView engineArrow;
    private View leftSpace;
    private View rightSpace;
    private ProgressBar progress;
    private GeckoView view;
    private HomePage home;
    private ImageButton customizeButton;
    private View toolbar;
    private Customize customize;
    private static final int PICK_WALLPAPER = 3;

    // ------------------------------------------------------------------ awal

    @Override
    protected void attachBaseContext(Context base) {
        Configuration config = new Configuration(base.getResources().getConfiguration());
        config.densityDpi = Math.round(config.densityDpi * UI_SCALE);
        String language = base.getSharedPreferences("settings", MODE_PRIVATE)
                .getString("language", "");
        if (!language.isEmpty()) {
            Locale locale = Locale.forLanguageTag(language);
            Locale.setDefault(locale);
            config.setLocale(locale);
        }
        super.attachBaseContext(base.createConfigurationContext(config));
    }

    @Override
    protected void onCreate(Bundle state) {
        prefs = getSharedPreferences("settings", MODE_PRIVATE);
        theme = Theme.current(this);
        setTheme(theme.light ? R.style.App_Light : R.style.App);
        super.onCreate(state);
        setRequestedOrientation(DISPLAY_MODES[displayMode()]);
        useCutout(getResources().getConfiguration());
        textSize = prefs.getFloat("textSize", 1f);
        passwords = new Passwords(getApplicationContext());
        if (runtime == null) runtime = createRuntime();
        runtime.setAutocompleteStorageDelegate(passwords);
        ui = new Ui(this, theme);
        prompts = new Prompts(this);
        icons = new Icons(getApplicationContext());
        bookmarks = new Store(this, "bookmarks", 2000);
        history = new Store(this, "history", 3000);
        downloads = new Downloads(this, runtime);
        int saved = prefs.getInt("engine", 0);
        engine = Engine.values()[saved >= 0 && saved < Engine.values().length ? saved : 0];
        buildLayout();
        // Semua panel muncul di kanan, tepat di bawah toolbar.
        Ui.panelTop = () -> {
            if (!toolbar.isShown()) return 0;
            int[] at = new int[2];
            toolbar.getLocationOnScreen(at);
            return at[1] + toolbar.getHeight();
        };
        Ui.screenHeight = () -> getWindow().getDecorView().getHeight();
        // Sembunyikan bar Android sejak awal, juga bila panel langsung terbuka setelah mulai ulang.
        applyWindow();
        extensions = new Extensions(ui, runtime, new Extensions.Tabs() {
            @Override
            public GeckoSession tabForExtension(String url) {
                return childTab(url, false);
            }

            @Override
            public void openTab(String url) {
                newTab(url);
            }
        });
        restoreTabs();
        openIntent(getIntent());
        if (tabs.isEmpty()) newTab(HOME);
        useHardwareKeyboard(getResources().getConfiguration());
        if (prefs.getBoolean("reopenCustomize", false)) {
            prefs.edit().remove("reopenCustomize").apply();
            view.post(this::showCustomize);
        }
    }

    private GeckoRuntime createRuntime() {
        GeckoRuntimeSettings.Builder settings = new GeckoRuntimeSettings.Builder();
        // Halaman jangan membesar sendiri saat kolom isian diklik.
        settings.inputAutoZoomEnabled(false);
        settings.automaticFontSizeAdjustment(false);
        settings.fontSizeFactor(prefs.getFloat("textSize", 1f));
        settings.extensionsProcessEnabled(true);
        settings.preferredColorScheme(theme.light ? GeckoRuntimeSettings.COLOR_SCHEME_LIGHT
                : GeckoRuntimeSettings.COLOR_SCHEME_DARK);
        String language = prefs.getString("language", "");
        if (!language.isEmpty()) settings.locales(new String[] {language});
        // Lebar halaman desktop hanya dibaca saat engine dinyalakan.
        File config = new File(getFilesDir(), "geckoview-config.yaml");
        try (FileOutputStream out = new FileOutputStream(config)) {
            out.write(("prefs:\n  browser.viewport.desktopWidth: "
                    + prefs.getInt("width", DEFAULT_WIDTH) + "\n")
                    .getBytes(StandardCharsets.UTF_8));
            settings.configFilePath(config.getAbsolutePath());
        } catch (IOException ignored) {
        }
        return GeckoRuntime.create(getApplicationContext(), settings.build());
    }

    private void restart() {
        saveTabs();
        prefs.edit().commit();
        startActivity(Intent.makeRestartActivityTask(getComponentName()));
        System.exit(0);
    }

    // ------------------------------------------------------------------ tata letak

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void buildLayout() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(theme.strip);
        chrome = new LinearLayout(this);
        chrome.setOrientation(LinearLayout.VERTICAL);

        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        tabBar = new LinearLayout(this);
        tabBar.setGravity(Gravity.CENTER_VERTICAL);
        tabBar.setPadding(dp(8), dp(4), dp(4), dp(4));
        scroll.addView(tabBar);
        tabScroll = scroll;
        LinearLayout strip = new LinearLayout(this);
        strip.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams first = new LinearLayout.LayoutParams(dp(28), dp(28));
        first.setMarginStart(dp(5));
        strip.addView(ui.button(R.drawable.ic_view, R.string.recent, this::showRecent), first);
        View divider = new View(this);
        divider.setBackgroundColor(theme.light ? 0x33000000 : 0x33FFFFFF);
        LinearLayout.LayoutParams thin = new LinearLayout.LayoutParams(dp(1), dp(24));
        thin.setMarginStart(dp(4));
        strip.addView(divider, thin);
        strip.addView(scroll, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        LinearLayout.LayoutParams list = new LinearLayout.LayoutParams(dp(31), dp(28));
        list.setMarginEnd(dp(3));
        strip.addView(ui.button(R.drawable.ic_chevron, R.string.tab_list, this::showTabList), list);
        chrome.addView(strip);

        chrome.addView(buildToolbar());

        HorizontalScrollView marks = new HorizontalScrollView(this);
        marks.setHorizontalScrollBarEnabled(false);
        marks.setBackgroundColor(theme.toolbar);
        bookmarkBar = new LinearLayout(this);
        bookmarkBar.setPadding(dp(8), 0, dp(8), dp(2));
        marks.addView(bookmarkBar);
        bookmarkScroll = marks;
        chrome.addView(marks);

        chrome.addView(buildFindBar());

        progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progress.setProgressTintList(ColorStateList.valueOf(theme.accent));
        progress.setProgressBackgroundTintList(ColorStateList.valueOf(theme.toolbar));
        progress.setBackgroundColor(theme.toolbar);
        chrome.addView(progress, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(2)));
        root.addView(chrome);

        FrameLayout main = new FrameLayout(this);
        view = new GeckoView(this);
        main.addView(view);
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
        main.addView(home);
        customizeButton = ui.button(R.drawable.ic_brush, R.string.customize, v -> showCustomize());
        FrameLayout.LayoutParams corner = new FrameLayout.LayoutParams(dp(32), dp(32),
                Gravity.END | Gravity.BOTTOM);
        corner.setMargins(0, 0, dp(12), dp(12));
        main.addView(customizeButton, corner);
        root.addView(main, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        setContentView(root);
        root.getViewTreeObserver().addOnGlobalLayoutListener(() -> avoidKeyboard(root));
        tabScroll.addOnLayoutChangeListener((v, l, t, r, b, oldL, oldT, oldR, oldB) -> {
            if (r - l != oldR - oldL && current != null) tabBar.post(this::drawTabs);
        });
        drawBookmarkBar();
    }

    private View buildToolbar() {
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        bar.setBackgroundColor(theme.toolbar);
        bar.setPadding(dp(4), dp(3), dp(4), dp(3));
        bar.setMinimumHeight(dp(33));
        backButton = ui.button(R.drawable.ic_back, R.string.back, v -> goBack());
        forwardButton = ui.button(R.drawable.ic_forward, R.string.forward, v -> goForward());
        reloadButton = ui.button(R.drawable.ic_reload, R.string.reload, v -> reloadOrStop());
        for (ImageButton b : new ImageButton[] {backButton, forwardButton, reloadButton}) {
            bar.addView(b, new LinearLayout.LayoutParams(dp(30), dp(28)));
        }

        pill = new LinearLayout(this);
        pill.setGravity(Gravity.CENTER_VERTICAL);
        pill.setBackground(ui.rounded(theme.field, 4));
        pill.setPadding(dp(12), 0, dp(4), 0);
        lock = new ImageView(this);
        lock.setScaleType(ImageView.ScaleType.FIT_CENTER);
        lock.setContentDescription(getString(R.string.search_engine));
        View.OnClickListener iconClick = v -> {
            if (engineArrow.getVisibility() == View.VISIBLE) chooseEngine(v);
            else focusAddress();
        };
        lock.setOnClickListener(iconClick);
        pill.addView(lock, new LinearLayout.LayoutParams(dp(16), dp(16)));
        engineArrow = new ImageView(this);
        engineArrow.setImageResource(R.drawable.ic_chevron);
        engineArrow.setColorFilter(theme.text);
        engineArrow.setOnClickListener(iconClick);
        pill.addView(engineArrow, new LinearLayout.LayoutParams(dp(14), dp(24)));

        address = new AutoCompleteTextView(this);
        address.setBackground(null);
        address.setPadding(dp(8), 0, 0, 0);
        address.setSingleLine(true);
        address.setTextSize(13);
        address.setTextColor(theme.text);
        address.setHintTextColor(theme.dim);
        address.setHint(getString(R.string.address_hint, engine.label));
        address.setSelectAllOnFocus(true);
        address.setImeOptions(EditorInfo.IME_ACTION_GO | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        address.setInputType(EditorInfo.TYPE_CLASS_TEXT | EditorInfo.TYPE_TEXT_VARIATION_URI);
        address.setThreshold(1);
        address.setDropDownBackgroundDrawable(new ColorDrawable(theme.card));
        address.setAdapter(new Suggestions());
        address.setOnItemClickListener((parent, v, position, id) ->
                load(parent.getItemAtPosition(position).toString()));
        address.setOnFocusChangeListener((v, focused) -> {
            // Garis aksen di kolom alamat saat sedang diketik.
            GradientDrawable field = ui.rounded(theme.field, 4);
            if (focused) field.setStroke(dp(1), theme.accent);
            pill.setBackground(field);
            updateToolbar();
        });
        address.setOnEditorActionListener((v, action, event) -> {
            if (event != null && event.getAction() != KeyEvent.ACTION_DOWN) return true;
            load(address.getText().toString());
            return true;
        });
        pill.addView(address, new LinearLayout.LayoutParams(0, dp(26), 1));
        pill.addView(ui.button(R.drawable.ic_translate, R.string.translate, v -> translate()),
                new LinearLayout.LayoutParams(dp(28), dp(26)));
        starButton = ui.button(R.drawable.ic_star, R.string.bookmark_page, v -> toggleBookmark());
        pill.addView(starButton, new LinearLayout.LayoutParams(dp(28), dp(26)));

        LinearLayout.LayoutParams pillParams = new LinearLayout.LayoutParams(0, dp(26), 1);
        pillParams.setMargins(dp(6), 0, dp(6), 0);
        leftSpace = new View(this);
        rightSpace = new View(this);
        bar.addView(leftSpace, new LinearLayout.LayoutParams(0, 1, 0.12f));
        bar.addView(pill, pillParams);
        bar.addView(rightSpace, new LinearLayout.LayoutParams(0, 1, 0.12f));
        adjustSpaces(getResources().getConfiguration());
        downloadButton = ui.button(R.drawable.ic_download, R.string.downloads,
                v -> showStore(R.string.downloads, downloads.store, true));
        bar.addView(downloadButton, new LinearLayout.LayoutParams(dp(31), dp(28)));
        bar.addView(ui.button(R.drawable.ic_puzzle, R.string.extensions, v -> extensions.show()),
                new LinearLayout.LayoutParams(dp(30), dp(28)));
        bar.addView(ui.button(R.drawable.ic_menu, R.string.menu, this::showMenu),
                new LinearLayout.LayoutParams(dp(30), dp(28)));
        toolbar = bar;
        return bar;
    }

    private View buildFindBar() {
        findBar = new LinearLayout(this);
        findBar.setGravity(Gravity.CENTER_VERTICAL);
        findBar.setBackgroundColor(theme.toolbar);
        findBar.setPadding(dp(8), 0, dp(8), dp(3));
        findBar.setVisibility(View.GONE);
        findInput = new EditText(this);
        findInput.setHint(R.string.find);
        findInput.setHintTextColor(theme.dim);
        findInput.setTextColor(theme.text);
        findInput.setTextSize(13);
        findInput.setSingleLine(true);
        findInput.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        findInput.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                find(s.toString(), 0);
            }

            @Override
            public void afterTextChanged(Editable e) {
            }
        });
        findInput.setOnEditorActionListener((v, action, event) -> {
            if (event == null) find(null, 0);
            else if (event.getAction() == KeyEvent.ACTION_DOWN) {
                find(null, event.isShiftPressed() ? GeckoSession.FINDER_FIND_BACKWARDS : 0);
            }
            return true;
        });
        findBar.addView(findInput, new LinearLayout.LayoutParams(dp(280), dp(34)));
        findCount = new TextView(this);
        findCount.setTextColor(theme.dim);
        findCount.setPadding(dp(8), 0, dp(8), 0);
        findBar.addView(findCount);
        LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(dp(30), dp(28));
        findBar.addView(ui.button(R.drawable.ic_up, R.string.back,
                v -> find(null, GeckoSession.FINDER_FIND_BACKWARDS)), size);
        findBar.addView(ui.button(R.drawable.ic_chevron, R.string.forward, v -> find(null, 0)), size);
        findBar.addView(ui.button(R.drawable.ic_close, R.string.close, v -> closeFind()), size);
        return findBar;
    }

    private void adjustSpaces(Configuration config) {
        int visibility = config.orientation == Configuration.ORIENTATION_LANDSCAPE
                ? View.VISIBLE : View.GONE;
        leftSpace.setVisibility(visibility);
        rightSpace.setVisibility(visibility);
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

    // ------------------------------------------------------------------ tab

    /** Lebar tab menyusut saat tab bertambah, seperti di PC. */
    private void drawTabs() {
        tabBar.removeAllViews();
        int pinned = 0;
        for (Tab tab : tabs) {
            if (tab.pinned) pinned++;
        }
        int space = tabScroll.getWidth() > 0 ? tabScroll.getWidth()
                : getResources().getDisplayMetrics().widthPixels - dp(200);
        int available = space - dp(44) - pinned * dp(41);
        int width = Math.max(dp(90),
                Math.min(dp(185), available / Math.max(1, tabs.size() - pinned) - dp(3)));
        View active = null;
        for (Tab tab : tabs) {
            View item = tabView(tab);
            LinearLayout.LayoutParams size =
                    new LinearLayout.LayoutParams(tab.pinned ? dp(38) : width, dp(30));
            size.setMarginEnd(dp(3));
            tabBar.addView(item, size);
            if (tab == current) active = item;
        }
        LinearLayout.LayoutParams plus = new LinearLayout.LayoutParams(dp(28), dp(26));
        plus.setMarginStart(dp(4));
        tabBar.addView(ui.button(R.drawable.ic_plus, R.string.new_tab, v -> newTab(HOME)), plus);
        if (active != null) {
            View shown = active;
            shown.post(() -> shown.requestRectangleOnScreen(
                    new Rect(0, 0, shown.getWidth(), shown.getHeight())));
        }
    }

    private View tabView(Tab tab) {
        LinearLayout item = new LinearLayout(this);
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setPadding(dp(tab.pinned ? 11 : 8), 0, dp(tab.pinned ? 0 : 6), 0);
        int normal = tab.privateMode ? 0xFF3B2B5E : theme.strip;
        item.setBackground(tab == current ? ui.rounded(theme.toolbar, 4) : ui.hover(normal, 4));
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
        makeDraggable(item, tab);

        ImageView favicon = new ImageView(this);
        favicon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        if (isHome(tab.url)) favicon.setImageResource(R.drawable.ic_logo);
        else icons.into(favicon, tab.url, R.drawable.ic_globe);
        LinearLayout.LayoutParams iconSize = new LinearLayout.LayoutParams(dp(16), dp(16));
        iconSize.setMarginEnd(dp(7));
        item.addView(favicon, iconSize);
        tab.label = null;
        if (tab.pinned) return item;

        tab.label = new TextView(this);
        tab.label.setText(titleOf(tab));
        tab.label.setTextSize(12);
        boolean bright = tab == current || tab.privateMode;
        tab.label.setTextColor(tab.privateMode && tab != current ? Color.WHITE
                : bright ? theme.text : theme.dim);
        tab.label.setSingleLine(true);
        tab.label.setEllipsize(TextUtils.TruncateAt.END);
        item.addView(tab.label, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        ImageButton shut = ui.button(R.drawable.ic_close, R.string.close_tab, v -> close(tab));
        if (tab.privateMode && tab != current) shut.setColorFilter(Color.WHITE);
        item.addView(shut, new LinearLayout.LayoutParams(dp(20), dp(20)));
        return item;
    }

    /** Seret tab untuk mengubah urutan. */
    private void makeDraggable(View item, Tab tab) {
        float[] start = new float[2];
        int slop = ViewConfiguration.get(this).getScaledTouchSlop();
        item.setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                start[0] = event.getX();
                start[1] = event.getY();
            } else if (event.getActionMasked() == MotionEvent.ACTION_MOVE
                    && Math.hypot(event.getX() - start[0], event.getY() - start[1]) > slop * 2) {
                v.cancelLongPress();
                v.setPressed(false);
                v.startDragAndDrop(ClipData.newPlainText("", ""),
                        new View.DragShadowBuilder(v), tab, 0);
                return true;
            }
            return false;
        });
        item.setOnDragListener((v, event) -> {
            if (event.getAction() == DragEvent.ACTION_DROP) {
                Object dragged = event.getLocalState();
                int to = tabs.indexOf(tab);
                if (dragged instanceof Tab && dragged != tab
                        && ((Tab) dragged).pinned == tab.pinned && tabs.remove(dragged)) {
                    tabs.add(to, (Tab) dragged);
                    tabBar.post(this::drawTabs);
                }
            }
            return true;
        });
    }

    private String titleOf(Tab tab) {
        if (isHome(tab.url)) {
            return getString(tab.privateMode ? R.string.private_tab : R.string.new_tab);
        }
        if (!tab.title.isEmpty()) return tab.title;
        String host = Uri.parse(tab.url).getHost();
        return host == null ? tab.url : host;
    }

    /** Membuat tab tanpa membuka sesinya. */
    private Tab createTab(String url, boolean privateMode) {
        Tab tab = new Tab();
        tab.url = url;
        tab.privateMode = privateMode;
        tab.session = new GeckoSession(new GeckoSessionSettings.Builder()
                .userAgentMode(GeckoSessionSettings.USER_AGENT_MODE_DESKTOP)
                .viewportMode(GeckoSessionSettings.VIEWPORT_MODE_DESKTOP)
                .usePrivateMode(privateMode)
                .build());
        attach(tab);
        tabs.add(tab);
        return tab;
    }

    private void open(Tab tab) {
        tab.session.open(runtime);
        tab.session.loadUri(tab.url);
    }

    private void newTab(String url) {
        newTab(url, false);
    }

    private void newTab(String url, boolean privateMode) {
        Tab tab = createTab(url, privateMode);
        open(tab);
        select(tab);
        if (isHome(url)) focusAddress();
    }

    /** Tab untuk popup atau ekstensi. GeckoView yang membuka sesinya. */
    private GeckoSession childTab(String url, boolean privateMode) {
        Tab child = createTab(url, privateMode);
        view.post(() -> waitAndSelect(child, 0));
        return child.session;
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

    private void select(Tab tab) {
        if (current != tab) {
            closeFind();
            if (current != null) {
                setActive(current, false);
                view.releaseSession();
            }
            current = tab;
            // Tab hasil pemulihan baru dimuat saat pertama dibuka, supaya hemat RAM.
            if (!tab.session.isOpen() && !tab.url.isEmpty()) open(tab);
            if (tab.session.isOpen()) show(tab);
        }
        address.setText(shown(tab.url), false);
        drawTabs();
        updateToolbar();
    }

    private void setActive(Tab tab, boolean active) {
        if (!tab.session.isOpen()) return;
        tab.session.setActive(active);
        runtime.getWebExtensionController().setTabActive(tab.session, active);
    }

    private void show(Tab tab) {
        view.setSession(tab.session);
        setActive(tab, true);
        view.requestFocus();
    }

    private void close(Tab tab) {
        int index = tabs.indexOf(tab);
        if (index < 0) return;
        tabs.remove(index);
        if (!tab.privateMode && !isHome(tab.url)) closed.add(tab.url);
        if (tab == current) {
            view.releaseSession();
            current = null;
        }
        tab.session.close();
        if (tabs.isEmpty()) newTab(HOME);
        else if (current == null) select(tabs.get(Math.min(index, tabs.size() - 1)));
        else drawTabs();
    }

    private void reopen() {
        if (!closed.isEmpty()) newTab(closed.remove(closed.size() - 1));
    }

    private void togglePin(Tab tab) {
        tabs.remove(tab);
        tab.pinned = !tab.pinned;
        int pinned = 0;
        for (Tab other : tabs) {
            if (other.pinned) pinned++;
        }
        tabs.add(pinned, tab);
        drawTabs();
    }

    private void revive(Tab tab) {
        if (tab == current) {
            view.releaseSession();
            open(tab);
            show(tab);
        }
        // Tab lain dibuka lagi saat dipilih.
    }

    private void attach(Tab tab) {
        tab.session.setPromptDelegate(prompts);
        tab.session.setTranslationsSessionDelegate(
                new TranslationsController.SessionTranslation.Delegate() {
                    @Override
                    public void onTranslationStateChange(GeckoSession s,
                            TranslationsController.SessionTranslation.TranslationState state) {
                        if (state != null && state.detectedLanguages != null) {
                            tab.language = state.detectedLanguages.docLangTag;
                        }
                    }
                });
        tab.session.setProgressDelegate(new GeckoSession.ProgressDelegate() {
            @Override
            public void onPageStart(GeckoSession s, String url) {
                tab.loading = true;
                tab.progress = 5;
                tab.language = null;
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
                if (success) remember(tab);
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
                if (!url.equals(tab.url)) tab.title = "";
                tab.url = url;
                if (tab == current && !address.hasFocus()) address.setText(shown(url), false);
                drawTabs();
                if (tab == current) updateToolbar();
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
                boolean web = scheme != null
                        && scheme.matches("(?i)https?|about|data|blob|moz-extension")
                        || request.uri.startsWith("resource://android/assets/");
                return GeckoResult.fromValue(web ? AllowOrDeny.ALLOW : AllowOrDeny.DENY);
            }

            /** Jendela baru dibuka sebagai tab baru. */
            @Override
            public GeckoResult<GeckoSession> onNewSession(GeckoSession s, String uri) {
                return GeckoResult.fromValue(childTab(uri, tab.privateMode));
            }
        });
        tab.session.setContentDelegate(new GeckoSession.ContentDelegate() {
            @Override
            public void onTitleChange(GeckoSession s, String title) {
                tab.title = title == null ? "" : title;
                if (tab.label != null) tab.label.setText(titleOf(tab));
                Store.Entry entry = tab.privateMode ? null : history.find(tab.url);
                if (entry != null && !tab.title.isEmpty()) entry.title = tab.title;
            }

            @Override
            public void onCloseRequest(GeckoSession s) {
                close(tab);
            }

            @Override
            public void onFullScreen(GeckoSession s, boolean full) {
                fullScreen = full;
                chrome.setVisibility(full ? View.GONE : View.VISIBLE);
                updateToolbar();
            }

            @Override
            public void onContextMenu(GeckoSession s, int x, int y, ContextElement element) {
                showPageMenu(tab, element, x, y);
            }

            @Override
            public void onExternalResponse(GeckoSession s, WebResponse response) {
                downloads.save(response);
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

    // ------------------------------------------------------------------ alamat dan toolbar

    private static boolean isHome(String url) {
        return HOME.equals(url);
    }

    /** Halaman tab baru tidak menampilkan alamat. */
    private static String shown(String url) {
        return isHome(url) ? "" : url;
    }

    private void load(String text) {
        String input = text.trim();
        if (input.isEmpty()) return;
        String url;
        if (input.matches("(?i)(https?://|about:|moz-extension://|resource://android/).*")) {
            url = input;
        } else if (!input.contains(" ")
                && input.matches("(?i)(localhost|[^/]+\\.[a-z0-9-]{2,})(:\\d+)?(/.*)?")) {
            url = "https://" + input;
        } else {
            url = engine.search + Uri.encode(input);
        }
        current.url = url;
        current.title = "";
        current.session.loadUri(url);
        address.setText(shown(url), false);
        address.dismissDropDown();
        address.clearFocus();
        view.requestFocus();
        updateToolbar();
    }

    private void focusAddress() {
        address.requestFocus();
        address.selectAll();
    }

    private void goBack() {
        if (current.back) current.session.goBack();
    }

    private void goForward() {
        if (current.forward) current.session.goForward();
    }

    private void reloadOrStop() {
        if (current.loading) current.session.stop();
        else current.session.reload();
    }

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
            lock.setColorFilter(theme.text);
        } else {
            lock.clearColorFilter();
            icons.into(lock, engine.home, engine.label);
        }
        engineArrow.setVisibility(padlock ? View.GONE : View.VISIBLE);
        downloadButton.setVisibility(downloads.store.entries.isEmpty() ? View.GONE : View.VISIBLE);
        boolean marked = bookmarks.find(current.url) != null;
        starButton.setImageResource(marked ? R.drawable.ic_star_full : R.drawable.ic_star);
        starButton.setColorFilter(marked ? theme.accent : theme.text);
        int onHome = isHome(current.url) && !fullScreen ? View.VISIBLE : View.GONE;
        home.setVisibility(onHome);
        customizeButton.setVisibility(onHome);
        customizeButton.setColorFilter(
                Wallpaper.selected(this).isEmpty() ? theme.text : Color.WHITE);
        progress.setProgress(current.progress);
        progress.setAlpha(current.loading ? 1f : 0f);
    }

    /** Saran alamat dari bookmark dan riwayat. */
    private class Suggestions extends ArrayAdapter<String> {
        private final List<String> found = new ArrayList<>();

        Suggestions() {
            super(MainActivity.this, android.R.layout.simple_dropdown_item_1line);
        }

        @Override
        public int getCount() {
            return found.size();
        }

        @Override
        public String getItem(int position) {
            return found.get(position);
        }

        @Override
        public View getView(int position, View reused, ViewGroup parent) {
            TextView row = (TextView) super.getView(position, reused, parent);
            row.setTextColor(theme.text);
            row.setTextSize(12);
            return row;
        }

        @Override
        public Filter getFilter() {
            return new Filter() {
                @Override
                protected FilterResults performFiltering(CharSequence input) {
                    return new FilterResults();
                }

                @Override
                protected void publishResults(CharSequence input, FilterResults results) {
                    found.clear();
                    String words = input == null ? "" : input.toString().toLowerCase();
                    if (!words.isEmpty()) {
                        collect(bookmarks, words);
                        collect(history, words);
                    }
                    notifyDataSetChanged();
                }
            };
        }

        private void collect(Store store, String words) {
            for (Store.Entry e : store.entries) {
                if (found.size() >= 6) return;
                if ((e.title + " " + e.url).toLowerCase().contains(words)
                        && !found.contains(e.url)) {
                    found.add(e.url);
                }
            }
        }
    }

    // ------------------------------------------------------------------ bookmark dan riwayat

    private void remember(Tab tab) {
        if (tab.privateMode || !tab.url.matches("(?i)https?://.*")) return;
        history.put(tab.title.isEmpty() ? tab.url : tab.title, tab.url);
    }

    private void toggleBookmark() {
        if (isHome(current.url)) return;
        Store.Entry entry = bookmarks.find(current.url);
        if (entry == null) {
            bookmarks.put(titleOf(current), current.url);
            toast(R.string.bookmark_added);
        } else {
            bookmarks.entries.remove(entry);
            toast(R.string.bookmark_removed);
        }
        bookmarks.save();
        drawBookmarkBar();
        updateToolbar();
    }

    private void drawBookmarkBar() {
        bookmarkBar.removeAllViews();
        boolean visible = prefs.getBoolean("bookmarksBar", true);
        bookmarkScroll.setVisibility(visible ? View.VISIBLE : View.GONE);
        if (!visible) return;
        if (bookmarks.entries.isEmpty()) {
            LinearLayout item = new LinearLayout(this);
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(dp(4), 0, dp(8), 0);
            item.setBackground(ui.hover(Color.TRANSPARENT, 4));
            item.setClickable(true);
            item.setOnClickListener(v -> pickBookmarks());
            ImageView icon = new ImageView(this);
            icon.setImageResource(R.drawable.ic_import);
            icon.setColorFilter(theme.text);
            icon.setPadding(0, 0, dp(5), 0);
            item.addView(icon);
            TextView name = new TextView(this);
            name.setText(R.string.import_bookmarks);
            name.setTextSize(11.5f);
            name.setTextColor(theme.text);
            item.addView(name);
            bookmarkBar.addView(item, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(23)));
            return;
        }
        for (Store.Entry e : bookmarks.entries.subList(0, Math.min(40, bookmarks.entries.size()))) {
            LinearLayout item = new LinearLayout(this);
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(dp(6), 0, dp(8), 0);
            item.setBackground(ui.hover(Color.TRANSPARENT, 4));
            item.setClickable(true);
            item.setOnClickListener(v -> load(e.url));
            item.setOnContextClickListener(v -> {
                showBookmarkMenu(v, e);
                return true;
            });
            item.setOnLongClickListener(v -> {
                showBookmarkMenu(v, e);
                return true;
            });
            ImageView icon = new ImageView(this);
            icons.into(icon, e.url, R.drawable.ic_globe);
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(dp(13), dp(13));
            size.setMarginEnd(dp(5));
            item.addView(icon, size);
            TextView name = new TextView(this);
            name.setText(e.title);
            name.setTextSize(11.5f);
            name.setTextColor(theme.text);
            name.setSingleLine(true);
            name.setMaxWidth(dp(130));
            name.setEllipsize(TextUtils.TruncateAt.END);
            item.addView(name);
            bookmarkBar.addView(item, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(23)));
        }
    }

    /** Impor file bookmark HTML hasil ekspor Firefox atau Chrome. */
    private void pickBookmarks() {
        startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("text/html"), PICK_BOOKMARKS);
    }

    private void importBookmarks(Uri file) {
        StringBuilder html = new StringBuilder();
        try (BufferedReader in = new BufferedReader(new InputStreamReader(
                getContentResolver().openInputStream(file), StandardCharsets.UTF_8))) {
            String line;
            while ((line = in.readLine()) != null && html.length() < 5_000_000) {
                html.append(line).append('\n');
            }
        } catch (IOException | RuntimeException e) {
            toast(R.string.import_failed);
            return;
        }
        Matcher link = Pattern.compile("<a\\s[^>]*href=\"(https?://[^\"]+)\"[^>]*>([^<]*)</a>",
                Pattern.CASE_INSENSITIVE).matcher(html);
        List<Store.Entry> found = new ArrayList<>();
        while (link.find() && found.size() < 1000) {
            String url = Html.fromHtml(link.group(1), Html.FROM_HTML_MODE_LEGACY).toString();
            String title = Html.fromHtml(link.group(2), Html.FROM_HTML_MODE_LEGACY).toString();
            if (bookmarks.find(url) == null) {
                found.add(new Store.Entry(title.isEmpty() ? url : title, url,
                        System.currentTimeMillis()));
            }
        }
        if (found.isEmpty()) {
            toast(R.string.import_failed);
            return;
        }
        bookmarks.entries.addAll(found);
        bookmarks.save();
        drawBookmarkBar();
        updateToolbar();
        Toast.makeText(this, getString(R.string.imported, String.valueOf(found.size())),
                Toast.LENGTH_SHORT).show();
    }

    private void showBookmarkMenu(View anchor, Store.Entry entry) {
        Ui.Menu menu = new Ui.Menu();
        menu.add(getString(R.string.open_new), () -> newTab(entry.url));
        menu.add(getString(R.string.edit), () -> {
            EditText name = new EditText(this);
            name.setText(entry.title);
            ui.show(new AlertDialog.Builder(this).setTitle(R.string.edit).setView(name)
                    .setPositiveButton(R.string.save, (d, w) -> {
                        entry.title = name.getText().toString().trim();
                        bookmarks.save();
                        drawBookmarkBar();
                    })
                    .setNegativeButton(R.string.cancel, null));
        });
        menu.add(getString(R.string.delete), () -> {
            bookmarks.entries.remove(entry);
            bookmarks.save();
            drawBookmarkBar();
            updateToolbar();
        });
        ui.popup(anchor, menu, icons);
    }

    private void showStore(int title, Store store, boolean isDownloads) {
        Library.show(ui, title, () -> {
            List<Library.Row> rows = new ArrayList<>();
            for (Store.Entry e : store.entries) {
                String detail = isDownloads ? DateUtils.getRelativeTimeSpanString(e.time).toString()
                        : e.url;
                rows.add(new Library.Row(e.title, detail,
                        isDownloads ? () -> downloads.open(e.url) : () -> load(e.url),
                        () -> {
                            store.entries.remove(e);
                            store.save();
                            drawBookmarkBar();
                            updateToolbar();
                        }));
            }
            return rows;
        }, () -> {
            store.entries.clear();
            store.save();
            drawBookmarkBar();
            updateToolbar();
        });
    }

    private void showPasswords() {
        Library.show(ui, R.string.passwords, () -> {
            List<Library.Row> rows = new ArrayList<>();
            for (Autocomplete.LoginEntry login : passwords.logins) {
                rows.add(new Library.Row(login.origin, login.username, null,
                        () -> passwords.remove(login)));
            }
            return rows;
        }, null);
    }

    // ------------------------------------------------------------------ cari, simpan, terjemah

    private void openFind() {
        findBar.setVisibility(View.VISIBLE);
        current.session.getFinder().setDisplayFlags(GeckoSession.FINDER_DISPLAY_HIGHLIGHT_ALL);
        findInput.requestFocus();
        findInput.selectAll();
    }

    private void closeFind() {
        if (findBar.getVisibility() != View.VISIBLE) return;
        findBar.setVisibility(View.GONE);
        findInput.setText("");
        findCount.setText("");
        if (current != null && current.session.isOpen()) current.session.getFinder().clear();
        view.requestFocus();
    }

    /** Teks null berarti lanjut ke hasil berikutnya atau sebelumnya. */
    private void find(String text, int flags) {
        if (current == null || findBar.getVisibility() != View.VISIBLE) return;
        if (text != null && text.isEmpty()) {
            current.session.getFinder().clear();
            findCount.setText("");
            return;
        }
        current.session.getFinder().find(text, flags).accept(result -> {
            if (result != null) findCount.setText(result.current + "/" + result.total);
        });
    }

    private void savePdf() {
        String title = titleOf(current).replaceAll("[\\\\/:*?\"<>|]", " ").trim();
        String name = (title.isEmpty() ? "halaman" : title) + ".pdf";
        current.session.saveAsPdf().accept(
                stream -> downloads.save(stream, name, "application/pdf", true),
                error -> toast(R.string.download_failed));
    }

    private void translate() {
        if (!isHome(current.url)) Translator.show(ui, current.session, current.language);
    }

    private void changeTextSize(float step) {
        textSize = step == 0 ? 1f : Math.max(0.5f, Math.min(2f, textSize + step));
        runtime.getSettings().setFontSizeFactor(textSize);
        prefs.edit().putFloat("textSize", textSize).apply();
        Toast.makeText(this, Math.round(textSize * 100) + "%", Toast.LENGTH_SHORT).show();
        current.session.reload();
    }

    private void copy(String text) {
        getSystemService(ClipboardManager.class)
                .setPrimaryClip(ClipData.newPlainText("Election", text));
    }

    private void toast(int text) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show();
    }

    // ------------------------------------------------------------------ menu

    private void showMenu(View anchor) {
        Ui.Menu m = new Ui.Menu();
        m.add(getString(R.string.new_tab), "Ctrl+T", () -> newTab(HOME));
        m.add(getString(R.string.new_private), "Ctrl+Shift+P", () -> newTab(HOME, true));
        m.add(getString(R.string.reopen), "Ctrl+Shift+T", this::reopen);
        m.separator();
        m.add(getString(R.string.bookmarks), "Ctrl+Shift+O",
                () -> showStore(R.string.bookmarks, bookmarks, false));
        m.add(getString(R.string.history), "Ctrl+H",
                () -> showStore(R.string.history, history, false));
        m.add(getString(R.string.downloads), "Ctrl+J",
                () -> showStore(R.string.downloads, downloads.store, true));
        m.add(getString(R.string.passwords), this::showPasswords);
        m.add(getString(R.string.extensions), "Ctrl+Shift+A", () -> extensions.show());
        m.separator();
        m.add(getString(R.string.save_pdf), "Ctrl+P", this::savePdf);
        m.add(getString(R.string.find), "Ctrl+F", this::openFind);
        m.add(getString(R.string.translate), this::translate);
        m.custom(zoomRow());
        m.separator();
        m.add(getString(R.string.add_shortcut), () -> {
            if (isHome(current.url)) home.add("", "");
            else home.add(titleOf(current), current.url);
        });
        m.add(getString(R.string.copy_address), () -> copy(shown(current.url)));
        m.add(getString(R.string.customize), this::showCustomize);
        m.add(getString(R.string.settings), this::showSettings);
        m.add(getString(R.string.quit), "Ctrl+Q", this::quit);
        ui.popup(anchor, m, icons);
    }

    /** Baris ukuran teks seperti baris zoom di menu Firefox. */
    private View zoomRow() {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(10), 0, dp(4), 0);
        TextView label = new TextView(this);
        label.setText(R.string.text_size);
        label.setTextSize(12);
        label.setTextColor(theme.text);
        row.addView(label, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView value = new TextView(this);
        value.setText(Math.round(textSize * 100) + "%");
        value.setTextSize(11);
        value.setTextColor(theme.text);
        value.setGravity(Gravity.CENTER);
        value.setClickable(true);
        value.setBackground(ui.hover(theme.field, 4));
        value.setOnClickListener(v -> {
            changeTextSize(0);
            value.setText("100%");
        });
        String[] signs = {"\u2212", "+"};
        float[] steps = {-0.1f, 0.1f};
        for (int i = 0; i < 2; i++) {
            float step = steps[i];
            TextView sign = new TextView(this);
            sign.setText(signs[i]);
            sign.setTextSize(15);
            sign.setTextColor(theme.text);
            sign.setGravity(Gravity.CENTER);
            sign.setClickable(true);
            sign.setFocusable(true);
            sign.setBackground(ui.hover(Color.TRANSPARENT, 4));
            sign.setOnClickListener(v -> {
                changeTextSize(step);
                value.setText(Math.round(textSize * 100) + "%");
            });
            row.addView(sign, new LinearLayout.LayoutParams(dp(28), dp(26)));
            if (i == 0) row.addView(value, new LinearLayout.LayoutParams(dp(42), dp(22)));
        }
        return row;
    }

    /** Tombol kiri deretan tab: tab yang baru ditutup, riwayat, dan bookmark. */
    private void showRecent(View anchor) {
        Ui.Menu m = new Ui.Menu();
        for (int i = closed.size() - 1; i >= 0 && i >= closed.size() - 8; i--) {
            String url = closed.get(i);
            m.add(url.replaceFirst("(?i)^https?://(www\\.)?", ""), () -> {
                closed.remove(url);
                newTab(url);
            }).iconPage = url;
        }
        if (!m.items.isEmpty()) m.separator();
        m.add(getString(R.string.history), "Ctrl+H",
                () -> showStore(R.string.history, history, false));
        m.add(getString(R.string.bookmarks), "Ctrl+Shift+O",
                () -> showStore(R.string.bookmarks, bookmarks, false));
        ui.popup(anchor, m, icons);
    }

    /** Tombol navigasi berderet di puncak menu klik kanan. */
    private View navigationRow(Ui.Menu menu) {
        LinearLayout row = new LinearLayout(this);
        int[] drawables = {R.drawable.ic_back, R.drawable.ic_forward, R.drawable.ic_reload,
                R.drawable.ic_star};
        int[] labels = {R.string.back, R.string.forward, R.string.reload, R.string.bookmark_page};
        Runnable[] actions = {this::goBack, this::goForward, () -> current.session.reload(),
                this::toggleBookmark};
        for (int i = 0; i < actions.length; i++) {
            Runnable action = actions[i];
            ImageButton button = ui.button(drawables[i], labels[i], v -> {
                menu.dismiss.run();
                action.run();
            });
            button.setFocusable(true);
            if (i == 0 && !current.back || i == 1 && !current.forward) {
                button.setEnabled(false);
                button.setAlpha(0.35f);
            }
            row.addView(button, new LinearLayout.LayoutParams(0, dp(30), 1));
        }
        return row;
    }

    private void quit() {
        saveTabs();
        history.save();
        finishAndRemoveTask();
    }

    private void applyWindow() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    /** Saat mendatar, pakai juga area di samping kamera supaya tidak ada bar hitam. */
    private void useCutout(Configuration config) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return;
        WindowManager.LayoutParams attributes = getWindow().getAttributes();
        attributes.layoutInDisplayCutoutMode =
                config.orientation == Configuration.ORIENTATION_LANDSCAPE
                        ? WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                        : WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT;
        getWindow().setAttributes(attributes);
    }

    private void showTabMenu(View anchor, Tab tab) {
        Ui.Menu m = new Ui.Menu();
        m.add(getString(R.string.reload), () -> {
            select(tab);
            tab.session.reload();
        });
        m.add(getString(R.string.duplicate), () -> newTab(tab.url, tab.privateMode));
        m.add(getString(tab.pinned ? R.string.unpin : R.string.pin), () -> togglePin(tab));
        m.add(getString(R.string.close_tab), () -> close(tab));
        m.add(getString(R.string.close_others), () -> {
            select(tab);
            for (Tab other : new ArrayList<>(tabs)) {
                if (other != tab && !other.pinned) close(other);
            }
        });
        ui.popup(anchor, m, icons);
    }

    private void showTabList(View anchor) {
        Ui.Menu m = new Ui.Menu();
        for (Tab tab : tabs) m.add(titleOf(tab), () -> select(tab)).checked = tab == current;
        ui.popup(anchor, m, icons);
    }

    /** Klik kanan atau tekan lama di halaman. */
    private void showPageMenu(Tab tab, GeckoSession.ContentDelegate.ContextElement element,
            int x, int y) {
        Ui.Menu m = new Ui.Menu();
        String link = element.linkUri;
        String media = element.srcUri;
        m.custom(navigationRow(m));
        m.separator();
        if (link != null) {
            m.add(getString(R.string.open_new), () -> newTab(link, tab.privateMode));
            m.add(getString(R.string.open_private), () -> newTab(link, true));
            m.add(getString(R.string.copy_link), () -> copy(link));
            m.add(getString(R.string.save_link), () -> downloads.fetch(link));
        }
        if (media != null
                && element.type != GeckoSession.ContentDelegate.ContextElement.TYPE_NONE) {
            m.add(getString(R.string.open_media), () -> newTab(media, tab.privateMode));
            m.add(getString(R.string.save_media), () -> downloads.fetch(media));
            m.add(getString(R.string.copy_address), () -> copy(media));
        }
        if (m.items.size() == 2) {
            m.add(getString(R.string.save_pdf), this::savePdf);
            m.add(getString(R.string.find), this::openFind);
        }
        // Jangkar tak terlihat di posisi klik.
        View anchor = new View(this);
        FrameLayout parent = (FrameLayout) view.getParent();
        int[] origin = new int[2];
        parent.getLocationOnScreen(origin);
        int left = x - origin[0];
        FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(1, 1);
        at.leftMargin = Math.max(0, Math.min(left, parent.getWidth() - 1));
        at.topMargin = Math.max(0, Math.min(y - origin[1], parent.getHeight() - 1));
        parent.addView(anchor, at);
        anchor.post(() -> ui.popup(anchor, m, icons));
        anchor.postDelayed(() -> parent.removeView(anchor), 60_000);
    }

    private void chooseEngine(View anchor) {
        Ui.Menu m = new Ui.Menu();
        for (Engine e : Engine.values()) {
            Ui.Item item = m.add(e.label, () -> {
                engine = e;
                prefs.edit().putInt("engine", e.ordinal()).apply();
                address.setHint(getString(R.string.address_hint, e.label));
                home.refreshEngine();
                updateToolbar();
            });
            item.iconPage = e.home;
            item.checked = e == engine;
        }
        ui.popup(anchor, m, icons);
    }

    // ------------------------------------------------------------------ pengaturan

    private int displayMode() {
        int mode = prefs.getInt("display", 0);
        return mode >= 0 && mode < DISPLAY_MODES.length ? mode : 0;
    }

    private void choose(int title, String[] labels, int checked,
            java.util.function.IntConsumer chosen) {
        ui.show(new AlertDialog.Builder(this).setTitle(title)
                .setSingleChoiceItems(labels, checked, (d, i) -> {
                    d.dismiss();
                    chosen.accept(i);
                })
                .setNegativeButton(R.string.cancel, null));
    }

    private String[] names(int[] ids) {
        String[] out = new String[ids.length];
        for (int i = 0; i < ids.length; i++) out[i] = getString(ids[i]);
        return out;
    }

    private void showSettings() {
        boolean offer = prefs.getBoolean("offerPasswords", true);
        boolean bar = prefs.getBoolean("bookmarksBar", true);
        int[] ids = {R.string.display_mode, R.string.page_width, R.string.customize, R.string.language,
                R.string.search_engine, R.string.passwords, R.string.offer_passwords,
                R.string.bookmarks_bar, R.string.clear_data, R.string.import_bookmarks};
        String[] items = names(ids);
        items[6] += ": " + getString(offer ? R.string.on : R.string.off);
        items[7] += ": " + getString(bar ? R.string.on : R.string.off);
        ui.showWide(new AlertDialog.Builder(this).setTitle(R.string.settings)
                .setItems(items, (d, which) -> {
                    switch (which) {
                        case 0:
                            choose(R.string.display_mode, names(DISPLAY_NAMES), displayMode(), i -> {
                                prefs.edit().putInt("display", i).apply();
                                setRequestedOrientation(DISPLAY_MODES[i]);
                            });
                            break;
                        case 1: choosePageWidth(); break;
                        case 2: showCustomize(); break;
                        case 3: chooseLanguage(); break;
                        case 4: chooseEngine(lock); break;
                        case 5: showPasswords(); break;
                        case 6: prefs.edit().putBoolean("offerPasswords", !offer).apply(); break;
                        case 7:
                            prefs.edit().putBoolean("bookmarksBar", !bar).apply();
                            drawBookmarkBar();
                            break;
                        case 9: pickBookmarks(); break;
                        default:
                            ui.confirm(getString(R.string.clear_data_confirm), () ->
                                    runtime.getStorageController()
                                            .clearData(StorageController.ClearFlags.ALL)
                                            .accept(v -> toast(R.string.cleared)));
                    }
                })
                .setNegativeButton(R.string.close, null));
    }

    private void showCustomize() {
        customize = new Customize(ui, new Customize.Host() {
            @Override
            public void chooseTheme(int index) {
                if (index == Theme.index(MainActivity.this)) return;
                // Tema dipasang lewat mulai ulang, lalu panel ini dibuka lagi.
                prefs.edit().putInt("theme", index).putBoolean("reopenCustomize", true).commit();
                restart();
            }

            @Override
            public void wallpaperChanged() {
                home.applyWallpaper();
                updateToolbar();
            }

            @Override
            public void pickMedia() {
                Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                        .addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
                        .putExtra(Intent.EXTRA_MIME_TYPES, new String[] {"image/*", "video/*"});
                try {
                    startActivityForResult(intent, PICK_WALLPAPER);
                } catch (ActivityNotFoundException e) {
                    toast(R.string.open_failed);
                }
            }

            @Override
            public void crop() {
                float aspect = view.getHeight() > 0
                        ? (float) view.getWidth() / view.getHeight() : 2.5f;
                customize.hide();
                Crop.show(ui, Wallpaper.selected(MainActivity.this), aspect,
                        this::wallpaperChanged, MainActivity.this::showCustomize);
            }
        });
        customize.show();
    }

    private void setWallpaper(Uri media) {
        Context app = getApplicationContext();
        String type = getContentResolver().getType(media);
        boolean video = type != null && type.startsWith("video/");
        if (video) toast(R.string.wallpaper_copying);
        new Thread(() -> {
            int failure = 0;
            try {
                if (video) Wallpaper.saveVideo(app, media);
                else Wallpaper.savePhoto(app, media);
            } catch (Wallpaper.TooBig e) {
                failure = R.string.wallpaper_too_big;
            } catch (IOException | RuntimeException | OutOfMemoryError e) {
                failure = R.string.wallpaper_failed;
            }
            int failed = failure;
            runOnUiThread(() -> {
                if (isDestroyed()) return;
                if (failed != 0) {
                    toast(failed);
                    return;
                }
                Wallpaper.select(this, video ? Wallpaper.VIDEO : Wallpaper.PHOTO);
                home.applyWallpaper();
                updateToolbar();
                if (customize != null && customize.showing()) customize.draw();
            });
        }).start();
    }

    private void choosePageWidth() {
        String[] labels = new String[WIDTHS.length];
        int checked = 0;
        for (int i = 0; i < WIDTHS.length; i++) {
            labels[i] = WIDTHS[i] + " px";
            if (WIDTHS[i] == prefs.getInt("width", DEFAULT_WIDTH)) checked = i;
        }
        int before = checked;
        choose(R.string.page_width, labels, checked, i -> {
            if (i == before) return;
            prefs.edit().putInt("width", WIDTHS[i]).commit();
            restart();
        });
    }

    private void chooseLanguage() {
        String[] labels = {getString(R.string.language_system), "Bahasa Indonesia", "English"};
        String language = prefs.getString("language", "");
        int checked = language.equals("id") ? 1 : language.equals("en") ? 2 : 0;
        choose(R.string.language, labels, checked, i -> {
            if (i == checked) return;
            prefs.edit().putString("language", LANGUAGES[i]).commit();
            restart();
        });
    }

    // ------------------------------------------------------------------ keyboard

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
        if (key == KeyEvent.KEYCODE_ESCAPE && findBar.getVisibility() == View.VISIBLE) {
            return this::closeFind;
        }
        if (event.isAltPressed() && !event.isCtrlPressed()) {
            if (key == KeyEvent.KEYCODE_DPAD_LEFT) return this::goBack;
            if (key == KeyEvent.KEYCODE_DPAD_RIGHT) return this::goForward;
        }
        // AltGr terbaca sebagai Ctrl+Alt di sebagian keyboard, jangan diambil.
        if (!event.isCtrlPressed() || event.isAltPressed()) return null;
        boolean shift = event.isShiftPressed();
        switch (key) {
            case KeyEvent.KEYCODE_T: return shift ? this::reopen : () -> newTab(HOME);
            case KeyEvent.KEYCODE_P: return shift ? () -> newTab(HOME, true) : this::savePdf;
            case KeyEvent.KEYCODE_W: return () -> close(current);
            case KeyEvent.KEYCODE_L: return this::focusAddress;
            case KeyEvent.KEYCODE_Q: return this::quit;
            case KeyEvent.KEYCODE_A: return shift ? () -> extensions.show() : null;
            case KeyEvent.KEYCODE_R: return () -> current.session.reload();
            case KeyEvent.KEYCODE_F: return this::openFind;
            case KeyEvent.KEYCODE_D: return this::toggleBookmark;
            case KeyEvent.KEYCODE_H: return () -> showStore(R.string.history, history, false);
            case KeyEvent.KEYCODE_J:
                return () -> showStore(R.string.downloads, downloads.store, true);
            case KeyEvent.KEYCODE_O:
                return shift ? () -> showStore(R.string.bookmarks, bookmarks, false) : null;
            case KeyEvent.KEYCODE_B:
                return shift ? () -> {
                    prefs.edit().putBoolean("bookmarksBar",
                            !prefs.getBoolean("bookmarksBar", true)).apply();
                    drawBookmarkBar();
                } : null;
            case KeyEvent.KEYCODE_EQUALS:
            case KeyEvent.KEYCODE_PLUS:
            case KeyEvent.KEYCODE_NUMPAD_ADD: return () -> changeTextSize(0.1f);
            case KeyEvent.KEYCODE_MINUS:
            case KeyEvent.KEYCODE_NUMPAD_SUBTRACT: return () -> changeTextSize(-0.1f);
            case KeyEvent.KEYCODE_0: return () -> changeTextSize(0);
            case KeyEvent.KEYCODE_TAB:
                return () -> select(tabs.get(
                        Math.floorMod(tabs.indexOf(current) + (shift ? -1 : 1), tabs.size())));
            default: return null;
        }
    }

    // ------------------------------------------------------------------ siklus aplikasi

    @Override
    public void onBackPressed() {
        if (fullScreen) current.session.exitFullScreen();
        else if (findBar.getVisibility() == View.VISIBLE) closeFind();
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
        SharedPreferences saved = getPreferences(MODE_PRIVATE);
        for (String line : saved.getString("tabs", "").split("\n")) {
            // Android menambahkan spasi pada teks tersimpan yang berakhir baris baru.
            line = line.trim();
            if (line.isEmpty() || line.equals("*")) continue;
            boolean pinned = line.startsWith("*");
            createTab(pinned ? line.substring(1) : line, false).pinned = pinned;
        }
        if (tabs.isEmpty()) return;
        int index = saved.getInt("current", 0);
        select(tabs.get(Math.max(0, Math.min(index, tabs.size() - 1))));
    }

    private void saveTabs() {
        StringBuilder lines = new StringBuilder();
        int index = 0;
        int count = 0;
        for (Tab tab : tabs) {
            // Tab privat tidak pernah disimpan.
            if (tab.privateMode) continue;
            if (tab == current) index = count;
            if (count > 0) lines.append('\n');
            if (tab.pinned) lines.append('*');
            lines.append(tab.url);
            count++;
        }
        getPreferences(MODE_PRIVATE).edit()
                .putString("tabs", lines.toString())
                .putInt("current", index)
                .commit();
    }

    @Override
    protected void onPause() {
        super.onPause();
        saveTabs();
        history.save();
    }

    @Override
    protected void onDestroy() {
        Ui.panelTop = () -> 0;
        Ui.screenHeight = () -> 0;
        view.releaseSession();
        for (Tab tab : tabs) tab.session.close();
        super.onDestroy();
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        if (request == PICK_BOOKMARKS) {
            if (result == RESULT_OK && data != null) importBookmarks(data.getData());
        } else if (request == PICK_WALLPAPER) {
            if (result == RESULT_OK && data != null) setWallpaper(data.getData());
        } else if (request == Prompts.PICK_FILE) {
            prompts.onFilePicked(result == RESULT_OK ? data : null);
        }
    }

    /** Sembunyikan bar status dan navigasi; geser dari tepi untuk memunculkannya. */
    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) applyWindow();
    }

    @Override
    public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        tabBar.post(this::drawTabs);
        adjustSpaces(config);
        useCutout(config);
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
