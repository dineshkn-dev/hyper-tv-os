package dev.hyper.launcher;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.ConnectivityManager;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextClock;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import dev.hyper.launcher.ui.SteadyClock;
import dev.hyper.launcher.ui.Ui;
import dev.hyper.launcher.weather.Forecast;
import dev.hyper.launcher.weather.WeatherRepository;

/** Home navigation (left) and status (right). */
final class HomeTopBar extends LinearLayout {

    /** Focusing a tab previews its page; choosing it moves into the page. */
    interface Tabs {
        void focused(int tab);
        void chosen(int tab);
    }

    private Tabs tabs;

    private final List<View> navItems = new ArrayList<>(), statusItems = new ArrayList<>();

    private final Activity activity;
    private final TextView home, weather, network, eco, cameras;
    private final SteadyClock clock;
    private final TextClock date;
    private final List<View> items = new ArrayList<>();

    HomeTopBar(Activity a) {
        super(a);
        activity = a;
        setGravity(Gravity.CENTER_VERTICAL);
        Ui.unclip(this);
        int edge = Ui.dp(a, HomeRow.EDGE_DP);
        setPadding(edge, Ui.dp(a, 4), edge, Ui.dp(a, 4));

        home = nav("Home", R.drawable.ic_home);
        nav("Apps", R.drawable.ic_apps);
        nav("Search", R.drawable.ic_search);

        addView(new View(a), new LayoutParams(0, 1, 1f));

        weather = status("", null);
        weather.setOnClickListener(v -> open(dev.hyper.launcher.weather.WeatherActivity.class));
        eco = status("", () -> open(dev.hyper.launcher.eco.EcoActivity.class));
        Ui.setIcon(eco, R.drawable.ic_leaf, false);
        eco.setContentDescription("Screen time and eco");
        TextView liveTv = status("",
                () -> open(dev.hyper.launcher.livetv.LiveTvActivity.class));
        Ui.setIcon(liveTv, R.drawable.ic_live_tv, false);
        liveTv.setContentDescription("Live TV");
        cameras = status("", () -> open(dev.hyper.launcher.cameras.CamerasActivity.class));
        Ui.setIcon(cameras, R.drawable.ic_camera, false);
        cameras.setContentDescription("Cameras");
        TextView boost = status("", () -> OptimizeOverlay.run(a, null));
        Ui.setIcon(boost, R.drawable.ic_bolt, false);
        boost.setContentDescription("Optimize memory");
        network = status("", null);
        network.setOnClickListener(v -> WifiPanel.show(a, v));
        Ui.setIcon(network, R.drawable.ic_wifi, false);
        network.setContentDescription("Network");
        TextView settings = status("", () -> open(LauncherSettingsActivity.class));
        Ui.setIcon(settings, R.drawable.ic_settings, false);
        settings.setContentDescription("Settings");

        LinearLayout time = new LinearLayout(a);
        time.setOrientation(VERTICAL);
        time.setGravity(Gravity.END);
        time.setPadding(Ui.dp(a, 12), Ui.dp(a, 3), Ui.dp(a, 12), Ui.dp(a, 3));
        time.setFocusable(true);
        time.setClickable(true);
        clock = new SteadyClock(a);
        clock.setTextSize(18);
        clock.setTextColor(Ui.TEXT);
        clock.setIncludeFontPadding(false);
        // A fixed box with equal-width digits, so ticking never moves anything.
        clock.setSingleLine(true);
        date = new TextClock(a);
        date.setGravity(Gravity.END);
        date.setFormat12Hour("EEE, d MMM");
        date.setFormat24Hour("EEE, d MMM");
        date.setTextSize(10);
        date.setTextColor(Ui.DIM);
        date.setIncludeFontPadding(false);
        time.addView(clock);
        time.addView(date);
        time.setOnClickListener(v -> HomePanels.calendar(a, v));
        time.setDefaultFocusHighlightEnabled(false);
        time.setOutlineProvider(null);
        time.setOnFocusChangeListener((v, has) -> {
            date.setTextColor(has ? Ui.TEXT : Ui.DIM);
            Ui.zoom(time, has, 1.05f);
        });
        statusItems.add(time);
        add(time, 2);
    }

