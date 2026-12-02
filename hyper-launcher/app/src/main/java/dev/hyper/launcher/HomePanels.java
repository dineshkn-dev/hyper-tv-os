package dev.hyper.launcher;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.provider.Settings;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.DateFormatSymbols;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.Locale;

import dev.hyper.launcher.ui.Dropdown;
import dev.hyper.launcher.ui.MeterBar;
import dev.hyper.launcher.ui.Ui;

/** The dropdowns that unfold from the Home status area. */
final class HomePanels {

    private HomePanels() {}

    static void weather(Activity a, View anchor) {
        Dropdown panel = new Dropdown(a, anchor, 270);
        WeatherRepository.Weather w = WeatherRepository.cached(a);
        if (w == null) {
            panel.add(Ui.text(a, "No weather yet. Check the connection.", 13, Ui.DIM), 0).show();
            return;
        }
        LinearLayout top = new LinearLayout(a);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView temp = Ui.text(a, w.temp + "°", 46, Ui.WHITE);
        temp.setTypeface(android.graphics.Typeface.create("sans-serif-light", 0));
        top.addView(temp);
        LinearLayout words = column(a);
        words.setPadding(Ui.dp(a, 14), 0, 0, 0);
        words.addView(strong(a, w.condition, 15));
        TextView city = Ui.text(a, w.city + "  ·  feels " + w.feels + "°", 11, Ui.DIM);
        city.setPadding(0, Ui.dp(a, 6), 0, 0);
        words.addView(city);
        top.addView(words);
        panel.add(top, 0);

        LinearLayout stats = new LinearLayout(a);
        stats.addView(stat(a, "Humidity", w.humidity < 0 ? "—" : w.humidity + "%"),
                new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
        lp.setMarginStart(Ui.dp(a, 8));
        stats.addView(stat(a, "Wind", w.wind < 0 ? "—" : w.wind + " km/h"), lp);
        panel.add(stats, 14);

        if (w.aqi >= 0) {
            panel.add(pair(a, "Air quality  " + w.aqi, WeatherRepository.aqiLabel(w.aqi)), 16);
            panel.add(new MeterBar(a, w.aqi / 300f, 0xFF30D158, 0xFFFFD60A,
                    0xFFFF9F0A, 0xFFFF453A, 0xFFBF5AF2), 9);
        }
        panel.show();
    }

    @SuppressWarnings("deprecation")
    static void network(Activity a, View anchor) {
        ConnectivityManager cm = a.getSystemService(ConnectivityManager.class);
        NetworkCapabilities caps = cm.getNetworkCapabilities(cm.getActiveNetwork());
        boolean wifi = caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
        String title = caps == null ? "Offline" : wifi ? "Wi-Fi" : "Wired network";
        WifiManager wm = (WifiManager)
                a.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        WifiInfo info = wifi && wm != null ? wm.getConnectionInfo() : null;
        if (info != null && info.getSSID() != null && !info.getSSID().startsWith("<"))
            title = info.getSSID().replace("\"", "");

        Dropdown panel = new Dropdown(a, anchor, 270);
        panel.add(header(a, caps == null ? R.drawable.ic_wifi_off : R.drawable.ic_wifi,
                caps == null ? 0xFFFF453A : 0xFF0A84FF, title,
                caps == null ? "No connection" : "Connected"), 0);
        if (info != null) {
            int rssi = info.getRssi();
            panel.add(pair(a, "Signal", rssi > -55 ? "Excellent" : rssi > -67 ? "Good"
                    : rssi > -75 ? "Fair" : "Weak"), 16);
            panel.add(new MeterBar(a, (rssi + 90) / 60f, 0xFFFF453A, 0xFFFFD60A,
                    0xFF30D158), 8);
            panel.add(pair(a, "Speed", info.getLinkSpeed() + " Mbps  ·  "
                    + (info.getFrequency() >= 5000 ? "5 GHz" : "2.4 GHz")), 14);
        }
        try {
            for (LinkAddress l : cm.getLinkProperties(cm.getActiveNetwork()).getLinkAddresses())
                if (l.getAddress() instanceof java.net.Inet4Address) {
                    panel.add(pair(a, "IP address", l.getAddress().getHostAddress()), 11);
                    break;
                }
        } catch (Exception ignored) {}
        TextView settings = Ui.pill(a, "Network settings", Ui.GLASS);
        settings.setOnClickListener(v -> {
            panel.close();
            AppActions.open(a, new Intent(Settings.ACTION_WIFI_SETTINGS));
        });
        panel.add(settings, 16).focus(settings).show();
    }

    /** Opened from the clock: left and right browse the months. */
    static void calendar(Activity a, View anchor) {
        Dropdown panel = new Dropdown(a, anchor, 270);

        LinearLayout calendar = column(a);
        calendar.setFocusable(true);
        calendar.setGravity(Gravity.CENTER_HORIZONTAL);
        // The panel itself is the focus; Android's default tint would wash it out.
        calendar.setDefaultFocusHighlightEnabled(false);
        int[] offset = {0};
        month(calendar, 0);
        calendar.setOnKeyListener((v, code, e) -> {
            int step = code == KeyEvent.KEYCODE_DPAD_LEFT ? -1
                    : code == KeyEvent.KEYCODE_DPAD_RIGHT ? 1 : 0;
            if (step == 0) return false;
            if (e.getAction() == KeyEvent.ACTION_DOWN) {
                offset[0] += step;
                month(calendar, offset[0]);
                calendar.setTranslationX(step * Ui.dp(a, 24));
                calendar.setAlpha(0.2f);
                calendar.animate().translationX(0).alpha(1f)
                        .setDuration(260).setInterpolator(Ui.EASE).start();
            }
            return true;
        });
        panel.add(calendar, 0);

        panel.focus(calendar).show();
    }

    private static final class Month {
        TextView name, year;
        final TextView[] cells = new TextView[42];
        GradientDrawable today;
    }

    /** Fills the calendar; views are created on first use and reused after. */
    private static void month(LinearLayout into, int offsetMonths) {
        Context c = into.getContext();
        Calendar today = Calendar.getInstance();
        Calendar month = (Calendar) today.clone();
        month.set(Calendar.DAY_OF_MONTH, 1);
        month.add(Calendar.MONTH, offsetMonths);
        int firstDay = month.getFirstDayOfWeek();
        int lead = Math.floorMod(month.get(Calendar.DAY_OF_WEEK) - firstDay, 7);
        int days = month.getActualMaximum(Calendar.DAY_OF_MONTH);
        Month m = (Month) into.getTag();
        if (m == null) into.setTag(m = build(into, firstDay));

        m.name.setText(new SimpleDateFormat("MMMM", Locale.getDefault()).format(month.getTime()));
        m.year.setText(String.valueOf(month.get(Calendar.YEAR)));
        int used = (lead + days + 6) / 7 * 7;
        for (int i = 0; i < 42; i++) {
            int day = i - lead + 1;
            boolean valid = day > 0 && day <= days;
            boolean now = valid && offsetMonths == 0 && day == today.get(Calendar.DAY_OF_MONTH);
            TextView t = m.cells[i];
            t.setText(valid ? String.valueOf(day) : "");
            t.setBackground(now ? m.today : null);
            t.setTypeface(now ? Ui.medium() : Typeface.DEFAULT);
            t.setVisibility(i < used ? View.VISIBLE : View.GONE);
        }
    }

    private static Month build(LinearLayout into, int firstDay) {
        Context c = into.getContext();
        Month m = new Month();
        m.today = Ui.rounded(c, 0xFFFF453A, 13);
        LinearLayout title = new LinearLayout(c);
        title.setGravity(Gravity.CENTER_VERTICAL);
        title.setPadding(Ui.dp(c, 6), 0, 0, Ui.dp(c, 12));
        LinearLayout words = column(c);
        m.name = strong(c, "", 18);
        words.addView(m.name);
        m.year = Ui.text(c, "", 11, Ui.DIM);
        m.year.setPadding(0, Ui.dp(c, 5), 0, 0);
        words.addView(m.year);
        title.addView(words, new LinearLayout.LayoutParams(0, -2, 1f));
        title.addView(arrow(c, "‹"));
        title.addView(arrow(c, "›"));
        into.addView(title, new LinearLayout.LayoutParams(-1, -2));

        GridLayout grid = new GridLayout(c);
        grid.setColumnCount(7);
        String[] names = new DateFormatSymbols(Locale.getDefault()).getShortWeekdays();
        for (int i = 0; i < 7; i++)
            cell(grid, names[(firstDay - 1 + i) % 7 + 1].substring(0, 1), Ui.FAINT);
        for (int i = 0; i < 42; i++) m.cells[i] = cell(grid, "", Ui.TEXT);
        into.addView(grid, new LinearLayout.LayoutParams(-2, -2));
        return m;
    }

    private static TextView cell(GridLayout grid, String value, int color) {
        Context c = grid.getContext();
        TextView t = Ui.text(c, value, 12, color);
        t.setGravity(Gravity.CENTER);
        GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
        lp.width = Ui.dp(c, 26);
        lp.height = Ui.dp(c, 26);
        lp.setMargins(Ui.dp(c, 3), Ui.dp(c, 1), Ui.dp(c, 3), Ui.dp(c, 1));
        grid.addView(t, lp);
        return t;
    }

    private static TextView arrow(Context c, String glyph) {
        TextView t = Ui.text(c, glyph, 18, Ui.WHITE);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, 0, 0, Ui.dp(c, 3));
        t.setBackground(Ui.rounded(c, Ui.GLASS, 14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(c, 28), Ui.dp(c, 28));
        lp.setMarginStart(Ui.dp(c, 8));
        t.setLayoutParams(lp);
        return t;
    }

    private static LinearLayout column(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private static TextView strong(Context c, String s, float sp) {
        TextView t = Ui.text(c, s, sp, Ui.WHITE);
        t.setTypeface(Ui.medium());
        t.setSingleLine(true);
        return t;
    }

    private static LinearLayout header(Context c, int icon, int tint, String title, String sub) {
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        ImageView badge = new ImageView(c);
        badge.setImageResource(icon);
        badge.setColorFilter(Ui.WHITE);
        badge.setPadding(Ui.dp(c, 8), Ui.dp(c, 8), Ui.dp(c, 8), Ui.dp(c, 8));
        badge.setBackground(Ui.rounded(c, tint, 18));
        row.addView(badge, new LinearLayout.LayoutParams(Ui.dp(c, 36), Ui.dp(c, 36)));
        LinearLayout words = column(c);
        words.setPadding(Ui.dp(c, 12), 0, 0, 0);
        words.addView(strong(c, title, 14));
        TextView s = Ui.text(c, sub, 11, Ui.DIM);
        s.setPadding(0, Ui.dp(c, 5), 0, 0);
        words.addView(s);
        row.addView(words);
        return row;
    }

    private static LinearLayout pair(Context c, String key, String value) {
        LinearLayout row = new LinearLayout(c);
        row.addView(Ui.text(c, key, 12, Ui.DIM), new LinearLayout.LayoutParams(0, -2, 1f));
        row.addView(Ui.text(c, value, 12, Ui.TEXT));
        return row;
    }

    private static LinearLayout stat(Context c, String key, String value) {
        LinearLayout tile = column(c);
        tile.setPadding(Ui.dp(c, 12), Ui.dp(c, 10), Ui.dp(c, 12), Ui.dp(c, 10));
        tile.setBackground(Ui.rounded(c, 0x14FFFFFF, 14));
        tile.addView(Ui.text(c, key, 10, Ui.DIM));
        TextView v = strong(c, value, 15);
        v.setPadding(0, Ui.dp(c, 6), 0, 0);
        tile.addView(v);
        return tile;
    }
}
