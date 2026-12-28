package io.github.election;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntSupplier;

/** Potongan tampilan yang dipakai bersama. */
class Ui {
    /** Lebar menu dan panel kecil. */
    static final int PANEL = 297;

    final Activity activity;
    final Theme theme;

    Ui(Activity activity, Theme theme) {
        this.activity = activity;
        this.theme = theme;
    }

    int dp(int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }

    String text(int id, Object... args) {
        return activity.getString(id, args);
    }

    GradientDrawable rounded(int color, int radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        return d;
    }

    /** Latar yang menyala saat disorot mouse atau ditekan. */
    StateListDrawable hover(int normal, int radius) {
        int active = theme.light ? 0x1A000000 : 0x22FFFFFF;
        StateListDrawable d = new StateListDrawable();
        d.addState(new int[] {android.R.attr.state_pressed}, rounded(active, radius));
        d.addState(new int[] {android.R.attr.state_hovered}, rounded(active, radius));
        d.addState(new int[0], rounded(normal, radius));
        return d;
    }

    ImageButton button(int icon, int name, View.OnClickListener click) {
        ImageButton b = new ImageButton(activity);
        b.setImageResource(icon);
        b.setColorFilter(theme.text);
        b.setScaleType(ImageView.ScaleType.CENTER);
        b.setPadding(0, 0, 0, 0);
        b.setBackground(hover(Color.TRANSPARENT, 6));
        b.setContentDescription(text(name));
        b.setTooltipText(text(name));
        b.setFocusable(false);
        b.setOnClickListener(click);
        return b;
    }

    /** Tinggi strip tab dan toolbar, serta tinggi layar aplikasi. Diisi oleh layar utama. */
    static IntSupplier panelTop = () -> 0;
    static IntSupplier screenHeight = () -> 0;

    /** Tampilkan dialog tanpa memanggil keyboard layar bila keyboard fisik terpasang. */
    AlertDialog show(AlertDialog.Builder builder) {
        AlertDialog dialog = builder.create();
        MainActivity.keyboardFlag(dialog.getWindow(), activity.getResources().getConfiguration());
        dialog.show();
        style(dialog);
        return dialog;
    }

    /** Panel untuk daftar panjang (riwayat, pengaturan, toko): lebar dan setinggi layar. */
    AlertDialog showWide(AlertDialog.Builder builder) {
        AlertDialog dialog = show(builder);
        Window window = dialog.getWindow();
        DisplayMetrics screen = activity.getResources().getDisplayMetrics();
        int width = Math.min(screen.widthPixels, Math.max(dp(520), screen.widthPixels / 2));
        int height = screenHeight.getAsInt() - panelTop.getAsInt();
        window.setLayout(width, height > dp(200) ? height : ViewGroup.LayoutParams.MATCH_PARENT);
        return dialog;
    }

    /** Panel kecil di kanan bawah toolbar, seperti menu garis tiga. */
    static void style(AlertDialog dialog) {
        Context context = dialog.getContext();
        float density = context.getResources().getDisplayMetrics().density;
        dock(dialog.getWindow(), context, Math.round(PANEL * density));
    }

