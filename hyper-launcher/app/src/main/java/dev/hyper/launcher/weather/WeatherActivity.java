package dev.hyper.launcher.weather;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import dev.hyper.launcher.ui.Popover;
import dev.hyper.launcher.ui.Ui;

/**
 * Full-screen weather over a living sky. Moving along the hours or days shows
 * that moment, sky included; leaving the strip returns to now.
 */
public final class WeatherActivity extends Activity {

    private static final int SOFT = 0xD9FFFFFF, FAINT = 0x99FFFFFF;

    private static final class Tile {
        TextView value, note;
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private SkyView sky;
    private Forecast forecast;
    private TextView place, temperature, condition, range, summary, skyChip;
    private Tile air, rain, humidity, wind, uv, sun;
    private ForecastStrip hourly, daily;
    private View content;
    private int shownTemp;
    private ValueAnimator counting;
    /** A sky chosen from the menu to look at, instead of the forecast's. */
    private Sky preview;
    private boolean previewNight, first = true;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        getWindow().setBackgroundDrawable(null);
        FrameLayout root = new FrameLayout(this);
        sky = new SkyView(this);
        root.addView(sky, new FrameLayout.LayoutParams(-1, -1));
        content = layout();
        root.addView(content, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        forecast = WeatherRepository.cached(this);
        if (forecast != null) bind();
        else {
            sky.show(Sky.CLOUDY, false);
            summary.setText("Fetching your forecast…");
        }
        hourly.requestFocus();
    }

    @Override protected void onResume() {
        super.onResume();
        WeatherRepository.refresh(this, () -> {
            if (isDestroyed()) return;
            Forecast fresh = WeatherRepository.cached(this);
            if (fresh != null) {
                forecast = fresh;
                bind();
            } else {
                summary.setText("No forecast yet. Check the network connection.");
            }
        });
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getAction() == KeyEvent.ACTION_DOWN) sky.wake();
        return super.dispatchKeyEvent(e);
    }

    /* ---------------- layout ---------------- */

    private View layout() {
        LinearLayout page = column();
        page.setPadding(dp(44), dp(24), dp(44), dp(20));
        Ui.unclip(page);

        LinearLayout upper = new LinearLayout(this);
        Ui.unclip(upper);
        LinearLayout hero = column();
        place = medium("", 16, Ui.WHITE);
        hero.addView(place);
        temperature = Ui.text(this, "—", 92, Ui.WHITE);
        temperature.setTypeface(android.graphics.Typeface.create("sans-serif-thin",
                android.graphics.Typeface.NORMAL));
        temperature.setFontFeatureSettings("tnum");
        temperature.setShadowLayer(24f, 0, 6f, 0x40000000);
        hero.addView(temperature, below(-2, 2));
        condition = medium("", 22, Ui.WHITE);
        hero.addView(condition, below(-2, 0));
        range = Ui.text(this, "", 12, SOFT);
        hero.addView(range, below(-2, 9));
        summary = medium("", 13, Ui.WHITE);
        summary.setShadowLayer(12f, 0, 2f, 0x66000000);
        summary.setMaxLines(2);
        hero.addView(summary, below(dp(330), 14));
        upper.addView(hero, new LinearLayout.LayoutParams(0, -1, 1f));

        LinearLayout side = column();
        skyChip = Ui.pill(this, "Explore skies", 0x40000000);
        skyChip.setOnClickListener(this::chooseSky);
        side.addView(skyChip, aligned(-2, 0, Gravity.END));
        LinearLayout one = new LinearLayout(this), two = new LinearLayout(this);
        air = tile(one, "Air quality");
        rain = tile(one, "Chance of rain");
        humidity = tile(one, "Humidity");
        wind = tile(two, "Wind");
        uv = tile(two, "Sun strength (UV)");
        sun = tile(two, "Sunrise · Sunset");
        side.addView(one, below(-1, 12));
        side.addView(two, below(-1, 8));
        upper.addView(side, new LinearLayout.LayoutParams(dp(456), -1));
        page.addView(upper, new LinearLayout.LayoutParams(-1, 0, 1f));

        hourly = new ForecastStrip(this, true);
        hourly.setListener(this::previewHour);
        page.addView(hourly, new LinearLayout.LayoutParams(-1, dp(134)));
        daily = new ForecastStrip(this, false);
        daily.setListener(this::previewDay);
        page.addView(daily, below(-1, 10));
        daily.getLayoutParams().height = dp(100);
        Ui.unclip(page);
        return page;
    }

