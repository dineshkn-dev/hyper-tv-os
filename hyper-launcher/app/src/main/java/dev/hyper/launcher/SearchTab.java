package dev.hyper.launcher;

import android.app.Activity;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

import dev.hyper.launcher.ui.AppCard;
import dev.hyper.launcher.ui.SearchField;
import dev.hyper.launcher.ui.Ui;

/**
 * Spotlight-style search in place: a field and microphone, an A–Z keyboard
 * that unfolds on demand, and results that settle in as you type.
 */
final class SearchTab extends LinearLayout implements Tab {

    private final Activity activity;
    private final Consumer<WatchNextItem> resume;
    private final Runnable changed;
    private final SearchField field;
    private final VoiceInput voice;
    private final SearchKeyboard keyboard;
    private final LinearLayout results;
    private boolean open;
    private final HomeRow appRow, watchRow;
    private final TextView nothing;
    private final StringBuilder query = new StringBuilder();

    private List<AppEntry> apps = new ArrayList<>(), pinned = new ArrayList<>();
    private List<WatchNextItem> watching = new ArrayList<>();
    private String shownApps = "", shownWatch = "";
    private String failure;

    SearchTab(Activity a, Consumer<WatchNextItem> resume, Runnable changed) {
        super(a);
        activity = a;
        this.resume = resume;
        this.changed = changed;
        setOrientation(VERTICAL);
        Ui.unclip(this);

        field = new SearchField(a, R.drawable.ic_search, R.drawable.ic_mic,
                "Search apps and shows");
        voice = new VoiceInput(a, new VoiceInput.Listener() {
            @Override public void listening() {
                field.setListening(true);
            }
            @Override public void level(float level) {
                field.level(level);
            }
            @Override public void heard(String text, boolean done) {
                setQuery(text);
            }
            @Override public void failed(String message) {
                failure = message;
            }
            @Override public void ended() {
                field.setListening(false);
                if (failure != null) field.notice(failure);
                failure = null;
            }
        });
        field.mic().setOnClickListener(v -> {
            if (voice.active()) {
                voice.stop();
                field.setListening(false);
            } else {
                listen();
            }
        });
        LayoutParams fp = new LayoutParams(Ui.dp(a, 588), Ui.dp(a, 80));
        fp.gravity = Gravity.CENTER_HORIZONTAL;
        fp.topMargin = Ui.dp(a, 2);
        addView(field, fp);

        field.input().setOnClickListener(v -> openKeyboard());

        // The keyboard sits behind the results, which slide down to uncover it.
        FrameLayout stage = new FrameLayout(a);
        Ui.unclip(stage);
        keyboard = new SearchKeyboard(a, new SearchKeyboard.Listener() {
            @Override public void type(char ch) {
                SearchTab.this.type(ch);
            }
            @Override public void erase() {
                SearchTab.this.erase();
            }
            @Override public void done() {
                if (!enterResults()) closeKeyboard(true);
            }
        });
        keyboard.setVisibility(INVISIBLE);
        FrameLayout.LayoutParams kp = new FrameLayout.LayoutParams(
                -2, Ui.dp(a, SearchKeyboard.HEIGHT_DP), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        stage.addView(keyboard, kp);
        results = new LinearLayout(a);
        results.setOrientation(VERTICAL);
        Ui.unclip(results);
        stage.addView(results, new FrameLayout.LayoutParams(-1, -2));
        addView(stage, new LayoutParams(-1, 0, 1f));

        appRow = new HomeRow(a, "Suggested");
        LayoutParams ap = new LayoutParams(-1, -2);
        ap.topMargin = Ui.dp(a, 18);
        results.addView(appRow, ap);
        watchRow = new HomeRow(a, "Continue watching");
        LayoutParams wp = new LayoutParams(-1, -2);
        wp.topMargin = Ui.dp(a, 6);
        results.addView(watchRow, wp);
        nothing = Ui.text(a, "", 14, Ui.DIM);
        nothing.setGravity(Gravity.CENTER);
        nothing.setVisibility(GONE);
        results.addView(nothing, new LayoutParams(-1, Ui.dp(a, 80)));
    }

    void bind(List<AppEntry> all, List<AppEntry> home, List<WatchNextItem> next) {
        apps = all;
        pinned = home;
        watching = next;
        update();
    }

    private void openKeyboard() {
        if (!open) {
            open = true;
            field.setTyping(true);
            keyboard.animate().cancel();
            keyboard.setVisibility(VISIBLE);
            keyboard.setAlpha(0f);
            keyboard.setScaleX(0.9f);
            keyboard.setScaleY(0.82f);
            keyboard.setTranslationY(-Ui.dp(activity, 18));
            keyboard.setPivotY(0);
            keyboard.animate().alpha(1f).scaleX(1f).scaleY(1f).translationY(0)
                    .setStartDelay(40).setDuration(360).setInterpolator(Ui.EASE)
                    .withEndAction(() -> keyboard.animate().setStartDelay(0)).start();
            results.animate().translationY(Ui.dp(activity, SearchKeyboard.HEIGHT_DP))
                    .setDuration(380).setInterpolator(Ui.EASE).start();
        }
        keyboard.enter();
    }

    /** Folds the keyboard away; {@code refocus} returns focus to the field. */
    private void closeKeyboard(boolean refocus) {
        if (refocus) field.input().requestFocus();
        if (!open) return;
        open = false;
        field.setTyping(false);
        keyboard.animate().cancel();
        keyboard.animate().alpha(0f).scaleX(0.94f).scaleY(0.86f)
                .translationY(-Ui.dp(activity, 12)).setStartDelay(0).setDuration(180)
                .withEndAction(() -> keyboard.setVisibility(INVISIBLE)).start();
        results.animate().translationY(0).setDuration(340).setInterpolator(Ui.EASE).start();
    }

    private HomeRow firstRow() {
        return appRow.getVisibility() == VISIBLE ? appRow
                : watchRow.getVisibility() == VISIBLE ? watchRow : null;
    }

    private boolean enterResults() {
        HomeRow first = firstRow();
        if (first == null) return false;
        first.target().requestFocus();
        closeKeyboard(false);
        return true;
    }

    @Override public boolean back() {
        if (!open) return false;
        closeKeyboard(true);
        return true;
    }

    static final int REQ_MIC = 42;

    /** Starts voice search, asking for the microphone the first time. */
    void listen() {
        if (activity.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            activity.requestPermissions(
                    new String[]{android.Manifest.permission.RECORD_AUDIO}, REQ_MIC);
            return;
        }
        setQuery("");
        field.setListening(true);
        ArrayList<String> names = new ArrayList<>();
        for (AppEntry a : apps) names.add(a.label.toString());
        for (WatchNextItem w : watching) if (names.size() < 80) names.add(w.title);
        voice.start(names);
    }

    void permission(boolean granted) {
        if (granted) listen();
        else field.notice("Microphone access was not allowed");
    }

    private void setQuery(String text) {
        query.setLength(0);
        query.append(text, 0, Math.min(40, text.length()));
        field.setQuery(query.toString());
        update();
    }

    /** Typing takes over from the microphone. */
    private void stopListening() {
        if (!voice.active()) return;
        voice.stop();
        field.setListening(false);
    }

    void type(char ch) {
        stopListening();
        if (query.length() >= 40 || (ch == ' ' && query.length() == 0)) return;
        query.append(ch);
        field.setQuery(query.toString());
        update();
    }

    void erase() {
        stopListening();
        if (query.length() == 0) return;
        query.setLength(query.length() - 1);
        field.setQuery(query.toString());
        update();
    }

    private void update() {
        String q = query.toString().trim().toLowerCase(Locale.getDefault());
        List<AppEntry> found = new ArrayList<>();
        List<WatchNextItem> shows = new ArrayList<>();
        if (q.isEmpty()) {
            found.addAll(pinned);
            shows.addAll(watching);
        } else {
            // Names that start with the query come before names that merely contain it.
            for (AppEntry a : apps)
                if (lower(a.label).startsWith(q)) found.add(a);
            for (AppEntry a : apps)
                if (!found.contains(a) && lower(a.label).contains(q)) found.add(a);
            for (WatchNextItem w : watching)
                if (lower(w.title).contains(q) || lower(w.meta).contains(q)) shows.add(w);
        }
        if (found.size() > 14) found = found.subList(0, 14);
        if (shows.size() > 10) shows = shows.subList(0, 10);
        appRow.setTitle(q.isEmpty() ? "Suggested" : "Apps");

        // Replacing a focused card would throw focus out of the page, so park it
        // on the keyboard and bring it back to the same result afterwards.
        View focus = activity.getCurrentFocus();
        HomeRow held = appRow.cards.contains(focus) ? appRow
                : watchRow.cards.contains(focus) ? watchRow : null;
        int heldAt = held == null ? -1 : held.cards.indexOf(focus);
        String heldKey = held == null ? null : held.keyAt(heldAt);

        StringBuilder a = new StringBuilder(), w = new StringBuilder();
        for (AppEntry e : found) a.append(e.pkg).append(',');
        for (WatchNextItem e : shows) w.append(e.packageName).append(e.title).append(',');
        if (!a.toString().equals(shownApps)) {
            shownApps = a.toString();
            if (held == appRow) field.input().requestFocus();
            appRow.clear();
            int width = HomeRow.cardWidth(activity, HomeRow.APPS_PER_SCREEN);
            for (AppEntry app : found) {
                AppCard card = new AppCard(activity, width, app.label);
                card.setApp(app.banner, app.icon);
                card.setTag(app);
                card.setOnClickListener(v -> AppActions.launch(activity, app));
                card.setOnLongClickListener(v -> {
                    AppActions.showMenu(activity, card, app, changed, null);
                    return true;
                });
                appRow.add(app.pkg, card, () -> {});
                settle(card, appRow.cards.size() - 1);
            }
            appRow.rewind();
        }
        if (!w.toString().equals(shownWatch)) {
            shownWatch = w.toString();
            if (held == watchRow) field.input().requestFocus();
            watchRow.clear();
            int width = HomeRow.cardWidth(activity, HomeRow.APPS_PER_SCREEN - 2);
            for (WatchNextItem item : shows) {
                AppCard card = WatchCard.create(activity, width, item);
                card.setOnClickListener(v -> resume.accept(item));
                watchRow.add(item.packageName + item.title, card, () -> {});
                settle(card, watchRow.cards.size() - 1);
            }
            watchRow.rewind();
        }
        appRow.setVisibility(found.isEmpty() ? GONE : VISIBLE);
        watchRow.setVisibility(shows.isEmpty() ? GONE : VISIBLE);
        boolean none = !q.isEmpty() && found.isEmpty() && shows.isEmpty();
        nothing.setText("No results for “" + query + "”");
        nothing.setVisibility(none ? VISIBLE : GONE);
        if (held != null && !held.cards.isEmpty() && held.getVisibility() == VISIBLE
                && !held.cards.contains(activity.getCurrentFocus())) {
            int at = held.indexOf(heldKey);
            held.remembered = at >= 0 ? at : heldAt;
            held.target().requestFocus();
        }
    }

    /** Results rise into place one after another. */
    private void settle(View card, int index) {
        card.setAlpha(0f);
        card.setTranslationY(Ui.dp(activity, 16));
        card.animate().alpha(1f).translationY(0).setStartDelay(Math.min(index, 7) * 28L)
                .setDuration(340).setInterpolator(Ui.EASE).start();
    }

    private static String lower(CharSequence s) {
        return s.toString().toLowerCase(Locale.getDefault());
    }

    @Override public View view() {
        return this;
    }

    @Override public boolean enter() {
        return open ? keyboard.enter() : field.input().requestFocus();
    }

    @Override public void visible(boolean shown) {
        if (!shown) stopListening();
        field.setActive(shown);
        if (shown) {
            for (int i = 0; i < appRow.cards.size(); i++) settle(appRow.cards.get(i), i + 2);
            for (int i = 0; i < watchRow.cards.size(); i++) settle(watchRow.cards.get(i), i + 4);
        } else if (query.length() > 0) {
            query.setLength(0);
            field.setQuery("");
            update();
        }
        if (!shown) {
            closeKeyboard(false);
            keyboard.reset();
        }
    }

    /** Leaving for an app keeps the query, results and focus for the return. */
    @Override public void paused() {
        if (getAlpha() == 0f) return;
        stopListening();
        field.rest();
    }

    @Override public void resumed() {
        if (getVisibility() == VISIBLE) field.wake();
    }

    /**
     * Field and microphone share the top line; below them are the keyboard when
     * open, then the result rows.
     */
    @Override public boolean move(int code, View focus) {
        if (focus == field.input() || focus == field.mic()) {
            if (code == KeyEvent.KEYCODE_DPAD_UP) return false;
            if (code == KeyEvent.KEYCODE_DPAD_RIGHT) field.mic().requestFocus();
            else if (code == KeyEvent.KEYCODE_DPAD_LEFT) field.input().requestFocus();
            else if (open) keyboard.enter();
            else enterResults();
            return true;
        }
        if (keyboard.owns(focus)) {
            int leave = keyboard.move(code, focus);
            if (leave < 0) field.input().requestFocus();
            else if (leave > 0) enterResults();
            return true;
        }
        HomeRow row = appRow.cards.contains(focus) ? appRow
                : watchRow.cards.contains(focus) ? watchRow : null;
        if (row == null) return false;
        int i = row.cards.indexOf(focus);
        if (code == KeyEvent.KEYCODE_DPAD_LEFT) {
            if (i > 0) row.cards.get(i - 1).requestFocus();
        } else if (code == KeyEvent.KEYCODE_DPAD_RIGHT) {
            if (i + 1 < row.cards.size()) row.cards.get(i + 1).requestFocus();
        } else if (code == KeyEvent.KEYCODE_DPAD_UP) {
            if (row == watchRow && appRow.getVisibility() == VISIBLE)
                appRow.target().requestFocus();
            else field.input().requestFocus();
        } else if (row == appRow && watchRow.getVisibility() == VISIBLE) {
            watchRow.target().requestFocus();
        }
        return true;
    }
}
