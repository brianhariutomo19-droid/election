package io.github.election;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.Intent;
import android.net.Uri;
import android.widget.EditText;

import org.mozilla.geckoview.AllowOrDeny;
import org.mozilla.geckoview.Autocomplete;
import org.mozilla.geckoview.GeckoResult;
import org.mozilla.geckoview.GeckoSession;
import org.mozilla.geckoview.GeckoSession.PromptDelegate;

import java.util.ArrayList;
import java.util.List;

/** Dialog yang diminta situs: peringatan, pilihan menu, dan unggah file. */
class Prompts implements PromptDelegate {
    static final int PICK_FILE = 1;

    private final Activity activity;
    private FilePrompt filePrompt;
    private GeckoResult<PromptResponse> fileResult;

    Prompts(Activity activity) {
        this.activity = activity;
    }

    private void show(AlertDialog.Builder builder) {
        AlertDialog dialog = builder.create();
        MainActivity.keyboardFlag(dialog.getWindow(), activity.getResources().getConfiguration());
        dialog.show();
        Ui.style(dialog);
    }

    /** Setiap permintaan harus dijawab tepat satu kali, termasuk saat dialog ditutup. */
    private AlertDialog.Builder dialog(BasePrompt prompt, GeckoResult<PromptResponse> result,
            String title, String message) {
        return new AlertDialog.Builder(activity).setTitle(title).setMessage(message)
                .setOnDismissListener(d -> {
                    if (!prompt.isComplete()) result.complete(prompt.dismiss());
                });
    }

    @Override
    public GeckoResult<PromptResponse> onAlertPrompt(GeckoSession s, AlertPrompt p) {
        GeckoResult<PromptResponse> r = new GeckoResult<>();
        show(dialog(p, r, p.title, p.message).setPositiveButton(R.string.ok, null));
        return r;
    }

    @Override
    public GeckoResult<PromptResponse> onButtonPrompt(GeckoSession s, ButtonPrompt p) {
        GeckoResult<PromptResponse> r = new GeckoResult<>();
        show(dialog(p, r, p.title, p.message)
                .setPositiveButton(R.string.ok,
                        (d, w) -> r.complete(p.confirm(ButtonPrompt.Type.POSITIVE)))
                .setNegativeButton(R.string.cancel,
                        (d, w) -> r.complete(p.confirm(ButtonPrompt.Type.NEGATIVE))));
        return r;
    }

    @Override
    public GeckoResult<PromptResponse> onTextPrompt(GeckoSession s, TextPrompt p) {
        GeckoResult<PromptResponse> r = new GeckoResult<>();
        EditText input = new EditText(activity);
        input.setText(p.defaultValue);
        show(dialog(p, r, p.title, p.message).setView(input)
                .setPositiveButton(R.string.ok,
                        (d, w) -> r.complete(p.confirm(input.getText().toString())))
                .setNegativeButton(R.string.cancel, null));
        return r;
    }

    @Override
    public GeckoResult<PromptResponse> onChoicePrompt(GeckoSession s, ChoicePrompt p) {
        GeckoResult<PromptResponse> r = new GeckoResult<>();
        List<ChoicePrompt.Choice> list = new ArrayList<>();
        flatten(p.choices, list);
        CharSequence[] labels = new CharSequence[list.size()];
        boolean[] checked = new boolean[list.size()];
        for (int i = 0; i < labels.length; i++) {
            labels[i] = list.get(i).label;
            checked[i] = list.get(i).selected;
        }
        // Android tidak menampilkan daftar bila dialog punya pesan.
        AlertDialog.Builder b = dialog(p, r, p.title, null);
        if (p.type == ChoicePrompt.Type.MULTIPLE) {
            b.setMultiChoiceItems(labels, checked, (d, i, on) -> checked[i] = on)
                    .setPositiveButton(R.string.ok, (d, w) -> {
                        List<ChoicePrompt.Choice> picked = new ArrayList<>();
                        for (int i = 0; i < checked.length; i++) {
                            if (checked[i]) picked.add(list.get(i));
                        }
                        r.complete(p.confirm(picked.toArray(new ChoicePrompt.Choice[0])));
                    });
        } else {
            b.setItems(labels, (d, i) -> r.complete(p.confirm(list.get(i))));
        }
        show(b);
        return r;
    }

    private static void flatten(ChoicePrompt.Choice[] in, List<ChoicePrompt.Choice> out) {
        for (ChoicePrompt.Choice c : in) {
            if (c.items != null) flatten(c.items, out);
            else if (!c.separator && !c.disabled) out.add(c);
        }
    }

    @Override
    public GeckoResult<PromptResponse> onLoginSave(GeckoSession s,
            AutocompleteRequest<Autocomplete.LoginSaveOption> p) {
        boolean offer = activity.getSharedPreferences("settings", Activity.MODE_PRIVATE)
                .getBoolean("offerPasswords", true);
        if (!offer || p.options.length == 0) return GeckoResult.fromValue(p.dismiss());
        GeckoResult<PromptResponse> r = new GeckoResult<>();
        Autocomplete.LoginEntry login = p.options[0].value;
        show(dialog(p, r, activity.getString(R.string.save_password, login.origin), login.username)
                .setPositiveButton(R.string.save, (d, w) -> r.complete(p.confirm(p.options[0])))
                .setNegativeButton(R.string.never, null));
        return r;
    }

    @Override
    public GeckoResult<PromptResponse> onLoginSelect(GeckoSession s,
            AutocompleteRequest<Autocomplete.LoginSelectOption> p) {
        GeckoResult<PromptResponse> r = new GeckoResult<>();
        CharSequence[] names = new CharSequence[p.options.length];
        for (int i = 0; i < names.length; i++) names[i] = p.options[i].value.username;
        show(dialog(p, r, activity.getString(R.string.choose_login), null)
                .setItems(names, (d, i) -> r.complete(p.confirm(p.options[i]))));
        return r;
    }

    @Override
    public GeckoResult<PromptResponse> onPopupPrompt(GeckoSession s, PopupPrompt p) {
        // Jendela login (Google, GitHub, dan lain-lain) sering berupa popup.
        return GeckoResult.fromValue(p.confirm(AllowOrDeny.ALLOW));
    }

    @Override
    public GeckoResult<PromptResponse> onFilePrompt(GeckoSession s, FilePrompt p) {
        if (fileResult != null) return GeckoResult.fromValue(p.dismiss());
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*")
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, p.type == FilePrompt.Type.MULTIPLE);
        filePrompt = p;
        fileResult = new GeckoResult<>();
        activity.startActivityForResult(intent, PICK_FILE);
        return fileResult;
    }

    void onFilePicked(Intent data) {
        if (fileResult == null) return;
        List<Uri> uris = new ArrayList<>();
        if (data != null) {
            ClipData clip = data.getClipData();
            if (clip != null) {
                for (int i = 0; i < clip.getItemCount(); i++) uris.add(clip.getItemAt(i).getUri());
            } else if (data.getData() != null) {
                uris.add(data.getData());
            }
        }
        if (uris.isEmpty()) {
            fileResult.complete(filePrompt.dismiss());
        } else if (filePrompt.type == FilePrompt.Type.MULTIPLE) {
            fileResult.complete(filePrompt.confirm(activity, uris.toArray(new Uri[0])));
        } else {
            fileResult.complete(filePrompt.confirm(activity, uris.get(0)));
        }
        filePrompt = null;
        fileResult = null;
    }
}
