package dev.hyper.launcher;

import android.app.Activity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import dev.hyper.launcher.ui.AppCard;
import dev.hyper.launcher.ui.Ui;

/**
 * The app library: a frosted dock of favourites (in their Home order), then
 * everything else in a grid aligned beneath it. The screen takes on the colour of the focused app and
 * tiles tip towards the direction of travel. Hold OK for options.
 */
final class AppsTab extends ScrollView implements Tab {

    private static final int SMALL = AppDock.PER_SCREEN;
    private static final float TILT = 11f;

    private final Activity activity;
    private final Runnable changed;
    private final Consumer<AppEntry> ambient;
    private final LinearLayout content;
    private final List<List<View>> rows = new ArrayList<>();
    private String signature = "";
    private String lastPkg;
    private final int[] lastAt = {-1, -1};

    AppsTab(Activity a, Runnable changed, Consumer<AppEntry> ambient) {
        super(a);
        activity = a;
        this.changed = changed;
        this.ambient = ambient;
        setVerticalScrollBarEnabled(false);
        setFocusable(false);
        content = new LinearLayout(a);
        content.setOrientation(LinearLayout.VERTICAL);
        Ui.unclip(content);
        int edge = dp(HomeRow.EDGE_DP);
        content.setPadding(0, dp(22), 0, dp(60));
        addView(content);
    }

    /** Rebuilds only when the apps or pins differ, keeping focus on the same app. */
    void bind(List<AppEntry> apps) {
        List<String> pins = PinnedApps.load(Prefs.of(activity));
        StringBuilder s = new StringBuilder(pins.toString());
        s.append(Prefs.of(activity).getBoolean(Prefs.APPS_LABELS, false));
        for (AppEntry a : apps) s.append(a.pkg).append(a.label).append(',');
        if (s.toString().equals(signature)) return;
        signature = s.toString();

        View focus = activity.getCurrentFocus();
        boolean held = cardAt(focus) != null;
        String heldPkg = held ? ((AppEntry) focus.getTag()).pkg : null;

        List<AppEntry> favourites = new ArrayList<>(), others = new ArrayList<>(apps);
        for (String pkg : pins)
            for (AppEntry a : apps)
                if (a.pkg.equals(pkg)) {
                    favourites.add(a);
                    others.remove(a);
                }
        content.removeAllViews();
        rows.clear();
        if (!favourites.isEmpty()) dock(favourites);
        if (!others.isEmpty())
            section(favourites.isEmpty() ? "All apps" : "More apps", others);

        if (held) {
            View again = find(heldPkg);
            if (again == null && !rows.isEmpty()) again = rows.get(0).get(0);
            if (again != null) again.requestFocus();
        }
    }

    private void dock(List<AppEntry> apps) {
        AppDock dock = new AppDock(activity);
        int width = AppDock.tileWidth(activity);
        for (AppEntry app : apps) {
            AppCard card = card(app, width);
            dock.add(card, () -> focused(card, app));
        }
        rows.add(dock.cards);
        content.addView(dock);
    }

    private void section(String title, List<AppEntry> apps) {
        TextView name = Ui.text(activity, title, 13, Ui.DIM);
        name.setTypeface(Ui.medium());
        int edge = dp(HomeRow.EDGE_DP + AppDock.PAD_DP);
        name.setPadding(edge, dp(22), 0, dp(12));
        content.addView(name);

        GridLayout grid = new GridLayout(activity);
        grid.setColumnCount(SMALL);
        Ui.unclip(grid);
        grid.setPadding(edge, 0, edge, 0);
        int width = AppDock.tileWidth(activity);
        List<View> row = null;
        for (int i = 0; i < apps.size(); i++) {
            if (i % SMALL == 0) {
                row = new ArrayList<>();
                rows.add(row);
            }
            AppEntry app = apps.get(i);
            AppCard card = card(app, width);
            card.setOnFocusChangeListener((v, has) -> {
                if (has) focused(card, app);
            });
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.setMargins(0, 0, i % SMALL == SMALL - 1 ? 0 : dp(HomeRow.GAP_DP), dp(14));
            grid.addView(card, lp);
            row.add(card);
        }
        content.addView(grid);
    }

    private void focused(AppCard card, AppEntry app) {
        lastPkg = app.pkg;
        tilt(card);
        reveal(card);
        ambient.accept(app);
    }

