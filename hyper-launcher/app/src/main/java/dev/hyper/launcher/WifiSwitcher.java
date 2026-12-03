package dev.hyper.launcher;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.wifi.ScanResult;
import android.net.wifi.SupplicantState;
import android.net.wifi.WifiConfiguration;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Handler;
import android.os.Looper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Lists and joins Wi-Fi networks directly. These platform calls only work
 * because the app targets Android 9 (API 28); see app/build.gradle.
 *
 * A failed attempt always removes what it added and returns to the network the
 * TV was on, so a mistyped password can't leave it offline. Main thread only.
 */
@SuppressWarnings("deprecation")
final class WifiSwitcher {

    enum Security { OPEN, PSK, SAE, UNSUPPORTED }

    static final class Network {
        String ssid;
        Security security;
        int level;
        /** Saved configuration id, or -1 for a network not yet known. */
        int savedId = -1;
        boolean connected;
    }

    private static final long TIMEOUT_MS = 20_000, POLL_MS = 500;
    private static boolean busy;

    private final Context context;
    private final WifiManager wifi;

    WifiSwitcher(Context c) {
        context = c.getApplicationContext();
        wifi = (WifiManager) context.getSystemService(Context.WIFI_SERVICE);
    }

    boolean enabled() {
        return wifi != null && wifi.isWifiEnabled();
    }

    void scan() {
        try {
            wifi.startScan();
        } catch (Exception ignored) {}
    }

    /** Networks in range: connected first, then saved, then by signal. */
    List<Network> list() {
        Map<String, Network> found = new LinkedHashMap<>();
        try {
            Map<String, Integer> saved = new LinkedHashMap<>();
            List<WifiConfiguration> configs = wifi.getConfiguredNetworks();
            if (configs != null)
                for (WifiConfiguration k : configs)
                    saved.put(unquote(k.SSID), k.networkId);
            String current = currentSsid();
            for (ScanResult r : wifi.getScanResults()) {
                if (r.SSID == null || r.SSID.isEmpty()) continue;
                Network n = found.get(r.SSID);
                if (n == null) {
                    n = new Network();
                    n.ssid = r.SSID;
                    n.level = -200;
                    Integer id = saved.get(r.SSID);
                    if (id != null) n.savedId = id;
                    n.connected = r.SSID.equals(current);
                    found.put(r.SSID, n);
                }
                if (r.level > n.level) {
                    n.level = r.level;
                    n.security = security(r.capabilities);
                }
            }
        } catch (SecurityException ignored) {
        }
        List<Network> out = new ArrayList<>(found.values());
        out.sort((a, b) -> {
            if (a.connected != b.connected) return a.connected ? -1 : 1;
            boolean ka = a.savedId >= 0, kb = b.savedId >= 0;
            if (ka != kb) return ka ? -1 : 1;
            return Integer.compare(b.level, a.level);
        });
        return out;
    }

    /** The name of the network in use, or an empty string. */
    String currentSsid() {
        WifiInfo info = wifi.getConnectionInfo();
        if (info == null || info.getSupplicantState() != SupplicantState.COMPLETED) return "";
        String s = unquote(info.getSSID());
        return s.startsWith("<") ? "" : s;
    }

    /**
     * Joins {@code n}; {@code password} is ignored for saved and open networks.
     * {@code done} receives null on success, otherwise what went wrong.
     */
    void join(Network n, String password, Consumer<String> done) {
        if (busy) {
            done.accept("Still connecting to another network");
            return;
        }
        WifiInfo before = wifi.getConnectionInfo();
        int previous = before == null ? -1 : before.getNetworkId();
        boolean added = n.savedId < 0;
        int id = n.savedId;
        if (added) {
            id = wifi.addNetwork(configuration(n, password));
            if (id < 0) {
                done.accept("The TV refused to add this network");
                return;
            }
        }
        if (!wifi.enableNetwork(id, true)) {
            if (added) wifi.removeNetwork(id);
            done.accept("The TV refused to switch networks");
            return;
        }
        wifi.reconnect();
        busy = true;
        watch(n.ssid, id, added, previous, done);
    }

    private void watch(String ssid, int id, boolean added, int previous,
                       Consumer<String> done) {
        Handler main = new Handler(Looper.getMainLooper());
        boolean[] rejected = {false};
        BroadcastReceiver errors = new BroadcastReceiver() {
            @Override public void onReceive(Context c, Intent i) {
                if (!isInitialStickyBroadcast()
                        && i.getIntExtra(WifiManager.EXTRA_SUPPLICANT_ERROR, 0)
                        == WifiManager.ERROR_AUTHENTICATING) rejected[0] = true;
            }
        };
        context.registerReceiver(errors,
                new IntentFilter(WifiManager.SUPPLICANT_STATE_CHANGED_ACTION));
        long deadline = android.os.SystemClock.uptimeMillis() + TIMEOUT_MS;
        main.postDelayed(new Runnable() {
            @Override public void run() {
                WifiInfo now = wifi.getConnectionInfo();
                boolean joined = ssid.equals(currentSsid())
                        && now != null && now.getIpAddress() != 0;
                if (!joined && !rejected[0]
                        && android.os.SystemClock.uptimeMillis() < deadline) {
                    main.postDelayed(this, POLL_MS);
                    return;
                }
                context.unregisterReceiver(errors);
                busy = false;
                if (!joined) {
                    if (added) wifi.removeNetwork(id);
                    if (previous >= 0) wifi.enableNetwork(previous, true);
                    wifi.reconnect();
                } else if (added) {
                    wifi.saveConfiguration();
                }
                allowOthers();
                done.accept(joined ? null : rejected[0] ? "Wrong password for " + ssid
                        : "Couldn't connect to " + ssid);
            }
        }, POLL_MS);
    }

    /** Switching disables every other saved network; let them auto-join again. */
    private void allowOthers() {
        try {
            List<WifiConfiguration> configs = wifi.getConfiguredNetworks();
            if (configs == null) return;
            for (WifiConfiguration k : configs) wifi.enableNetwork(k.networkId, false);
        } catch (SecurityException ignored) {
            // Location access was withdrawn; Android re-enables them on its own later.
        }
    }

    private static WifiConfiguration configuration(Network n, String password) {
        WifiConfiguration k = new WifiConfiguration();
        k.SSID = "\"" + n.ssid + "\"";
        if (n.security == Security.OPEN) {
            k.allowedKeyManagement.set(WifiConfiguration.KeyMgmt.NONE);
        } else if (n.security == Security.SAE && android.os.Build.VERSION.SDK_INT >= 31) {
            k.setSecurityParams(WifiConfiguration.SECURITY_TYPE_SAE);
            k.preSharedKey = "\"" + password + "\"";
        } else {
            k.allowedKeyManagement.set(WifiConfiguration.KeyMgmt.WPA_PSK);
            k.preSharedKey = "\"" + password + "\"";
        }
        return k;
    }

    private static Security security(String caps) {
        if (caps.contains("EAP") || caps.contains("WEP")) return Security.UNSUPPORTED;
        if (caps.contains("PSK")) return Security.PSK;
        if (caps.contains("SAE")) return Security.SAE;
        return Security.OPEN;
    }

    private static String unquote(String s) {
        if (s == null) return "";
        return s.length() > 1 && s.startsWith("\"") && s.endsWith("\"")
                ? s.substring(1, s.length() - 1) : s;
    }
}
