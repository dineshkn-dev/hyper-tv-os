package dev.hyper.launcher.livetv;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import org.json.JSONException;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Collections;

import dev.hyper.launcher.Prefs;

/** Connects ChannelStore to the bundled asset and the launcher preferences. */
public final class ChannelLoader {

    private ChannelLoader() {}

    /** Reads a file, so call it once and keep the result. An unreadable list is empty. */
    public static ChannelStore load(Context c) {
        SharedPreferences prefs = Prefs.of(c);
        ChannelStore.KeyValue saved = new ChannelStore.KeyValue() {
            @Override public String get(String key) {
                return prefs.getString(key, null);
            }

            @Override public void put(String key, String value) {
                prefs.edit().putString(key, value).apply();
            }
        };
        try (InputStream in = c.getAssets().open("channels.json")) {
            // InputStream.readAllBytes needs API 33, above minSdk.
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            byte[] buffer = new byte[16384];
            for (int n; (n = in.read(buffer)) != -1; ) bytes.write(buffer, 0, n);
            return ChannelStore.parse(
                    new String(bytes.toByteArray(), StandardCharsets.UTF_8), saved);
        } catch (IOException | JSONException e) {
            Log.e("LiveTv", "Cannot read the channel list", e);
            return new ChannelStore(Collections.emptyList(), saved);
        }
    }
}
