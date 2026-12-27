package io.github.election;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListPopupWindow;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/** Potongan tampilan yang dipakai bersama. */
class Ui {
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

    /** Tampilkan dialog tanpa memanggil keyboard layar bila keyboard fisik terpasang. */
    AlertDialog show(AlertDialog.Builder builder) {
        AlertDialog dialog = builder.create();
        MainActivity.keyboardFlag(dialog.getWindow(), activity.getResources().getConfiguration());
        dialog.show();
        return dialog;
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

        Item(String label, String hint, Runnable action) {
            this.label = label;
            this.hint = hint;
            this.action = action;
        }
    }

    static class Menu {
        final List<Item> items = new ArrayList<>();

        Item add(String label, Runnable action) {
            return add(label, "", action);
        }

        Item add(String label, String hint, Runnable action) {
            Item item = new Item(label, hint, action);
            items.add(item);
            return item;
        }
    }

    /** Menu gaya PC: ikon di kiri, pintasan atau centang di kanan. */
    void popup(View anchor, Menu menu, Icons icons) {
        ListPopupWindow popup = new ListPopupWindow(activity);
        popup.setAnchorView(anchor);
        popup.setModal(true);
        popup.setWidth(dp(270));
        popup.setBackgroundDrawable(new ColorDrawable(theme.card));
        popup.setAdapter(new BaseAdapter() {
            @Override
            public int getCount() {
                return menu.items.size();
            }

            @Override
            public Object getItem(int position) {
                return menu.items.get(position);
            }

            @Override
            public long getItemId(int position) {
                return position;
            }

            @Override
            public View getView(int position, View reused, ViewGroup parent) {
                Item item = menu.items.get(position);
                LinearLayout row = new LinearLayout(activity);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(dp(14), 0, dp(14), 0);
                row.setMinimumHeight(dp(36));
                if (item.iconPage != null) {
                    ImageView icon = new ImageView(activity);
                    icons.into(icon, item.iconPage, item.label);
                    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(dp(18), dp(18));
                    p.setMarginEnd(dp(10));
                    row.addView(icon, p);
                }
                TextView label = new TextView(activity);
                label.setText(item.label);
                label.setTextSize(13);
                label.setTextColor(theme.text);
                label.setSingleLine(true);
                row.addView(label, new LinearLayout.LayoutParams(0,
                        ViewGroup.LayoutParams.WRAP_CONTENT, 1));
                TextView hint = new TextView(activity);
                hint.setText(item.checked ? "\u2713" : item.hint);
                hint.setTextSize(item.checked ? 15 : 11);
                hint.setTextColor(item.checked ? theme.accent : theme.dim);
                row.addView(hint);
                return row;
            }
        });
        popup.setOnItemClickListener((parent, view, position, id) -> {
            popup.dismiss();
            menu.items.get(position).action.run();
        });
        popup.show();
    }
}
