package dev.hyper.launcher.weather;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

/**
 * Forecast and air quality for the TV's approximate location, cached on disk so
 * screens open instantly and refreshed at most every half hour.
 */
public final class WeatherRepository {

    private static final long TTL_MS = 30 * 60 * 1000L;
    private static boolean loading;
    private static final List<Runnable> waiting = new ArrayList<>();

    private WeatherRepository() {}

    private static SharedPreferences store(Context c) {
        return c.getSharedPreferences("weather", Context.MODE_PRIVATE);
    }

    public static Forecast cached(Context c) {
        SharedPreferences p = store(c);
        try {
            String weather = p.getString("weather", null);
            if (weather == null) return null;
            String air = p.getString("air", null);
            return Forecast.parse(p.getString("city", "Local"), new JSONObject(weather),
                    air == null ? null : new JSONObject(air));
        } catch (Exception e) {
            return null;
        }
    }

    public static long updatedAt(Context c) {
        return store(c).getLong("at", 0);
    }

    /**
     * Fetches when stale. {@code done} runs on the main thread once a fetch
     * finishes, successful or not; it isn't called when the cache is fresh.
     * Main thread only.
     */
    public static void refresh(Context context, Runnable done) {
        Context c = context.getApplicationContext();
        if (System.currentTimeMillis() - updatedAt(c) < TTL_MS) return;
        waiting.add(done);
        if (loading) return;
        loading = true;
        Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            try {
                JSONObject place = get("https://ipwho.is/");
                if (!place.optBoolean("success", false))
                    throw new IllegalStateException("location");
                String at = "latitude=" + place.getDouble("latitude")
                        + "&longitude=" + place.getDouble("longitude");
                JSONObject weather = get("https://api.open-meteo.com/v1/forecast?" + at
                        + "&current=temperature_2m,apparent_temperature,relative_humidity_2m,"
                        + "wind_speed_10m,wind_direction_10m,surface_pressure,weather_code,is_day"
                        + "&hourly=temperature_2m,weather_code,precipitation_probability,"
                        + "relative_humidity_2m,is_day&forecast_hours=24"
                        + "&daily=weather_code,temperature_2m_max,temperature_2m_min,"
                        + "precipitation_probability_max,uv_index_max,sunrise,sunset"
                        + "&forecast_days=7&timezone=auto");
                SharedPreferences.Editor edit = store(c).edit()
                        .putString("city", place.optString("city", "Local"))
                        .putString("weather", weather.toString())
                        .putLong("at", System.currentTimeMillis());
                try {
                    edit.putString("air", get(
                            "https://air-quality-api.open-meteo.com/v1/air-quality?"
                                    + at + "&current=us_aqi,pm2_5").toString());
                } catch (Exception noAir) {
                    edit.remove("air");
                }
                edit.apply();
            } catch (Exception ignored) {
                // Offline: keep showing the last forecast.
            }
            main.post(() -> {
                loading = false;
                List<Runnable> run = new ArrayList<>(waiting);
                waiting.clear();
                for (Runnable r : run) r.run();
            });
        }, "weather").start();
    }

    public static String aqiLabel(int aqi) {
        if (aqi < 0) return "Unknown";
        if (aqi <= 50) return "Good";
        if (aqi <= 100) return "Moderate";
        if (aqi <= 150) return "Unhealthy for some";
        if (aqi <= 200) return "Unhealthy";
        if (aqi <= 300) return "Very unhealthy";
        return "Hazardous";
    }

    private static JSONObject get(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(8000);
        c.setReadTimeout(8000);
        try (InputStream in = c.getInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            for (int n; (n = in.read(buf)) != -1; ) out.write(buf, 0, n);
            return new JSONObject(out.toString("UTF-8"));
        } finally {
            c.disconnect();
        }
    }
}
