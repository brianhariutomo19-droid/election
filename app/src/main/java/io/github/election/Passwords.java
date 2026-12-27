package io.github.election;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.mozilla.geckoview.Autocomplete;
import org.mozilla.geckoview.GeckoResult;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Kata sandi tersimpan, dienkripsi dengan kunci Android Keystore di HP ini. */
class Passwords implements Autocomplete.StorageDelegate {
    private static final String KEY = "election-passwords";

    private final SharedPreferences prefs;
    final List<Autocomplete.LoginEntry> logins = new ArrayList<>();
    /** Jangan menimpa data lama kalau tidak bisa dibuka. */
    private boolean readable = true;

    Passwords(Context context) {
        prefs = context.getSharedPreferences("vault", Context.MODE_PRIVATE);
        String stored = prefs.getString("data", null);
        if (stored == null) return;
        try {
            byte[] all = Base64.decode(stored, Base64.NO_WRAP);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, all, 0, 12));
            byte[] plain = cipher.doFinal(all, 12, all.length - 12);
            JSONArray array = new JSONArray(new String(plain, StandardCharsets.UTF_8));
            for (int i = 0; i < array.length(); i++) {
                JSONObject o = array.getJSONObject(i);
                logins.add(entry(o.getString("guid"), o.getString("origin"),
                        o.isNull("form") ? null : o.optString("form"),
                        o.isNull("realm") ? null : o.optString("realm"),
                        o.getString("user"), o.getString("password")));
            }
        } catch (GeneralSecurityException | JSONException | IllegalArgumentException e) {
            readable = false;
        }
    }

    private static Autocomplete.LoginEntry entry(String guid, String origin, String form,
            String realm, String user, String password) {
        return new Autocomplete.LoginEntry.Builder().guid(guid).origin(origin)
                .formActionOrigin(form).httpRealm(realm).username(user).password(password)
                .build();
    }

    private static SecretKey key() throws GeneralSecurityException {
        try {
            KeyStore store = KeyStore.getInstance("AndroidKeyStore");
            store.load(null);
            if (store.containsAlias(KEY)) return (SecretKey) store.getKey(KEY, null);
            KeyGenerator generator = KeyGenerator.getInstance(
                    KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
            generator.init(new KeyGenParameterSpec.Builder(KEY,
                    KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .build());
            return generator.generateKey();
        } catch (java.io.IOException e) {
            throw new GeneralSecurityException(e);
        }
    }

    private void persist() {
        if (!readable) return;
        try {
            JSONArray array = new JSONArray();
            for (Autocomplete.LoginEntry l : logins) {
                array.put(new JSONObject().put("guid", l.guid).put("origin", l.origin)
                        .put("form", l.formActionOrigin == null ? JSONObject.NULL : l.formActionOrigin)
                        .put("realm", l.httpRealm == null ? JSONObject.NULL : l.httpRealm)
                        .put("user", l.username).put("password", l.password));
            }
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, key());
            byte[] iv = cipher.getIV();
            byte[] sealed = cipher.doFinal(array.toString().getBytes(StandardCharsets.UTF_8));
            byte[] all = new byte[iv.length + sealed.length];
            System.arraycopy(iv, 0, all, 0, iv.length);
            System.arraycopy(sealed, 0, all, iv.length, sealed.length);
            prefs.edit().putString("data", Base64.encodeToString(all, Base64.NO_WRAP)).apply();
        } catch (GeneralSecurityException | JSONException ignored) {
        }
    }

    void remove(Autocomplete.LoginEntry login) {
        logins.remove(login);
        persist();
    }

    @Override
    public GeckoResult<Autocomplete.LoginEntry[]> onLoginFetch(String domain) {
        List<Autocomplete.LoginEntry> found = new ArrayList<>();
        for (Autocomplete.LoginEntry l : logins) {
            String host = android.net.Uri.parse(l.origin).getHost();
            if (host != null && (host.equals(domain) || host.endsWith("." + domain))) found.add(l);
        }
        return GeckoResult.fromValue(found.toArray(new Autocomplete.LoginEntry[0]));
    }

    @Override
    public GeckoResult<Autocomplete.LoginEntry[]> onLoginFetch() {
        return GeckoResult.fromValue(logins.toArray(new Autocomplete.LoginEntry[0]));
    }

    @Override
    public void onLoginSave(Autocomplete.LoginEntry login) {
        for (int i = logins.size() - 1; i >= 0; i--) {
            Autocomplete.LoginEntry old = logins.get(i);
            if (old.origin.equals(login.origin) && old.username.equals(login.username)) {
                logins.remove(i);
            }
        }
        logins.add(entry(login.guid == null ? UUID.randomUUID().toString() : login.guid,
                login.origin, login.formActionOrigin, login.httpRealm,
                login.username, login.password));
        persist();
    }
}
