package dev.hyper.launcher;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

import dev.hyper.launcher.ui.Ui;

/** A compact QWERTY keyboard that unfolds beneath the search field. */
final class SearchKeyboard extends LinearLayout {

    interface Listener {
        void type(char ch);
        void erase();
        void done();
    }

    static final int HEIGHT_DP = 156;
    private static final int KEY_W = 38, KEY_H = 33;
    private static final String[] LETTERS = {"qwertyuiop", "asdfghjkl'", "zxcvbnm.-&"};
    private static final String[] NUMBERS = {"1234567890", "!?:+()@#/*", ",_;\"%$=<>~"};

    private static final String[] SYMBOLS = {".-'&[]{}\\|", "^`.,!?@#$%", "-_=+*/<>()"};

    private final Listener listener;
    private final boolean password;
    private TextView shift;
    private boolean upper;
    private int page;
    private final List<List<TextView>> rows = new ArrayList<>();
    private TextView mode;
    private TextView last;

    SearchKeyboard(Context c, Listener l) {
        this(c, l, false);
    }

    /** With {@code password}, adds shift and a symbols page, and "join". */
    SearchKeyboard(Context c, Listener l, boolean password) {
        super(c);
        listener = l;
        this.password = password;
        setOrientation(VERTICAL);
        setGravity(Gravity.CENTER_HORIZONTAL);
        Ui.unclip(this);
        setPadding(Ui.dp(c, 14), Ui.dp(c, 8), Ui.dp(c, 14), Ui.dp(c, 8));
        setBackground(Ui.rounded(c, 0xF2141416, 24));

        for (int r = 0; r < LETTERS.length; r++) {
            List<TextView> row = line();
            for (int i = 0; i < LETTERS[r].length(); i++) {
                TextView k = key(row, KEY_W);
                k.setOnClickListener(v -> listener.type(k.getText().charAt(0)));
            }
        }
        List<TextView> row = line();
        if (password) {
            shift = key(row, KEY_W * 3 / 2);
            shift.setText("⇧");
            shift.setContentDescription("shift");
            shift.setOnClickListener(v -> {
                upper = !upper;
                page = 0;
                label();
            });
        }
        mode = key(row, password ? KEY_W * 3 / 2 : KEY_W * 2);
        mode.setOnClickListener(v -> {
            page = (page + 1) % (password ? 3 : 2);
            label();
        });
        TextView space = key(row, password ? KEY_W * 3 : KEY_W * 4);
        space.setText("space");
        space.setOnClickListener(v -> listener.type(' '));
        TextView delete = key(row, KEY_W * 2);
        delete.setText("⌫");
        delete.setContentDescription("delete");
        delete.setOnClickListener(v -> listener.erase());
        TextView done = key(row, KEY_W * 2);
        done.setText(password ? "join" : "done");
        done.setOnClickListener(v -> listener.done());
        label();
        last = rows.get(0).get(0);
    }

    private List<TextView> line() {
        LinearLayout line = new LinearLayout(getContext());
        line.setGravity(Gravity.CENTER);
        Ui.unclip(line);
        addView(line, new LayoutParams(-2, Ui.dp(getContext(), KEY_H + 2)));
        List<TextView> row = new ArrayList<>();
        rows.add(row);
        return row;
    }

    private TextView key(List<TextView> row, int widthDp) {
        Context c = getContext();
        TextView t = Ui.text(c, "", widthDp > KEY_W ? 13 : 16, Ui.TEXT);
        t.setGravity(Gravity.CENTER);
        t.setFocusable(true);
        t.setClickable(true);
        t.setDefaultFocusHighlightEnabled(false);
        GradientDrawable on = Ui.rounded(c, Ui.WHITE, 11);
        t.setOnFocusChangeListener((v, has) -> {
            t.setBackground(has ? on : null);
            t.setTextColor(has ? Ui.BLACK : Ui.TEXT);
            t.setTypeface(has ? Ui.medium() : android.graphics.Typeface.DEFAULT);
            Ui.zoom(t, has, 1.1f);
            if (has) last = t;
        });
        ((LinearLayout) getChildAt(rows.size() - 1)).addView(t,
                new LayoutParams(Ui.dp(c, widthDp), Ui.dp(c, KEY_H)));
        row.add(t);
        return t;
    }

    private void label() {
        String[] set = page == 1 ? NUMBERS : page == 2 ? SYMBOLS : LETTERS;
        for (int r = 0; r < set.length; r++)
            for (int i = 0; i < set[r].length(); i++) {
                char ch = set[r].charAt(i);
                if (upper && page == 0) ch = Character.toUpperCase(ch);
                rows.get(r).get(i).setText(String.valueOf(ch));
            }
        mode.setText(page == 0 ? "123" : page == 1 && password ? "#+=" : "abc");
        if (shift != null) {
            shift.setText(upper ? "⬆" : "⇧");
            shift.setTextSize(18);
        }
    }

    View first() {
        return rows.get(0).get(0);
    }

    boolean owns(View v) {
        for (List<TextView> row : rows)
            if (row.contains(v)) return true;
        return false;
    }

    boolean enter() {
        return last.requestFocus();
    }

    /** Forgets the last key, so the next opening starts at "q". */
    void reset() {
        page = 0;
        upper = false;
        label();
        last = rows.get(0).get(0);
    }

    /**
     * Moves within the grid. Returns 0 when handled, or -1 / 1 when the press
     * leaves the keyboard upwards or downwards.
     */
    int move(int code, View focus) {
        for (int r = 0; r < rows.size(); r++) {
            int i = rows.get(r).indexOf(focus);
            if (i < 0) continue;
            if (code == KeyEvent.KEYCODE_DPAD_LEFT) {
                if (i > 0) rows.get(r).get(i - 1).requestFocus();
            } else if (code == KeyEvent.KEYCODE_DPAD_RIGHT) {
                if (i + 1 < rows.get(r).size()) rows.get(r).get(i + 1).requestFocus();
            } else {
                int to = r + (code == KeyEvent.KEYCODE_DPAD_UP ? -1 : 1);
                if (to < 0) return -1;
                if (to >= rows.size()) return 1;
                nearest(rows.get(to), focus).requestFocus();
            }
            return 0;
        }
        return 0;
    }

    /** The key closest sideways, since the bottom row's keys are wider. */
    private static TextView nearest(List<TextView> row, View from) {
        float centre = from.getLeft() + from.getWidth() / 2f
                + ((View) from.getParent()).getLeft();
        TextView best = row.get(0);
        float gap = Float.MAX_VALUE;
        for (TextView k : row) {
            float d = Math.abs(k.getLeft() + k.getWidth() / 2f
                    + ((View) k.getParent()).getLeft() - centre);
            if (d < gap) {
                gap = d;
                best = k;
            }
        }
        return best;
    }
}
