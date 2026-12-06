package dev.hyper.launcher.cameras;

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

/**
 * The recorder's details, kept on this TV only. The password is encrypted with a
 * key that never leaves Android's keystore.
 */
public final class CameraStore {

    private static final String KEY = "hyperCameras";
    /** Whether the camera button is offered at all. Kept with the launcher's settings. */
    public static final String SHOWN = "camerasShown";
    /** Whether the grid asks for the main streams. Off: the grid uses the lighter sub streams. */
    public static final String MAIN_GRID = "camerasMainGrid";

    private CameraStore() {}

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("cameras", Context.MODE_PRIVATE);
    }

    public static boolean configured(Context c) {
        return prefs(c).contains("address");
    }

    static String address(Context c) {
        return prefs(c).getString("address", "");
    }

    static String user(Context c) {
        return prefs(c).getString("user", "");
    }

    static int channels(Context c) {
        return prefs(c).getInt("channels", 4);
    }

    static int style(Context c) {
        return prefs(c).getInt("style", 0);
    }

    static void save(Context c, String address, String user, String password,
                     int channels, int style) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key());
        byte[] sealed = cipher.doFinal(password.getBytes(StandardCharsets.UTF_8));
        // commit, not apply: a TV is often switched off at the wall moments later.
        if (!prefs(c).edit().putString("address", address).putString("user", user)
                .putString("iv", encode(cipher.getIV())).putString("password", encode(sealed))
                .putInt("channels", channels).putInt("style", style).commit()) {
            throw new java.io.IOException("Not written");
        }
    }

    static String password(Context c) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key(),
                new GCMParameterSpec(128, decode(prefs(c).getString("iv", ""))));
        return new String(cipher.doFinal(decode(prefs(c).getString("password", ""))),
                StandardCharsets.UTF_8);
    }

    static void remove(Context c) {
        prefs(c).edit().clear().commit();
    }

    private static SecretKey key() throws Exception {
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
    }

    private static String encode(byte[] b) {
        return Base64.encodeToString(b, Base64.NO_WRAP);
    }

    private static byte[] decode(String s) {
        return Base64.decode(s, Base64.NO_WRAP);
    }
}
