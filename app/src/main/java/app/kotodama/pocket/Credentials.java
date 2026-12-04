package app.kotodama.pocket;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

final class Credentials {
  private static final String ALIAS = "pocket.groq";
  private final SharedPreferences prefs;

  Credentials(Context context) {
    prefs = context.getSharedPreferences("provider", 0);
  }

  boolean configured() {
    return prefs.contains("ciphertext");
  }

  private SecretKey key(boolean create) throws Exception {
    KeyStore store = KeyStore.getInstance("AndroidKeyStore");
    store.load(null);
    if (store.containsAlias(ALIAS)) return (SecretKey) store.getKey(ALIAS, null);
    if (!create) throw new IllegalStateException("Save your key again.");
    KeyGenerator generator = KeyGenerator.getInstance("AES", "AndroidKeyStore");
    generator.init(
        new KeyGenParameterSpec.Builder(
                ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .build());
    return generator.generateKey();
  }

  void save(String token) throws Exception {
    Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
    cipher.init(Cipher.ENCRYPT_MODE, key(true));
    byte[] bytes = cipher.doFinal(token.getBytes(StandardCharsets.UTF_8));
    prefs
        .edit()
        .putString("iv", Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP))
        .putString("ciphertext", Base64.encodeToString(bytes, Base64.NO_WRAP))
        .apply();
  }

  String read() throws Exception {
    Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
    cipher.init(
        Cipher.DECRYPT_MODE,
        key(false),
        new GCMParameterSpec(128, Base64.decode(prefs.getString("iv", ""), 0)));
    return new String(
        cipher.doFinal(Base64.decode(prefs.getString("ciphertext", ""), 0)),
        StandardCharsets.UTF_8);
  }

  boolean clear() {
    return prefs.edit().clear().commit();
  }
}