    static void dock(Window window, Context context, int width) {
        Theme theme = Theme.current(context);
        float density = context.getResources().getDisplayMetrics().density;
        GradientDrawable background = new GradientDrawable();
        background.setColor(theme.card);
        background.setCornerRadius(8 * density);
        background.setStroke(Math.round(density), theme.light ? 0x22000000 : 0x33FFFFFF);
        int side = Math.round(3 * density);
        window.setBackgroundDrawable(new InsetDrawable(background, side, 0, side, side));
        // Tanpa peredupan supaya halaman di kiri tetap terlihat, sama seperti menu.
        window.setDimAmount(0f);
        window.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN);
        window.setGravity(Gravity.TOP | Gravity.END);
        WindowManager.LayoutParams place = window.getAttributes();
        place.x = 0;
        place.y = panelTop.getAsInt();
        window.setAttributes(place);
        window.setLayout(Math.min(width, context.getResources().getDisplayMetrics().widthPixels),
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    void confirm(String message, Runnable yes) {
        show(new AlertDialog.Builder(activity).setMessage(message)
                .setPositiveButton(R.string.ok, (d, w) -> yes.run())
                .setNegativeButton(R.string.cancel, null));
    }

    static class Item {
        final String label;
        final String hint;
        final Runnable action;
        String iconPage;
        boolean checked;
        boolean separator;
        /** Baris khusus, misalnya deretan tombol. */
        View custom;

        Item(String label, String hint, Runnable action) {
            this.label = label;
            this.hint = hint;
            this.action = action;
        }
    }

    static class Menu {
        final List<Item> items = new ArrayList<>();
        /** Tutup menu yang sedang tampil. */
        Runnable dismiss = () -> {
        };

        Item add(String label, Runnable action) {
            return add(label, "", action);
        }

        Item add(String label, String hint, Runnable action) {
            Item item = new Item(label, hint, action);
            items.add(item);
            return item;
        }

        void separator() {
            add("", null).separator = true;
        }

        void custom(View view) {
            add("", null).custom = view;
        }
    }

    /** Menu gaya PC: ikon di kiri, pintasan atau centang di kanan. */
    void popup(View anchor, Menu menu, Icons icons) {
        LinearLayout list = new LinearLayout(activity);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(dp(4), dp(4), dp(4), dp(4));
        ScrollView scroll = new ScrollView(activity);
        scroll.addView(list);
        GradientDrawable background = rounded(theme.card, 8);
        background.setStroke(dp(1), theme.light ? 0x22000000 : 0x33FFFFFF);
        PopupWindow popup = new PopupWindow(scroll, dp(PANEL),
                ViewGroup.LayoutParams.WRAP_CONTENT, true);
        popup.setBackgroundDrawable(background);
        popup.setElevation(dp(8));
        popup.setOutsideTouchable(true);
        menu.dismiss = popup::dismiss;
        for (Item item : menu.items) {
            if (item.separator) {
                View line = new View(activity);
                line.setBackgroundColor(theme.light ? 0x1F000000 : 0x2AFFFFFF);
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(1));
                p.setMargins(dp(8), dp(3), dp(8), dp(3));
                list.addView(line, p);
            } else if (item.custom != null) {
                list.addView(item.custom);
            } else {
                list.addView(row(popup, item, icons));
            }
        }
        list.measure(View.MeasureSpec.makeMeasureSpec(dp(PANEL), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.UNSPECIFIED);
        int limit = activity.getWindow().getDecorView().getHeight() - dp(8);
        popup.setHeight(Math.min(list.getMeasuredHeight(), limit));
        popup.showAsDropDown(anchor);
    }

    private View row(PopupWindow popup, Item item, Icons icons) {
        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(10), 0, dp(10), 0);
        row.setMinimumHeight(dp(26));
        row.setBackground(hover(Color.TRANSPARENT, 4));
        row.setClickable(true);
        row.setFocusable(true);
        row.setOnClickListener(v -> {
            popup.dismiss();
            item.action.run();
        });
        if (item.iconPage != null) {
            ImageView icon = new ImageView(activity);
            icons.into(icon, item.iconPage, item.label);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(16), dp(16));
            p.setMarginEnd(dp(10));
            row.addView(icon, p);
        }
        TextView label = new TextView(activity);
        label.setText(item.label);
        label.setTextSize(12);
        label.setTextColor(theme.text);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        row.addView(label, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView hint = new TextView(activity);
        hint.setText(item.checked ? "\u2713" : item.hint);
        hint.setTextSize(item.checked ? 14 : 10);
        hint.setTextColor(item.checked ? theme.accent : theme.dim);
        row.addView(hint);
        return row;
    }
}
