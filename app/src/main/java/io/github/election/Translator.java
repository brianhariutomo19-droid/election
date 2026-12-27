package io.github.election;

import android.app.AlertDialog;
import android.widget.ArrayAdapter;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import org.mozilla.geckoview.GeckoSession;
import org.mozilla.geckoview.TranslationsController;

import java.util.List;
import java.util.Locale;

/** Penerjemah bawaan engine: berjalan di HP, model bahasa diunduh saat pertama dipakai. */
class Translator {
    static void show(Ui ui, GeckoSession session, String detected) {
        TranslationsController.RuntimeTranslation.isTranslationsEngineSupported().accept(ok -> {
            if (ok == null || !ok) {
                toast(ui, R.string.translate_unsupported);
                return;
            }
            TranslationsController.RuntimeTranslation.listSupportedLanguages().accept(
                    support -> {
                        if (support == null || support.fromLanguages == null
                                || support.toLanguages == null) {
                            toast(ui, R.string.load_failed);
                            return;
                        }
                        dialog(ui, session, detected, support.fromLanguages, support.toLanguages);
                    }, error -> toast(ui, R.string.load_failed));
        }, error -> toast(ui, R.string.translate_unsupported));
    }

    private static void dialog(Ui ui, GeckoSession session, String detected,
            List<TranslationsController.Language> from, List<TranslationsController.Language> to) {
        LinearLayout content = new LinearLayout(ui.activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(ui.dp(20), ui.dp(8), ui.dp(20), 0);
        Spinner source = spinner(ui, content, R.string.translate_from, from,
                detected == null ? "en" : detected);
        Spinner target = spinner(ui, content, R.string.translate_to, to,
                Locale.getDefault().getLanguage().equals("in") ? "id"
                        : Locale.getDefault().getLanguage());
        ui.show(new AlertDialog.Builder(ui.activity).setTitle(R.string.translate).setView(content)
                .setPositiveButton(R.string.translate, (d, w) -> {
                    toast(ui, R.string.translating);
                    session.getSessionTranslation().translate(
                            from.get(source.getSelectedItemPosition()).code,
                            to.get(target.getSelectedItemPosition()).code, null)
                            .accept(v -> {
                            }, error -> toast(ui, R.string.translate_failed));
                })
                .setNeutralButton(R.string.show_original,
                        (d, w) -> session.getSessionTranslation().restoreOriginalPage())
                .setNegativeButton(R.string.cancel, null));
    }

    private static Spinner spinner(Ui ui, LinearLayout content, int label,
            List<TranslationsController.Language> languages, String selected) {
        TextView title = new TextView(ui.activity);
        title.setText(label);
        content.addView(title);
        String[] names = new String[languages.size()];
        int index = 0;
        for (int i = 0; i < names.length; i++) {
            TranslationsController.Language language = languages.get(i);
            names[i] = language.localizedDisplayName == null ? language.code
                    : language.localizedDisplayName;
            if (language.code.equals(selected)) index = i;
        }
        Spinner spinner = new Spinner(ui.activity);
        spinner.setAdapter(new ArrayAdapter<>(ui.activity,
                android.R.layout.simple_spinner_dropdown_item, names));
        spinner.setSelection(index);
        content.addView(spinner);
        return spinner;
    }

    private static void toast(Ui ui, int text) {
        Toast.makeText(ui.activity, text, Toast.LENGTH_SHORT).show();
    }
}
