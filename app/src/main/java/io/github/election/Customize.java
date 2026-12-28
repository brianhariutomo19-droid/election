package io.github.election;

import android.app.AlertDialog;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

/** Panel tema dan wallpaper. */
class Customize {
    interface Host {
        void chooseTheme(int index);
        /** Wallpaper atau tingkat gelapnya berubah. */
        void wallpaperChanged();
        void pickPhoto();
    }

    private final Ui ui;
    private final Host host;
    private final LinearLayout content;
    private AlertDialog dialog;

    Customize(Ui ui, Host host) {
        this.ui = ui;
        this.host = host;
        content = new LinearLayout(ui.activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(ui.dp(16), ui.dp(4), ui.dp(16), 0);
    }

    void show() {
        ScrollView scroll = new ScrollView(ui.activity);
        scroll.addView(content);
        draw();
        dialog = ui.show(new AlertDialog.Builder(ui.activity).setTitle(R.string.customize)
                .setView(scroll).setPositiveButton(R.string.close, null));
    }

    boolean showing() {
        return dialog != null && dialog.isShowing();
    }

    void draw() {
        content.removeAllViews();
        heading(R.string.theme);
        LinearLayout themes = row();
        for (int i = 0; i < Theme.KEYS.length; i++) {
            int index = i;
            Theme theme = Theme.of(ui.activity, i);
            // Contoh kecil: deretan tab di atas, halaman di bawah.
            LinearLayout sample = new LinearLayout(ui.activity);
            sample.setOrientation(LinearLayout.VERTICAL);
            for (int color : new int[] {theme.strip, theme.toolbar, theme.page}) {
                View stripe = new View(ui.activity);
                stripe.setBackgroundColor(color);
                sample.addView(stripe, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, 0, color == theme.page ? 2 : 1));
            }
            themes.addView(choice(sample, ui.text(Theme.NAMES[i]), i == Theme.index(ui.activity),
                    () -> host.chooseTheme(index)), weight());
        }

        heading(R.string.wallpaper);
        String selected = Wallpaper.selected(ui.activity);
        LinearLayout papers = row();
        View none = new View(ui.activity);
        none.setBackgroundColor(ui.theme.page);
        papers.addView(choice(none, ui.text(R.string.wallpaper_none), selected.isEmpty(),
                () -> select(Wallpaper.NONE)), weight());
        for (int i = 0; i < Wallpaper.KEYS.length; i++) {
            String key = Wallpaper.KEYS[i];
            View sample = new View(ui.activity);
            sample.setBackground(Wallpaper.gradient(i));
            papers.addView(choice(sample, ui.text(Wallpaper.NAMES[i]), key.equals(selected),
                    () -> select(key)), weight());
        }
        Bitmap photo = Wallpaper.photo(ui.activity, 8);
        if (photo != null) {
            ImageView sample = new ImageView(ui.activity);
            sample.setScaleType(ImageView.ScaleType.CENTER_CROP);
            sample.setImageDrawable(new BitmapDrawable(ui.activity.getResources(), photo));
            papers.addView(choice(sample, ui.text(R.string.wallpaper_photo),
                    Wallpaper.CUSTOM.equals(selected), () -> select(Wallpaper.CUSTOM)), weight());
        }
        ImageView add = new ImageView(ui.activity);
        add.setScaleType(ImageView.ScaleType.CENTER);
        add.setImageResource(R.drawable.ic_plus);
        add.setColorFilter(ui.theme.text);
        add.setBackgroundColor(ui.theme.field);
        papers.addView(choice(add, ui.text(R.string.wallpaper_pick), false, host::pickPhoto),
                weight());

        if (selected.isEmpty()) return;
        heading(R.string.wallpaper_dim);
        SeekBar dim = new SeekBar(ui.activity);
        dim.setMax(80);
        dim.setProgress(Wallpaper.dim(ui.activity));
        dim.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                // Geser dengan mouse, sentuhan, atau panah keyboard.
                if (!fromUser) return;
                Wallpaper.setDim(ui.activity, value);
                host.wallpaperChanged();
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
            }
        });
        content.addView(dim);
    }

    private void select(String key) {
        Wallpaper.select(ui.activity, key);
        host.wallpaperChanged();
        draw();
    }

    private void heading(int name) {
        TextView title = new TextView(ui.activity);
        title.setText(name);
        title.setTextSize(12);
        title.setTextColor(ui.theme.dim);
        title.setPadding(ui.dp(3), ui.dp(8), 0, ui.dp(4));
        content.addView(title);
    }

    private LinearLayout row() {
        LinearLayout row = new LinearLayout(ui.activity);
        content.addView(row);
        return row;
    }

    private LinearLayout.LayoutParams weight() {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
    }

    private View choice(View sample, String name, boolean checked, Runnable action) {
        LinearLayout item = new LinearLayout(ui.activity);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setPadding(ui.dp(3), ui.dp(3), ui.dp(3), ui.dp(3));
        item.setBackground(ui.hover(Color.TRANSPARENT, 6));
        item.setClickable(true);
        item.setFocusable(true);
        item.setContentDescription(name);
        item.setTooltipText(name);
        item.setOnClickListener(v -> action.run());

        FrameLayout frame = new FrameLayout(ui.activity);
        frame.setPadding(ui.dp(2), ui.dp(2), ui.dp(2), ui.dp(2));
        frame.addView(sample);
        GradientDrawable border = ui.rounded(Color.TRANSPARENT, 4);
        border.setStroke(ui.dp(2), checked ? ui.theme.accent : Color.TRANSPARENT);
        frame.setForeground(border);
        item.addView(frame, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(40)));

        TextView label = new TextView(ui.activity);
        label.setText(name);
        label.setTextSize(10);
        label.setTextColor(checked ? ui.theme.accent : ui.theme.text);
        label.setSingleLine(true);
        label.setEllipsize(TextUtils.TruncateAt.END);
        label.setGravity(Gravity.CENTER);
        item.addView(label);
        return item;
    }
}
