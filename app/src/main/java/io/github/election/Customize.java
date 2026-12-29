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
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.function.IntConsumer;

/** Panel tema dan wallpaper. */
class Customize {
    interface Host {
        void chooseTheme(int index);
        /** Wallpaper, tingkat gelap, atau tampilan kotak berubah. */
        void wallpaperChanged();
        /** Pilih foto atau video dari galeri. */
        void pickMedia();
        void crop();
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

    void hide() {
        if (dialog != null) dialog.dismiss();
    }

    boolean showing() {
        return dialog != null && dialog.isShowing();
    }

    void draw() {
        content.removeAllViews();
        heading(R.string.theme);
        Grid themes = new Grid(3);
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
            themes.add(choice(sample, ui.text(Theme.NAMES[i]), i == Theme.index(ui.activity),
                    () -> host.chooseTheme(index)));
        }

        heading(R.string.wallpaper);
        String selected = Wallpaper.selected(ui.activity);
        Grid papers = new Grid(4);
        View none = new View(ui.activity);
        none.setBackgroundColor(ui.theme.page);
        papers.add(choice(none, ui.text(R.string.wallpaper_none), selected.isEmpty(),
                () -> select(Wallpaper.NONE)));
        for (int i = 0; i < Wallpaper.KEYS.length; i++) {
            String key = Wallpaper.KEYS[i];
            View sample = new View(ui.activity);
            sample.setBackground(Wallpaper.gradient(i));
            papers.add(choice(sample, ui.text(Wallpaper.NAMES[i]), key.equals(selected),
                    () -> select(key)));
        }
        Bitmap photo = Wallpaper.photo(ui.activity, 8);
        if (photo != null) {
            papers.add(choice(picture(photo), ui.text(R.string.wallpaper_photo),
                    Wallpaper.PHOTO.equals(selected), () -> select(Wallpaper.PHOTO)));
        }
        if (Wallpaper.videoFile(ui.activity).length() > 0) {
            Bitmap frame = Wallpaper.frame(Wallpaper.videoFile(ui.activity), 160);
            if (frame != null) {
                papers.add(choice(picture(frame), ui.text(R.string.wallpaper_video),
                        Wallpaper.VIDEO.equals(selected), () -> select(Wallpaper.VIDEO)));
            }
        }
        ImageView add = new ImageView(ui.activity);
        add.setScaleType(ImageView.ScaleType.CENTER);
        add.setImageResource(R.drawable.ic_plus);
        add.setColorFilter(ui.theme.text);
        add.setBackgroundColor(ui.theme.field);
        papers.add(choice(add, ui.text(R.string.wallpaper_pick), false, host::pickMedia));

        if (selected.equals(Wallpaper.PHOTO) || selected.equals(Wallpaper.VIDEO)) {
            Button crop = new Button(ui.activity);
            crop.setText(R.string.crop);
            crop.setAllCaps(false);
            crop.setTextSize(12);
            crop.setTextColor(ui.theme.text);
            crop.setMinHeight(0);
            crop.setMinimumHeight(0);
            crop.setPadding(0, 0, 0, 0);
            crop.setStateListAnimator(null);
            crop.setBackground(ui.hover(ui.theme.field, 4));
            crop.setOnClickListener(v -> host.crop());
            LinearLayout.LayoutParams size = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(30));
            size.setMargins(ui.dp(3), ui.dp(6), ui.dp(3), 0);
            content.addView(crop, size);
        }
        if (!selected.isEmpty()) {
            slider(R.string.wallpaper_dim, 80, Wallpaper.dim(ui.activity),
                    value -> Wallpaper.setDim(ui.activity, value));
        }
        heading(R.string.tiles);
        slider(R.string.tile_clear, 100, Wallpaper.clear(ui.activity),
                value -> Wallpaper.setClear(ui.activity, value));
        slider(R.string.tile_blur, 100, Wallpaper.blur(ui.activity),
                value -> Wallpaper.setBlur(ui.activity, value));
    }

    private ImageView picture(Bitmap bitmap) {
        ImageView sample = new ImageView(ui.activity);
        sample.setScaleType(ImageView.ScaleType.CENTER_CROP);
        sample.setImageDrawable(new BitmapDrawable(ui.activity.getResources(), bitmap));
        return sample;
    }

    /** Penggeser dengan nama dan persentase; bisa dengan mouse, sentuhan, atau panah keyboard. */
    private void slider(int name, int max, int value, IntConsumer changed) {
        TextView label = new TextView(ui.activity);
        label.setTextSize(12);
        label.setTextColor(ui.theme.text);
        label.setPadding(ui.dp(3), ui.dp(8), 0, 0);
        label.setText(ui.text(name) + "  " + value + "%");
        content.addView(label);
        SeekBar bar = new SeekBar(ui.activity);
        bar.setMax(max);
        bar.setProgress(value);
        bar.setContentDescription(ui.text(name));
        bar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seek, int now, boolean fromUser) {
                if (!fromUser) return;
                label.setText(ui.text(name) + "  " + now + "%");
                changed.accept(now);
                host.wallpaperChanged();
            }

            @Override
            public void onStartTrackingTouch(SeekBar seek) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar seek) {
            }
        });
        content.addView(bar, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(26)));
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

    /** Kotak pilihan yang berbaris beberapa kolom. */
    private class Grid {
        private final int columns;
        private final LinearLayout rows = new LinearLayout(ui.activity);
        private LinearLayout row;
        private int count;

        Grid(int columns) {
            this.columns = columns;
            rows.setOrientation(LinearLayout.VERTICAL);
            content.addView(rows);
        }

        void add(View item) {
            if (count++ % columns == 0) {
                row = new LinearLayout(ui.activity);
                row.setWeightSum(columns);
                rows.addView(row);
            }
            row.addView(item, new LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        }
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
                ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(34)));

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
