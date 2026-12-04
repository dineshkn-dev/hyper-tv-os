package dev.hyper.launcher;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiManager;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

import dev.hyper.launcher.ui.Dropdown;
import dev.hyper.launcher.ui.SignalIcon;
import dev.hyper.launcher.ui.Ui;

/** The network dropdown: current connection, then networks to switch to. */
final class WifiPanel {

    private static final int OTHERS = 12;
    private static final int REQ_LOCATION = 43;
    private static final String LOCATION = android.Manifest.permission.ACCESS_FINE_LOCATION;
    private static boolean asked;

    private final Activity activity;
    private final View anchor;
    private final WifiSwitcher wifi;
    private final Dropdown panel;
    private final LinearLayout header, list;
    private TextView status;
    private String shown = "";
    /** Rows keep their places while the panel is open; newcomers go last. */
    private final java.util.List<String> order = new java.util.ArrayList<>();
    private boolean closed;

    private final BroadcastReceiver scans = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            fill();
        }
    };

    static void show(Activity a, View anchor) {
        // Android hides network names, including the current one, without it.
        if (!allowed(a) && !asked) {
            asked = true;
            askLocation(a);
            return;
        }
        new WifiPanel(a, anchor).open();
    }

    private static boolean allowed(Activity a) {
        return a.checkSelfPermission(LOCATION)
                == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }

    private static void askLocation(Activity a) {
        a.requestPermissions(new String[]{LOCATION,
                android.Manifest.permission.ACCESS_COARSE_LOCATION}, REQ_LOCATION);
    }

    private WifiPanel(Activity a, View anchor) {
        activity = a;
        this.anchor = anchor;
        wifi = new WifiSwitcher(a);
        panel = new Dropdown(a, anchor, 310);
        header = column();
        list = column();
    }

    private void open() {
        panel.add(header, 0);
        ScrollView scroll = new ScrollView(activity);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(list);
        // The panel lets focus effects spill out; this box keeps the list in.
        FrameLayout box = new FrameLayout(activity);
        box.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        panel.add(box, 8);
        box.getLayoutParams().height = dp(250);

        TextView settings = Ui.pill(activity, "Network settings", Ui.GLASS);
        settings.setOnClickListener(v -> {
            panel.close();
            AppActions.open(activity, new Intent(Settings.ACTION_WIFI_SETTINGS));
        });
        panel.add(settings, 10).focus(settings);

        header();
        fill();
        // Start on the first network rather than the button below the list.
        View first = firstRow();
        if (first != null) panel.focus(first);

        activity.registerReceiver(scans,
                new IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION));
        panel.onDismiss(() -> {
            closed = true;
            activity.unregisterReceiver(scans);
        });
        panel.show();
        wifi.scan();
    }

    @SuppressWarnings("deprecation")
    private void header() {
        header.removeAllViews();
        ConnectivityManager cm = activity.getSystemService(ConnectivityManager.class);
        NetworkCapabilities caps = cm.getNetworkCapabilities(cm.getActiveNetwork());
        String ssid = wifi.currentSsid();
        String title = caps == null ? "Not connected"
                : !ssid.isEmpty() ? ssid
                : caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ? "Wi-Fi"
                : "Wired network";
        String detail = caps == null ? "Choose a network below" : "Connected";
        try {
            for (LinkAddress l : cm.getLinkProperties(cm.getActiveNetwork()).getLinkAddresses())
                if (l.getAddress() instanceof java.net.Inet4Address) {
                    detail += "  ·  " + l.getAddress().getHostAddress();
                    break;
                }
        } catch (Exception ignored) {}

        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        ImageView badge = new ImageView(activity);
        badge.setImageResource(caps == null ? R.drawable.ic_wifi_off : R.drawable.ic_wifi);
        badge.setColorFilter(Ui.WHITE);
        badge.setPadding(dp(8), dp(8), dp(8), dp(8));
        badge.setBackground(Ui.rounded(activity, caps == null ? 0xFFFF453A : 0xFF0A84FF, 18));
        row.addView(badge, new LinearLayout.LayoutParams(dp(36), dp(36)));
        LinearLayout words = column();
        words.setPadding(dp(12), 0, 0, 0);
        TextView name = Ui.text(activity, title, 15, Ui.WHITE);
        name.setTypeface(Ui.medium());
        name.setSingleLine(true);
        words.addView(name);
        status = Ui.text(activity, detail, 11, Ui.DIM);
        status.setPadding(0, dp(5), 0, 0);
        status.setSingleLine(true);
        words.addView(status);
        row.addView(words);
        header.addView(row);
    }

    /** Rebuilds only when the set of networks changes, keeping focus in place. */
    private void fill() {
        if (closed) return;
        List<WifiSwitcher.Network> networks = wifi.enabled() ? wifi.list() : null;
        StringBuilder signature = new StringBuilder();
        if (networks != null)
            for (WifiSwitcher.Network n : networks)
                signature.append(n.ssid).append(n.connected).append(n.savedId).append(',');
        // Signal order jitters between scans; compare membership, not order.
        String[] parts = signature.toString().split(",");
        java.util.Arrays.sort(parts);
        String key = String.join(",", parts);
        if (key.equals(shown) && list.getChildCount() > 0) return;
        shown = key;

        if (networks != null) {
            for (WifiSwitcher.Network n : networks)
                if (!order.contains(n.ssid)) order.add(n.ssid);
            networks.sort(java.util.Comparator
                    .<WifiSwitcher.Network, Boolean>comparing(n -> !n.connected)
                    .thenComparing(n -> n.savedId < 0)
                    .thenComparingInt(n -> order.indexOf(n.ssid)));
        }

        View focus = list.findFocus();
        Object held = focus == null ? null : focus.getTag();
        list.removeAllViews();
        if (networks == null) {
            note("Wi-Fi is turned off");
            return;
        }
        if (!allowed(activity)) {
            note("Allow location to see network names");
            TextView allow = Ui.pill(activity, "Allow", Ui.GLASS);
            allow.setOnClickListener(v -> {
                panel.close();
                askLocation(activity);
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = dp(12);
            list.addView(allow, lp);
            return;
        }
        if (networks.isEmpty()) {
            note("Looking for networks…");
            return;
        }
        boolean knownTitle = false, otherTitle = false;
        int others = 0;
        for (WifiSwitcher.Network n : networks) {
            boolean known = n.connected || n.savedId >= 0;
            if (known && !knownTitle) {
                section("Known networks");
                knownTitle = true;
            } else if (!known) {
                if (others++ >= OTHERS) break;
                if (!otherTitle) {
                    section("Other networks");
                    otherTitle = true;
                }
            }
            View row = row(n);
            list.addView(row, new LinearLayout.LayoutParams(-1, dp(38)));
            if (n.ssid.equals(held)) row.post(row::requestFocus);
        }
    }

    private View row(WifiSwitcher.Network n) {
        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(10), 0, dp(12), 0);
        row.setFocusable(true);
        row.setClickable(true);
        row.setDefaultFocusHighlightEnabled(false);
        row.setTag(n.ssid);

        ImageView tick = new ImageView(activity);
        tick.setImageResource(R.drawable.ic_check);
        tick.setColorFilter(0xFF0A84FF);
        tick.setVisibility(n.connected ? View.VISIBLE : View.INVISIBLE);
        row.addView(tick, new LinearLayout.LayoutParams(dp(15), dp(15)));
        TextView name = Ui.text(activity, n.ssid, 13, Ui.TEXT);
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        name.setPadding(dp(9), 0, dp(8), 0);
        row.addView(name, new LinearLayout.LayoutParams(0, -2, 1f));
        ImageView lock = null;
        if (n.security != WifiSwitcher.Security.OPEN) {
            lock = new ImageView(activity);
            lock.setImageResource(R.drawable.ic_lock);
            lock.setColorFilter(Ui.DIM);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(12), dp(12));
            lp.setMarginEnd(dp(9));
            row.addView(lock, lp);
        }
        SignalIcon signal = new SignalIcon(activity, n.level);
        row.addView(signal, new LinearLayout.LayoutParams(dp(18), dp(15)));

        ImageView padlock = lock;
        row.setOnFocusChangeListener((v, has) -> {
            row.setBackground(has ? Ui.rounded(activity, Ui.WHITE, 12) : null);
            int color = has ? Ui.BLACK : Ui.TEXT;
            name.setTextColor(color);
            if (padlock != null) padlock.setColorFilter(has ? Ui.BLACK : Ui.DIM);
            signal.setColor(color);
        });
        row.setOnClickListener(v -> choose(n));
        return row;
    }

    private void choose(WifiSwitcher.Network n) {
        if (n.connected) return;
        if (n.savedId >= 0 || n.security == WifiSwitcher.Security.OPEN) {
            join(n, "");
        } else if (n.security == WifiSwitcher.Security.UNSUPPORTED) {
            HyperToast.show(activity, R.drawable.ic_lock,
                    "Set up this network in Network settings");
        } else {
            panel.close();
            anchor.postDelayed(() -> WifiPassword.show(activity, anchor, n), 220);
        }
    }

    private void join(WifiSwitcher.Network n, String password) {
        status.setText("Connecting to " + n.ssid + "…");
        wifi.join(n, password, error -> {
            HyperToast.show(activity.getApplicationContext(),
                    error == null ? R.drawable.ic_wifi : R.drawable.ic_wifi_off,
                    error == null ? "Connected to " + n.ssid : error);
            if (closed) return;
            shown = "";
            header();
            fill();
        });
    }

    private View firstRow() {
        for (int i = 0; i < list.getChildCount(); i++)
            if (list.getChildAt(i).isFocusable()) return list.getChildAt(i);
        return null;
    }

    private void section(String title) {
        TextView t = Ui.text(activity, title, 10, Ui.FAINT);
        t.setTypeface(Ui.medium());
        t.setPadding(dp(10), dp(list.getChildCount() == 0 ? 4 : 12), 0, dp(5));
        list.addView(t);
    }

    private void note(String message) {
        TextView t = Ui.text(activity, message, 12, Ui.DIM);
        t.setPadding(dp(10), dp(12), 0, 0);
        list.addView(t);
    }

    private LinearLayout column() {
        LinearLayout l = new LinearLayout(activity);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private int dp(float v) {
        return Ui.dp(activity, v);
    }
}
