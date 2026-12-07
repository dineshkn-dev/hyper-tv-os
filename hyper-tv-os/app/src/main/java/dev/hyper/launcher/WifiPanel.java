package dev.hyper.launcher;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import dev.hyper.launcher.ui.Dropdown;
import dev.hyper.launcher.ui.Ui;

/** The network dropdown: the current connection and a way into the TV's own Wi-Fi settings. */
final class WifiPanel {

    private static final int REQ_LOCATION = 43;
    private static final String FINE = android.Manifest.permission.ACCESS_FINE_LOCATION;
    private static boolean asked;

    private WifiPanel() {}

    static void show(Activity a, View anchor) {
        // Android hides the network's name without location access.
        boolean allowed = a.checkSelfPermission(FINE) == PackageManager.PERMISSION_GRANTED;
        if (!allowed && !asked) {
            asked = true;
            a.requestPermissions(new String[]{FINE,
                    android.Manifest.permission.ACCESS_COARSE_LOCATION}, REQ_LOCATION);
            return;
        }

        ConnectivityManager cm = a.getSystemService(ConnectivityManager.class);
        Network active = cm.getActiveNetwork();
        NetworkCapabilities caps = cm.getNetworkCapabilities(active);
        boolean wireless = caps != null
                && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI);
        String ssid = wireless ? ssid(a) : "";

        Dropdown panel = new Dropdown(a, anchor, 310);
        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        ImageView badge = new ImageView(a);
        badge.setImageResource(caps == null ? R.drawable.ic_wifi_off : R.drawable.ic_wifi);
        badge.setColorFilter(Ui.WHITE);
        badge.setPadding(Ui.dp(a, 8), Ui.dp(a, 8), Ui.dp(a, 8), Ui.dp(a, 8));
        badge.setBackground(Ui.rounded(a, caps == null ? 0xFFFF453A : 0xFF0A84FF, 18));
        row.addView(badge, new LinearLayout.LayoutParams(Ui.dp(a, 36), Ui.dp(a, 36)));
        LinearLayout words = new LinearLayout(a);
        words.setOrientation(LinearLayout.VERTICAL);
        words.setPadding(Ui.dp(a, 12), 0, Ui.dp(a, 8), 0);
        TextView name = Ui.text(a, caps == null ? "Not connected" : !ssid.isEmpty() ? ssid
                : wireless ? "Wi-Fi" : "Wired network", 15, Ui.WHITE);
        name.setTypeface(Ui.medium());
        name.setSingleLine(true);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        words.addView(name);
        TextView status = Ui.text(a, caps == null ? "No network" : caps.hasCapability(
                NetworkCapabilities.NET_CAPABILITY_VALIDATED) ? "Connected"
                : "Connected, no internet", 11, Ui.DIM);
        status.setPadding(0, Ui.dp(a, 5), 0, 0);
        words.addView(status);
        row.addView(words, new LinearLayout.LayoutParams(0, -2, 1f));

        TextView settings = Ui.pill(a, "", Ui.GLASS);
        Ui.setIcon(settings, R.drawable.ic_settings, false);
        settings.setContentDescription("Wi-Fi settings");
        settings.setOnClickListener(v -> {
            panel.close();
            AppActions.open(a, new Intent(Settings.ACTION_WIFI_SETTINGS));
        });
        row.addView(settings, new LinearLayout.LayoutParams(-2, -2));
        Ui.unclip(row);
        panel.add(row, 0);

        if (wireless) wireless(a, panel);
        LinkProperties link = cm.getLinkProperties(active);
        if (link != null) {
            for (LinkAddress l : link.getLinkAddresses())
                if (l.getAddress() instanceof java.net.Inet4Address) {
                    detail(a, panel, "IP address", l.getAddress().getHostAddress());
                    break;
                }
            for (android.net.RouteInfo r : link.getRoutes())
                if (r.isDefaultRoute() && r.getGateway() instanceof java.net.Inet4Address) {
                    detail(a, panel, "Router", r.getGateway().getHostAddress());
                    break;
                }
        }
        panel.focus(settings).show();
    }

    /** The name of the Wi-Fi network in use, or an empty string. */
    static String ssid(Context c) {
        WifiInfo info = info(c);
        String s = info == null || info.getSSID() == null ? "" : info.getSSID();
        if (s.startsWith("<")) return "";
        return s.length() > 1 && s.startsWith("\"") ? s.substring(1, s.length() - 1) : s;
    }

    /** Deprecated, but the one call that answers at once on every supported version. */
    @SuppressWarnings("deprecation")
    private static WifiInfo info(Context c) {
        return c.getApplicationContext().getSystemService(WifiManager.class).getConnectionInfo();
    }

    private static void wireless(Activity a, Dropdown panel) {
        WifiInfo info = info(a);
        if (info == null) return;
        int dbm = info.getRssi();
        detail(a, panel, "Signal", (dbm > -60 ? "Strong" : dbm > -72 ? "Fair" : "Weak")
                + "  ·  " + dbm + " dBm");
        int mhz = info.getFrequency();
        if (mhz > 0) detail(a, panel, "Band",
                mhz < 3000 ? "2.4 GHz" : mhz < 5925 ? "5 GHz" : "6 GHz");
        int speed = info.getLinkSpeed();
        if (speed > 0) detail(a, panel, "Link speed", speed + " Mbps");
    }

    private static void detail(Activity a, Dropdown panel, String label, String value) {
        LinearLayout line = new LinearLayout(a);
        line.addView(Ui.text(a, label, 12, Ui.DIM), new LinearLayout.LayoutParams(0, -2, 1f));
        line.addView(Ui.text(a, value, 12, Ui.TEXT));
        panel.add(line, 12);
    }
}