    List<View> focusables() {
        List<View> out = new ArrayList<>();
        for (View v : items) if (v.getVisibility() == VISIBLE) out.add(v);
        return out;
    }

    View home() {
        return home;
    }

    /** Re-reads preferences and live status. */
    void refresh() {
        boolean seconds = Prefs.of(activity).getBoolean(Prefs.SECONDS, false);
        clock.setFormat12Hour(seconds ? "h:mm:ss a" : "h:mm a");
        clock.setFormat24Hour(seconds ? "H:mm:ss" : "H:mm");
        fixClockWidth(seconds);
        eco.setVisibility(Prefs.of(activity).getBoolean(Prefs.ECO, true) ? VISIBLE : GONE);
        cameras.setVisibility(Prefs.of(activity)
                .getBoolean(dev.hyper.launcher.cameras.CameraStore.SHOWN, true) ? VISIBLE : GONE);
        updateNetwork();
        updateWeather();
    }

    /** Reserves room for the widest time the current format can show. */
    private void fixClockWidth(boolean seconds) {
        String digits = seconds ? "00:00:00" : "00:00";
        float widest = clock.widthOf(digits);
        if (!android.text.format.DateFormat.is24HourFormat(activity))
            for (String half : new java.text.DateFormatSymbols().getAmPmStrings())
                widest = Math.max(widest, clock.widthOf(digits + " " + half));
        clock.setWidth((int) Math.ceil(widest) + Ui.dp(activity, 2));
    }

    void updateNetwork() {
        ConnectivityManager cm = activity.getSystemService(ConnectivityManager.class);
        boolean online = cm.getNetworkCapabilities(cm.getActiveNetwork()) != null;
        Ui.setIcon(network, online ? R.drawable.ic_wifi : R.drawable.ic_wifi_off, false);
    }

    void updateWeather() {
        boolean enabled = Prefs.of(activity).getBoolean(Prefs.WEATHER, true);
        weather.setVisibility(enabled ? VISIBLE : GONE);
        if (!enabled) return;
        showCachedWeather();
        WeatherRepository.refresh(activity, this::showCachedWeather);
    }

    private void showCachedWeather() {
        Forecast f = WeatherRepository.glance(activity);
        weather.setText(f == null ? "Weather" : f.temp + "°  " + f.city
                + (f.aqi < 0 ? "" : "  ·  AQI " + f.aqi));
    }

    private void open(Class<?> screen) {
        activity.startActivity(new Intent(activity, screen));
    }

    private TextView nav(String label, int icon) {
        TextView t = glassPill(label);
        navItems.add(t);
        Ui.setIcon(t, icon, true);
        int tab = navItems.size() - 1;
        View.OnFocusChangeListener lift = t.getOnFocusChangeListener();
        t.setOnFocusChangeListener((v, has) -> {
            lift.onFocusChange(v, has);
            if (has && tabs != null) tabs.focused(tab);
        });
        t.setOnClickListener(v -> {
            if (tabs != null) tabs.chosen(tab);
        });
        add(t, 2);
        return t;
    }

    void setTabs(Tabs listener) {
        tabs = listener;
    }

    View tab(int index) {
        return navItems.get(index);
    }

    private TextView status(String label, Runnable action) {
        TextView t = glassPill(label);
        statusItems.add(t);
        t.setOnClickListener(v -> action.run());
        add(t, 2);
        return t;
    }

    /** A clear control: {@link dev.hyper.launcher.ui.BarGlass} paints behind it. */
    private TextView glassPill(String label) {
        TextView t = Ui.pill(getContext(), label, 0);
        t.setBackground(null);
        t.setOutlineProvider(null);
        t.setDefaultFocusHighlightEnabled(false);
        // Content stays white on the frost; a small lift marks it.
        t.setOnFocusChangeListener((v, has) -> Ui.zoom(t, has, 1.05f));
        return t;
    }

    /** The two sets of controls that each share a capsule. */
    List<List<View>> groups() {
        List<List<View>> out = new ArrayList<>();
        out.add(navItems);
        out.add(statusItems);
        return out;
    }

    private void add(View v, int gapDp) {
        LayoutParams lp = new LayoutParams(-2, -2);
        if (!items.isEmpty()) lp.setMarginStart(Ui.dp(getContext(), gapDp));
        addView(v, lp);
        items.add(v);
    }
}
