package dev.hyper.launcher;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.net.ConnectivityManager;
import android.net.Network;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import dev.hyper.launcher.ui.AppCard;
import dev.hyper.launcher.ui.BarGlass;
import dev.hyper.launcher.ui.Ui;
import dev.hyper.launcher.update.UpdatePrompt;
import dev.hyper.launcher.update.UpdateScreen;
import dev.hyper.launcher.update.Updates;

/**
 * Cinematic home: the focused item's artwork fills the screen, with the
 * pinned-app and Continue Watching rows floating over it.
 */
public final class HomeActivity extends Activity {

    private static final int REQ_TV_LISTINGS = 41;
    private static final String PERM_TV = "android.permission.READ_TV_LISTINGS";
    private static final String ALL_APPS = "hyper:all-apps";

    private Backdrop backdrop;
    private HeroPanel hero;
    private HomeTopBar topBar;
    private HomeRow continueRow, appRow;
    private BarGlass glass;
    private AppsTab appsTab;
    private SearchTab searchTab;
    private final Tab[] tabs = new Tab[3];
    private int tab, wantedTab;
    private final Runnable switchTab = () -> show(wantedTab);

    private String appSignature, continueSignature;
    private boolean askedTvListings;
    private boolean userMoved;
    private View lastTop;
    private AppMover mover;
    /** Redraws the artwork for whatever Home last focused. */
    private Runnable homeArt;
    private int generation;

