package dev.hyper.launcher.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.SweepGradient;
import android.view.Gravity;
import android.view.View;
import android.view.animation.LinearInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * The search capsule: quiet dark glass with a fine edge. Colour appears only
 * while the microphone is open, turning and swelling with the speaker's voice,
 * so nothing animates the rest of the time.
 */
public final class SearchField extends FrameLayout {

    private static final int GLOW_DP = 14;

    private final Halo halo;
    private final TextView text;
    private final View caret;
    private final String hint;
    private final LinearLayout row;
    private final ImageView mic;
    private String query = "";

    public SearchField(Context c, int searchIcon, int micIcon, String hint) {
        super(c);
        this.hint = hint;
        Ui.unclip(this);
        halo = new Halo(c);
        addView(halo, new LayoutParams(-1, -1));

        row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(Ui.dp(c, GLOW_DP + 22), 0, Ui.dp(c, GLOW_DP + 56), 0);
        ImageView icon = new ImageView(c);
        icon.setImageResource(searchIcon);
        icon.setColorFilter(Ui.WHITE);
        row.addView(icon, new LinearLayout.LayoutParams(Ui.dp(c, 20), Ui.dp(c, 20)));
        text = Ui.text(c, hint, 20, Ui.FAINT);
        text.setSingleLine(true);
        text.setEllipsize(android.text.TextUtils.TruncateAt.START);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
        lp.setMarginStart(Ui.dp(c, 14));
        row.addView(text, lp);
        caret = new View(c);
        caret.setBackground(Ui.rounded(c, 0xFF64D2FF, 1));
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(Ui.dp(c, 2), Ui.dp(c, 22));
        cp.setMarginStart(Ui.dp(c, 3));
        row.addView(caret, cp);
        addView(row, new LayoutParams(-1, -1));
        row.setFocusable(true);
        row.setClickable(true);
        row.setContentDescription("Search field");
        row.setDefaultFocusHighlightEnabled(false);
        row.setOnFocusChangeListener((v, has) -> {
            halo.focus(has);
            setCaret(has);
        });

        mic = new ImageView(c);
        mic.setImageResource(micIcon);
        mic.setPadding(Ui.dp(c, 9), Ui.dp(c, 9), Ui.dp(c, 9), Ui.dp(c, 9));
        mic.setFocusable(true);
        mic.setClickable(true);
        mic.setContentDescription("Voice search");
        mic.setDefaultFocusHighlightEnabled(false);
        mic.setOnFocusChangeListener((v, has) -> {
            paintMic();
            Ui.zoom(mic, has, 1.14f);
        });
        LayoutParams mp = new LayoutParams(Ui.dp(c, 38), Ui.dp(c, 38),
                Gravity.END | Gravity.CENTER_VERTICAL);
        mp.setMarginEnd(Ui.dp(c, GLOW_DP + 7));
        addView(mic, mp);
        paintMic();
        placeCaret();
        caret.setVisibility(INVISIBLE);
    }

    private boolean listening;

    /** The text area: OK on it opens the keyboard. */
    public View input() {
        return row;
    }

    public View mic() {
        return mic;
    }

    private void paintMic() {
        boolean focused = mic.isFocused();
        mic.setBackground(Ui.rounded(getContext(),
                listening ? 0xFFFF453A : focused ? Ui.WHITE : Ui.GLASS, 19));
        mic.setColorFilter(focused && !listening ? Ui.BLACK : Ui.WHITE);
    }

    /** Shows the prompt and turns the microphone red while it is open. */
    public void setListening(boolean on) {
        listening = on;
        paintMic();
        halo.listen(on);
        if (!on) {
            mic.setScaleX(mic.isFocused() ? 1.14f : 1f);
            mic.setScaleY(mic.isFocused() ? 1.14f : 1f);
        }
        show(on && query.isEmpty() ? "Listening…" : null);
    }

    /** Makes the ring and microphone respond to the speaker's voice. */
    public void level(float level) {
        halo.level(level);
        float s = 1.1f + level * 0.22f;
        mic.animate().scaleX(s).scaleY(s).setDuration(90).start();
    }

    /** A short message in place of the prompt, until the next change. */
    public void notice(String message) {
        if (query.isEmpty()) show(message);
    }

    private void show(String prompt) {
        boolean empty = query.isEmpty();
        text.setText(!empty ? query : prompt != null ? prompt : hint);
        text.setTextColor(empty ? Ui.FAINT : Ui.WHITE);
        text.setTextSize(prompt != null && prompt.length() > 24 ? 15 : 20);
    }

    /** The caret leads the placeholder and follows typed text. */
    private void placeCaret() {
        Context c = getContext();
        int wanted = query.isEmpty() ? 1 : 2;
        if (row.indexOfChild(caret) != wanted) {
            row.removeView(caret);
            row.addView(caret, wanted);
        }
        LinearLayout.LayoutParams cp = (LinearLayout.LayoutParams) caret.getLayoutParams();
        cp.setMarginStart(Ui.dp(c, query.isEmpty() ? 13 : 3));
        caret.setLayoutParams(cp);
        LinearLayout.LayoutParams tp = (LinearLayout.LayoutParams) text.getLayoutParams();
        tp.setMarginStart(Ui.dp(c, query.isEmpty() ? 4 : 14));
        text.setLayoutParams(tp);
    }

    public void setQuery(String q) {
        query = q;
        show(null);
        placeCaret();
        // Moving the caret within the row drops its blink; start it again.
        if (caret.getVisibility() == VISIBLE) setCaret(row.isFocused());
    }

