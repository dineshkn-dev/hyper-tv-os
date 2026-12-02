package dev.hyper.launcher;

import android.app.Activity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.GridLayout;
import android.widget.ScrollView;

import java.util.ArrayList;
import java.util.List;

import dev.hyper.launcher.ui.AppCard;
import dev.hyper.launcher.ui.Ui;

/** The app library, in place under the top bar. Hold OK for options. */
final class AppsTab extends ScrollView implements Tab {

    private static final int COLUMNS = 5;

    private final Activity activity;
    private final Runnable changed;
    private final GridLayout grid;
    private final List<AppCard> cards = new ArrayList<>();
    private String signature = "";
    private int last;

    AppsTab(Activity a, Runnable changed) {
        super(a);
        activity = a;
        this.changed = changed;
        setVerticalScrollBarEnabled(false);
        setFocusable(false);
        grid = new GridLayout(a);
        grid.setColumnCount(COLUMNS);
        Ui.unclip(grid);
        int edge = Ui.dp(a, HomeRow.EDGE_DP);
        grid.setPadding(edge, Ui.dp(a, 22), edge, Ui.dp(a, 40));
        addView(grid);
    }

    /** Rebuilds only when the apps or pins differ, keeping focus on the same app. */
    void bind(List<AppEntry> apps) {
        List<String> pins = PinnedApps.load(Prefs.of(activity));
        StringBuilder s = new StringBuilder(pins.toString());
        for (AppEntry a : apps) s.append(a.pkg).append(a.label).append(',');
        if (s.toString().equals(signature)) return;
        signature = s.toString();

        View focus = activity.getCurrentFocus();
        int held = cards.indexOf(focus);
        String heldPkg = held >= 0 ? ((AppEntry) focus.getTag()).pkg : null;
        grid.removeAllViews();
        cards.clear();
        int width = HomeRow.cardWidth(activity, COLUMNS);
        int gap = Ui.dp(activity, HomeRow.GAP_DP);
        for (AppEntry app : apps) {
            int index = cards.size();
            AppCard card = new AppCard(activity, width, app.label).showCaptionAlways();
            card.setApp(app.banner, app.icon);
            if (pins.contains(app.pkg)) card.setCaption("•  " + app.label);
            card.setTag(app);
            card.setOnClickListener(v -> AppActions.launch(activity, app));
            card.setOnLongClickListener(v -> {
                AppActions.showMenu(activity, card, app, changed, null);
                return true;
            });
            card.setOnFocusChangeListener((v, has) -> {
                if (!has) return;
                last = index;
                post(() -> smoothScrollTo(0, Math.max(0, v.getTop() - Ui.dp(activity, 70))));
            });
            GridLayout.LayoutParams lp = new GridLayout.LayoutParams();
            lp.setMargins(0, 0, index % COLUMNS == COLUMNS - 1 ? 0 : gap, Ui.dp(activity, 18));
            grid.addView(card, lp);
            cards.add(card);
            if (app.pkg.equals(heldPkg)) held = index;
        }
        if (heldPkg != null && !cards.isEmpty())
            cards.get(Math.min(held, cards.size() - 1)).requestFocus();
    }

    @Override public View view() {
        return this;
    }

    @Override public boolean enter() {
        if (cards.isEmpty()) return false;
        return cards.get(Math.max(0, Math.min(last, cards.size() - 1))).requestFocus();
    }

    @Override public void visible(boolean shown) {
        if (!shown) {
            last = 0;
            postDelayed(() -> scrollTo(0, 0), 300);
        }
    }

    @Override public boolean move(int code, View focus) {
        int i = cards.indexOf(focus);
        if (i < 0) return false;
        int next = i;
        if (code == KeyEvent.KEYCODE_DPAD_UP) {
            if (i < COLUMNS) return false;
            next = i - COLUMNS;
        } else if (code == KeyEvent.KEYCODE_DPAD_DOWN) {
            if (i / COLUMNS < (cards.size() - 1) / COLUMNS)
                next = Math.min(i + COLUMNS, cards.size() - 1);
        } else if (code == KeyEvent.KEYCODE_DPAD_LEFT) {
            if (i % COLUMNS == 0) return false;
            next = i - 1;
        } else if (i % COLUMNS < COLUMNS - 1 && i + 1 < cards.size()) {
            next = i + 1;
        }
        if (next != i) cards.get(next).requestFocus();
        return true;
    }
}
