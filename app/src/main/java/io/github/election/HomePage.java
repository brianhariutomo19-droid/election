package io.github.election;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.text.InputType;
import android.text.TextUtils;
import android.view.DragEvent;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Halaman tab baru: tulisan election, kotak pencarian, dan pintasan. */
class HomePage extends FrameLayout {
    interface Host {
        void open(String input);
        void openInNewTab(String url);
        void chooseEngine(View anchor);
        Engine engine();
    }

    private static class Shortcut {
        String name;
        String url;

        Shortcut(String name, String url) {
            this.name = name;
            this.url = url;
        }
    }

    private final Theme theme;

    private final Activity activity;
    private final Host host;
    private final Icons icons;
    private final SharedPreferences store;
    private final List<Shortcut> shortcuts = new ArrayList<>();
    private final LinearLayout content;
    private final ImageView engineIcon;
    private final EditText search;
    private final GridLayout grid;
    private final TextView title;
    private final Backdrop backdrop;
    /** Kotak dengan latar Glass, digambar ulang saat latar atau posisinya berubah. */
    private final List<View> glass = new ArrayList<>();
    private final LinearLayout box;
    private boolean wallpaper;

    HomePage(Activity activity, Host host, Icons icons) {
        super(activity);
        this.activity = activity;
        this.host = host;
        this.icons = icons;
        theme = Theme.current(activity);
        store = activity.getSharedPreferences("settings", Context.MODE_PRIVATE);
        load();
        backdrop = new Backdrop(activity, this::redrawGlass);
        addView(backdrop, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        ScrollView scroll = new ScrollView(activity);
        scroll.setFillViewport(true);
        scroll.setOnScrollChangeListener((v, x, y, oldX, oldY) -> redrawGlass());
        addView(scroll, new LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));

        content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER);
        content.setPadding(dp(16), dp(20), dp(16), dp(20));
        scroll.addView(content);
        content.addOnLayoutChangeListener(
                (v, l, t, r, b, ol, ot, or, ob) -> post(this::redrawGlass));

        title = new TextView(activity);
        title.setText("election");
        title.setTextColor(theme.text);
        title.setTextSize(50.7f);
        title.setTypeface(Typeface.create("sans-serif", Typeface.BOLD));
        title.setLetterSpacing(0.18f);
        content.addView(title, wrap(0));

        box = new LinearLayout(activity);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(dp(14), 0, dp(14), 0);
        box.setBackground(new Glass(box, backdrop, theme, 21, 0xFF8F89C8));
        engineIcon = new ImageView(activity);
        engineIcon.setContentDescription("Ganti mesin pencari");
        engineIcon.setPadding(dp(3), dp(3), dp(3), dp(3));
        engineIcon.setOnClickListener(host::chooseEngine);
        box.addView(engineIcon, new LinearLayout.LayoutParams(dp(24), dp(24)));
        search = new EditText(activity);
        search.setBackground(null);
        search.setSingleLine(true);
        search.setTextSize(13);
        search.setTextColor(theme.text);
        search.setHintTextColor(theme.dim);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH
                | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        search.setInputType(InputType.TYPE_CLASS_TEXT);
        search.setOnEditorActionListener((v, action, event) -> {
            if (event != null && event.getAction() != KeyEvent.ACTION_DOWN) return true;
            String input = search.getText().toString();
            search.setText("");
            host.open(input);
            return true;
        });
        box.addView(search, new LinearLayout.LayoutParams(0, dp(42), 1));
        int width = Math.min(dp(711), getResources().getDisplayMetrics().widthPixels - dp(48));
        LinearLayout.LayoutParams boxSize = new LinearLayout.LayoutParams(width, dp(42));
        boxSize.topMargin = dp(24);
        content.addView(box, boxSize);

