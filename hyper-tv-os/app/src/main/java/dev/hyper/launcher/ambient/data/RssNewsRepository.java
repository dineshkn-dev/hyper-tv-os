package dev.hyper.launcher.ambient.data;

import android.content.Context;
import android.content.SharedPreferences;
import android.text.Html;
import android.util.Xml;

import dev.hyper.launcher.ambient.domain.NewsArticle;
import dev.hyper.launcher.ambient.domain.NewsCategory;

import org.json.JSONArray;
import org.json.JSONObject;
import org.xmlpull.v1.XmlPullParser;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.text.ParsePosition;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/** RSS fetch, normalization, category interleave and persistent offline cache. */
public final class RssNewsRepository implements NewsRepository {
    private static final String PREFS = "ambient_news";
    private static final String KEY_STORIES = "stories_json";
    // Feed lineup changed; allow an immediate one-time refresh after upgrade.
    private static final String KEY_ATTEMPT = "last_attempt_sources_v4";
    private static final long REFRESH_MS = 5L * 60L * 1000L;
    private static final long RETRY_MS = 2L * 60L * 1000L;
    private static final int MAX_FEED_BYTES = 900_000;
    private static final int PER_CATEGORY = 10;
    private static final int CONNECT_TIMEOUT_MS = 7_000;
    private static final int READ_TIMEOUT_MS = 9_000;

    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor();
    private static final ExecutorService FEEDS = Executors.newFixedThreadPool(4);
    private static final AtomicBoolean REFRESHING = new AtomicBoolean(false);

    private static final NewsSource[] SOURCES = {
            new NewsSource("BBC News", "https://feeds.bbci.co.uk/news/world/asia/india/rss.xml", NewsCategory.INDIA),
            new NewsSource("The Hindu", "https://www.thehindu.com/news/national/feeder/default.rss", NewsCategory.INDIA),
            new NewsSource("BBC News", "https://feeds.bbci.co.uk/news/rss.xml", NewsCategory.WORLD),
            new NewsSource("BBC News", "https://feeds.bbci.co.uk/news/world/rss.xml", NewsCategory.WORLD),
            new NewsSource("BBC News", "https://feeds.bbci.co.uk/news/world/asia/rss.xml", NewsCategory.WORLD),
            new NewsSource("BBC News", "https://feeds.bbci.co.uk/news/world/middle_east/rss.xml", NewsCategory.WORLD),
            new NewsSource("BBC News", "https://feeds.bbci.co.uk/news/technology/rss.xml", NewsCategory.TECHNOLOGY),
            new NewsSource("The Verge", "https://www.theverge.com/rss/ai-artificial-intelligence/index.xml", NewsCategory.TECHNOLOGY),
            new NewsSource("TechCrunch", "https://techcrunch.com/category/artificial-intelligence/feed/", NewsCategory.TECHNOLOGY),
            new NewsSource("BBC News", "https://feeds.bbci.co.uk/news/business/rss.xml", NewsCategory.BUSINESS),
            new NewsSource("BBC News", "https://feeds.bbci.co.uk/news/science_and_environment/rss.xml", NewsCategory.SCIENCE),
            new NewsSource("BBC News", "https://feeds.bbci.co.uk/news/entertainment_and_arts/rss.xml", NewsCategory.ENTERTAINMENT)
    };

    private final PreviewNewsRepository fallback = new PreviewNewsRepository();

    @Override public List<NewsArticle> getStories(Context context) {
        List<NewsArticle> cached = readCache(context.getApplicationContext());
        return cached.isEmpty() ? fallback.getArticles() : cached;
    }