    /** On show the capsule unfurls from the centre and the caret starts blinking. */
    public void setActive(boolean active) {
        if (!active) {
            rest();
            return;
        }
        wake();
        setScaleX(0.55f);
        setAlpha(0f);
        animate().scaleX(1f).alpha(1f).setDuration(460).setInterpolator(Ui.EASE).start();
    }

    /** Stops all motion. */
    public void rest() {
        halo.reset();
        caret.removeCallbacks(blinking);
        caret.setVisibility(INVISIBLE);
    }

    /** Restores the caret if the field still has focus. */
    public void wake() {
        setCaret(row.isFocused() || typing);
    }

    private boolean typing;

    /** Keeps the caret up while the keyboard is open under the field. */
    public void setTyping(boolean on) {
        typing = on;
        setCaret(on || row.isFocused());
    }

    /** The caret exists only while text can be entered here. */
    private void setCaret(boolean on) {
        caret.removeCallbacks(blinking);
        boolean show = on || typing;
        // Invisible rather than gone, so the placeholder never shifts.
        caret.setVisibility(show ? VISIBLE : INVISIBLE);
        caret.setAlpha(0f);
        if (show) blink();
    }

    /** A hard on/off blink: two redraws a second, not a continuous fade. */
    private final Runnable blinking = this::blink;

    private void blink() {
        caret.removeCallbacks(blinking);
        caret.postDelayed(blinking, 530);
        caret.setAlpha(caret.getAlpha() > 0.5f ? 0f : 1f);
    }

    private static final class Halo extends View {
        private static final int[] COLORS = {0xFF0A84FF, 0xFFBF5AF2, 0xFFFF375F,
                0xFFFF9F0A, 0xFF64D2FF, 0xFF0A84FF};
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF pane = new RectF();
        private final Matrix turn = new Matrix();
        private final ValueAnimator spin = ValueAnimator.ofFloat(0, 360);
        private SweepGradient ring;
        private Bitmap glow;
        private final Paint body = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float flare, colour;
        private boolean listening, focused;
        private ValueAnimator fade;

        Halo(Context c) {
            super(c);
            spin.setDuration(3600);
            spin.setRepeatCount(ValueAnimator.INFINITE);
            spin.setInterpolator(new LinearInterpolator());
            spin.addUpdateListener(a -> {
                flare *= 0.9f;
                invalidate();
            });
        }

        /** Fades the colour in or out; the turning stops once it has gone. */
        void listen(boolean on) {
            if (listening == on) return;
            listening = on;
            if (on && !spin.isRunning()) spin.start();
            if (fade != null) fade.cancel();
            fade = ValueAnimator.ofFloat(colour, on ? 1f : 0f);
            fade.setDuration(on ? 260 : 420);
            fade.addUpdateListener(a -> {
                colour = (float) a.getAnimatedValue();
                if (!listening && colour == 0f) spin.cancel();
                invalidate();
            });
            fade.start();
        }

        void reset() {
            if (fade != null) fade.cancel();
            spin.cancel();
            listening = false;
            colour = flare = 0;
            invalidate();
        }

        void focus(boolean on) {
            focused = on;
            invalidate();
        }

        void level(float level) {
            flare = Math.max(flare, level);
        }

        @Override protected void onSizeChanged(int w, int h, int oldW, int oldH) {
            if (w == 0 || h == 0) return;
            float inset = Ui.dp(getContext(), GLOW_DP);
            pane.set(inset, inset, w - inset, h - inset);
            ring = new SweepGradient(w / 2f, h / 2f, COLORS, null);
            glow = bake(w, h);
        }

        /**
         * The ring and its bloom as a single alpha mask, made once. Each frame
         * then paints the turning colours through it in one draw.
         */
        private Bitmap bake(int w, int h) {
            float d = getResources().getDisplayMetrics().density;
            float r = pane.height() / 2f;
            Bitmap mask = Bitmap.createBitmap(w, h, Bitmap.Config.ALPHA_8);
            Canvas c = new Canvas(mask);
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setStyle(Paint.Style.STROKE);
            for (int i = 6; i >= 1; i--) {
                p.setStrokeWidth(i * 4f * d);
                p.setAlpha(16);
                c.drawRoundRect(pane, r, r, p);
            }
            // The body is opaque, so nothing needs to glow inside it.
            Paint clear = new Paint(Paint.ANTI_ALIAS_FLAG);
            clear.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));
            c.drawRoundRect(pane, r, r, clear);
            p.setStrokeWidth(1.5f * d);
            p.setAlpha(240);
            c.drawRoundRect(pane, r, r, p);
            return mask;
        }

        @Override protected void onDraw(Canvas c) {
            if (glow == null) return;
            float d = getResources().getDisplayMetrics().density;
            float r = pane.height() / 2f;
            body.setStyle(Paint.Style.FILL);
            body.setColor(focused ? 0xFF1F1F22 : 0xFF161618);
            c.drawRoundRect(pane, r, r, body);
            body.setStyle(Paint.Style.STROKE);
            body.setStrokeWidth(d);
            body.setColor(Ui.WHITE);
            body.setAlpha((int) ((focused ? 105 : 40) * (1 - colour)));
            c.drawRoundRect(pane, r, r, body);
            if (colour <= 0f) return;
            float angle = spin.isRunning() ? (float) spin.getAnimatedValue() : 0f;
            turn.setRotate(angle, pane.centerX(), pane.centerY());
            ring.setLocalMatrix(turn);
            paint.setShader(ring);
            // Soft while it waits, brighter as the voice gets louder.
            paint.setAlpha((int) (colour * (150 + 105 * Math.min(1f, flare))));
            c.drawBitmap(glow, 0, 0, paint);
        }
    }
}
