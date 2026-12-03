package dev.hyper.launcher.eco;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.SpannableString;
import android.text.style.ForegroundColorSpan;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import dev.hyper.launcher.R;
import dev.hyper.launcher.ui.Dropdown;
import dev.hyper.launcher.ui.Popover;
import dev.hyper.launcher.ui.Ui;

/**
 * The Eco dashboard, written to be read without knowing the jargon: each figure
 * says what it is, what it means in everyday terms, and what could lower it.
 */
public final class EcoActivity extends Activity {

    private static final int APPS = 4;
    private static final int GREEN = 0xFF30D158, AMBER = 0xFFFFB340, RED = 0xFFFF6B5E;
    private static final int BLUE = 0xFF64D2FF, VIOLET = 0xFFA599FF;
    private static final int SOFT = 0xFFAEAEB6, CARD = 0x0FFFFFFF;

    /** A headline figure: question, answer, and what the answer means. */
    private static final class Fact {
        TextView value, meaning;
        View card;
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private List<UsageRepository.Day> days;
    private boolean week, gated, built;

    private GlobeView globe;
    private TextView lead, co2, tail, verdict;
    private TextView dayTab, weekTab, wattChip, priceChip, splitScreen, splitNet, appsTitle;
    private TextView tipTitle, tipText, tipValue;
    private View tip;
    private Fact time, electricity, trees;
    private View barScreen, barNet;
    private DayChart chart;
    private LinearLayout apps;
    private double shownKg;
    private ValueAnimator counting;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        GradientDrawable sky = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF081922, 0xFF03080B, 0xFF000000});
        sky.setDither(true);
        getWindow().setBackgroundDrawable(sky);
    }

    @Override protected void onResume() {
        super.onResume();
        if (!UsageRepository.hasAccess(this)) {
            gate();
            return;
        }
        if (!built || gated) build();
        gated = false;
        load();
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (globe != null && e.getAction() == KeyEvent.ACTION_DOWN) globe.wake();
        return super.dispatchKeyEvent(e);
    }

    /* ---------------- permission ---------------- */

    private void gate() {
        gated = true;
        LinearLayout column = column();
        column.setGravity(Gravity.CENTER);
        globe = new GlobeView(this);
        column.addView(globe, new LinearLayout.LayoutParams(dp(230), dp(230)));
        column.addView(strong("See your screen time and its footprint", 22), at(-2, -2, 10));
        TextView text = Ui.text(this,
                "Android needs your OK for Hyper TV OS to read app usage. "
                        + "It stays on this TV.\nOn the next screen choose Hyper TV OS and switch it on.",
                13, SOFT);
        text.setGravity(Gravity.CENTER);
        text.setLineSpacing(dp(4), 1f);
        column.addView(text, at(-2, -2, 12));
        TextView allow = Ui.pill(this, "Allow usage access", Ui.GLASS);
        allow.setOnClickListener(v -> {
            try {
                startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS));
            } catch (Exception ex) {
                startActivity(new Intent(Settings.ACTION_SETTINGS));
            }
        });
        column.addView(allow, at(-2, -2, 22));
        setContentView(column);
        allow.requestFocus();
    }

    /* ---------------- layout ---------------- */

    private void build() {
        built = true;
        LinearLayout root = new LinearLayout(this);
        root.setPadding(dp(30), dp(20), dp(36), dp(18));
        Ui.unclip(root);

        root.addView(story(), new LinearLayout.LayoutParams(dp(266), -1));

        LinearLayout right = column();
        Ui.unclip(right);
        right.addView(header(), at(-1, dp(38), 0));

        LinearLayout facts = new LinearLayout(this);
        Ui.unclip(facts);
        time = fact(facts, "How long was the TV on?", BLUE);
        electricity = fact(facts, "How much electricity?", AMBER);
        trees = fact(facts, "How long for a tree?", GREEN);
        right.addView(facts, at(-1, dp(112), 12));
        right.addView(split(), at(-1, -2, 10));

        LinearLayout lower = new LinearLayout(this);
        Ui.unclip(lower);
        chart = new DayChart(this);
        chart.setListener(i -> {
            week = false;
            show(false);
        });
        lower.addView(chart, new LinearLayout.LayoutParams(0, -1, 1.25f));
        LinearLayout watched = card();
        appsTitle = strong("What you watched", 12);
        appsTitle.setGravity(Gravity.START);
        watched.addView(appsTitle);
        apps = column();
        watched.addView(apps, at(-1, -2, 10));
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(0, -1, 1f);
        wp.setMarginStart(dp(10));
        lower.addView(watched, wp);
        right.addView(lower, at(-1, dp(176), 10));

        tip = savingsCard();
        right.addView(tip, at(-1, dp(58), 10));

        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1f);
        lp.setMarginStart(dp(18));
        root.addView(right, lp);
        setContentView(root);
        chart.requestFocus();
        entrance(right);
    }

    /** The left column reads as one sentence around the Earth. */
    private View story() {
        LinearLayout left = column();
        left.setGravity(Gravity.CENTER_HORIZONTAL);
        TextView title = strong("Your TV and the planet", 17);
        left.addView(title, at(-1, -2, 8));
        globe = new GlobeView(this);
        left.addView(globe, at(dp(236), dp(236), 2));
        lead = centred("", 13, SOFT);
        left.addView(lead, at(-1, -2, 0));
        co2 = strong("—", 40);
        co2.setFontFeatureSettings("tnum");
        left.addView(co2, at(-1, -2, 8));
        tail = centred("of CO₂, the main gas warming the Earth", 12, SOFT);
        left.addView(tail, at(-1, -2, 8));
        verdict = centred(" ", 12, GREEN);
        verdict.setTypeface(Ui.medium());
        verdict.setPadding(dp(14), dp(9), dp(14), dp(9));
        left.addView(verdict, at(-2, -2, 16));
        left.addView(new View(this), new LinearLayout.LayoutParams(1, 0, 1f));
        left.addView(centred("An estimate, not a meter reading", 10, 0xFF6E6E76));
        return left;
    }

    /** A quiet recommendation card: badge, headline and detail, and the saving. */
    private View savingsCard() {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), 0, dp(12), 0);
        row.setFocusable(true);
        row.setClickable(true);
        row.setDefaultFocusHighlightEnabled(false);

        ImageView badge = new ImageView(this);
        badge.setImageResource(R.drawable.ic_bulb);
        badge.setColorFilter(Ui.WHITE);
        badge.setPadding(dp(8), dp(8), dp(8), dp(8));
        GradientDrawable circle = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF34D399, 0xFF0E9F6E});
        circle.setCornerRadius(dp(11));
        badge.setBackground(circle);
        row.addView(badge, new LinearLayout.LayoutParams(dp(36), dp(36)));

        LinearLayout words = column();
        tipTitle = Ui.text(this, "", 13, Ui.WHITE);
        tipTitle.setTypeface(Ui.medium());
        tipTitle.setSingleLine(true);
        words.addView(tipTitle);
        tipText = Ui.text(this, "", 11, SOFT);
        tipText.setSingleLine(true);
        tipText.setEllipsize(android.text.TextUtils.TruncateAt.END);
        words.addView(tipText, at(-2, -2, 6));
        LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(0, -2, 1f);
        wp.setMarginStart(dp(12));
        wp.setMarginEnd(dp(12));
        row.addView(words, wp);

        tipValue = Ui.text(this, "", 13, GREEN);
        tipValue.setTypeface(Ui.medium());
        row.addView(tipValue);
        ImageView arrow = new ImageView(this);
        arrow.setImageResource(R.drawable.ic_chevron_right);
        arrow.setColorFilter(SOFT);
        LinearLayout.LayoutParams ap = new LinearLayout.LayoutParams(dp(13), dp(13));
        ap.setMarginStart(dp(10));
        row.addView(arrow, ap);

        paint(row, CARD, 18, false);
        row.setOnFocusChangeListener((v, has) -> {
            paint(row, CARD, 18, has);
            Ui.zoom(row, has, 1.015f);
        });
        row.setOnClickListener(this::chooseWatts);
        return row;
    }

    private View header() {
        LinearLayout bar = new LinearLayout(this);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        Ui.unclip(bar);
        dayTab = chip("Today", v -> {
            week = false;
            show(true);
        });
        weekTab = chip("Last 7 days", v -> {
            week = true;
            show(true);
        });
        bar.addView(dayTab);
        bar.addView(weekTab, beside(6));
        bar.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1f));
        wattChip = chip("", v -> chooseWatts(v));
        priceChip = chip("", v -> choosePrice(v));
        bar.addView(wattChip);
        bar.addView(priceChip, beside(6));
        bar.addView(chip("How is this calculated?", this::explain), beside(6));
        return bar;
    }

    private Fact fact(LinearLayout into, String question, int accent) {
        Fact f = new Fact();
        LinearLayout t = card();
        TextView q = Ui.text(this, "●  " + question, 10, SOFT);
        SpannableString s = new SpannableString(q.getText());
        s.setSpan(new ForegroundColorSpan(accent), 0, 1, 0);
        q.setText(s);
        q.setSingleLine(true);
        t.addView(q);
        f.value = Ui.text(this, "—", 24, Ui.WHITE);
        f.value.setTypeface(Ui.medium());
        f.value.setFontFeatureSettings("tnum");
        f.value.setSingleLine(true);
        t.addView(f.value, at(-2, -2, 10));
        f.meaning = Ui.text(this, "", 11, SOFT);
        f.meaning.setMaxLines(2);
        f.meaning.setLineSpacing(dp(2), 1f);
        t.addView(f.meaning, at(-1, -2, 8));
        f.card = t;
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1f);
        if (into.getChildCount() > 0) lp.setMarginStart(dp(10));
        into.addView(t, lp);
        return f;
    }

    /** One bar showing the two places the CO₂ comes from. */
    private View split() {
        LinearLayout t = card();
        TextView title = strong("Where does it come from?", 12);
        title.setGravity(Gravity.START);
        t.addView(title);
        LinearLayout bar = new LinearLayout(this);
        barScreen = new View(this);
        barScreen.setBackground(Ui.rounded(this, BLUE, 4));
        barNet = new View(this);
        barNet.setBackground(Ui.rounded(this, VIOLET, 4));
        bar.addView(barScreen, new LinearLayout.LayoutParams(0, -1, 1f));
        LinearLayout.LayoutParams np = new LinearLayout.LayoutParams(0, -1, 0f);
        np.setMarginStart(dp(3));
        bar.addView(barNet, np);
        t.addView(bar, at(-1, dp(9), 10));
        LinearLayout legend = new LinearLayout(this);
        splitScreen = Ui.text(this, "", 11, Ui.TEXT);
        splitNet = Ui.text(this, "", 11, Ui.TEXT);
        splitNet.setGravity(Gravity.END);
        legend.addView(splitScreen, new LinearLayout.LayoutParams(0, -2, 1f));
        legend.addView(splitNet, new LinearLayout.LayoutParams(0, -2, 1f));
        t.addView(legend, at(-1, -2, 9));
        return t;
    }

    /* ---------------- data ---------------- */

    private void load() {
        new Thread(() -> {
            List<UsageRepository.Day> loaded = UsageRepository.load(getApplicationContext());
            main.post(() -> {
                if (isDestroyed() || gated) return;
                days = loaded;
                show(true);
            });
        }, "eco-usage").start();
    }

    private double kgOf(UsageRepository.Day d, int watts) {
        return Carbon.kg(Carbon.tvKwh(d.screenMs, watts) + Carbon.streamKwh(d.streamingMs));
    }

    private void show(boolean animateChart) {
        if (days == null) return;
        int watts = watts(), picked = chart.selected(), today = days.size() - 1;
        long screen = 0, streaming = 0;
        Map<String, Long> byApp = new HashMap<>();
        for (int i = 0; i < days.size(); i++) {
            if (!week && i != picked) continue;
            UsageRepository.Day d = days.get(i);
            screen += d.screenMs;
            streaming += d.streamingMs;
            for (Map.Entry<String, Long> a : d.apps.entrySet())
                byApp.merge(a.getKey(), a.getValue(), Long::sum);
        }
        double screenKwh = Carbon.tvKwh(screen, watts), netKwh = Carbon.streamKwh(streaming);
        double kwh = screenKwh + netKwh, kg = Carbon.kg(kwh);

        String dayName = picked == today ? "today"
                : "on " + new SimpleDateFormat("EEEE", Locale.getDefault())
                .format(new Date(days.get(picked).start));
        lead.setText(week ? "In the last 7 days your TV caused about"
                : (picked == today ? "Today" : capital(dayName)) + " your TV caused about");
        countTo(kg);

        time.value.setText(Format.time(screen));
        time.meaning.setText(streaming < 60_000 ? "None of it in streaming apps"
                : Format.time(streaming) + " of it streaming video");
        electricity.value.setText(Format.one2(kwh) + " units");
        electricity.meaning.setText("About ₹" + Format.money(kwh * rupees())
                + " on your bill, like a " + (int) Carbon.BULB_WATTS + " W bulb for "
                + Format.one(kwh * 1000 / Carbon.BULB_WATTS) + " h");
        double treeDays = Carbon.treeDays(kg);
        trees.value.setText(Format.one(treeDays) + (treeDays == 1 ? " day" : " days"));
        trees.meaning.setText("for one grown tree to soak up this much CO₂");

        double total = Math.max(1e-9, kwh);
        weigh(barScreen, (float) (screenKwh / total));
        weigh(barNet, (float) (netKwh / total));
        splitScreen.setText(legend(BLUE, "TV screen  " + Format.co2(Carbon.kg(screenKwh))));
        splitNet.setText(legend(VIOLET,
                "Internet for streaming  " + Format.co2(Carbon.kg(netKwh))));

        double usual = usual(watts);
        judge(kg, usual, picked == today);
        drawChart(watts, usual, animateChart);
        listApps(byApp);
        advise(watts);

        mark(dayTab, !week);
        mark(weekTab, week);
        dayTab.setText(picked == today ? "Today" : capital(dayName.replace("on ", "")));
        wattChip.setText("TV " + watts + " W");
        priceChip.setText("₹" + rupees() + " / unit");
    }

    /** Average of earlier days that were recorded from start to finish. */
    private double usual(int watts) {
        double total = 0;
        int count = 0;
        for (int i = 0; i < days.size() - 1; i++) {
            UsageRepository.Day d = days.get(i);
            if (!d.known || d.partial || d.screenMs == 0) continue;
            total += kgOf(d, watts);
            count++;
        }
        return count == 0 ? 0 : total / count;
    }

    private void judge(double kg, double usual, boolean today) {
        int color = GREEN;
        String message;
        if (week) {
            message = usual == 0 ? "Still building your history"
                    : "At this pace: about " + Format.co2(usual * 365) + " a year";
        } else if (usual == 0) {
            message = "Still building your history";
        } else {
            int percent = (int) Math.round(kg / usual * 100);
            color = percent <= 90 ? GREEN : percent <= 120 ? AMBER : RED;
            if (today) message = percent <= 100
                    ? "So far " + percent + "% of a usual day"
                    : "Already " + (percent - 100) + "% above a usual day";
            else message = Math.abs(percent - 100) < 5 ? "About a usual day"
                    : Math.abs(percent - 100) + "% " + (percent < 100 ? "below" : "above")
                    + " a usual day";
        }
        verdict.setText(message);
        verdict.setTextColor(color);
        verdict.setBackground(Ui.rounded(this, (color & 0x00FFFFFF) | 0x24000000, 16));
        globe.setTint(color);
    }

    private void drawChart(int watts, double usual, boolean animate) {
        int n = days.size();
        String[] names = new String[n], labels = new String[n];
        float[] kg = new float[n];
        for (int i = 0; i < n; i++) {
            UsageRepository.Day d = days.get(i);
            names[i] = i == n - 1 ? "Today" : new SimpleDateFormat("EEE", Locale.getDefault())
                    .format(new Date(d.start));
            kg[i] = d.known ? (float) kgOf(d, watts) : -1;
            labels[i] = d.known ? Format.co2(kgOf(d, watts)) : "no data";
        }
        chart.bind(names, labels, kg, (float) usual, week, animate);
    }

    private void listApps(Map<String, Long> byApp) {
        apps.removeAllViews();
        List<Map.Entry<String, Long>> sorted = new ArrayList<>(byApp.entrySet());
        sorted.removeIf(e -> e.getValue() < 60_000);
        sorted.sort((a, b) -> Long.compare(b.getValue(), a.getValue()));
        if (sorted.isEmpty()) {
            apps.addView(Ui.text(this, "No apps used for a minute or more.", 11, SOFT));
            return;
        }
        long most = sorted.get(0).getValue();
        PackageManager pm = getPackageManager();
        for (int i = 0; i < Math.min(APPS, sorted.size()); i++) {
            String pkg = sorted.get(i).getKey();
            long ms = sorted.get(i).getValue();
            LinearLayout row = new LinearLayout(this);
            row.setGravity(Gravity.CENTER_VERTICAL);
            ImageView icon = new ImageView(this);
            CharSequence name = pkg;
            try {
                ApplicationInfo info = pm.getApplicationInfo(pkg, 0);
                name = pm.getApplicationLabel(info);
                icon.setImageDrawable(pm.getApplicationIcon(info));
            } catch (PackageManager.NameNotFoundException ignored) {
            }
            row.addView(icon, new LinearLayout.LayoutParams(dp(22), dp(22)));
            LinearLayout words = column();
            LinearLayout line = new LinearLayout(this);
            TextView label = Ui.text(this, name, 11, Ui.TEXT);
            label.setSingleLine(true);
            line.addView(label, new LinearLayout.LayoutParams(0, -2, 1f));
            line.addView(Ui.text(this, Format.time(ms), 11, SOFT));
            words.addView(line);
            FrameLayout track = new FrameLayout(this);
            track.setBackground(Ui.rounded(this, 0x17FFFFFF, 2));
            View fill = new View(this);
            fill.setBackground(Ui.rounded(this, GREEN, 2));
            fill.setPivotX(0);
            fill.setScaleX(0);
            track.addView(fill, new FrameLayout.LayoutParams(-1, -1));
            fill.animate().scaleX(Math.max(0.02f, ms / (float) most))
                    .setStartDelay(i * 60L).setDuration(600).setInterpolator(Ui.EASE).start();
            words.addView(track, at(-1, dp(4), 5));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
            lp.setMarginStart(dp(9));
            row.addView(words, lp);
            apps.addView(row, at(-1, -2, i == 0 ? 0 : 9));
        }
    }

    /** One concrete thing to do, with what it would save over a typical year. */
    private void advise(int watts) {
        long total = 0;
        int count = 0;
        for (UsageRepository.Day d : days)
            if (d.known && !d.partial && d.screenMs > 0) {
                total += d.screenMs;
                count++;
            }
        if (watts <= Carbon.ECO_WATTS) {
            suggest("Power saving picture", "Switch off when nobody is watching to save more.", "");
        } else if (count == 0) {
            suggest("Dim the picture", "A power saving mode uses noticeably less electricity.", "");
        } else {
            long daily = total / count;
            double saved = Carbon.tvKwh(daily, watts - Carbon.ECO_WATTS) * 365;
            suggest("Dim the picture to save energy",
                    "At " + Format.time(daily) + " a day, a " + Carbon.ECO_WATTS
                            + " W mode avoids " + Math.round(Carbon.kg(saved))
                            + " kg of CO₂ a year.",
                    "₹" + Format.money(saved * rupees()) + " / year");
        }
    }

    private void suggest(String title, String detail, String value) {
        tipTitle.setText(title);
        tipText.setText(detail);
        tipValue.setText(value);
    }

    /* ---------------- assumptions ---------------- */

    private SharedPreferences prefs() {
        return getSharedPreferences("eco", MODE_PRIVATE);
    }

    private int watts() {
        return prefs().getInt("watts", Carbon.DEFAULT_WATTS);
    }

    private int rupees() {
        return prefs().getInt("rupees", Carbon.DEFAULT_RUPEES);
    }

    private void chooseWatts(View anchor) {
        Popover menu = new Popover(this, anchor, null, "How much power the TV draws");
        for (int w : Carbon.WATTS)
            menu.choice(w + " W" + (w == 55 ? "  ·  dim, power saving"
                    : w == 95 ? "  ·  typical" : w == 140 ? "  ·  very bright" : ""),
                    w == watts(), () -> {
                        prefs().edit().putInt("watts", w).apply();
                        show(true);
                    });
        menu.show();
    }

    private void choosePrice(View anchor) {
        Popover menu = new Popover(this, anchor, null, "Your electricity price");
        for (int r : Carbon.RUPEES)
            menu.choice("₹" + r + " per unit", r == rupees(), () -> {
                prefs().edit().putInt("rupees", r).apply();
                show(false);
            });
        menu.show();
    }

    private void explain(View anchor) {
        Dropdown panel = new Dropdown(this, anchor, 380);
        panel.add(strong("How is this calculated?", 15), 0);
        panel.add(note("1.  TV electricity", "TV power (" + watts()
                + " W) × hours on. 1 unit = 1,000 watts for one hour."), 14);
        panel.add(note("2.  Internet for streaming", "0.022 units for each hour of video, for "
                + "the networks and data centres (Carbon Brief, 2019 viewing)."), 10);
        panel.add(note("3.  CO₂", "Units × 0.675 kg, the average for India's power grid "
                + "(Central Electricity Authority, 2025-26)."), 10);
        panel.add(note("4.  Trees", "One grown tree absorbs about 18 kg of CO₂ a year."), 10);
        panel.add(note("How exact is it?", "A fair estimate. Your TV has no power meter, and "
                + "losses on the way to your home aren't counted."), 10);
        panel.show();
    }

    /* ---------------- helpers ---------------- */

    private void countTo(double kg) {
        if (counting != null) counting.cancel();
        counting = ValueAnimator.ofFloat((float) shownKg, (float) kg);
        counting.setDuration(520);
        counting.setInterpolator(Ui.EASE);
        counting.addUpdateListener(a -> {
            shownKg = (float) a.getAnimatedValue();
            co2.setText(Format.co2(shownKg));
        });
        counting.start();
    }

    private void weigh(View bar, float share) {
        LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) bar.getLayoutParams();
        lp.weight = Math.max(0.006f, share);
        bar.setLayoutParams(lp);
    }

    private static CharSequence legend(int color, String text) {
        SpannableString s = new SpannableString("●  " + text);
        s.setSpan(new ForegroundColorSpan(color), 0, 1, 0);
        return s;
    }

    private void entrance(LinearLayout column) {
        for (int i = 0; i < column.getChildCount(); i++) {
            View v = column.getChildAt(i);
            v.setAlpha(0f);
            v.setTranslationY(dp(18));
            v.animate().alpha(1f).translationY(0).setStartDelay(80 + i * 60L)
                    .setDuration(420).setInterpolator(Ui.EASE).start();
        }
    }

    private TextView chip(String label, View.OnClickListener action) {
        TextView t = Ui.text(this, label, 11, Ui.TEXT);
        t.setTypeface(Ui.medium());
        t.setGravity(Gravity.CENTER);
        t.setPadding(dp(13), 0, dp(13), 0);
        t.setHeight(dp(32));
        t.setFocusable(true);
        t.setClickable(true);
        t.setDefaultFocusHighlightEnabled(false);
        focusable(t, 0x14FFFFFF, 16);
        t.setOnClickListener(action);
        return t;
    }

    private void mark(TextView tab, boolean selected) {
        tab.setTag(selected);
        paint(tab, selected ? 0x4030D158 : 0x14FFFFFF, 16, tab.isFocused());
    }

    private void focusable(TextView v, int rest, int radius) {
        paint(v, rest, radius, false);
        v.setOnFocusChangeListener((x, has) -> {
            boolean selected = Boolean.TRUE.equals(v.getTag());
            paint(v, selected ? 0x4030D158 : rest, radius, has);
            Ui.zoom(v, has, 1.06f);
        });
    }

    private void paint(View v, int rest, int radius, boolean focused) {
        GradientDrawable bg = Ui.rounded(this, focused ? 0x4DFFFFFF : rest, radius);
        if (focused) bg.setStroke(dp(1), 0x99FFFFFF);
        v.setBackground(bg);
    }

    private LinearLayout card() {
        LinearLayout l = column();
        l.setPadding(dp(14), dp(12), dp(14), dp(12));
        l.setBackground(Ui.rounded(this, CARD, 18));
        return l;
    }

    private LinearLayout note(String name, String text) {
        LinearLayout l = column();
        l.addView(Ui.text(this, name, 11, GREEN));
        TextView t = Ui.text(this, text, 11, Ui.TEXT);
        t.setPadding(0, dp(5), 0, 0);
        t.setLineSpacing(dp(2), 1f);
        l.addView(t);
        return l;
    }

    private TextView strong(String s, float sp) {
        TextView t = centred(s, sp, Ui.WHITE);
        t.setTypeface(Ui.medium());
        return t;
    }

    private TextView centred(String s, float sp, int color) {
        TextView t = Ui.text(this, s, sp, color);
        t.setGravity(Gravity.CENTER);
        return t;
    }

    private static String capital(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private LinearLayout.LayoutParams at(int width, int height, int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(width, height);
        lp.topMargin = dp(topDp);
        return lp;
    }

    private LinearLayout.LayoutParams beside(int startDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMarginStart(dp(startDp));
        return lp;
    }

    private int dp(float v) {
        return Ui.dp(this, v);
    }
}
