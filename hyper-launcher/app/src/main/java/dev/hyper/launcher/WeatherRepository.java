package dev.hyper.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;

/** Coarse-location weather and air quality, cached for an hour. */
final class WeatherRepository {

    static final class Weather {
        String city, condition;
        int temp, feels, humidity, wind, aqi;
    }

    private static final long TTL_MS = 60 * 60 * 1000L;
    private static boolean loading;

    private WeatherRepository() {}

    static Weather cached(Context c) {
        SharedPreferences p = Prefs.of(c);
        if (p.getLong("weatherUpdatedAt", 0) == 0) return null;
        Weather w = new Weather();
        w.city = p.getString("weatherCity", "Local");
        w.condition = p.getString("weatherCondition", "");
        w.temp = p.getInt("weatherTemp", 0);
        w.feels = p.getInt("weatherFeelsLike", w.temp);
        w.humidity = p.getInt("weatherHumidity", -1);
        w.wind = p.getInt("weatherWind", -1);
        w.aqi = p.getInt("weatherAqi", -1);
        return w;
    }

    /** Fetches when stale; {@code updated} runs on the main thread on success. */
    static void refresh(Context context, Runnable updated) {
        Context c = context.getApplicationContext();
        if (loading || System.currentTimeMillis()
                - Prefs.of(c).getLong("weatherUpdatedAt", 0) < TTL_MS) return;
        loading = true;
        Handler main = new Handler(Looper.getMainLooper());
        new Thread(() -> {
            boolean ok = false;
            try {
                JSONObject place = get("https://ipwho.is/");
                if (!place.optBoolean("success", false))
                    throw new IllegalStateException("location");
                String at = "latitude=" + place.getDouble("latitude")
                        + "&longitude=" + place.getDouble("longitude");
                JSONObject now = get("https://api.open-meteo.com/v1/forecast?" + at
                        + "&current=temperature_2m,apparent_temperature,relative_humidity_2m,"
                        + "wind_speed_10m,weather_code&timezone=auto").getJSONObject("current");
                JSONObject air = get("https://air-quality-api.open-meteo.com/v1/air-quality?"
                        + at + "&current=us_aqi").getJSONObject("current");
                int temp = (int) Math.round(now.getDouble("temperature_2m"));
                Prefs.of(c).edit()
                        .putLong("weatherUpdatedAt", System.currentTimeMillis())
                        .putString("weatherCity", place.optString("city", "Local"))
                        .putString("weatherCondition", label(now.optInt("weather_code", -1)))
                        .putInt("weatherTemp", temp)
                        .putInt("weatherFeelsLike",
                                (int) Math.round(now.optDouble("apparent_temperature", temp)))
                        .putInt("weatherHumidity", now.optInt("relative_humidity_2m", -1))
                        .putInt("weatherWind",
                                (int) Math.round(now.optDouble("wind_speed_10m", -1)))
                        .putInt("weatherAqi", air.optInt("us_aqi", -1))
                        .apply();
                ok = true;
            } catch (Exception ignored) {
            }
            boolean success = ok;
            main.post(() -> {
                loading = false;
                if (success) updated.run();
            });
        }, "weather").start();
    }

    static String aqiLabel(int aqi) {
        if (aqi < 0) return "Unknown";
        if (aqi <= 50) return "Good";
        if (aqi <= 100) return "Moderate";
        if (aqi <= 150) return "Unhealthy for some";
        if (aqi <= 200) return "Unhealthy";
        if (aqi <= 300) return "Very unhealthy";
        return "Hazardous";
    }

    private static String label(int code) {
        if (code == 0) return "Clear";
        if (code <= 3) return "Cloudy";
        if (code <= 48) return "Fog";
        if (code <= 67) return "Rain";
        if (code <= 77) return "Snow";
        if (code <= 82) return "Showers";
        if (code <= 86) return "Snow showers";
        return "Thunderstorm";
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
