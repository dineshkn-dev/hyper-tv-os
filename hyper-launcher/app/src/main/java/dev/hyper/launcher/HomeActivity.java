package dev.hyper.launcher;

import android.app.Activity;
import android.app.Dialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.Uri;
import android.app.ActivityManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.Gravity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.GridLayout;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Calendar;
import java.text.DateFormatSymbols;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.net.HttpURLConnection;
import java.net.URL;


public final class HomeActivity extends Activity implements HomeFocusRouter.Host {

    private static final long WEATHER_REFRESH_MS = 60 * 60 * 1000L;
    private static final String PREF_WEATHER_UPDATED = "weatherUpdatedAt";
    private static final String PREF_WEATHER_CITY = "weatherCity";
    private static final String PREF_WEATHER_TEMP = "weatherTemp";
    private static final String PREF_WEATHER_AQI = "weatherAqi";
    private static final String PREF_WEATHER_CONDITION = "weatherCondition";
    private static final String PREF_WEATHER_FEELS = "weatherFeelsLike";
    private static final String PREF_WEATHER_HUMIDITY = "weatherHumidity";
    private static final String PREF_WEATHER_WIND = "weatherWind";
    private static final String SETTINGS_PKG = "com.android.tv.settings";
    private static final int REQ_TV_LISTINGS = 41;
    private static final String PERM_READ_TV_LISTINGS =
            "android.permission.READ_TV_LISTINGS";
    private static final int[] TOP_ACTION_IDS = {
            R.id.ramWidget, R.id.weatherWidget, R.id.tvBtn, R.id.searchBtn,
            R.id.wifiBtn, R.id.settingsBtn, R.id.date
    };


    private LinearLayout pinnedGrid;
    private TextView manageAppsLink;
    private ImageView brandBtn;
    private FeatureStackView heroStack;
    private TextView ramUsage;
    private View ramWidget;
    private View ramProgress;
    private TextView weatherCurrent, weatherLocation;
    private TextView weatherAqi;
    private TextView weatherCondition;
    private boolean optimizingRam;
    private volatile boolean weatherLoading;
    private final Handler ramHandler = new Handler(Looper.getMainLooper());
    private final Handler weatherHandler = new Handler(Looper.getMainLooper());
    private final Runnable ramRefresh = new Runnable() {
        @Override public void run() {
            updateRamUsage();
            if (!isFinishing() && !isDestroyed())
                ramHandler.postDelayed(this, 5000L);
        }
    };
    private final Runnable weatherRefresh = new Runnable() {
        @Override public void run() {
            loadWeather();
            if (!isFinishing() && !isDestroyed())
                weatherHandler.postDelayed(this, WEATHER_REFRESH_MS);
        }
    };
    private List<String> pinnedPkgs = new ArrayList<>();
    private List<AppEntry> pinnedResolved = new ArrayList<>();
    private List<WatchNextItem> continueItems = new ArrayList<>();
    private boolean askedTvListings, continueLoading;
    private List<AppEntry> orderedApps = new ArrayList<>();
    private List<HomeItem> allItems = new ArrayList<>();
    private final Set<String> hiddenPkgs = new HashSet<>();
    private View lastSelectedTile;
    private View barFocus;   // top-bar element that last held focus
    private String lastPkg;
    private int restoreFocusId = View.NO_ID;
    private boolean barFocusRestored;
    private HomeFocusRouter focusRouter;
    private HomeDialogs dialogs;
    private ConnectivityManager cm;
    private boolean interactedSinceLoad;
    private int appFocusRequest;
    private final ConnectivityManager.NetworkCallback netCb =
            new ConnectivityManager.NetworkCallback() {
        @Override public void onAvailable(Network n) {
            updateWifi();
            loadWeather();
        }
        @Override public void onLost(Network n) {
            updateWifi();
            runOnUiThread(() -> {
                if (weatherCurrent != null) {
                    weatherCurrent.setText("Weather offline");
                    weatherLocation.setText("NO CONNECTION");
                }
            });
        }
        @Override public void onCapabilitiesChanged(Network n,
                NetworkCapabilities c) { updateWifi(); }
    };