    @Override public void refreshIfDue(Context context, RefreshCallback callback) {
        Context app = context.getApplicationContext();
        SharedPreferences prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        long now = System.currentTimeMillis();
        long window = readCache(app).isEmpty() ? RETRY_MS : REFRESH_MS;
        if (now - prefs.getLong(KEY_ATTEMPT, 0L) < window
                || !REFRESHING.compareAndSet(false, true)) return;
        prefs.edit().putLong(KEY_ATTEMPT, now).apply();

        WORKER.execute(() -> {
            try {
                List<NewsArticle> old = readCache(app);
                List<Future<List<NewsArticle>>> futures = new ArrayList<>();
                for (NewsSource source : SOURCES)
                    futures.add(FEEDS.submit(() -> fetch(source)));

                Map<NewsCategory, List<NewsArticle>> byCategory = new LinkedHashMap<>();
                for (NewsCategory category : NewsCategory.values())
                    byCategory.put(category, new ArrayList<>());
                boolean anySuccess = false;
                for (int i = 0; i < futures.size(); i++) {
                    try {
                        List<NewsArticle> items = futures.get(i).get(
                                CONNECT_TIMEOUT_MS + READ_TIMEOUT_MS + 2_000L,
                                TimeUnit.MILLISECONDS);
                        byCategory.get(SOURCES[i].category).addAll(items);
                        anySuccess = true;
                    } catch (Exception ignored) {
                        // Keep the previous cached items for an unavailable category.
                    }
                }
                if (anySuccess) {
                    for (NewsArticle article : old) {
                        List<NewsArticle> category = byCategory.get(article.category);
                        if (category != null && category.isEmpty() && hasConfiguredSource(article.category))
                            category.add(article);
                    }
                    List<NewsArticle> merged = interleave(byCategory);
                    if (!merged.isEmpty()) {
                        writeCache(app, merged);
                        android.os.Handler main = new android.os.Handler(
                                android.os.Looper.getMainLooper());
                        if (callback != null) main.post(() -> callback.onStoriesUpdated(merged));
                    }
                }
            } finally {
                REFRESHING.set(false);
            }
        });
    }

    private static boolean hasConfiguredSource(NewsCategory category) {
        for (NewsSource source : SOURCES) if (source.category == category) return true;
        return false;
    }