    private Tile tile(LinearLayout row, String name) {
        Tile t = new Tile();
        LinearLayout box = column();
        box.setPadding(dp(13), dp(11), dp(13), dp(11));
        android.graphics.drawable.GradientDrawable glass = Ui.rounded(this, 0x38000000, 18);
        glass.setStroke(dp(1), 0x1FFFFFFF);
        box.setBackground(glass);
        TextView label = Ui.text(this, name, 10, FAINT);
        label.setSingleLine(true);
        box.addView(label);
        t.value = medium("—", 18, Ui.WHITE);
        t.value.setSingleLine(true);
        box.addView(t.value, below(-2, 8));
        t.note = Ui.text(this, " ", 10, SOFT);
        t.note.setSingleLine(true);
        t.note.setEllipsize(android.text.TextUtils.TruncateAt.END);
        box.addView(t.note, below(-1, 7));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(84), 1f);
        if (row.getChildCount() > 0) lp.setMarginStart(dp(8));
        row.addView(box, lp);
        return t;
    }

    /* ---------------- content ---------------- */

    private void bind() {
        hourly.bind(forecast, first);
        daily.bind(forecast, first);
        showNow();
        if (first) {
            first = false;
            LinearLayout page = (LinearLayout) content;
            for (int i = 0; i < page.getChildCount(); i++) {
                View v = page.getChildAt(i);
                v.setAlpha(0f);
                v.setTranslationY(dp(24));
                v.animate().alpha(1f).translationY(0).setStartDelay(120 + i * 110L)
                        .setDuration(620).setInterpolator(Ui.EASE).start();
            }
        }
    }

    private void showNow() {
        Forecast f = forecast;
        Forecast.Day today = f.days.get(0);
        place.setText(f.city);
        sky(f.sky, f.day);
        count(f.temp);
        condition.setText(f.sky.label(f.day));
        range.setText("High " + today.high + "°   Low " + today.low
                + "°   Feels like " + f.feels + "°");
        summary.setText(outlook(f));
        set(air, f.aqi < 0 ? "—" : String.valueOf(f.aqi), WeatherRepository.aqiLabel(f.aqi));
        if (f.aqi >= 0) air.value.setTextColor(f.aqi <= 50 ? 0xFF6EF08A
                : f.aqi <= 100 ? 0xFFFFE066 : f.aqi <= 150 ? 0xFFFFB454 : 0xFFFF8078);
        set(rain, today.rainChance + "%", today.rainChance >= 60 ? "Carry an umbrella"
                : today.rainChance >= 25 ? "Possible today" : "Unlikely today");
        set(humidity, f.humidity < 0 ? "—" : f.humidity + "%",
                f.humidity > 70 ? "Feels sticky" : f.humidity < 35 ? "Dry air" : "Comfortable");
        set(wind, f.wind + " km/h", "From the " + compass(f.windFrom));
        set(uv, String.valueOf(Math.round(today.uv)), today.uv >= 8 ? "Very strong"
                : today.uv >= 6 ? "Strong, use sunscreen" : today.uv >= 3 ? "Moderate" : "Low");
        set(sun, today.sunrise, "Sets " + today.sunset);
    }

    private void previewHour(int i) {
        if (forecast == null) return;
        if (i <= 0) {
            showNow();
            return;
        }
        Forecast.Hour h = hourly.hour(i);
        sky(h.sky, h.day);
        count(h.temp);
        condition.setText(h.sky.label(h.day));
        range.setText(Forecast.format(h.time, "EEEE, h a"));
        summary.setText(h.rainChance + "% chance of rain  ·  humidity " + h.humidity + "%");
    }

    private void previewDay(int i) {
        if (forecast == null) return;
        if (i <= 0) {
            showNow();
            return;
        }
        Forecast.Day x = forecast.days.get(i);
        sky(x.sky, true);
        count(x.high);
        condition.setText(x.sky.label(true));
        range.setText(Forecast.format(x.date, "EEEE, d MMMM") + "   Low " + x.low + "°");
        summary.setText(x.rainChance + "% chance of rain  ·  sun " + x.sunrise + " to " + x.sunset);
    }

    private void sky(Sky kind, boolean day) {
        if (preview != null) sky.show(preview, !previewNight);
        else sky.show(kind, day);
    }

    /** One plain sentence about the rest of the day. */
    private static String outlook(Forecast f) {
        for (int i = 1; i < f.hours.size(); i++) {
            Forecast.Hour h = f.hours.get(i);
            boolean wet = h.sky == Sky.RAIN || h.sky == Sky.STORM || h.sky == Sky.DRIZZLE;
            if (wet && h.rainChance >= 30) {
                String when = Forecast.format(h.time, "h a");
                return (h.sky == Sky.STORM ? "Thunderstorms" : h.sky == Sky.DRIZZLE
                        ? "Drizzle" : "Rain") + " possible around " + when + ".";
            }
        }
        int warmest = f.temp, coolest = f.temp;
        for (Forecast.Hour h : f.hours) {
            warmest = Math.max(warmest, h.temp);
            coolest = Math.min(coolest, h.temp);
        }
        return "Staying dry for the next day, between " + coolest + "° and " + warmest + "°.";
    }

    private void count(int to) {
        if (counting != null) counting.cancel();
        counting = ValueAnimator.ofInt(shownTemp, to);
        counting.setDuration(520);
        counting.setInterpolator(Ui.EASE);
        counting.addUpdateListener(a -> {
            shownTemp = (int) a.getAnimatedValue();
            temperature.setText(shownTemp + "°");
        });
        counting.start();
    }

    private void chooseSky(View anchor) {
        Popover menu = new Popover(this, anchor, null, "Look at a sky");
        menu.choice("Live weather", preview == null, () -> pick(null, false));
        pickable(menu, "Sunny", Sky.CLEAR, false);
        pickable(menu, "Starry night", Sky.CLEAR, true);
        pickable(menu, "Cloudy", Sky.CLOUDY, false);
        pickable(menu, "Rain", Sky.RAIN, false);
        pickable(menu, "Thunderstorm", Sky.STORM, true);
        pickable(menu, "Fog", Sky.FOG, false);
        pickable(menu, "Snow", Sky.SNOW, false);
        menu.show();
    }

    private void pickable(Popover menu, String name, Sky kind, boolean night) {
        menu.choice(name, preview == kind && previewNight == night, () -> {
            pick(kind, night);
            // Say plainly that this is a demonstration, not today's weather.
            condition.setText(name);
            summary.setText("Preview only. The figures are today's real ones.");
        });
    }

    private void pick(Sky kind, boolean night) {
        preview = kind;
        previewNight = night;
        skyChip.setText(kind == null ? "Explore skies"
                : "Previewing  ·  change");
        if (forecast != null) showNow();
        if (kind != null) sky.show(kind, !night);
    }

    /* ---------------- helpers ---------------- */

    private static void set(Tile t, String value, String note) {
        t.value.setText(value);
        t.note.setText(note);
    }

    private static String compass(int degrees) {
        String[] names = {"north", "north-east", "east", "south-east",
                "south", "south-west", "west", "north-west"};
        return names[Math.floorMod(Math.round(degrees / 45f), 8)];
    }

    private TextView medium(String s, float sp, int color) {
        TextView t = Ui.text(this, s, sp, color);
        t.setTypeface(Ui.medium());
        return t;
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private LinearLayout.LayoutParams below(int width, int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(width, -2);
        lp.topMargin = dp(topDp);
        return lp;
    }

    private LinearLayout.LayoutParams aligned(int width, int topDp, int gravity) {
        LinearLayout.LayoutParams lp = below(width, topDp);
        lp.gravity = gravity;
        return lp;
    }

    private int dp(float v) {
        return Ui.dp(this, v);
    }
}
