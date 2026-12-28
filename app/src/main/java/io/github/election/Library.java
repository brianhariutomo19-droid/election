package io.github.election;

import android.app.AlertDialog;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

/** Jendela daftar dengan kolom cari: bookmark, riwayat, unduhan, kata sandi. */
class Library {
    static class Row {
        final String title;
        final String detail;
        final Runnable open;
        final Runnable delete;

        Row(String title, String detail, Runnable open, Runnable delete) {
            this.title = title;
            this.detail = detail;
            this.open = open;
            this.delete = delete;
        }
    }

    interface Source {
        List<Row> rows();
    }

    static void show(Ui ui, int title, Source source, Runnable clearAll) {
        LinearLayout content = new LinearLayout(ui.activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(ui.dp(16), ui.dp(4), ui.dp(16), 0);
        // Daftar mengisi seluruh sisa tinggi panel.
        content.setMinimumHeight(10000);
        EditText search = new EditText(ui.activity);
        search.setHint(R.string.search);
        search.setSingleLine(true);
        content.addView(search);
        ScrollView scroll = new ScrollView(ui.activity);
        LinearLayout list = new LinearLayout(ui.activity);
        list.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(list);
        content.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        AlertDialog.Builder builder = new AlertDialog.Builder(ui.activity).setTitle(title)
                .setView(content).setPositiveButton(R.string.close, null);
        if (clearAll != null) {
            builder.setNeutralButton(R.string.clear_all,
                    (d, w) -> ui.confirm(ui.text(R.string.confirm_clear), clearAll));
        }
        AlertDialog dialog = ui.showWide(builder);
        Runnable[] fill = new Runnable[1];
        fill[0] = () -> {
            list.removeAllViews();
            String query = search.getText().toString().toLowerCase();
            int shown = 0;
            for (Row row : source.rows()) {
                if (!(row.title + " " + row.detail).toLowerCase().contains(query)) continue;
                if (++shown > 200) break;
                list.addView(view(ui, row, dialog, fill[0]));
            }
            if (shown == 0) {
                TextView empty = new TextView(ui.activity);
                empty.setText(R.string.empty);
                empty.setGravity(Gravity.CENTER);
                empty.setPadding(0, ui.dp(32), 0, 0);
                list.addView(empty);
            }
        };
        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
                fill[0].run();
            }

            @Override
            public void afterTextChanged(Editable e) {
            }
        });
        fill[0].run();
    }

    private static View view(Ui ui, Row row, AlertDialog dialog, Runnable refill) {
        LinearLayout line = new LinearLayout(ui.activity);
        line.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout texts = new LinearLayout(ui.activity);
        texts.setOrientation(LinearLayout.VERTICAL);
        texts.setPadding(ui.dp(6), ui.dp(6), ui.dp(6), ui.dp(6));
        texts.setBackground(ui.hover(0, 4));
        texts.setClickable(true);
        texts.setOnClickListener(v -> {
            if (row.open == null) return;
            dialog.dismiss();
            row.open.run();
        });
        for (String value : new String[] {row.title, row.detail}) {
            TextView t = new TextView(ui.activity);
            t.setText(value);
            t.setSingleLine(true);
            t.setTextSize(value == row.title ? 14 : 11);
            t.setTextColor(value == row.title ? ui.theme.text : ui.theme.dim);
            texts.addView(t);
        }
        line.addView(texts, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        if (row.delete != null) {
            ImageButton remove = ui.button(R.drawable.ic_close, R.string.delete, v -> {
                row.delete.run();
                refill.run();
            });
            line.addView(remove, new LinearLayout.LayoutParams(ui.dp(32), ui.dp(32)));
        }
        return line;
    }
}
