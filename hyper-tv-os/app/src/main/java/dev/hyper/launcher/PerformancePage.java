package dev.hyper.launcher;

import android.content.Context;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Locale;

import dev.hyper.launcher.ui.Sparkline;
import dev.hyper.launcher.ui.Ui;

/** The live monitor shown under Settings → Performance. */
final class PerformancePage extends LinearLayout {

    private static final int BLUE = 0xFF64D2FF, VIOLET = 0xFFA599FF;
    private static final int GOOD = 0xFF30D158, WARN = 0xFFFFD60A, BAD = 0xFFFF453A;

    private final TextView verdict, cpu, cpuNote, memory, memoryNote;
    private final TextView temperature, tvMemory, storage, data;
    private final Sparkline cpuGraph, memoryGraph;
    private final PerformanceSampler sampler;

    PerformancePage(Context c) {
        super(c);
        setOrientation(VERTICAL);

        verdict = Ui.text(c, "Measuring…", 14, Ui.WHITE);
        verdict.setTypeface(Ui.medium());
        verdict.setPadding(Ui.dp(c, 18), Ui.dp(c, 13), Ui.dp(c, 18), Ui.dp(c, 13));
        verdict.setBackground(Ui.rounded(c, 0x0FFFFFFF, 14));
        addView(verdict, new LayoutParams(-1, -2));

        LinearLayout graphs = new LinearLayout(c);
        LinearLayout cpuCard = card(c);
        cpu = reading(c, cpuCard, "This app · processor");
        cpuGraph = new Sparkline(c, BLUE, 10);
        cpuCard.addView(cpuGraph, spaced(c, -1, 52, 8));
        cpuNote = note(c, cpuCard);
        LinearLayout memoryCard = card(c);
        memory = reading(c, memoryCard, "This app · memory");
        memoryGraph = new Sparkline(c, VIOLET, 200);
        memoryCard.addView(memoryGraph, spaced(c, -1, 52, 8));
        memoryNote = note(c, memoryCard);
        graphs.addView(cpuCard, new LayoutParams(0, -2, 1f));
        LayoutParams lp = new LayoutParams(0, -2, 1f);
        lp.setMarginStart(Ui.dp(c, 10));
        graphs.addView(memoryCard, lp);
        addView(graphs, spaced(c, -1, -2, 10));

        LinearLayout tiles = new LinearLayout(c);
        temperature = tile(c, tiles, "TV temperature");
        tvMemory = tile(c, tiles, "TV memory free");
        storage = tile(c, tiles, "App storage");
        data = tile(c, tiles, "Downloaded since boot");
        addView(tiles, spaced(c, -1, -2, 10));

        TextView foot = Ui.text(c,
                "Readings refresh every 2 seconds, only while this page is open.",
                11, Ui.FAINT);
        foot.setGravity(Gravity.CENTER);
        addView(foot, spaced(c, -1, -2, 14));

        sampler = new PerformanceSampler(c, this::show);
    }

    void setRunning(boolean on) {
        if (on) sampler.start();
        else sampler.stop();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        sampler.start();
    }

    @Override protected void onDetachedFromWindow() {
        sampler.stop();
        super.onDetachedFromWindow();
    }

    private void show(PerformanceSampler.Sample s) {
        cpu.setText(one(s.cpu) + "%");
        cpuGraph.add(s.cpu);
        cpuNote.setText("Average since start " + one(s.cpuSinceStart) + "%  ·  "
                + s.threads + " threads");
        memory.setText(s.appMemoryMb + " MB");
        memoryGraph.add(s.appMemoryMb);
        memoryNote.setText(Math.round(s.appMemoryMb * 100f / Math.max(1, s.tvTotalMb))
                + "% of the TV's " + one(s.tvTotalMb / 1024f) + " GB");
        temperature.setText(!Float.isNaN(s.temperature)
                ? Math.round(s.temperature) + " °C" : heat(s.thermal));
        tvMemory.setText(s.tvFreeMb + " MB");
        storage.setText(s.storageBytes / 1_000_000 + " MB");
        data.setText(s.receivedBytes < 0 ? "—" : one(s.receivedBytes / 1_000_000f) + " MB");

        // PowerManager: 0 none, 1 light, 2 moderate, 3 and above severe.
        if (s.thermal >= 3) judge("The TV reports it is running hot", BAD);
        else if (s.thermal >= 1) judge("The TV reports mild heat throttling", WARN);
        else if (s.cpuSinceStart > 15 || s.appMemoryMb > 400)
            judge("This app is using more than usual", WARN);
        else judge(s.thermal == 0 ? "Healthy  ·  light load, no heat throttling"
                : "Healthy  ·  light load", GOOD);
    }

    private void judge(String message, int color) {
        android.text.SpannableString s = new android.text.SpannableString("●   " + message);
        s.setSpan(new android.text.style.ForegroundColorSpan(color), 0, 1, 0);
        verdict.setText(s);
    }

    private static String heat(int status) {
        return status < 0 ? "—" : status == 0 ? "Normal" : status < 3 ? "Warm" : "Hot";
    }

    private static String one(float v) {
        return String.format(Locale.getDefault(), "%.1f", v);
    }

    private static LinearLayout card(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(VERTICAL);
        l.setPadding(Ui.dp(c, 18), Ui.dp(c, 14), Ui.dp(c, 18), Ui.dp(c, 14));
        l.setBackground(Ui.rounded(c, 0x0FFFFFFF, 18));
        return l;
    }

    private static TextView reading(Context c, LinearLayout into, String name) {
        into.addView(Ui.text(c, name, 11, 0xFF9C9CA3));
        TextView v = Ui.text(c, "—", 26, Ui.WHITE);
        v.setTypeface(Ui.medium());
        v.setFontFeatureSettings("tnum");
        into.addView(v, spaced(c, -2, -2, 8));
        return v;
    }

    private static TextView note(Context c, LinearLayout into) {
        TextView t = Ui.text(c, " ", 10, 0xFF9C9CA3);
        into.addView(t, spaced(c, -2, -2, 9));
        return t;
    }

    private static TextView tile(Context c, LinearLayout into, String name) {
        LinearLayout t = card(c);
        t.setPadding(Ui.dp(c, 14), Ui.dp(c, 12), Ui.dp(c, 14), Ui.dp(c, 12));
        TextView label = Ui.text(c, name, 10, 0xFF9C9CA3);
        label.setSingleLine(true);
        t.addView(label);
        TextView v = Ui.text(c, "—", 16, Ui.WHITE);
        v.setTypeface(Ui.medium());
        v.setSingleLine(true);
        t.addView(v, spaced(c, -2, -2, 8));
        LayoutParams lp = new LayoutParams(0, -2, 1f);
        if (into.getChildCount() > 0) lp.setMarginStart(Ui.dp(c, 8));
        into.addView(t, lp);
        return v;
    }

    private static LayoutParams spaced(Context c, int width, int heightDp, int topDp) {
        LayoutParams lp = new LayoutParams(width, heightDp > 0 ? Ui.dp(c, heightDp) : heightDp);
        lp.topMargin = Ui.dp(c, topDp);
        return lp;
    }
}