    private static final long SETTLE_MS = 350;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable refresh = this::reload;
    /** How often Home looks for a newly downloaded update to announce. */
    private static final long OFFER_MS = 6_000;
    private TextView updateBanner;
    private final BroadcastReceiver screenOff = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            Updates.slept(c);
        }
    };
    private final Runnable offerUpdate = this::offerUpdate;
    /**
     * When the TV wakes, the TCL framework can flag this window "screen off" and stop
     * drawing it for good, though input keeps arriving. Notice and rebuild the window.
     */
    private static final long FROZEN_CHECK_MS = 4_000;
    private long lastDraw;
    private final Runnable frozenCheck = new Runnable() {
        @Override public void run() {
            View decor = getWindow().getDecorView();
            long asked = android.os.SystemClock.uptimeMillis();
            decor.invalidate();
            handler.postDelayed(() -> frozenVerdict(asked), 1_500);
        }
    };
    private boolean drawWatch;
    private void frozenVerdict(long asked) {
        if (!drawWatch) return;
        boolean live = hasWindowFocus()
                && getSystemService(android.os.PowerManager.class).isInteractive();
        if (live && lastDraw < asked) {
            android.util.Log.w("HyperHome", "Window stopped drawing; recreating");
            recreate();
        } else {
            handler.postDelayed(frozenCheck, FROZEN_CHECK_MS);
        }
    }
    /** Apps publish progress while Home is showing: pick it up as it happens. */
    private android.database.ContentObserver watching;
    private final Runnable tick = new Runnable() {
        @Override public void run() {
            topBar.updateWeather();
            handler.postDelayed(this, 10_000L);
        }
    };
    private final ConnectivityManager.NetworkCallback network =
            new ConnectivityManager.NetworkCallback() {
        @Override public void onAvailable(Network n) {
            handler.post(() -> {
                topBar.updateNetwork();
                topBar.updateWeather();
            });
        }
        @Override public void onLost(Network n) {
            handler.post(topBar::updateNetwork);
        }
    };
    private final BroadcastReceiver packages = new BroadcastReceiver() {
        @Override public void onReceive(Context c, Intent i) {
            appSignature = null;
            reload();
        }
    };

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        Housekeeping.run(this);
        Updates.schedule(this);
        FrameLayout root = new FrameLayout(this);
        Ui.unclip(root);
        backdrop = new Backdrop(this);
        root.addView(backdrop, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        Ui.unclip(column);
        column.setPadding(0, Ui.dp(this, 20), 0, 0);
        topBar = new HomeTopBar(this);
        glass = new BarGlass(this, backdrop);
        root.addView(glass, new FrameLayout.LayoutParams(-1, -1));
        glass.setGroups(topBar.groups(), topBar.home());
        backdrop.setOnSwap(() -> glass.artworkChanged(480));
        column.addView(topBar, new LinearLayout.LayoutParams(-1, -2));
        FrameLayout pages = new FrameLayout(this);
        Ui.unclip(pages);
        column.addView(pages, new LinearLayout.LayoutParams(-1, 0, 1f));
        tabs[0] = homeTab();
        appsTab = new AppsTab(this, this::refreshAll, app -> backdrop.show("library:" + app.pkg,
                null, app.banner != null ? app.banner : app.icon));
        tabs[1] = appsTab;
        searchTab = new SearchTab(this, this::resume, this::refreshAll);
        tabs[2] = searchTab;
        for (int i = 0; i < tabs.length; i++) {
            pages.addView(tabs[i].view(), new FrameLayout.LayoutParams(-1, -1));
            if (i > 0) tabs[i].view().setVisibility(View.INVISIBLE);
        }
        mover = new AppMover(appRow);
        root.addView(column, new FrameLayout.LayoutParams(-1, -1));
        topBar.setTabs(new HomeTopBar.Tabs() {
            @Override public void focused(int index) {
                // A short pause, so passing over a tab doesn't flash its page.
                wantedTab = index;
                handler.removeCallbacks(switchTab);
                handler.postDelayed(switchTab, 110);
            }
            @Override public void chosen(int index) {
                openTab(index);
            }
        });
        updateBanner = Ui.pill(this, "", Ui.SMOKE);
        Ui.setIcon(updateBanner, R.drawable.ic_info, true);
        updateBanner.setVisibility(View.GONE);
        updateBanner.setOnClickListener(v -> {
            Updates.Ready update = Updates.ready(this);
            if (update != null) UpdatePrompt.show(this, update);
        });
        FrameLayout.LayoutParams banner = new FrameLayout.LayoutParams(
                -2, Ui.dp(this, 36), android.view.Gravity.TOP | android.view.Gravity.END);
        banner.topMargin = Ui.dp(this, 84);
        banner.setMarginEnd(Ui.dp(this, 44));
        root.addView(updateBanner, banner);
        registerReceiver(screenOff, new IntentFilter(Intent.ACTION_SCREEN_OFF));
        setContentView(root);
        getWindow().setBackgroundDrawable(null);
        root.getViewTreeObserver().addOnDrawListener(
                () -> lastDraw = android.os.SystemClock.uptimeMillis());
        // One highlight follows focus along the top bar.
        root.getViewTreeObserver().addOnGlobalFocusChangeListener((old, now) -> {
            if (!topBar.focusables().contains(now)) glass.focus(null);
            else glass.post(() -> {
                if (now.isFocused()) glass.focus(now);
            });
        });
        topBar.addOnLayoutChangeListener((v, l, t, r, b2, ol, ot, or, ob) ->
                glass.post(glass::refit));

        // Draw the last known rows on the first frame; onResume refreshes them.
        HomeCache.Snapshot last = HomeCache.load(this, canShowContinue());
        if (last.apps.isEmpty() && last.watchNext.isEmpty()) hero.show("", "", "", "");
        else bind(PinnedApps.resolve(Prefs.of(this), last.apps), last.watchNext);
    }

    /* ---------------- tabs ---------------- */

    private Tab homeTab() {
        LinearLayout page = new LinearLayout(this) {
            @Override public boolean hasOverlappingRendering() {
                return false;
            }
        };
        page.setOrientation(LinearLayout.VERTICAL);
        Ui.unclip(page);
        page.setPadding(0, 0, 0, Ui.dp(this, 16));
        hero = new HeroPanel(this);
        page.addView(hero, new LinearLayout.LayoutParams(-1, 0, 1f));
        appRow = new HomeRow(this, "Your apps");
        page.addView(appRow, new LinearLayout.LayoutParams(-1, -2));
        continueRow = new HomeRow(this, "Continue watching");
        continueRow.setVisibility(View.GONE);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = Ui.dp(this, 6);
        page.addView(continueRow, lp);
        return new Tab() {
            @Override public View view() {
                return page;
            }
            @Override public boolean enter() {
                View first = appRow.target();
                return first != null && first.requestFocus();
            }
            @Override public boolean move(int code, View focus) {
                return moveHome(code, focus);
            }
        };
    }

    /** Cross-slides to another page without moving focus. */
    private void show(int index) {
        handler.removeCallbacks(switchTab);
        if (index == tab) return;
        View from = tabs[tab].view(), to = tabs[index].view();
        float shift = Ui.dp(this, index > tab ? 40 : -40);
        tabs[tab].visible(false);
        tab = index;
        wantedTab = index;
        from.animate().cancel();
        to.animate().cancel();
        from.animate().alpha(0f).translationX(-shift).setDuration(160)
                .withEndAction(() -> from.setVisibility(View.INVISIBLE)).start();
        to.setVisibility(View.VISIBLE);
        to.setAlpha(0f);
        to.setTranslationX(shift);
        to.animate().alpha(1f).translationX(0).setStartDelay(60).setDuration(360)
                .setInterpolator(Ui.EASE)
                .withEndAction(() -> to.animate().setStartDelay(0)).start();
        tabs[index].visible(true);
        offerUpdate();
        glass.select(topBar.tab(index));
        // Off Home the artwork recedes so the page reads on near-black.
        // Home shows artwork in full, Apps a colour ambience, Search stays quiet.
        backdrop.strength(index == 0 ? 1f : index == 1 ? 0.8f : 0.28f);
        if (index == 0 && homeArt != null) homeArt.run();
    }

    private void openTab(int index) {
        show(index);
        tabs[index].enter();
    }

    private void refreshAll() {
        appSignature = null;
        reload();
    }

    @Override protected void onResume() {
        super.onResume();
        dev.hyper.launcher.update.Updates.returned(this);
        IntentFilter f = new IntentFilter();
        f.addAction(Intent.ACTION_PACKAGE_ADDED);
        f.addAction(Intent.ACTION_PACKAGE_REMOVED);
        f.addAction(Intent.ACTION_PACKAGE_CHANGED);
        f.addDataScheme("package");
        if (Build.VERSION.SDK_INT >= 33)
            registerReceiver(packages, f, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(packages, f);
        getSystemService(ConnectivityManager.class).registerDefaultNetworkCallback(network);
        topBar.refresh();
        tabs[tab].resumed();
        handler.postDelayed(tick, 10_000L);
        lastDraw = android.os.SystemClock.uptimeMillis();
        drawWatch = true;
        handler.postDelayed(frozenCheck, FROZEN_CHECK_MS);
        watching = new android.database.ContentObserver(handler) {
            @Override public void onChange(boolean self) {
                // Players write often: gather a burst into one reload.
                handler.removeCallbacks(refresh);
                handler.postDelayed(refresh, 1_000);
            }
        };
        try {
            getContentResolver().registerContentObserver(
                    android.media.tv.TvContract.WatchNextPrograms.CONTENT_URI, true, watching);
        } catch (SecurityException withoutAccess) {
            // The next return to Home still reloads.
        }
        // Let the return transition finish before competing with it for the CPU.
        handler.postDelayed(refresh, SETTLE_MS);
        String updated = Updates.justUpdated(this);
        if (updated != null)
            HyperToast.show(this, R.drawable.ic_check, "Updated to Hyper TV OS " + updated);
        // First launch asks for access before anything else competes for the screen.
        if (SetupActivity.needed(this)) startActivity(new Intent(this, SetupActivity.class));
        else if (Updates.poweredOn(this)) UpdateScreen.start(this);
        else if (Updates.due(this)) checkForUpdate();
        offerUpdate();
    }

    private void checkForUpdate() {
        Context app = getApplicationContext();
        new Thread(() -> {
            try {
                Updates.check(app);
            } catch (Exception e) {
                android.util.Log.w("HyperUpdate", "Check failed", e);
            }
        }, "update-check").start();
    }

    /** Announces a downloaded update with a banner on Home; never interrupts. */
    private void offerUpdate() {
        handler.removeCallbacks(offerUpdate);
        Updates.Ready update = Updates.ready(this);
        boolean show = tab == 0 && Updates.shouldPrompt(this, update);
        if (show) updateBanner.setText("Update " + update.version + " available");
        if (!show && updateBanner.isFocused()) topBar.tab(tab).requestFocus();
        updateBanner.setVisibility(show ? View.VISIBLE : View.GONE);
        handler.postDelayed(offerUpdate, OFFER_MS);
    }

    @Override public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= TRIM_MEMORY_UI_HIDDEN) Backdrop.release();
    }

    @Override protected void onDestroy() {
        unregisterReceiver(screenOff);
        super.onDestroy();
    }

    @Override protected void onPause() {
        super.onPause();
        if (mover.active()) {
            mover.end();
            saveOrder();
        }
        handler.removeCallbacks(tick);
        drawWatch = false;
        handler.removeCallbacks(frozenCheck);
        handler.removeCallbacks(refresh);
        handler.removeCallbacks(offerUpdate);
        tabs[tab].paused();
        unregisterReceiver(packages);
        getContentResolver().unregisterContentObserver(watching);
        getSystemService(ConnectivityManager.class).unregisterNetworkCallback(network);
    }

    /** Pressing the Home button while already home returns to the start. */
    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if ((intent.getFlags() & Intent.FLAG_ACTIVITY_BROUGHT_TO_FRONT) == 0) focusStart();
    }

    /** Back climbs out: page, then its tab, then Home. It never leaves the launcher. */
    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        if (tabs[tab].back()) return;
        if (tab == 0) focusStart();
        else if (!topBar.focusables().contains(getCurrentFocus()))
            topBar.tab(tab).requestFocus();
        else topBar.home().requestFocus();
    }

    @Override public void onRequestPermissionsResult(int code, String[] p, int[] results) {
        super.onRequestPermissionsResult(code, p, results);
        if (code == SearchTab.REQ_MIC)
            searchTab.permission(results.length > 0
                    && results[0] == PackageManager.PERMISSION_GRANTED);
        else reload();
    }

    private void focusStart() {
        if (mover.active()) {
            mover.end();
            saveOrder();
        }
        lastTop = null;
        show(0);
        continueRow.rewind();
        appRow.rewind();
        View target = appRow.target();
        if (target != null) target.requestFocus();
    }

    /* ---------------- data ---------------- */

    private boolean canShowContinue() {
        return Prefs.of(this).getBoolean(Prefs.CONTINUE, false)
                && checkSelfPermission(PERM_TV) == PackageManager.PERMISSION_GRANTED;
    }

    private void reload() {
        int request = ++generation;
        boolean wantContinue = Prefs.of(this).getBoolean(Prefs.CONTINUE, false);
        boolean allowed = checkSelfPermission(PERM_TV) == PackageManager.PERMISSION_GRANTED;
        if (wantContinue && !allowed && !askedTvListings) {
            askedTvListings = true;
            requestPermissions(new String[]{PERM_TV}, REQ_TV_LISTINGS);
        }
        Context app = getApplicationContext();
        new Thread(() -> {
            List<AppEntry> apps = AppCatalog.visible(app);
            List<WatchNextItem> next = wantContinue && allowed
                    ? WatchNextRepository.load(app) : new ArrayList<>();
            handler.post(() -> {
                if (request != generation || isDestroyed() || mover.active()) return;
                List<AppEntry> pinned = PinnedApps.resolve(Prefs.of(this), apps);
                // While cards are being replaced, focus must not fall onto a tab
                // pill: that would switch pages under the user.
                topBar.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
                bind(pinned, next);
                appsTab.bind(apps);
                searchTab.bind(apps, pinned, next);
                topBar.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
                HomeCache.save(this, pinned, next);
                // Backgrounds are then already on the TV when a card takes focus.
                List<String> art = new ArrayList<>();
                for (WatchNextItem i : next.subList(0, Math.min(12, next.size())))
                    if (!i.imageUri.isEmpty()) art.add(LargerArt.of(i.imageUri));
                BitmapLoader.prefetch(this, art);
            });
        }, "home-loader").start();
    }

    /** Rebuilds only rows whose contents changed, keeping focus on the same item. */
    private void bind(List<AppEntry> pinned, List<WatchNextItem> next) {
        StringBuilder a = new StringBuilder(labelState());
        for (AppEntry e : pinned) a.append(e.pkg).append(',');
        StringBuilder w = new StringBuilder();
        for (WatchNextItem i : next)
            w.append(watchKey(i)).append(i.progress).append(i.imageUri).append(',');
        boolean appsChanged = !a.toString().equals(appSignature);
        boolean nextChanged = !w.toString().equals(continueSignature);
        if (!appsChanged && !nextChanged) return;
        appSignature = a.toString();
        continueSignature = w.toString();

        HomeRow focusedRow = null;
        String focusedKey = null;
        int focusedIndex = 0;
        View focus = getCurrentFocus();
        for (HomeRow row : new HomeRow[]{continueRow, appRow}) {
            int i = row.cards.indexOf(focus);
            if (i >= 0) {
                focusedRow = row;
                focusedKey = row.keyAt(i);
                focusedIndex = i;
            }
        }
        String keptNext = continueRow.rememberedKey();
        String keptApp = appRow.rememberedKey();
        // Stops Android throwing focus at the top bar while cards are replaced.
        int bar = topBar.getDescendantFocusability();
        topBar.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        if (nextChanged) bindContinue(next);
        if (appsChanged) bindApps(pinned);
        topBar.setDescendantFocusability(bar);
        if (nextChanged) continueRow.remember(keptNext);
        if (appsChanged) appRow.remember(keptApp);

        if (!userMoved && tab == 0) {
            continueRow.rewind();
            appRow.rewind();
            View first = appRow.target();
            if (first != null) first.requestFocus();
        } else if (focusedRow != null && !focusedRow.cards.contains(getCurrentFocus())) {
            int i = focusedRow.indexOf(focusedKey);
            focusedRow.remembered = i >= 0 ? i : focusedIndex;
            View target = focusedRow.target();
            if (target == null) target = appRow.target();
            if (target != null) target.requestFocus();
        }
    }

    private void bindContinue(List<WatchNextItem> next) {
        continueRow.clear();
        continueRow.setVisibility(next.isEmpty() ? View.GONE : View.VISIBLE);
        for (int n = 0; n < next.size(); n++) {
            WatchNextItem item = next.get(n);
            int at = n;
            if (n < 2) backdrop.prepare(artKey(item), item.imageUri);
            AppCard card = WatchCard.create(this,
                    HomeRow.cardWidth(this, HomeRow.WATCH_PER_SCREEN), item);
            card.setOnClickListener(v -> resume(item));
            continueRow.add(watchKey(item), card, () -> {
                hero.show("Resume", item.title, item.meta, item.description);
                homeArt = () -> backdrop.show(artKey(item), item.imageUri,
                        item.appBanner != null ? item.appBanner : item.appIcon);
                homeArt.run();
                // Have the neighbours ready before the D-pad reaches them.
                for (int to : new int[]{at + 1, at - 1, at + 2})
                    if (to >= 0 && to < next.size())
                        backdrop.prepare(artKey(next.get(to)), next.get(to).imageUri);
            });
        }
    }

    private void bindApps(List<AppEntry> pinned) {
        appRow.clear();
        int width = HomeRow.cardWidth(this, HomeRow.APPS_PER_SCREEN);
        for (AppEntry app : pinned) {
            AppCard card = new AppCard(this, width, app.label);
            if (homeLabels()) card.showCaptionAlways();
            card.setApp(app.banner, app.icon);
            card.setOnClickListener(v -> AppActions.launch(this, app));
            card.setOnLongClickListener(v -> {
                menu(card, app);
                return true;
            });
            card.setTag(app);
            appRow.add(app.pkg, card, () -> {
                showAppHero(app);
                homeArt = () -> backdrop.show(app.pkg, null,
                        app.banner != null ? app.banner : app.icon);
                homeArt.run();
            });
        }
        AppCard all = new AppCard(this, width, "All apps");
        if (homeLabels()) all.showCaptionAlways();
        all.image.setImageResource(R.drawable.ic_apps);
        all.image.setScaleType(android.widget.ImageView.ScaleType.CENTER);
        all.setOnClickListener(v -> openTab(1));
        appRow.add(ALL_APPS, all, () -> {
            hero.show("Library", "All apps", "", "Browse, search and pin everything installed.");
            homeArt = () -> backdrop.show(ALL_APPS, null, null);
            homeArt.run();
        });
    }

    private boolean homeLabels() {
        return Prefs.of(this).getBoolean(Prefs.HOME_LABELS, false);
    }

    /** Part of the app row's signature, so changing the setting rebuilds it. */
    private String labelState() {
        return homeLabels() ? "labelled:" : "plain:";
    }

    private static String artKey(WatchNextItem i) {
        return watchKey(i) + i.imageUri;
    }

    private static String watchKey(WatchNextItem i) {
        return i.packageName + "|" + i.title + "|" + i.intentUri;
    }

    private void menu(AppCard card, AppEntry app) {
        AppActions.showMenu(this, card, app, this::refreshAll,
                appRow.cards.contains(card) ? () -> startMove(card, app) : null);
    }

    private void startMove(AppCard card, AppEntry app) {
        // Let the popover's window hand focus back before taking the card.
        card.post(() -> {
            mover.start(card);
            hero.show("Moving", app.label.toString(), "",
                    "Press left or right to move. OK to place, Back to cancel.");
        });
    }

    /** Persists the row's order; pins of apps that aren't installed are kept. */
    private void saveOrder() {
        List<String> order = new ArrayList<>(appRow.keys());
        order.remove(ALL_APPS);
        for (String pkg : PinnedApps.load(Prefs.of(this)))
            if (!order.contains(pkg)) order.add(pkg);
        PinnedApps.save(Prefs.of(this), order);
        StringBuilder signature = new StringBuilder(labelState());
        for (String key : appRow.keys())
            if (!key.equals(ALL_APPS)) signature.append(key).append(',');
        appSignature = signature.toString();
    }

    private void showAppHero(AppEntry app) {
        hero.show("App", app.label.toString(), "", "Press OK to open. Hold OK for options.");
    }

    private void resume(WatchNextItem item) {
        try {
            Intent intent = item.intentUri.isEmpty()
                    ? getPackageManager().getLaunchIntentForPackage(item.packageName)
                    : Intent.parseUri(item.intentUri, Intent.URI_INTENT_SCHEME);
            startActivity(intent);
        } catch (Exception e) {
            HyperToast.show(this, R.drawable.ic_info, "Couldn't resume " + item.title);
        }
    }

    /* ---------------- D-pad ---------------- */

    /**
     * Navigation is an explicit graph (top bar, continue row, app row) so
     * Android's geometric focus search can never jump between sections.
     */
    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        int code = e.getKeyCode();
        if (e.getAction() == KeyEvent.ACTION_DOWN) userMoved = true;
        if (mover.active()) {
            View held = getCurrentFocus();
            mover.handle(e, () -> {
                saveOrder();
                if (held != null && held.getTag() instanceof AppEntry)
                    showAppHero((AppEntry) held.getTag());
            }, () -> {
                if (held != null && held.getTag() instanceof AppEntry)
                    showAppHero((AppEntry) held.getTag());
            });
            return true;
        }
        if (code == KeyEvent.KEYCODE_MENU) {
            View f = getCurrentFocus();
            if (e.getAction() == KeyEvent.ACTION_UP && f instanceof AppCard
                    && f.getTag() instanceof AppEntry)
                menu((AppCard) f, (AppEntry) f.getTag());
            return true;
        }
        if (code == KeyEvent.KEYCODE_SEARCH) {
            if (e.getAction() == KeyEvent.ACTION_UP) {
                openTab(2);
                searchTab.listen();
            }
            return true;
        }
        if (tab == 2 && typed(e)) return true;
        if (code < KeyEvent.KEYCODE_DPAD_UP || code > KeyEvent.KEYCODE_DPAD_RIGHT)
            return super.dispatchKeyEvent(e);
        if (e.getAction() == KeyEvent.ACTION_DOWN) move(code);
        return true;
    }

    /** Lets a real or phone keyboard type straight into search. */
    private boolean typed(KeyEvent e) {
        boolean delete = e.getKeyCode() == KeyEvent.KEYCODE_DEL;
        int ch = e.getUnicodeChar();
        boolean printable = ch >= 32 && ch < 127;
        if (!delete && !printable) return false;
        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            if (delete) searchTab.erase();
            else searchTab.type(Character.toLowerCase((char) ch));
        }
        return true;
    }

    private void move(int code) {
        View focus = getCurrentFocus();
        List<View> bar = topBar.focusables();
        int at = bar.indexOf(focus);
        View next = null;
        boolean banner = updateBanner.getVisibility() == View.VISIBLE;
        if (focus == updateBanner) {
            if (code == KeyEvent.KEYCODE_DPAD_UP) next = topBar.tab(tab);
            else if (code == KeyEvent.KEYCODE_DPAD_DOWN) tabs[tab].enter();
        } else if (at >= 0) {
            lastTop = focus;
            if (code == KeyEvent.KEYCODE_DPAD_LEFT && at > 0) next = bar.get(at - 1);
            else if (code == KeyEvent.KEYCODE_DPAD_RIGHT && at + 1 < bar.size())
                next = bar.get(at + 1);
            else if (code == KeyEvent.KEYCODE_DPAD_DOWN && banner && wantedTab == 0
                    && tab == 0) next = updateBanner;
            else if (code == KeyEvent.KEYCODE_DPAD_DOWN) {
                // Settle on the page being previewed before stepping into it.
                show(wantedTab);
                tabs[tab].enter();
            }
        } else if (focus == null) {
            next = topBar.tab(tab);
        } else if (!tabs[tab].move(code, focus)) {
            // Left edge or top edge: back to the bar, on the control last used.
            boolean remembered = code == KeyEvent.KEYCODE_DPAD_UP && lastTop != null
                    && lastTop.getVisibility() == View.VISIBLE
                    && (tab == 0 || lastTop == topBar.tab(tab));
            next = remembered ? lastTop : topBar.tab(tab);
        }
        if (next != null) next.requestFocus();
        if (at >= 0 || next != null)
            getWindow().getDecorView().playSoundEffect(
                    android.view.SoundEffectConstants.NAVIGATION_DOWN);
    }

    private boolean moveHome(int code, View focus) {
        List<HomeRow> rows = new ArrayList<>();
        for (HomeRow row : new HomeRow[]{appRow, continueRow})
            if (row.getVisibility() == View.VISIBLE && !row.cards.isEmpty()) rows.add(row);
        for (int r = 0; r < rows.size(); r++) {
            int i = rows.get(r).cards.indexOf(focus);
            if (i < 0) continue;
            if (code == KeyEvent.KEYCODE_DPAD_LEFT) {
                if (i == 0) return false;
                rows.get(r).cards.get(i - 1).requestFocus();
            } else if (code == KeyEvent.KEYCODE_DPAD_RIGHT) {
                if (i + 1 < rows.get(r).cards.size())
                    rows.get(r).cards.get(i + 1).requestFocus();
            } else {
                int to = r + (code == KeyEvent.KEYCODE_DPAD_UP ? -1 : 1);
                if (to < 0) return false;
                if (to < rows.size()) rows.get(to).target().requestFocus();
            }
            return true;
        }
        return false;
    }
}
