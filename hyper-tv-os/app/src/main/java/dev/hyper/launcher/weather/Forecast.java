package dev.hyper.launcher.weather;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/** The parsed forecast: now, the next 24 hours and the next seven days. */
public final class Forecast {

    public static final class Hour {
        public long time;
        public int temp, rainChance, humidity;
        public Sky sky;
        public boolean day;
        /** Clock hour at the forecast location. */
        public int hour;
    }

    public static final class Day {
        public long date;
        public int high, low, rainChance;
        public double uv;
        public Sky sky;
        public String sunrise = "", sunset = "";
    }

    public String city = "";
    long utcOffsetMs;
    public int temp, feels, humidity, wind, windFrom, pressure, aqi = -1, pm25 = -1;
    public Sky sky = Sky.CLEAR;
    public boolean day = true;
    public final List<Hour> hours = new ArrayList<>();
    public final List<Day> days = new ArrayList<>();

    /** Times come as local wall-clock text; they are read and shown as UTC. */
    static long time(String s, String pattern) throws ParseException {
        SimpleDateFormat f = new SimpleDateFormat(pattern, Locale.US);
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return f.parse(s).getTime();
    }

    public static String format(long time, String pattern) {
        SimpleDateFormat f = new SimpleDateFormat(pattern, Locale.getDefault());
        f.setTimeZone(TimeZone.getTimeZone("UTC"));
        return f.format(new Date(time));
    }

    static Forecast parse(String city, JSONObject weather, JSONObject air)
            throws JSONException, ParseException {
        Forecast f = new Forecast();
        f.city = city;
        f.utcOffsetMs = weather.optLong("utc_offset_seconds") * 1000L;
        JSONObject now = weather.getJSONObject("current");
        f.temp = round(now.getDouble("temperature_2m"));
        f.feels = round(now.optDouble("apparent_temperature", f.temp));
        f.humidity = now.optInt("relative_humidity_2m", -1);
        f.wind = round(now.optDouble("wind_speed_10m", 0));
        f.windFrom = now.optInt("wind_direction_10m", 0);
        f.pressure = round(now.optDouble("surface_pressure", 0));
        f.sky = Sky.of(now.optInt("weather_code", 0));
        f.day = now.optInt("is_day", 1) == 1;

        JSONObject h = weather.getJSONObject("hourly");
        JSONArray times = h.getJSONArray("time");
        for (int i = 0; i < times.length(); i++) {
            Hour x = new Hour();
            String t = times.getString(i);
            x.time = time(t, "yyyy-MM-dd'T'HH:mm");
            x.hour = Integer.parseInt(t.substring(11, 13));
            x.temp = round(h.getJSONArray("temperature_2m").optDouble(i, 0));
            x.rainChance = h.getJSONArray("precipitation_probability").optInt(i, 0);
            x.humidity = h.getJSONArray("relative_humidity_2m").optInt(i, 0);
            x.sky = Sky.of(h.getJSONArray("weather_code").optInt(i, 0));
            x.day = h.getJSONArray("is_day").optInt(i, 1) == 1;
            f.hours.add(x);
        }

        JSONObject d = weather.getJSONObject("daily");
        JSONArray dates = d.getJSONArray("time");
        for (int i = 0; i < dates.length(); i++) {
            Day x = new Day();
            x.date = time(dates.getString(i), "yyyy-MM-dd");
            x.high = round(d.getJSONArray("temperature_2m_max").optDouble(i, 0));
            x.low = round(d.getJSONArray("temperature_2m_min").optDouble(i, 0));
            x.rainChance = d.getJSONArray("precipitation_probability_max").optInt(i, 0);
            x.uv = d.getJSONArray("uv_index_max").optDouble(i, 0);
            x.sky = Sky.of(d.getJSONArray("weather_code").optInt(i, 0));
            x.sunrise = clock(d.getJSONArray("sunrise").optString(i));
            x.sunset = clock(d.getJSONArray("sunset").optString(i));
            f.days.add(x);
        }

        if (air != null) {
            JSONObject a = air.optJSONObject("current");
            if (a != null) {
                f.aqi = a.optInt("us_aqi", -1);
                double pm = a.optDouble("pm2_5", -1);
                f.pm25 = pm < 0 ? -1 : round(pm);
            }
        }
        return f;
    }

    private static String clock(String iso) {
        try {
            return format(time(iso, "yyyy-MM-dd'T'HH:mm"), "h:mm a");
        } catch (ParseException e) {
            return "—";
        }
    }

    private static int round(double v) {
        return (int) Math.round(v);
    }
}