    /** Scrolled tiles must disappear below the top bar, not slide over it. */
    @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
        super.onSizeChanged(w, h, oldW, oldH);
        setClipBounds(new android.graphics.Rect(0, 0, w, h));
    }

    private AppCard card(AppEntry app, int width) {
        AppCard card = new AppCard(activity, width, app.label);
        if (Prefs.of(activity).getBoolean(Prefs.APPS_LABELS, false)) card.showCaptionAlways();
        card.setApp(app.banner, app.icon);
        card.setTag(app);
        card.art.setCameraDistance(dp(4000));
        card.setOnClickListener(v -> AppActions.launch(activity, app));
        card.setOnLongClickListener(v -> {
            AppActions.showMenu(activity, card, app, changed, null);
            return true;
        });
        return card;
    }

    /** The tile arrives tipped towards where focus came from, then settles. */
    private void tilt(AppCard card) {
        int[] at = cardAt(card);
        if (at == null) return;
        if (lastAt[0] >= 0) {
            card.art.setRotationY(-TILT * Integer.signum(at[1] - lastAt[1]));
            card.art.setRotationX(TILT * Integer.signum(at[0] - lastAt[0]));
        }
        lastAt[0] = at[0];
        lastAt[1] = at[1];
        card.post(() -> card.art.animate().rotationX(0).rotationY(0)
                .setDuration(420).setInterpolator(Ui.EASE).start());
    }

    /**
     * Scrolls only when the focused tile wouldn't fit, and then far enough to
     * clear the whole shelf, so nothing is ever left half cut under the bar.
     */
    private void reveal(View card) {
        post(() -> {
            android.graphics.Rect r = new android.graphics.Rect(
                    0, 0, card.getWidth(), card.getHeight());
            offsetDescendantRectToMyCoords(card, r);
            int bottom = r.bottom + dp(18);
            if (bottom <= getHeight()) {
                smoothScrollTo(0, 0);
                return;
            }
            int clear = content.getChildCount() > 1 ? content.getChildAt(1).getTop() : 0;
            smoothScrollTo(0, Math.max(clear, bottom - getHeight()));
        });
    }

    private int[] cardAt(View v) {
        for (int r = 0; r < rows.size(); r++) {
            int i = rows.get(r).indexOf(v);
            if (i >= 0) return new int[]{r, i};
        }
        return null;
    }

    private View find(String pkg) {
        for (List<View> row : rows)
            for (View card : row)
                if (((AppEntry) card.getTag()).pkg.equals(pkg)) return card;
        return null;
    }

    @Override public View view() {
        return this;
    }

    @Override public boolean enter() {
        if (rows.isEmpty()) return false;
        View target = find(lastPkg);
        return (target != null ? target : rows.get(0).get(0)).requestFocus();
    }

    @Override public void visible(boolean shown) {
        if (!shown) {
            lastPkg = null;
            lastAt[0] = lastAt[1] = -1;
            postDelayed(() -> scrollTo(0, 0), 300);
            return;
        }
        if (rows.isEmpty()) return;
        ambient.accept((AppEntry) rows.get(0).get(0).getTag());
        int n = 0;
        for (List<View> row : rows)
            for (View card : row) {
                card.setAlpha(0f);
                card.setTranslationY(dp(22));
                card.animate().alpha(1f).translationY(0)
                        .setStartDelay(60 + Math.min(n++, 12) * 26L)
                        .setDuration(380).setInterpolator(Ui.EASE).start();
            }
    }

    @Override public boolean move(int code, View focus) {
        int[] at = cardAt(focus);
        if (at == null) return false;
        int r = at[0], i = at[1];
        if (code == KeyEvent.KEYCODE_DPAD_LEFT) {
            if (i == 0) return false;
            rows.get(r).get(i - 1).requestFocus();
        } else if (code == KeyEvent.KEYCODE_DPAD_RIGHT) {
            if (i + 1 < rows.get(r).size()) rows.get(r).get(i + 1).requestFocus();
        } else {
            int to = r + (code == KeyEvent.KEYCODE_DPAD_UP ? -1 : 1);
            if (to < 0) return false;
            if (to < rows.size()) nearest(rows.get(to), focus).requestFocus();
        }
        return true;
    }

    /** The tile closest sideways on screen, as the two sizes don't line up. */
    private static View nearest(List<View> row, View from) {
        int centre = centreX(from);
        View best = row.get(0);
        for (View v : row)
            if (Math.abs(centreX(v) - centre) < Math.abs(centreX(best) - centre)) best = v;
        return best;
    }

    private static int centreX(View v) {
        int[] at = new int[2];
        v.getLocationOnScreen(at);
        return at[0] + v.getWidth() / 2;
    }

    private int dp(float v) {
        return Ui.dp(activity, v);
    }
}