    private final BroadcastReceiver pkgReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            loadApps();
            loadContinueWatching();
        }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_home);
        for (String p : prefs().getString("hidden", "").split("\n")) {
            p = p.trim();
            if (!p.isEmpty()) hiddenPkgs.add(p);
        }
        lastPkg = prefs().getString("last", null);
        updateDate();

        pinnedGrid = findViewById(R.id.pinnedGrid);
        manageAppsLink = findViewById(R.id.manageAppsLink);
        brandBtn = findViewById(R.id.brandBtn);
        heroStack = findViewById(R.id.heroStack);
        ramWidget = findViewById(R.id.ramWidget);
        ramProgress = findViewById(R.id.ramProgress);
        ramUsage = findViewById(R.id.ramUsage);
        weatherCurrent = findViewById(R.id.weatherCurrent);
        weatherLocation = findViewById(R.id.weatherLocation);
        weatherAqi = findViewById(R.id.weatherAqi);
        weatherCondition = findViewById(R.id.weatherCondition);
        displayCachedWeather();
        setupRamWidget();
        pinnedPkgs = PinnedApps.load(prefs());

        setupAction(findViewById(R.id.tvBtn), () ->
                startActivity(new Intent(this, LiveTvActivity.class)));
        setupAction(findViewById(R.id.searchBtn), () -> dialogs.showSearch());
        setupAction(findViewById(R.id.wifiBtn), () -> dialogs.showWifiDialog());
        setupAction(findViewById(R.id.settingsBtn), () -> {
            restoreFocusId = R.id.settingsBtn;
            try { startActivity(new Intent(Settings.ACTION_SETTINGS)); }
            catch (Exception ignored) {}
        });
        View weatherWidget = findViewById(R.id.weatherWidget);
        weatherWidget.setOnClickListener(v -> showWeatherDetails());
        weatherWidget.setOnFocusChangeListener((v, focused) -> {
            if (weatherCurrent != null)
                weatherCurrent.setTextColor(focused ? 0xFFC8FF3D : 0xFFF5F5F5);
            if (focused) {
                barFocus = v;
                if (lastSelectedTile instanceof FocusedTile)
                    ((FocusedTile) lastSelectedTile).setFocusedState(false);
            }
        });
        TextView date = findViewById(R.id.date);
        date.setOnClickListener(v -> showCalendar());
        date.setOnFocusChangeListener((v, focused) -> {
            date.setTextColor(focused ? 0xFFC8FF3D : 0xFF9A9A9A);
            if (focused) {
                barFocus = v;
                if (lastSelectedTile instanceof FocusedTile)
                    ((FocusedTile) lastSelectedTile).setFocusedState(false);
            }
        });

        if (brandBtn != null) {
            brandBtn.setOnClickListener(v -> {
                restoreFocusId = R.id.brandBtn;
                startActivity(new Intent(this, LauncherSettingsActivity.class));
            });
            brandBtn.setOnFocusChangeListener((v, has) -> {
                if (has) barFocus = null;
            });
        }

        styleLink(manageAppsLink);
        manageAppsLink.setOnClickListener(v -> {
            restoreFocusId = R.id.manageAppsLink;
            startActivity(new Intent(this, AppDrawerActivity.class));
        });

        heroStack.setOnClickListener(v -> {
            FeatureItem item = heroStack.getCurrent();
            if (item != null) launchFeature(item);
        });

        dialogs = new HomeDialogs(this, new HomeDialogs.Host() {
            @Override public List<AppEntry> visibleApps() {
                List<AppEntry> apps = new ArrayList<>();
                for (AppEntry app : orderedApps)
                    if (!hiddenPkgs.contains(app.pkg)
                            && !app.pkg.equals(SETTINGS_PKG)) apps.add(app);
                return apps;
            }
            @Override public void launch(AppEntry app) {
                HomeActivity.this.launch(app);
            }
            @Override public void openAppInfo(String pkg) {
                HomeActivity.this.openAppInfo(pkg);
            }
            @Override public void uninstall(AppEntry app) {
                HomeActivity.this.uninstall(app);
            }
            @Override public boolean isPinned(String pkg) {
                return isPinnedOnHome(pkg);
            }
            @Override public void pin(AppEntry app) { pinApp(app.pkg); }
            @Override public void unpin(AppEntry app) { unpinApp(app.pkg); }
            @Override public void focusBack() { HomeActivity.this.focusBack(); }
            @Override public String ssid() { return readSsid(); }
            @Override public ConnectivityManager cm() { return cm; }
        });

        focusRouter = new HomeFocusRouter(this);
    }

    @Override public void onRequestPermissionsResult(int requestCode,
            String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_TV_LISTINGS) {
            if (grantResults.length > 0
                    && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                loadContinueWatching();
            } else {
                clearContinueDeck();
            }
        }
    }

    private android.content.SharedPreferences prefs() {
        return getSharedPreferences("hyper", MODE_PRIVATE);
    }

    @Override protected void onResume() {
        super.onResume();
        barFocusRestored = false;
        updateDate();
        // Settings and Manage Apps can change pins and hidden apps.
        pinnedPkgs = PinnedApps.load(prefs());
        hiddenPkgs.clear();
        for (String p : prefs().getString("hidden", "").split("\n")) {
            p = p.trim();
            if (!p.isEmpty()) hiddenPkgs.add(p);
        }
        lastPkg = prefs().getString("last", lastPkg);
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_PACKAGE_ADDED);
        f.addAction(Intent.ACTION_PACKAGE_REMOVED);
        f.addAction(Intent.ACTION_PACKAGE_CHANGED);
        f.addDataScheme("package");
        if (Build.VERSION.SDK_INT >= 33)
            registerReceiver(pkgReceiver, f, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(pkgReceiver, f);
        cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
        cm.registerDefaultNetworkCallback(netCb);
        updateWifi();
        ramHandler.removeCallbacks(ramRefresh);
        ramRefresh.run();
        weatherHandler.removeCallbacks(weatherRefresh);
        weatherRefresh.run();
        loadApps();
        applyPrefs();
    }

    /** settings from the Launcher page — applied each time we resume */
    private void applyPrefs() {
        android.content.SharedPreferences p = prefs();
        if (ramWidget != null) ramWidget.setVisibility(p.getBoolean(
                LauncherSettingsActivity.K_RAM_WIDGET, true) ? View.VISIBLE : View.GONE);
        boolean seconds = p.getBoolean(
                LauncherSettingsActivity.K_SECONDS, false);
        android.widget.TextClock clock = findViewById(R.id.clock);
        clock.setFormat12Hour(seconds ? "h:mm:ss a" : "h:mm a");
        clock.setFormat24Hour(seconds ? "h:mm:ss a" : "h:mm a");

        if (p.getBoolean(LauncherSettingsActivity.K_CONTINUE, false))
            loadContinueWatching();
        else
            clearContinueDeck();
    }

    private void updateWifi() {
        ImageView ic = findViewById(R.id.wifiBtn);
        if (ic == null || cm == null) return;
        NetworkCapabilities c = cm.getNetworkCapabilities(cm.getActiveNetwork());
        runOnUiThread(() -> ic.setColorFilter(
                c == null ? 0xFFFF6B6B : 0xFF9A9A9A));
    }

    private String readSsid() {
        try {
            android.net.wifi.WifiManager wm = (android.net.wifi.WifiManager)
                    getApplicationContext().getSystemService(WIFI_SERVICE);
            String s = wm.getConnectionInfo().getSSID();
            if (s == null || s.equals("<unknown ssid>")) return "";
            return s.replace("\"", "");
        } catch (Exception e) {
            return "";
        }
    }

    @Override protected void onPause() {
        super.onPause();
        View focused = getCurrentFocus();
        if (focused != null && focused.getId() != View.NO_ID)
            restoreFocusId = focused.getId();
        if (dialogs != null && dialogs.isOpen()) dialogs.close();
        try { unregisterReceiver(pkgReceiver); } catch (IllegalArgumentException ignored) {}
        if (cm != null) cm.unregisterNetworkCallback(netCb);
        ramHandler.removeCallbacks(ramRefresh);
        weatherHandler.removeCallbacks(weatherRefresh);
    }

    @Override public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && (restoreFocusId != View.NO_ID || getCurrentFocus() == null))
            pinnedGrid.postDelayed(this::focusHome, 40);
    }

    @Override public void onBackPressed() {
        if (dialogs != null && dialogs.isOpen()) dialogs.close();
        // otherwise home shouldn't go back
    }

    /** return focus to the bar icon if one was used, else the active tile */
    private void focusBack() {
        if (barFocus != null && barFocus.isShown()) {
            barFocus.requestFocus();
            return;
        }
        barFocus = null;
        focusHome();
    }

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            interactedSinceLoad = true;
            appFocusRequest++;
        }

        // while a dialog is open, trap horizontal nav inside it; BACK dismisses
        if (dialogs != null && dialogs.isOpen()) {
            if (e.getKeyCode() == KeyEvent.KEYCODE_BACK
                    && e.getAction() == KeyEvent.ACTION_DOWN) {
                dialogs.close();
                return true;
            }
            return super.dispatchKeyEvent(e);
        }

        if (focusRouter != null && focusRouter.handle(e)) return true;

        if (e.getAction() == KeyEvent.ACTION_DOWN
                && e.getKeyCode() == KeyEvent.KEYCODE_MENU
                && lastSelectedTile instanceof PinnedAppTile) {
            PinnedAppTile tile = (PinnedAppTile) lastSelectedTile;
            dialogs.showAppMenu(tile, tile.app);
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    /* ---------------- home focus routing ---------------- */

    private boolean focusView(View v) {
        if (v == null || v.getVisibility() != View.VISIBLE || !v.isShown())
            return false;
        return v.requestFocus();
    }

    // ---------- HomeFocusRouter.Host ----------

    @Override public View brand() { return brandBtn; }
    @Override public View hero() { return heroStack; }
    @Override public View manage() { return manageAppsLink; }
    @Override public int topActionCount() { return TOP_ACTION_IDS.length; }
    @Override public int pinnedCount() { return pinnedResolved.size(); }
    @Override public boolean focus(View v) { return focusView(v); }
    @Override public boolean deckForward() { return heroStack != null && heroStack.goForward(); }
    @Override public boolean deckBack() { return heroStack != null && heroStack.goBack(); }

    @Override public View topAction(int index) {
        if (index < 0 || index >= TOP_ACTION_IDS.length) return null;
        return findViewById(TOP_ACTION_IDS[index]);
    }

    @Override public int topActionIndex(View v) {
        if (v == null) return -1;
        for (int i = 0; i < TOP_ACTION_IDS.length; i++)
            if (v.getId() == TOP_ACTION_IDS[i]) return i;
        return -1;
    }

    @Override public View pinnedTile(int index) {
        if (index < 0 || index >= pinnedResolved.size()) return null;
        return findPinnedTile(pinnedResolved.get(index).pkg);
    }

    @Override public int pinnedIndex(View v) {
        if (v == null) return -1;
        for (int i = 0; i < pinnedResolved.size(); i++)
            if (findPinnedTile(pinnedResolved.get(i).pkg) == v) return i;
        return -1;
    }

    @Override public void focusFirstApp() {
        final int request = ++appFocusRequest;
        focusFirstAppAttempt(request, 0, getCurrentFocus());
    }

    private void focusFirstAppAttempt(int request, int attempt, View origin) {
        if (request != appFocusRequest) return;
        View current = getCurrentFocus();
        if (current != null && current != origin) return;

        View first = firstPinnedTile();
        if (focusView(first)) return;

        if (attempt >= 7) {
            if (current == null || current == origin)
                focusView(topAction(0));
            return;
        }
        pinnedGrid.postDelayed(() -> {
            if (request != appFocusRequest) return;
            focusFirstAppAttempt(request, attempt + 1, origin);
        }, 70);
    }

    /* ---------------- continue watching ---------------- */

    private void loadContinueWatching() {
        if (!prefs().getBoolean(LauncherSettingsActivity.K_CONTINUE, false)) {
            clearContinueDeck();
            return;
        }
        if (checkSelfPermission(PERM_READ_TV_LISTINGS)
                != PackageManager.PERMISSION_GRANTED) {
            clearContinueDeck();
            if (!askedTvListings && !isFinishing()) {
                askedTvListings = true;
                requestPermissions(new String[]{
                        PERM_READ_TV_LISTINGS}, REQ_TV_LISTINGS);
            }
            return;
        }
        if (continueLoading) return;
        continueLoading = true;
        new Thread(() -> {
            List<WatchNextItem> items = WatchNextRepository.load(this);
            runOnUiThread(() -> {
                continueLoading = false;
                if (isFinishing() || isDestroyed()) return;
                if (items.isEmpty()) {
                    clearContinueDeck();
                } else {
                    continueItems = new ArrayList<>(items);
                    bindFeaturedStack();
                }
            });
        }, "watch-next").start();
    }

    private void clearContinueDeck() {
        continueItems.clear();
        bindFeaturedStack();
    }

    private void launchWatchNext(WatchNextItem item) {
        try {
            Intent intent = item.intentUri.isEmpty()
                    ? getPackageManager().getLaunchIntentForPackage(item.packageName)
                    : Intent.parseUri(item.intentUri, Intent.URI_INTENT_SCHEME);
            if (intent == null) return;
            startActivity(intent);
            if (!item.packageName.isEmpty()) {
                lastPkg = item.packageName;
                prefs().edit().putString("last", lastPkg).apply();
                recordUse(item.packageName);
            }
        } catch (Exception ignored) {}
    }

    private void setupAction(ImageView v, Runnable action) {
        if (v == null) return;
        v.setColorFilter(0xFF9A9A9A);
        v.setOnClickListener(x -> action.run());
        v.setOnFocusChangeListener((x, has) -> {
            ((ImageView) x).setColorFilter(has ? 0xFFF5F5F5 : 0xFF9A9A9A);
            if (has) {
                barFocus = x;
                if (lastSelectedTile instanceof FocusedTile)
                    ((FocusedTile) lastSelectedTile).setFocusedState(false);
            }
        });
    }

    private void setupRamWidget() {
        if (ramWidget == null) return;
        ramWidget.setOnClickListener(v -> {
            if (optimizingRam) return;
            optimizingRam = true;
            if (ramUsage != null) ramUsage.setVisibility(View.INVISIBLE);
            if (ramProgress != null) {
                ramProgress.setVisibility(View.VISIBLE);
                ramProgress.setAlpha(0.55f);
                ramProgress.animate().alpha(1f).setDuration(360)
                        .setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator())
                        .start();
            }
            MemoryOptimizer.sweep(this, freedMb -> {
                optimizingRam = false;
                if (ramProgress != null) {
                    ramProgress.animate().cancel();
                    ramProgress.setVisibility(View.GONE);
                    ramProgress.setAlpha(1f);
                }
                if (ramUsage != null) ramUsage.setVisibility(View.VISIBLE);
                updateRamUsage();
                HyperToast.memoryResult(this, freedMb);
            });
        });
        ramWidget.setOnFocusChangeListener((v, hasFocus) -> {
            if (ramUsage != null)
                ramUsage.setTextColor(hasFocus ? 0xFFC8FF3D : 0xFF9A9A9A);
            if (hasFocus) {
                barFocus = v;
                if (lastSelectedTile instanceof FocusedTile)
                    ((FocusedTile) lastSelectedTile).setFocusedState(false);
            }
        });
    }

    private void updateRamUsage() {
        if (ramUsage == null) return;
        try {
            ActivityManager manager =
                    (ActivityManager) getSystemService(ACTIVITY_SERVICE);
            ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
            manager.getMemoryInfo(info);
            long total = info.totalMem;
            long used = Math.max(0L, total - info.availMem);
            int percent = total > 0 ? (int) (used * 100L / total) : 0;
            ramUsage.setText(percent + "%");
        } catch (Exception ignored) {
            ramUsage.setText("—%");
        }
    }

    private void loadWeather() {
        if (weatherCurrent == null) return;
        displayCachedWeather();
        android.content.SharedPreferences weatherPrefs = prefs();
        long lastUpdate = weatherPrefs.getLong(PREF_WEATHER_UPDATED, 0L);
        boolean detailsMissing = weatherPrefs.getInt(PREF_WEATHER_HUMIDITY, -1) < 0
                || weatherPrefs.getInt(PREF_WEATHER_WIND, -1) < 0;
        if ((System.currentTimeMillis() - lastUpdate < WEATHER_REFRESH_MS
                && !detailsMissing)
                || !isNetworkAvailable() || weatherLoading) return;
        weatherLoading = true;
        new Thread(() -> {
            HttpURLConnection geo = null;
            HttpURLConnection weather = null;
            HttpURLConnection air = null;
            try {
                geo = openJson("https://ipwho.is/");
                JSONObject place = new JSONObject(readResponse(geo));
                if (!place.optBoolean("success", false))
                    throw new IllegalStateException("Location lookup failed");
                double lat = place.getDouble("latitude");
                double lon = place.getDouble("longitude");
                String city = place.optString("city", "Local");
                String coordinates = "latitude=" + lat + "&longitude=" + lon;
                weather = openJson("https://api.open-meteo.com/v1/forecast?"
                        + coordinates + "&current=temperature_2m,apparent_temperature,"
                        + "relative_humidity_2m,wind_speed_10m,weather_code&timezone=auto");
                air = openJson("https://air-quality-api.open-meteo.com/v1/air-quality?"
                        + coordinates + "&current=us_aqi");
                JSONObject current = new JSONObject(readResponse(weather))
                        .getJSONObject("current");
                JSONObject aqiCurrent = new JSONObject(readResponse(air))
                        .getJSONObject("current");
                int temp = (int) Math.round(current.optDouble("temperature_2m", 0));
                int feelsLike = (int) Math.round(current.optDouble("apparent_temperature", temp));
                int humidity = current.optInt("relative_humidity_2m", -1);
                int wind = (int) Math.round(current.optDouble("wind_speed_10m", -1));
                int code = current.optInt("weather_code", -1);
                int aqi = aqiCurrent.optInt("us_aqi", -1);
                String condition = weatherLabel(code);
                prefs().edit()
                        .putLong(PREF_WEATHER_UPDATED, System.currentTimeMillis())
                        .putString(PREF_WEATHER_CITY, city)
                        .putInt(PREF_WEATHER_TEMP, temp)
                        .putInt(PREF_WEATHER_AQI, aqi)
                        .putString(PREF_WEATHER_CONDITION, condition)
                        .putInt(PREF_WEATHER_FEELS, feelsLike)
                        .putInt(PREF_WEATHER_HUMIDITY, humidity)
                        .putInt(PREF_WEATHER_WIND, wind)
                        .apply();
                runOnUiThread(() -> {
                    if (isFinishing() || isDestroyed()) return;
                    showWeather(temp, city, aqi, condition,
                            feelsLike, humidity, wind);
                });
            } catch (Exception ignored) {
                runOnUiThread(() -> {
                    if (weatherCurrent != null
                            && prefs().getLong(PREF_WEATHER_UPDATED, 0L) == 0L) {
                        weatherCurrent.setText("--°");
                        weatherLocation.setText("CHECK CONNECTION");
                        weatherAqi.setText("AQI —");
                        weatherCondition.setText("WEATHER UNAVAILABLE");
                    }
                });
            } finally {
                if (geo != null) geo.disconnect();
                if (weather != null) weather.disconnect();
                if (air != null) air.disconnect();
                weatherLoading = false;
            }
        }, "home-weather").start();
    }

    private void displayCachedWeather() {
        if (weatherCurrent == null
                || prefs().getLong(PREF_WEATHER_UPDATED, 0L) == 0L) return;
        android.content.SharedPreferences p = prefs();
        showWeather(p.getInt(PREF_WEATHER_TEMP, 0),
                p.getString(PREF_WEATHER_CITY, "Local"),
                p.getInt(PREF_WEATHER_AQI, -1),
                p.getString(PREF_WEATHER_CONDITION, ""),
                p.getInt(PREF_WEATHER_FEELS, p.getInt(PREF_WEATHER_TEMP, 0)),
                p.getInt(PREF_WEATHER_HUMIDITY, -1),
                p.getInt(PREF_WEATHER_WIND, -1));
    }

    private void showWeather(int temp, String city, int aqi, String condition,
            int feelsLike, int humidity, int wind) {
        if (weatherCurrent == null) return;
        String safeCity = city == null || city.isEmpty() ? "LOCAL" : city;
        String safeCondition = condition == null ? "" : condition;
        weatherCurrent.setText(temp + "°");
        weatherLocation.setText(safeCity.toUpperCase(Locale.getDefault()));
        weatherAqi.setText("AQI " + (aqi >= 0 ? aqi : "—"));
        weatherCondition.setText(safeCondition.toUpperCase(Locale.getDefault()));
        View widget = findViewById(R.id.weatherWidget);
        if (widget != null) widget.setContentDescription("Weather in " + safeCity
                + ": " + temp + " degrees, " + safeCondition + ", US AQI "
                + (aqi >= 0 ? aqi : "unavailable")
                + ", feels like " + feelsLike + " degrees, humidity "
                + (humidity >= 0 ? humidity + " percent" : "unavailable")
                + ", wind " + (wind >= 0 ? wind + " kilometers per hour" : "unavailable")
                + ". Location estimated from network. Click for details.");
    }

    private boolean isNetworkAvailable() {
        if (cm == null) return false;
        Network active = cm.getActiveNetwork();
        NetworkCapabilities capabilities = active == null
                ? null : cm.getNetworkCapabilities(active);
        return capabilities != null
                && capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
    }

    private HttpURLConnection openJson(String address) throws Exception {
        HttpURLConnection connection =
                (HttpURLConnection) new URL(address).openConnection();
        connection.setConnectTimeout(6000);
        connection.setReadTimeout(6000);
        connection.setRequestProperty("Accept", "application/json");
        connection.setRequestProperty("User-Agent", "HyperLauncher/1.0");
        return connection;
    }

    private String readResponse(HttpURLConnection connection) throws Exception {
        try (java.io.InputStream input = connection.getInputStream();
             java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int length;
            while ((length = input.read(buffer)) != -1) output.write(buffer, 0, length);
            return output.toString("UTF-8");
        }
    }

    private String weatherLabel(int code) {
        if (code == 0) return "Clear";
        if (code >= 1 && code <= 3) return "Cloudy";
        if (code == 45 || code == 48) return "Fog";
        if (code >= 51 && code <= 67) return "Drizzle";
        if (code >= 71 && code <= 77) return "Snow";
        if (code >= 80 && code <= 82) return "Showers";
        if (code >= 95) return "Storm";
        return "";
    }

    private void showWeatherDetails() {
        android.content.SharedPreferences p = prefs();
        long updatedAt = p.getLong(PREF_WEATHER_UPDATED, 0L);
        int temp = p.getInt(PREF_WEATHER_TEMP, -1);
        int aqi = p.getInt(PREF_WEATHER_AQI, -1);
        int feels = p.getInt(PREF_WEATHER_FEELS, temp);
        int humidity = p.getInt(PREF_WEATHER_HUMIDITY, -1);
        int wind = p.getInt(PREF_WEATHER_WIND, -1);
        String city = p.getString(PREF_WEATHER_CITY, "Local");
        String condition = p.getString(PREF_WEATHER_CONDITION, "");

        Dialog dialog = new Dialog(this);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(26), dp(23), dp(26), dp(21));
        GradientDrawable panelBg = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF171717, 0xFF050505});
        panelBg.setCornerRadius(dp(18));
        panelBg.setStroke(dp(1), 0xFF303030);
        panel.setBackground(panelBg);

        TextView eyebrow = new TextView(this);
        eyebrow.setText("HYPER OS  /  LOCAL WEATHER");
        eyebrow.setTextColor(0xFFC8FF3D);
        eyebrow.setTextSize(9);
        eyebrow.setLetterSpacing(0.16f);
        panel.addView(eyebrow, wrapContent());

        TextView place = new TextView(this);
        place.setText(city.toUpperCase(Locale.getDefault()));
        place.setTextColor(0xFF92988B);
        place.setTextSize(11);
        place.setLetterSpacing(0.12f);
        LinearLayout.LayoutParams placeLp = wrapContent();
        placeLp.topMargin = dp(6);
        panel.addView(place, placeLp);

        TextView headline = new TextView(this);
        headline.setText(temp >= 0 ? temp + "°   " + condition : "Weather unavailable");
        headline.setTextColor(Color.WHITE);
        headline.setTextSize(29);
        headline.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        LinearLayout.LayoutParams headlineLp = wrapContent();
        headlineLp.topMargin = dp(4);
        panel.addView(headline, headlineLp);

        LinearLayout metrics = new LinearLayout(this);
        metrics.setOrientation(LinearLayout.HORIZONTAL);
        metrics.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams metricsLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        metricsLp.topMargin = dp(19);
        panel.addView(metrics, metricsLp);
        addWeatherMetric(metrics, "FEELS LIKE", feels >= 0 ? feels + "°" : "—", true);
        addWeatherMetric(metrics, "HUMIDITY", humidity >= 0 ? humidity + "%" : "—", false);
        addWeatherMetric(metrics, "WIND", wind >= 0 ? wind + " km/h" : "—", false);

        LinearLayout airRow = new LinearLayout(this);
        airRow.setOrientation(LinearLayout.HORIZONTAL);
        airRow.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams airLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        airLp.topMargin = dp(17);
        panel.addView(airRow, airLp);

        TextView airLabel = new TextView(this);
        airLabel.setText("AIR QUALITY");
        airLabel.setTextColor(0xFF8D9287);
        airLabel.setTextSize(9);
        airLabel.setLetterSpacing(0.12f);
        airRow.addView(airLabel, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView airValue = new TextView(this);
        airValue.setText("AQI " + (aqi >= 0 ? aqi + "  ·  " + aqiCategory(aqi) : "—"));
        airValue.setTextColor(0xFFC8FF3D);
        airValue.setTextSize(13);
        airValue.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        airRow.addView(airValue, wrapContent());

        TextView updated = new TextView(this);
        String updateText = updatedAt > 0
                ? "Updated " + new SimpleDateFormat("h:mm a", Locale.getDefault())
                        .format(new Date(updatedAt)) + "  ·  refreshes hourly"
                : "Waiting for weather data";
        updated.setText(updateText);
        updated.setTextColor(0xFF666B62);
        updated.setTextSize(10);
        LinearLayout.LayoutParams updatedLp = wrapContent();
        updatedLp.topMargin = dp(14);
        panel.addView(updated, updatedLp);

        TextView done = new TextView(this);
        done.setText("DONE");
        done.setTextColor(0xFF11140B);
        done.setTextSize(10);
        done.setLetterSpacing(0.12f);
        done.setGravity(Gravity.CENTER);
        done.setFocusable(true);
        done.setClickable(true);
        done.setPadding(dp(18), dp(9), dp(18), dp(9));
        GradientDrawable doneBg = new GradientDrawable();
        doneBg.setColor(0xFFC8FF3D);
        doneBg.setCornerRadius(dp(10));
        done.setBackground(doneBg);
        done.setOnClickListener(v -> dialog.dismiss());
        LinearLayout.LayoutParams doneLp = wrapContent();
        doneLp.gravity = Gravity.END;
        doneLp.topMargin = dp(17);
        panel.addView(done, doneLp);

        dialog.setContentView(panel);
        dialog.setOnShowListener(ignored -> done.requestFocus());
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            android.view.WindowManager.LayoutParams attrs = dialog.getWindow().getAttributes();
            attrs.width = dp(470);
            attrs.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            attrs.dimAmount = 0.66f;
            dialog.getWindow().setAttributes(attrs);
        }
    }

    private void addWeatherMetric(LinearLayout row, String label, String value,
            boolean first) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(12), dp(11), dp(8), dp(11));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF141710);
        bg.setCornerRadius(dp(10));
        bg.setStroke(dp(1), 0xFF272D20);
        card.setBackground(bg);
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (!first) cardLp.setMarginStart(dp(8));
        row.addView(card, cardLp);

        TextView name = new TextView(this);
        name.setText(label);
        name.setTextColor(0xFF777D70);
        name.setTextSize(8);
        name.setLetterSpacing(0.1f);
        card.addView(name, wrapContent());

        TextView amount = new TextView(this);
        amount.setText(value);
        amount.setTextColor(Color.WHITE);
        amount.setTextSize(16);
        amount.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        LinearLayout.LayoutParams amountLp = wrapContent();
        amountLp.topMargin = dp(5);
        card.addView(amount, amountLp);
    }

    private String aqiCategory(int aqi) {
        if (aqi <= 50) return "GOOD";
        if (aqi <= 100) return "MODERATE";
        if (aqi <= 150) return "SENSITIVE";
        if (aqi <= 200) return "UNHEALTHY";
        if (aqi <= 300) return "VERY UNHEALTHY";
        return "HAZARDOUS";
    }

    private LinearLayout.LayoutParams wrapContent() {
        return new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT);
    }

    private void styleLink(TextView v) {
        if (v == null) return;
        v.setOnFocusChangeListener((x, has) -> {
            v.setTextColor(has ? 0xFFC8FF3D : 0xFF9A9A9A);
            v.animate().scaleX(has ? 1.06f : 1f)
                    .scaleY(has ? 1.06f : 1f)
                    .setDuration(160).start();
            if (has) {
                barFocus = null;
                if (lastSelectedTile instanceof FocusedTile)
                    ((FocusedTile) lastSelectedTile).setFocusedState(false);
            }
        });
    }

    private void refreshPinnedApps() {
        ensurePinsSeeded();
        pinnedResolved = PinnedApps.resolvePinned(allItems, pinnedPkgs);
        if (pinnedGrid == null) return;
        float d = getResources().getDisplayMetrics().density;
        int contentW = getResources().getDisplayMetrics().widthPixels
                - (int) (128 * d);
        int gap = (int) (16 * d);

        pinnedGrid.removeAllViews();
        pinnedGrid.setGravity(Gravity.CENTER_HORIZONTAL);

        int count = pinnedResolved.size();
        if (count == 0) {
            TextView empty = new TextView(this);
            empty.setText("Pin apps from View all apps");
            empty.setTextColor(0xFF5A5A5A);
            empty.setTextSize(13f);
            empty.setPadding(0, (int) (14 * d), 0, (int) (14 * d));
            pinnedGrid.addView(empty);
            return;
        }

        int preferredW = (contentW - gap * (count - 1)) / count;
        int tileW = Math.min(preferredW, contentW / 4);
        int artH = (int) (tileW * 9f / 16f);

        for (int i = 0; i < pinnedResolved.size(); i++) {
            AppEntry app = pinnedResolved.get(i);
            PinnedAppTile tile = new PinnedAppTile(this, app, tileW, artH);
            tile.setOnClickListener(v -> launch(app));
            tile.setOnLongClickListener(v -> {
                dialogs.showAppMenu(tile, app);
                return true;
            });
            tile.setOnFocusChangeListener((v, has) -> {
                tile.setFocusedState(has);
                if (has) {
                    barFocus = null;
                    if (lastSelectedTile instanceof FocusedTile
                            && lastSelectedTile != tile)
                        ((FocusedTile) lastSelectedTile).setFocusedState(false);
                    lastSelectedTile = tile;
                    lastPkg = app.pkg;
                    prefs().edit().putString("last", lastPkg).apply();
                } else if (lastSelectedTile == tile) {
                    lastSelectedTile = null;
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    tileW, ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) lp.setMarginStart(gap);
            pinnedGrid.addView(tile, lp);
        }

        if (continueItems.isEmpty()) bindFeaturedStack();
    }

    private void ensurePinsSeeded() {
        if (prefs().getBoolean("pinsSeeded", false) || allItems.isEmpty()) return;
        if (PinnedApps.load(prefs()).isEmpty()) {
            List<AppEntry> initial = PinnedApps.resolve(
                    allItems, new ArrayList<>(), loadUses());
            List<String> pkgs = new ArrayList<>();
            for (AppEntry app : initial) pkgs.add(app.pkg);
            if (!pkgs.isEmpty()) {
                PinnedApps.save(prefs(), pkgs);
                pinnedPkgs = pkgs;
            }
        }
        prefs().edit().putBoolean("pinsSeeded", true).apply();
    }

    private void focusHome() {
        if (barFocusRestored && getCurrentFocus() != null) return;
        if (restoreFocusId != View.NO_ID) {
            View restore = findViewById(restoreFocusId);
            if (focusView(restore)) {
                restoreFocusId = View.NO_ID;
                barFocusRestored = true;
                barFocus = topActionIndex(restore) >= 0 ? restore : null;
                return;
            }
            return;
        }
        if (barFocus != null && barFocus.isShown()) {
            barFocus.requestFocus();
            return;
        }
        View target = findPinnedTile(lastPkg);
        if (target == null) target = firstPinnedTile();
        if (target == null) target = heroStack;
        if (target != null) target.requestFocus();
    }

    private View firstPinnedTile() {
        for (int i = 0; i < pinnedGrid.getChildCount(); i++)
            if (pinnedGrid.getChildAt(i) instanceof PinnedAppTile)
                return pinnedGrid.getChildAt(i);
        return null;
    }

    private View findPinnedTile(String pkg) {
        if (pkg == null) return null;
        for (int i = 0; i < pinnedGrid.getChildCount(); i++) {
            View v = pinnedGrid.getChildAt(i);
            if (v instanceof PinnedAppTile
                    && pkg.equals(((PinnedAppTile) v).app.pkg)) return v;
        }
        return null;
    }

    private boolean isPinnedOnHome(String pkg) {
        for (AppEntry app : pinnedResolved)
            if (app.pkg.equals(pkg)) return true;
        return false;
    }

    private void pinApp(String pkg) {
        if (!pinnedPkgs.contains(pkg) && pinnedPkgs.size() >= PinnedApps.MAX) {
            Toast.makeText(this, "Home is full (6)", Toast.LENGTH_SHORT).show();
            return;
        }
        if (!pinnedPkgs.contains(pkg)) pinnedPkgs.add(pkg);
        PinnedApps.save(prefs(), pinnedPkgs);
        refreshPinnedApps();
        focusHome();
    }

    private void unpinApp(String pkg) {
        if (!pinnedPkgs.contains(pkg)) {
            List<String> explicit = new ArrayList<>();
            for (AppEntry app : pinnedResolved) explicit.add(app.pkg);
            pinnedPkgs = explicit;
        }
        pinnedPkgs.remove(pkg);
        PinnedApps.save(prefs(), pinnedPkgs);
        refreshPinnedApps();
        focusHome();
    }

    private void bindFeaturedStack() {
        if (heroStack == null) return;
        List<FeatureItem> deck = FeatureItems.deck(this, continueItems, pinnedResolved);

        String previous = heroStack.getCurrent() == null
                ? null : heroStack.getCurrent().title;
        int start = 0;
        if (previous != null) {
            for (int i = 0; i < deck.size(); i++)
                if (deck.get(i).title.equals(previous)) { start = i; break; }
        }
        heroStack.setItems(deck, start);
    }

    private void launchFeature(FeatureItem item) {
        if (item == null) return;
        if (item.watchNext != null) launchWatchNext(item.watchNext);
        else if (item.app != null) launch(item.app);
    }

    /* ---------------- apps ---------------- */

    private void updateDate() {
        ((TextView) findViewById(R.id.date)).setText(
                new SimpleDateFormat("EEE, d MMM", Locale.getDefault())
                        .format(new Date()).toUpperCase(Locale.getDefault()));
    }

    private void showCalendar() {
        Calendar today = Calendar.getInstance();
        Calendar month = (Calendar) today.clone();
        month.set(Calendar.DAY_OF_MONTH, 1);

        Dialog dialog = new Dialog(this);
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(24), dp(21), dp(24), dp(20));
        GradientDrawable panelBg = new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{0xFF171717, 0xFF050505});
        panelBg.setCornerRadius(dp(18));
        panelBg.setStroke(dp(1), 0xFF303030);
        panel.setBackground(panelBg);

        TextView eyebrow = new TextView(this);
        eyebrow.setText("HYPER OS  /  CALENDAR");
        eyebrow.setTextColor(0xFFC8FF3D);
        eyebrow.setTextSize(9);
        eyebrow.setLetterSpacing(0.16f);
        panel.addView(eyebrow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView monthTitle = new TextView(this);
        monthTitle.setText(new SimpleDateFormat("MMMM yyyy", Locale.getDefault())
                .format(today.getTime()).toUpperCase(Locale.getDefault()));
        monthTitle.setTextColor(Color.WHITE);
        monthTitle.setTextSize(24);
        monthTitle.setTypeface(Typeface.create("sans-serif-light", Typeface.NORMAL));
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        titleLp.topMargin = dp(7);
        panel.addView(monthTitle, titleLp);

        GridLayout grid = new GridLayout(this);
        grid.setColumnCount(7);
        int firstWeekday = month.getFirstDayOfWeek();
        int offset = Math.floorMod(month.get(Calendar.DAY_OF_WEEK) - firstWeekday, 7);
        int daysInMonth = month.getActualMaximum(Calendar.DAY_OF_MONTH);
        int weekCount = (offset + daysInMonth + 6) / 7;
        grid.setRowCount(weekCount + 1);
        LinearLayout.LayoutParams gridLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        gridLp.topMargin = dp(15);
        panel.addView(grid, gridLp);

        String[] weekdays = new DateFormatSymbols(Locale.getDefault()).getShortWeekdays();
        for (int col = 0; col < 7; col++) {
            int day = (firstWeekday - 1 + col) % 7 + 1;
            TextView label = new TextView(this);
            label.setText(weekdays[day].substring(0, 1).toUpperCase(Locale.getDefault()));
            label.setTextColor(0xFF777D70);
            label.setTextSize(10);
            label.setGravity(Gravity.CENTER);
            addCalendarCell(grid, label, 0, col, dp(34));
        }

        for (int cell = 0; cell < weekCount * 7; cell++) {
            int dayOfMonth = cell - offset + 1;
            TextView day = new TextView(this);
            day.setGravity(Gravity.CENTER);
            day.setTextSize(13);
            day.setTextColor(0xFFE5E8E0);
            day.setFocusable(false);
            if (dayOfMonth > 0 && dayOfMonth <= daysInMonth) {
                day.setText(String.valueOf(dayOfMonth));
                if (dayOfMonth == today.get(Calendar.DAY_OF_MONTH)) {
                    GradientDrawable todayBg = new GradientDrawable();
                    todayBg.setShape(GradientDrawable.OVAL);
                    todayBg.setColor(0xFFC8FF3D);
                    day.setTextColor(0xFF10120B);
                    day.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
                    day.setBackground(todayBg);
                }
            }
            addCalendarCell(grid, day, 1 + cell / 7, cell % 7, dp(38));
        }

        TextView done = new TextView(this);
        done.setText("DONE");
        done.setTextColor(0xFF11140B);
        done.setTextSize(10);
        done.setLetterSpacing(0.12f);
        done.setGravity(Gravity.CENTER);
        done.setFocusable(true);
        done.setClickable(true);
        done.setPadding(dp(18), dp(9), dp(18), dp(9));
        GradientDrawable doneBg = new GradientDrawable();
        doneBg.setColor(0xFFC8FF3D);
        doneBg.setCornerRadius(dp(10));
        done.setBackground(doneBg);
        done.setOnClickListener(v -> dialog.dismiss());
        LinearLayout.LayoutParams doneLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        doneLp.gravity = Gravity.END;
        doneLp.topMargin = dp(14);
        panel.addView(done, doneLp);

        dialog.setContentView(panel);
        dialog.setOnShowListener(ignored -> done.requestFocus());
        dialog.show();
        if (dialog.getWindow() != null) {
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            dialog.getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            android.view.WindowManager.LayoutParams attrs = dialog.getWindow().getAttributes();
            attrs.width = dp(390);
            attrs.height = ViewGroup.LayoutParams.WRAP_CONTENT;
            attrs.dimAmount = 0.66f;
            dialog.getWindow().setAttributes(attrs);
        }
    }

    private void addCalendarCell(GridLayout grid, TextView cell,
            int row, int column, int height) {
        GridLayout.LayoutParams params = new GridLayout.LayoutParams(
                GridLayout.spec(row), GridLayout.spec(column, 1f));
        params.width = 0;
        params.height = height;
        params.setMargins(dp(2), dp(1), dp(2), dp(1));
        grid.addView(cell, params);
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void launch(AppEntry app) {
        try { startActivity(app.intent); } catch (Exception ignored) {}
        recordUse(app.pkg);
    }

    private void recordUse(String pkg) {
        Map<String, Integer> uses = loadUses();
        Integer n = uses.get(pkg);
        uses.put(pkg, n == null ? 1 : n + 1);
        StringBuilder sb = new StringBuilder();
        for (Map.Entry<String, Integer> e : uses.entrySet())
            sb.append(e.getKey()).append('=').append(e.getValue()).append('\n');
        prefs().edit().putString("uses", sb.toString()).apply();
    }

    private Map<String, Integer> loadUses() {
        Map<String, Integer> m = new HashMap<>();
        for (String line : prefs().getString("uses", "").split("\n")) {
            int i = line.lastIndexOf('=');
            if (i < 1) continue;
            try {
                m.put(line.substring(0, i),
                        Integer.parseInt(line.substring(i + 1).trim()));
            } catch (NumberFormatException ignored) {}
        }
        return m;
    }

    private void openAppInfo(String pkg) {
        try {
            startActivity(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", pkg, null)));
        } catch (Exception ignored) {}
    }

    private void uninstall(AppEntry app) {
        try {
            startActivityForResult(new Intent(Intent.ACTION_UNINSTALL_PACKAGE,
                    Uri.fromParts("package", app.pkg, null)), 0);
        } catch (Exception ignored) {}
    }

    private void loadApps() {
        interactedSinceLoad = false;
        new Thread(() -> {
            List<AppEntry> apps = AppCatalog.launchable(this);
            runOnUiThread(() -> {
                orderedApps = apps;
                populate();
            });
        }, "app-loader").start();
    }


    private void populate() {
        allItems = buildItems();
        findViewById(R.id.settingsBtn).setVisibility(
                hiddenPkgs.contains(SETTINGS_PKG) ? View.GONE : View.VISIBLE);
        refreshPinnedApps();
        pinnedGrid.postDelayed(() -> {
            if (dialogs != null && dialogs.isOpen()) return;
            if (restoreFocusId != View.NO_ID) {
                focusHome();
                return;
            }
            View current = getCurrentFocus();
            if (!interactedSinceLoad && !barFocusRestored
                    && (current == null || current == brandBtn))
                focusHome();
        }, 60);
    }

    private List<HomeItem> buildItems() {
        List<HomeItem> items = new ArrayList<>();
        for (AppEntry a : orderedApps) {
            if (hiddenPkgs.contains(a.pkg) || a.pkg.equals(SETTINGS_PKG))
                continue;
            items.add(HomeItem.app(a));
        }
        return items;
    }
}
