package dev.hyper.launcher;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Loads the iptv-org public channel catalog: category + language M3U playlists
 * merged into a single numbered channel list. Results are cached on disk for
 * {@link #CACHE_TTL_MS}; stale cache is served when the network is unavailable.
 */
final class IptvRepository {

    interface Callback {
        void onChannels(List<IptvChannel> channels);
        void onError(String message);
    }

    private static final String CAT_URL =
            "https://iptv-org.github.io/iptv/index.category.m3u";
    private static final String LANG_URL =
            "https://iptv-org.github.io/iptv/index.language.m3u";

    /** Extra curated playlists (mostly Indian channels) tagged with a
     *  forced broadcast language so they survive the language filter. */
    private static final String[][] EXTRA_SOURCES = {
            // Tamil
            {"https://raw.githubusercontent.com/ktpm489/IPTV-2/master/India/Tamil.m3u8", "Tamil"},
            {"https://raw.githubusercontent.com/gplkavin/tamiliptv/main/tamil.m3u", "Tamil"},
            {"https://raw.githubusercontent.com/AsianPingu/Tamil-IPTV/master/m3u%20playlist", "Tamil"},
            // Telugu
            {"https://gist.githubusercontent.com/ibrahimpasha/60851f0d46dbb4556ec71883987686a1/raw", "Telugu"},
            {"https://gist.githubusercontent.com/ibrahimpasha/b2a1a87bb1f18bb78abe70f0b6881d16/raw", "Telugu"},
    };
    private static final long CACHE_TTL_MS = 24L * 60 * 60 * 1000;
    private static final int CACHE_VERSION = 2; // bump when sources/schema change
    private static final int MAX_CHANNELS = 10000;

    private static final ExecutorService IO = Executors.newFixedThreadPool(3);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final Pattern ATTR =
            Pattern.compile("([\\w-]+)=\"([^\"]*)\"");

    private static List<IptvChannel> memory;
    private static long memoryAt;

    private IptvRepository() {}

    static synchronized void load(Context ctx, Callback cb) {
        if (memory != null && System.currentTimeMillis() - memoryAt < CACHE_TTL_MS) {
            deliver(cb, memory);
            return;
        }
        IO.execute(() -> {
            List<IptvChannel> cached = readCache(ctx);
            boolean fresh = cached != null
                    && System.currentTimeMillis() - cacheStamp(ctx) < CACHE_TTL_MS;
            if (fresh) {
                publish(cached);
                deliver(cb, cached);
                return;
            }
            try {
                List<IptvChannel> channels = fetchAll();
                if (channels.isEmpty()) throw new Exception("empty playlist");
                writeCache(ctx, channels);
                publish(channels);
                deliver(cb, channels);
            } catch (Exception e) {
                if (cached != null && !cached.isEmpty()) {
                    publish(cached);
                    deliver(cb, cached);
                } else {
                    deliverError(cb, "Couldn't load channels. Check connection.");
                }
            }
        });
    }

    /** Forces a network refresh, ignoring all caches. */
    static void refresh(Context ctx, Callback cb) {
        IO.execute(() -> {
            try {
                List<IptvChannel> channels = fetchAll();
                if (channels.isEmpty()) throw new Exception("empty playlist");
                writeCache(ctx, channels);
                publish(channels);
                deliver(cb, channels);
            } catch (Exception e) {
                deliverError(cb, "Refresh failed: " + e.getMessage());
            }
        });
    }

    static synchronized List<IptvChannel> peek() { return memory; }

    private static void publish(List<IptvChannel> channels) {
        memory = channels;
        memoryAt = System.currentTimeMillis();
    }

    // ---------- fetch / merge ----------

    private static List<IptvChannel> fetchAll() throws Exception {
        // Fetch all playlists in parallel, then merge by tvgId|url.
        java.util.concurrent.Future<Map<String, IptvChannel>> fCat =
                IO.submit(() -> parse(fetchText(CAT_URL), 0, null));
        java.util.concurrent.Future<Map<String, IptvChannel>> fLang =
                IO.submit(() -> parse(fetchText(LANG_URL), 1, null));
        java.util.List<java.util.concurrent.Future<Map<String, IptvChannel>>> fExtra =
                new java.util.ArrayList<>();
        for (String[] src : EXTRA_SOURCES) {
            final String url = src[0], lang = src[1];
            fExtra.add(IO.submit(() -> parse(fetchText(url), 2, lang)));
        }

        Map<String, IptvChannel> merged = fCat.get();
        List<Map<String, IptvChannel>> parts = new ArrayList<>();
        parts.add(fLang.get());
        for (java.util.concurrent.Future<Map<String, IptvChannel>> f : fExtra) {
            try { parts.add(f.get()); } catch (Exception ignored) {}
        }
        for (Map<String, IptvChannel> part : parts) {
            for (Map.Entry<String, IptvChannel> e : part.entrySet()) {
                IptvChannel into = merged.get(e.getKey());
                if (into == null) {
                    merged.put(e.getKey(), e.getValue());
                } else {
                    into.languages.addAll(e.getValue().languages);
                    into.categories.addAll(e.getValue().categories);
                }
            }
        }

        List<IptvChannel> all = new ArrayList<>(merged.values());
        all.sort((a, b) -> a.displayName().compareToIgnoreCase(b.displayName()));
        int n = Math.min(all.size(), MAX_CHANNELS);
        for (int i = 0; i < n; i++) all.get(i).number = i + 1;
        if (all.size() > n) all = new ArrayList<>(all.subList(0, n));
        return all;
    }

    /** kind: 0 → group-title holds categories; 1 → group-title is a language;
     *  2 → extra playlist, forcedLang supplies the language. */
    private static Map<String, IptvChannel> parse(String text, int kind,
                                                  String forcedLang) {
        Map<String, IptvChannel> map = new LinkedHashMap<>();
        if (text == null) return map;
        BufferedReader r = new BufferedReader(new StringReader(text));
        try {
            String line;
            IptvChannel cur = null;
            String pendingUa = null;
            while ((line = r.readLine()) != null) {
                line = line.trim();
                if (line.isEmpty()) continue;
                if (line.startsWith("#EXTVLCOPT:http-user-agent=")) {
                    pendingUa = line.substring("#EXTVLCOPT:http-user-agent=".length()).trim();
                    continue;
                }
                if (line.startsWith("#EXTVLCOPT:")) continue;
                if (line.startsWith("#EXTINF:")) {
                    cur = new IptvChannel();
                    Map<String, String> attrs = attrs(line);
                    cur.tvgId = attrs.getOrDefault("tvg-id", "");
                    cur.logoUrl = attrs.get("tvg-logo");
                    String group = attrs.getOrDefault("group-title", "");
                    String ua = attrs.get("http-user-agent");
                    cur.userAgent = ua != null && !ua.isEmpty() ? ua : pendingUa;
                    int comma = line.indexOf(',');
                    cur.name = comma >= 0 ? line.substring(comma + 1).trim() : "";
                    if (kind == 2) {
                        String lang = forcedLang == null ? "" : forcedLang;
                        for (String c : group.split(";")) {
                            c = c.trim();
                            if (c.isEmpty() || c.equalsIgnoreCase("Undefined")) continue;
                            if (!lang.isEmpty() && c.toLowerCase(java.util.Locale.ROOT)
                                    .startsWith(lang.toLowerCase(java.util.Locale.ROOT)))
                                continue;
                            cur.categories.add(c);
                        }
                        if (!lang.isEmpty()) cur.languages.add(lang);
                    } else if (kind == 0) {
                        for (String c : group.split(";")) {
                            c = c.trim();
                            if (!c.isEmpty() && !c.equalsIgnoreCase("Undefined"))
                                cur.categories.add(c);
                        }
                        if (cur.categories.isEmpty()) cur.categories.add("General");
                    } else {
                        if (!group.isEmpty()) cur.languages.add(group);
                    }
                    pendingUa = null;
                } else if (!line.startsWith("#")) {
                    if (cur != null && (line.startsWith("http://") || line.startsWith("https://"))) {
                        cur.streamUrl = line;
                        String key = key(cur);
                        IptvChannel prev = map.get(key);
                        if (prev == null) {
                            map.put(key, cur);
                        } else {
                            prev.categories.addAll(cur.categories);
                            prev.languages.addAll(cur.languages);
                            if (prev.userAgent == null) prev.userAgent = cur.userAgent;
                            if (prev.logoUrl == null) prev.logoUrl = cur.logoUrl;
                        }
                        cur = null;
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return map;
    }

    private static String key(IptvChannel c) {
        String id = c.tvgId == null || c.tvgId.isEmpty() ? c.name : c.tvgId;
        return id + "|" + c.streamUrl;
    }

    private static Map<String, String> attrs(String extinf) {
        Map<String, String> out = new LinkedHashMap<>();
        Matcher m = ATTR.matcher(extinf);
        while (m.find()) out.put(m.group(1), m.group(2));
        return out;
    }

    private static String fetchText(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(10000);
        c.setReadTimeout(30000);
        c.setInstanceFollowRedirects(true);
        c.setRequestProperty("User-Agent", "hyper-launcher/1.0");
        try (InputStream in = c.getInputStream();
             BufferedReader r = new BufferedReader(
                     new InputStreamReader(in, StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder(1 << 20);
            char[] buf = new char[8192];
            int n;
            while ((n = r.read(buf)) != -1) sb.append(buf, 0, n);
            return sb.toString();
        } finally {
            c.disconnect();
        }
    }

    // ---------- disk cache ----------

    private static File cacheFile(Context ctx) {
        return new File(ctx.getFilesDir(), "iptv_channels.json");
    }

    private static long cacheStamp(Context ctx) {
        File f = cacheFile(ctx);
        try {
            JSONObject o = new JSONObject(readFile(f));
            return o.optLong("fetchedAt");
        } catch (Exception e) {
            return 0;
        }
    }

    private static List<IptvChannel> readCache(Context ctx) {
        try {
            JSONObject o = new JSONObject(readFile(cacheFile(ctx)));
            if (o.optInt("v") != CACHE_VERSION) return null;
            JSONArray arr = o.optJSONArray("channels");
            if (arr == null) return null;
            List<IptvChannel> out = new ArrayList<>(arr.length());
            for (int i = 0; i < arr.length(); i++) {
                JSONObject c = arr.getJSONObject(i);
                IptvChannel ch = new IptvChannel();
                ch.number = c.optInt("n");
                ch.tvgId = c.optString("id", "");
                ch.name = c.optString("name", "");
                ch.logoUrl = c.isNull("logo") ? null : c.optString("logo");
                ch.streamUrl = c.optString("url", "");
                ch.userAgent = c.isNull("ua") ? null : c.optString("ua");
                putAll(ch.categories, c.optJSONArray("cats"));
                putAll(ch.languages, c.optJSONArray("langs"));
                if (!ch.streamUrl.isEmpty()) out.add(ch);
            }
            return out;
        } catch (Exception e) {
            return null;
        }
    }

    private static void putAll(java.util.Set<String> set, JSONArray arr) {
        if (arr == null) return;
        for (int i = 0; i < arr.length(); i++) set.add(arr.optString(i));
    }

    private static void writeCache(Context ctx, List<IptvChannel> channels) {
        try {
            JSONArray arr = new JSONArray();
            for (IptvChannel c : channels) {
                JSONObject o = new JSONObject();
                o.put("n", c.number);
                o.put("id", c.tvgId == null ? "" : c.tvgId);
                o.put("name", c.name == null ? "" : c.name);
                if (c.logoUrl != null) o.put("logo", c.logoUrl); else o.put("logo", JSONObject.NULL);
                o.put("url", c.streamUrl);
                if (c.userAgent != null) o.put("ua", c.userAgent); else o.put("ua", JSONObject.NULL);
                o.put("cats", new JSONArray(new ArrayList<>(c.categories)));
                o.put("langs", new JSONArray(new ArrayList<>(c.languages)));
                arr.put(o);
            }
            JSONObject root = new JSONObject();
            root.put("v", CACHE_VERSION);
            root.put("fetchedAt", System.currentTimeMillis());
            root.put("channels", arr);
            File f = cacheFile(ctx);
            try (FileOutputStream out = new FileOutputStream(f)) {
                out.write(root.toString().getBytes(StandardCharsets.UTF_8));
            }
        } catch (Exception ignored) {
        }
    }

    private static String readFile(File f) throws Exception {
        try (InputStream in = new FileInputStream(f);
             BufferedReader r = new BufferedReader(
                     new InputStreamReader(in, StandardCharsets.UTF_8))) {
            StringBuilder sb = new StringBuilder();
            String line;
            while ((line = r.readLine()) != null) sb.append(line);
            return sb.toString();
        }
    }

    private static void deliver(Callback cb, List<IptvChannel> channels) {
        MAIN.post(() -> cb.onChannels(channels));
    }

    private static void deliverError(Callback cb, String msg) {
        MAIN.post(() -> cb.onError(msg));
    }
}