        grid = new GridLayout(activity);
        content.addView(grid, wrap(24));
        refreshEngine();
        applyWallpaper();
    }

    /** Di atas wallpaper, tulisan dibuat putih berbayang supaya tetap terbaca. */
    void applyWallpaper() {
        backdrop.apply();
        wallpaper = backdrop.hasWallpaper();
        legible(title);
        // Di kotak yang sangat tembus pandang, isinya juga harus kontras dengan wallpaper.
        boolean onPicture = seeThrough();
        search.setTextColor(onPicture ? Color.WHITE : theme.text);
        search.setHintTextColor(onPicture ? 0xCCFFFFFF : theme.dim);
        draw();
        redrawGlass();
    }

    /** Kotak di atas wallpaper cukup tembus sehingga isinya perlu berwarna putih. */
    private boolean seeThrough() {
        // Kotak tema terang tetap pucat sampai hampir bening, jadi tulisannya tetap gelap.
        return wallpaper && Wallpaper.clear(activity) >= (theme.light ? 80 : 40);
    }

    private void redrawGlass() {
        for (View view : glass) view.invalidate();
    }

    private void legible(TextView label) {
        label.setTextColor(wallpaper ? Color.WHITE : theme.text);
        label.setShadowLayer(wallpaper ? dp(3) : 0, 0, wallpaper ? dp(1) : 0, 0xB0000000);
    }

    void refreshEngine() {
        Engine engine = host.engine();
        icons.into(engineIcon, engine.home, engine.label);
        search.setHint(activity.getString(R.string.search_hint, engine.label));
    }

    /** Disusun ulang saat layar diputar. */
    void draw() {
        grid.removeAllViews();
        glass.clear();
        glass.add(box);
        int fit = Math.max(3, (getResources().getDisplayMetrics().widthPixels - dp(32)) / dp(72));
        grid.setColumnCount(Math.min(Math.min(8, fit), shortcuts.size() + 1));
        for (Shortcut shortcut : shortcuts) grid.addView(tile(shortcut));
        grid.addView(tile(null));
    }

    /** Ubin pintasan. Nilai null berarti tombol tambah. */
    private View tile(Shortcut shortcut) {
        LinearLayout tile = new LinearLayout(activity);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setGravity(Gravity.CENTER_HORIZONTAL);
        tile.setPadding(dp(3), dp(4), dp(3), dp(4));
        tile.setClickable(true);

        ImageView icon = new ImageView(activity);
        icon.setBackground(new Glass(icon, backdrop, theme, 8, 0));
        glass.add(icon);
        icon.setPadding(dp(13), dp(13), dp(13), dp(13));
        icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
        if (shortcut == null) {
            icon.setImageResource(R.drawable.ic_plus);
            icon.setColorFilter(seeThrough() ? Color.WHITE : theme.text);
        } else icons.into(icon, shortcut.url, shortcut.name);
        tile.addView(icon, new LinearLayout.LayoutParams(dp(52), dp(52)));

        TextView name = new TextView(activity);
        name.setText(shortcut == null ? activity.getString(R.string.add) : shortcut.name);
        legible(name);
        name.setTextSize(11.5f);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        name.setGravity(Gravity.CENTER);
        name.setPadding(0, dp(6), 0, 0);
        tile.addView(name, new LinearLayout.LayoutParams(dp(66),
                ViewGroup.LayoutParams.WRAP_CONTENT));

        tile.setOnHoverListener((v, event) -> {
            v.setAlpha(event.getActionMasked() == MotionEvent.ACTION_HOVER_EXIT ? 1f : 0.75f);
            return false;
        });
        if (shortcut == null) {
            tile.setOnClickListener(v -> edit(null, "", ""));
            return tile;
        }
        tile.setOnClickListener(v -> host.open(shortcut.url));
        tile.setOnLongClickListener(v -> menu(v, shortcut));
        tile.setOnContextClickListener(v -> menu(v, shortcut));
        makeDraggable(tile, shortcut);
        return tile;
    }

    /** Seret pintasan ke pintasan lain untuk mengubah urutan. */
    private void makeDraggable(View tile, Shortcut shortcut) {
        float[] start = new float[2];
        int slop = ViewConfiguration.get(activity).getScaledTouchSlop();
        tile.setOnTouchListener((v, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                start[0] = event.getX();
                start[1] = event.getY();
            } else if (event.getActionMasked() == MotionEvent.ACTION_MOVE
                    && Math.hypot(event.getX() - start[0], event.getY() - start[1]) > slop) {
                v.cancelLongPress();
                v.setPressed(false);
                v.startDragAndDrop(ClipData.newPlainText("", ""),
                        new View.DragShadowBuilder(v), shortcut, 0);
                return true;
            }
            return false;
        });
        tile.setOnDragListener((v, event) -> {
            if (event.getAction() == DragEvent.ACTION_DROP) {
                Object dragged = event.getLocalState();
                int to = shortcuts.indexOf(shortcut);
                if (dragged != shortcut && shortcuts.remove(dragged)) {
                    shortcuts.add(to, (Shortcut) dragged);
                    save();
                    post(this::draw);
                }
            }
            return true;
        });
    }

    private boolean menu(View anchor, Shortcut shortcut) {
        PopupMenu menu = new PopupMenu(activity, anchor);
        int[] items = {R.string.open_new, R.string.edit, R.string.delete, R.string.move_left,
                R.string.move_right};
        for (int i = 0; i < items.length; i++) menu.getMenu().add(0, i, i, items[i]);
        menu.setOnMenuItemClickListener(item -> {
            int at = shortcuts.indexOf(shortcut);
            switch (item.getItemId()) {
                case 0: host.openInNewTab(shortcut.url); return true;
                case 1: edit(shortcut, shortcut.name, shortcut.url); return true;
                case 2: shortcuts.remove(shortcut); break;
                default:
                    int to = at + (item.getItemId() == 3 ? -1 : 1);
                    if (to < 0 || to >= shortcuts.size()) return true;
                    shortcuts.remove(at);
                    shortcuts.add(to, shortcut);
            }
            save();
            draw();
            return true;
        });
        menu.show();
        return true;
    }

    /** Dialog tambah (shortcut null) atau ubah pintasan. */
    void edit(Shortcut shortcut, String currentName, String currentUrl) {
        LinearLayout form = new LinearLayout(activity);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(20), dp(8), dp(20), 0);
        EditText name = field(activity.getString(R.string.shortcut_name), currentName, InputType.TYPE_CLASS_TEXT);
        EditText url = field(activity.getString(R.string.shortcut_url), currentUrl,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        form.addView(name);
        form.addView(url);
        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle(shortcut == null ? R.string.shortcut_add : R.string.shortcut_edit)
                .setView(form)
                .setPositiveButton(R.string.save, (d, w) -> {
                    String address = url.getText().toString().trim();
                    if (!address.contains("://")) address = "https://" + address;
                    Uri uri = Uri.parse(address);
                    if (uri.getHost() == null || uri.getHost().isEmpty()
                            || !uri.getScheme().matches("(?i)https?")) {
                        Toast.makeText(activity, R.string.invalid_address, Toast.LENGTH_SHORT).show();
                        return;
                    }
                    String label = name.getText().toString().trim();
                    if (label.isEmpty()) label = uri.getHost().replaceFirst("^www\\.", "");
                    if (shortcut == null) {
                        shortcuts.add(new Shortcut(label, address));
                    } else {
                        shortcut.name = label;
                        shortcut.url = address;
                    }
                    save();
                    draw();
                })
                .setNegativeButton(R.string.cancel, null)
                .create();
        MainActivity.keyboardFlag(dialog.getWindow(), getResources().getConfiguration());
        dialog.show();
        Ui.style(dialog);
    }

    void add(String name, String url) {
        edit(null, name, url);
    }

    private EditText field(String hint, String value, int type) {
        EditText field = new EditText(activity);
        field.setHint(hint);
        field.setText(value);
        field.setSingleLine(true);
        field.setInputType(type);
        field.setImeOptions(EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        return field;
    }

    private void load() {
        String saved = store.getString("shortcuts", null);
        if (saved != null) {
            try {
                JSONArray array = new JSONArray(saved);
                for (int i = 0; i < array.length(); i++) {
                    JSONObject o = array.getJSONObject(i);
                    shortcuts.add(new Shortcut(o.getString("name"), o.getString("url")));
                }
                return;
            } catch (JSONException e) {
                shortcuts.clear();
            }
        }
        String[][] defaults = {
                {"YouTube", "https://www.youtube.com/"}, {"Google", "https://www.google.com/"},
                {"Gmail", "https://mail.google.com/"}, {"GitHub", "https://github.com/"},
                {"TikTok", "https://www.tiktok.com/"},
                {"Wikipedia", "https://id.wikipedia.org/"},
                {"Reddit", "https://www.reddit.com/"}};
        for (String[] d : defaults) shortcuts.add(new Shortcut(d[0], d[1]));
    }

    private void save() {
        JSONArray array = new JSONArray();
        try {
            for (Shortcut s : shortcuts) {
                array.put(new JSONObject().put("name", s.name).put("url", s.url));
            }
        } catch (JSONException e) {
            return;
        }
        store.edit().putString("shortcuts", array.toString()).apply();
    }

    private static LinearLayout.LayoutParams wrap(int top) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        p.topMargin = top * 2;
        return p;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
