package dev.hyper.launcher.livetv;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.StateListDrawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import dev.hyper.launcher.BitmapLoader;
import dev.hyper.launcher.R;
import dev.hyper.launcher.ui.Ui;

/**
 * The channel list over the video, one group at a time. The list view handles up, down,
 * OK and holding OK itself. The screen passes on left and right.
 */
final class ChannelListPanel extends LinearLayout {

    interface Listener {
        void chosen(String group, Channel channel);
    }

    static final int WIDTH_DP = 440;
    private static final int ROW_DP = 52;
    /** Rows that scroll past quickly fetch no logo. */
    private static final long LOGO_DELAY_MS = 200;

    private static final int[] SELECTED = {android.R.attr.state_selected};
    private static final int[] ANY = {};

    private final ChannelStore store;
    private final List<TextView> tabs = new ArrayList<>();
    private final ListView list;
    private final TextView hint;
    private final Rows rows = new Rows();

    private String group;
    private Channel playing;
    private List<Channel> channels = Collections.emptyList();

    ChannelListPanel(Context c, ChannelStore store, Listener listener) {
        super(c);
        this.store = store;
        setOrientation(VERTICAL);
        setBackgroundColor(0xE6101012);
        setPadding(Ui.dp(c, 24), Ui.dp(c, 28), Ui.dp(c, 16), 0);
        setVisibility(GONE);

        LinearLayout bar = new LinearLayout(c);
        for (String name : ChannelStore.GROUPS) {
            TextView tab = Ui.text(c, name, 12, Ui.DIM);
            tab.setTypeface(Ui.medium());
            tab.setSingleLine(true);
            tab.setPadding(Ui.dp(c, 11), Ui.dp(c, 8), Ui.dp(c, 11), Ui.dp(c, 8));
            tabs.add(tab);
            bar.addView(tab);
        }
        addView(bar);

        FrameLayout body = new FrameLayout(c);
        list = new ListView(c);
        list.setDivider(null);
        list.setVerticalScrollBarEnabled(false);
        list.setOverScrollMode(OVER_SCROLL_NEVER);
        list.setDefaultFocusHighlightEnabled(false);
        // The rows draw their own highlight.
        list.setSelector(new ColorDrawable(Color.TRANSPARENT));
        list.setAdapter(rows);
        list.setOnItemClickListener((parent, row, position, id) ->
                listener.chosen(group, channels.get(position)));
        list.setOnItemLongClickListener((parent, row, position, id) -> {
            toggleFavourite(position);
            return true;
        });
        body.addView(list, new FrameLayout.LayoutParams(-1, -1));
        hint = Ui.text(c, "No favourites yet\nHold OK on a channel to add it", 15, Ui.DIM);
        hint.setGravity(Gravity.CENTER);
        hint.setLineSpacing(Ui.dp(c, 8), 1);
        body.addView(hint, new FrameLayout.LayoutParams(-1, -1));
        LayoutParams bp = new LayoutParams(-1, 0, 1);
        bp.topMargin = Ui.dp(c, 16);
        addView(body, bp);
    }

    boolean isOpen() {
        return getVisibility() == VISIBLE;
    }

    /** Opens on the channel now playing. */
    void open(String inGroup, Channel current) {
        playing = current;
        setVisibility(VISIBLE);
        // A favourite may have been removed while watching it.
        show(store.inGroup(inGroup).contains(current) ? inGroup : current.group);
    }

    void close() {
        setVisibility(GONE);
    }

    /** Moves to a neighbouring group, wrapping at both ends. */
    void switchGroup(int delta) {
        List<String> groups = ChannelStore.GROUPS;
        show(groups.get(Math.floorMod(groups.indexOf(group) + delta, groups.size())));
    }

    /** Goes from the last channel to the first, or back. */
    void wrap(int delta) {
        if (!channels.isEmpty()) list.setSelection(delta > 0 ? 0 : channels.size() - 1);
    }

    private void show(String next) {
        group = next;
        for (TextView tab : tabs) {
            boolean on = tab.getText().equals(group);
            tab.setBackground(on ? Ui.rounded(getContext(), Ui.WHITE, 16) : null);
            tab.setTextColor(on ? Ui.BLACK : Ui.DIM);
        }
        refresh(Math.max(0, store.inGroup(group).indexOf(playing)));
    }