    private List<NewsArticle> fetch(NewsSource source) throws Exception {
        HttpURLConnection connection = null;
        InputStream stream = null;
        try {
            connection = (HttpURLConnection) new URL(source.feedUrl).openConnection();
            connection.setConnectTimeout(CONNECT_TIMEOUT_MS);
            connection.setReadTimeout(READ_TIMEOUT_MS);
            connection.setInstanceFollowRedirects(true);
            connection.setRequestProperty("User-Agent", "HyperNewsTV/1.0 RSS reader");
            connection.setRequestProperty("Accept", "application/rss+xml, application/xml, text/xml");
            int status = connection.getResponseCode();
            if (status < 200 || status >= 300) throw new java.io.IOException("RSS HTTP " + status);
            int length = connection.getContentLength();
            if (length > MAX_FEED_BYTES) throw new java.io.IOException("RSS response too large");
            stream = connection.getInputStream();
            XmlPullParser parser = Xml.newPullParser();
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true);
            parser.setInput(new LimitedInputStream(stream, MAX_FEED_BYTES), "UTF-8");
            List<NewsArticle> result = new ArrayList<>();
            Item item = null;
            int event = parser.getEventType();
            while (event != XmlPullParser.END_DOCUMENT && result.size() < PER_CATEGORY) {
                String tag = parser.getName();
                if (event == XmlPullParser.START_TAG && ("item".equalsIgnoreCase(tag)
                        || "entry".equalsIgnoreCase(tag))) {
                    item = new Item();
                } else if (item != null && event == XmlPullParser.START_TAG) {
                    if ("thumbnail".equalsIgnoreCase(tag) || "content".equalsIgnoreCase(tag)
                            || "enclosure".equalsIgnoreCase(tag) || "img".equalsIgnoreCase(tag)) {
                        String image = parser.getAttributeValue(null, "url");
                        if (image == null) image = parser.getAttributeValue(null, "src");
                        if (image == null) image = parser.getAttributeValue(null, "href");
                        if (validWebUrl(image) && (item.imageUrl == null
                                || "thumbnail".equalsIgnoreCase(tag)
                                || "img".equalsIgnoreCase(tag))) item.imageUrl = image;
                        else if ("content".equalsIgnoreCase(tag) && item.imageUrl == null) {
                            try { item.imageUrl = imageFromHtml(parser.nextText()); }
                            catch (Exception ignored) { }
                        }
                    } else if ("title".equalsIgnoreCase(tag)) item.title = cleanHtml(parser.nextText());
                    else if ("description".equalsIgnoreCase(tag) || "summary".equalsIgnoreCase(tag))
                        item.summary = cleanHtml(parser.nextText());
                    else if ("link".equalsIgnoreCase(tag)) {
                        String href = parser.getAttributeValue(null, "href");
                        if (validWebUrl(href)) item.link = href;
                        else item.link = safeText(parser.nextText());
                    } else if ("guid".equalsIgnoreCase(tag) || "id".equalsIgnoreCase(tag))
                        item.guid = safeText(parser.nextText());
                    else if ("pubDate".equalsIgnoreCase(tag) || "published".equalsIgnoreCase(tag)
                            || "updated".equalsIgnoreCase(tag)) item.date = safeText(parser.nextText());
                } else if (item != null && event == XmlPullParser.END_TAG
                        && ("item".equalsIgnoreCase(tag) || "entry".equalsIgnoreCase(tag))) {
                    NewsArticle article = toArticle(item, source);
                    if (article != null) result.add(article);
                    item = null;
                }
                event = parser.next();
            }
            return result;
        } finally {
            if (stream != null) try { stream.close(); } catch (Exception ignored) { }
            if (connection != null) connection.disconnect();
        }
    }

    private NewsArticle toArticle(Item item, NewsSource source) {
        if (item.title == null || item.title.trim().isEmpty() || !validWebUrl(item.link)) return null;
        String title = item.title.trim();
        String summary = item.summary == null ? "" : item.summary.trim();
        if (summary.isEmpty()) summary = "Open the BBC News report for the full story.";
        String id = item.guid == null || item.guid.isEmpty() ? item.link : item.guid;
        return new NewsArticle(id, title, source.name, item.link, item.imageUrl,
                formatDate(item.date), source.category, summary,
                whyItMatters(source.category), 0.75, System.currentTimeMillis());
    }

    private static List<NewsArticle> interleave(Map<NewsCategory, List<NewsArticle>> map) {
        List<NewsArticle> result = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        Map<NewsCategory, Integer> offsets = new LinkedHashMap<>();
        for (NewsCategory category : NewsCategory.values()) offsets.put(category, 0);
        NewsCategory[] priority = {NewsCategory.WORLD, NewsCategory.TECHNOLOGY, NewsCategory.INDIA};
        for (int round = 0; round < 18 && result.size() < 70; round++)
            for (NewsCategory category : priority) addNext(map, offsets, category, seen, result, 70);
        for (int round = 0; round < 6 && result.size() < 70; round++)
            addNext(map, offsets, NewsCategory.TECHNOLOGY, seen, result, 70);
        NewsCategory[] remaining = {NewsCategory.BUSINESS, NewsCategory.SCIENCE,
                NewsCategory.ENTERTAINMENT};
        for (int round = 0; round < 4 && result.size() < 70; round++)
            for (NewsCategory category : remaining) addNext(map, offsets, category, seen, result, 70);
        return result;
    }

    private static void addNext(Map<NewsCategory, List<NewsArticle>> map,
                                Map<NewsCategory, Integer> offsets, NewsCategory category,
                                Set<String> seen, List<NewsArticle> result, int limit) {
        List<NewsArticle> articles = map.get(category);
        int offset = offsets.get(category);
        while (articles != null && offset < articles.size() && result.size() < limit) {
            NewsArticle article = articles.get(offset++);
            if (markUnique(article, seen)) {
                result.add(article);
                break;
            }
        }
        offsets.put(category, offset);
    }

    private static boolean markUnique(NewsArticle article, Set<String> seen) {
        String idKey = article.id == null ? "" : article.id.trim().toLowerCase(Locale.US);
        String linkKey = canonicalLink(article.sourceUrl);
        String titleKey = article.title == null ? "" : article.title
                .toLowerCase(Locale.US).replaceAll("[^a-z0-9]+", " ").trim();
        if ((!idKey.isEmpty() && seen.contains("id:" + idKey))
                || (!linkKey.isEmpty() && seen.contains("url:" + linkKey))
                || (!titleKey.isEmpty() && seen.contains("title:" + titleKey))) return false;
        if (!idKey.isEmpty()) seen.add("id:" + idKey);
        if (!linkKey.isEmpty()) seen.add("url:" + linkKey);
        if (!titleKey.isEmpty()) seen.add("title:" + titleKey);
        return true;
    }

    private static String canonicalLink(String value) {
        if (value == null) return "";
        String link = value.trim().toLowerCase(Locale.US).replaceAll("[?#].*$", "");
        while (link.endsWith("/")) link = link.substring(0, link.length() - 1);
        return link.replaceFirst("^https?://www\\.", "https://");
    }

    private static String imageFromHtml(String value) {
        if (value == null) return null;
        Matcher matcher = Pattern.compile("(?i)<img[^>]+(?:src|data-src)=[\"']([^\"']+)")
                .matcher(value);
        if (!matcher.find()) return null;
        String url = matcher.group(1).replace("&#038;", "&").replace("&amp;", "&");
        return validWebUrl(url) ? url : null;
    }

    private static String whyItMatters(NewsCategory category) {
        switch (category) {
            case INDIA: return "This update may shape decisions and daily life across India.";
            case WORLD: return "Developments abroad can have effects that reach beyond borders.";
            case TECHNOLOGY: return "Technology shifts can change how people work, communicate and live.";
            case BUSINESS: return "Business changes can influence jobs, prices and investment.";
            case SCIENCE: return "New evidence can shape what researchers and policy makers do next.";
            case SPORTS: return "The result can shift the contest and its outlook for fans.";
            case ENTERTAINMENT: return "The story reflects changes in culture and the creative industries.";
            default: return "Open the source report for more context.";
        }
    }

    private static String cleanHtml(String value) {
        if (value == null) return "";
        return Html.fromHtml(value, Html.FROM_HTML_MODE_LEGACY).toString()
                .replace('\u00a0', ' ').replaceAll("\\s+", " ").trim();
    }

    private static String safeText(String value) {
        return value == null ? "" : value.trim();
    }

    private static String formatDate(String value) {
        if (value == null || value.isEmpty()) return "Latest";
        String[] formats = {"EEE, dd MMM yyyy HH:mm:ss z", "EEE, d MMM yyyy HH:mm:ss z"};
        Date date = null;
        for (String pattern : formats) {
            SimpleDateFormat input = new SimpleDateFormat(pattern, Locale.US);
            input.setLenient(true);
            date = input.parse(value, new ParsePosition(0));
            if (date != null) break;
        }
        return date == null ? value : new SimpleDateFormat("MMM d  ·  h:mm a",
                Locale.getDefault()).format(date);
    }

    private static boolean validWebUrl(String value) {
        if (value == null) return false;
        String v = value.trim().toLowerCase(Locale.US);
        return v.startsWith("https://") || v.startsWith("http://");
    }

    private static List<NewsArticle> readCache(Context context) {
        String value = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY_STORIES, "");
        if (value.isEmpty()) return Collections.emptyList();
        try {
            JSONArray array = new JSONArray(value);
            List<NewsArticle> result = new ArrayList<>();
            for (int i = 0; i < array.length(); i++) {
                JSONObject o = array.optJSONObject(i);
                if (o == null) continue;
                NewsCategory category;
                try { category = NewsCategory.valueOf(o.optString("category")); }
                catch (Exception ignored) { continue; }
                result.add(new NewsArticle(o.optString("id"), o.optString("title"),
                        o.optString("source"), o.optString("sourceUrl"),
                        emptyToNull(o.optString("imageUrl")), o.optString("publishedAt"),
                        category, o.optString("summary"), o.optString("whyItMatters"),
                        o.optDouble("importanceScore", 0.5), o.optLong("processedAt")));
            }
            return result;
        } catch (Exception ignored) { return Collections.emptyList(); }
    }

    private static void writeCache(Context context, List<NewsArticle> stories) {
        JSONArray array = new JSONArray();
        for (NewsArticle a : stories) {
            JSONObject o = new JSONObject();
            try {
                o.put("id", a.id);
                o.put("title", a.title);
                o.put("source", a.source);
                o.put("sourceUrl", a.sourceUrl);
                o.put("imageUrl", a.imageUrl);
                o.put("publishedAt", a.publishedAt);
                o.put("category", a.category.name());
                o.put("summary", a.summary);
                o.put("whyItMatters", a.whyItMatters);
                o.put("importanceScore", a.importanceScore);
                o.put("processedAt", a.processedAt);
                array.put(o);
            } catch (Exception ignored) { }
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY_STORIES, array.toString()).apply();
    }

    private static String emptyToNull(String value) {
        return value == null || value.isEmpty() || "null".equals(value) ? null : value;
    }

    private static final class Item {
        String title, summary, link, guid, date, imageUrl;
    }

    /** Enforces a hard byte limit even for chunked responses without Content-Length. */
    private static final class LimitedInputStream extends java.io.FilterInputStream {
        private final int limit;
        private int read;
        LimitedInputStream(InputStream in, int limit) { super(in); this.limit = limit; }
        @Override public int read() throws java.io.IOException {
            int b = super.read();
            if (b >= 0 && ++read > limit) throw new java.io.IOException("RSS response too large");
            return b;
        }
        @Override public int read(byte[] b, int off, int len) throws java.io.IOException {
            if (len > limit - read) len = limit - read + 1;
            int n = super.read(b, off, len);
            if (n > 0) read += n;
            if (read > limit) throw new java.io.IOException("RSS response too large");
            return n;
        }
    }
}