    private void toggleFavourite(int position) {
        store.toggleFavourite(channels.get(position));
        if (group.equals(ChannelStore.FAVOURITES)) refresh(position);
        else rows.notifyDataSetChanged();
    }

    private void refresh(int position) {
        channels = store.inGroup(group);
        rows.notifyDataSetChanged();
        hint.setVisibility(channels.isEmpty() ? VISIBLE : GONE);
        if (channels.isEmpty()) return;
        // An empty list view gives up the focus, so it is asked to take it again.
        list.requestFocus();
        list.setSelectionFromTop(Math.min(position, channels.size() - 1),
                Ui.dp(getContext(), ROW_DP * 3));
    }

    private final class Rows extends BaseAdapter {
        @Override public int getCount() {
            return channels.size();
        }

        @Override public Channel getItem(int position) {
            return channels.get(position);
        }

        @Override public long getItemId(int position) {
            return position;
        }

        @Override public View getView(int position, View old, ViewGroup parent) {
            Row row = old != null ? (Row) old : new Row(parent.getContext());
            row.bind(channels.get(position));
            return row;
        }
    }

    /** Number, logo, name, and marks for the channel playing and for a favourite. */
    private final class Row extends LinearLayout {
        private final TextView number, name;
        private final ImageView logo, live, star;
        private final Runnable loadLogo = this::loadLogo;
        private Channel channel;

        Row(Context c) {
            super(c);
            setGravity(Gravity.CENTER_VERTICAL);
            setPadding(Ui.dp(c, 12), 0, Ui.dp(c, 14), 0);
            setLayoutParams(new ListView.LayoutParams(-1, Ui.dp(c, ROW_DP)));
            StateListDrawable back = new StateListDrawable();
            back.addState(SELECTED, Ui.rounded(c, Ui.WHITE, 12));
            setBackground(back);

            number = Ui.text(c, "", 14, Ui.DIM);
            number.setTextColor(colours(Ui.DIM));
            addView(number, new LayoutParams(Ui.dp(c, 36), -2));
            logo = new ImageView(c);
            logo.setScaleType(ImageView.ScaleType.FIT_CENTER);
            addView(logo, new LayoutParams(Ui.dp(c, 48), Ui.dp(c, 32)));
            name = Ui.text(c, "", 16, Ui.TEXT);
            name.setTextColor(colours(Ui.TEXT));
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            LayoutParams np = new LayoutParams(0, -2, 1);
            np.setMarginStart(Ui.dp(c, 14));
            addView(name, np);
            star = mark(R.drawable.ic_star, "Favourite");
            live = mark(R.drawable.ic_play, "Now playing");
        }

        private ImageView mark(int icon, String description) {
            ImageView v = new ImageView(getContext());
            v.setImageResource(icon);
            v.setImageTintList(colours(Ui.TEXT));
            v.setContentDescription(description);
            LayoutParams lp = new LayoutParams(Ui.dp(getContext(), 16), Ui.dp(getContext(), 16));
            lp.setMarginStart(Ui.dp(getContext(), 8));
            addView(v, lp);
            return v;
        }

        private ColorStateList colours(int rest) {
            return new ColorStateList(new int[][]{SELECTED, ANY}, new int[]{Ui.BLACK, rest});
        }

        void bind(Channel next) {
            star.setVisibility(store.isFavourite(next) ? VISIBLE : GONE);
            live.setVisibility(next == playing ? VISIBLE : GONE);
            if (next == channel) return;
            channel = next;
            number.setText(String.valueOf(next.number));
            name.setText(next.name);
            logo.setImageBitmap(null);
            removeCallbacks(loadLogo);
            postDelayed(loadLogo, LOGO_DELAY_MS);
        }

        private void loadLogo() {
            Channel wanted = channel;
            BitmapLoader.load(getContext(), wanted.logo,
                    Ui.dp(getContext(), 48), Ui.dp(getContext(), 32), bitmap -> {
                        // The row may show another channel by now.
                        if (channel == wanted) logo.setImageBitmap(bitmap);
                    });
        }
    }
}
