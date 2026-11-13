package dev.hyper.launcher;

import android.app.Activity;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.media3.common.MediaItem;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.datasource.DataSource;
import androidx.media3.datasource.DefaultDataSource;
import androidx.media3.datasource.DefaultHttpDataSource;
import androidx.media3.exoplayer.ExoPlayer;
import androidx.media3.exoplayer.source.MediaSource;
import androidx.media3.exoplayer.source.ProgressiveMediaSource;
import androidx.media3.exoplayer.hls.HlsMediaSource;
import androidx.media3.ui.PlayerView;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Full-screen live TV: ExoPlayer surface + channel guide (categories /
 * languages), numeric channel dial, CH± zapping.
 */
public final class LiveTvActivity extends Activity {

    private static final String PREFS = "iptv";
    private static final String PREF_LAST = "lastChannel";
    private static final String DEFAULT_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
                    + "(KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36";
    private static final long DIAL_TIMEOUT_MS = 1600;
    private static final long INFO_HIDE_MS = 4000;
    private static final int DIAL_MAX = 4;
    private static final int LOGO_PREFETCH = 600;

    /** Only these broadcast languages are kept in the guide. */
    private static final Set<String> ALLOWED_LANGS = new HashSet<>(Arrays.asList(
            "English", "Hindi", "Tamil", "Telugu", "Kannada"));

    private enum Mode { CATEGORY, LANGUAGE }

    private PlayerView playerView;
    private ExoPlayer player;
    private ProgressBar loading;
    private TextView chNumber, chName, chSub, chDial, statusBar;
    private TextView modeCat, modeLang, btnRefresh;
    private ImageView chLogo;
    private View infoBar, guidePanel;
    private ListView groupList, channelList;

    private final Handler ui = new Handler(Looper.getMainLooper());
    private final StringBuilder dial = new StringBuilder();
    private final Runnable dialTimeout = () -> tuneDial();
    private final Runnable statusHide = () -> statusBar.setVisibility(View.GONE);
    private Runnable infoHide;

    private List<IptvChannel> channels = new ArrayList<>();
    private IptvChannel current;
    private Mode mode = Mode.CATEGORY;
    private String selectedGroup = "";
    private boolean guideOpen;
    private boolean channelsLoading;
    private boolean tunePending;

    private final List<String> categories = new ArrayList<>();
    private final List<String> languages = new ArrayList<>();
    private final List<IptvChannel> filtered = new ArrayList<>();

    private void initInfoHide() {
        infoHide = () -> {
            if (infoBar != null && !guideOpen) {
                infoBar.animate().cancel();
                infoBar.animate().alpha(0f).setDuration(350)
                        .withEndAction(() -> infoBar.setVisibility(View.GONE)).start();
            }
        };
    }

    // ---------- lifecycle ----------

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.activity_live_tv);

        bindViews();
        initInfoHide();
        setupPlayer();
        setupInfoBar();
        setupGuide();
        setupDial();
        showStatus("Loading channels…", 0);

        List<IptvChannel> cached = IptvRepository.peek();
        if (cached != null && !cached.isEmpty()) {
            onChannels(cached);
        }
        IptvRepository.load(this, new IptvRepository.Callback() {
            @Override public void onChannels(List<IptvChannel> c) {
                LiveTvActivity.this.onChannels(c);
            }
            @Override public void onError(String m) { onChannelsError(m); }
        });
    }

    private void bindViews() {
        playerView = findViewById(R.id.playerView);
        loading = findViewById(R.id.loadingSpinner);
        chNumber = findViewById(R.id.chNumber);
        chName = findViewById(R.id.chName);
        chSub = findViewById(R.id.chSub);
        chLogo = findViewById(R.id.chLogo);
        infoBar = findViewById(R.id.infoBar);
        chDial = findViewById(R.id.chDial);
        statusBar = findViewById(R.id.statusBar);
        guidePanel = findViewById(R.id.guidePanel);
        groupList = findViewById(R.id.groupList);
        channelList = findViewById(R.id.channelList);
        modeCat = findViewById(R.id.modeCat);
        modeLang = findViewById(R.id.modeLang);
        btnRefresh = findViewById(R.id.btnRefresh);
    }

    private void setupInfoBar() {
        // placeholder for future info-bar controls
    }

    private void setupPlayer() {
        player = new ExoPlayer.Builder(this).build();
        playerView.setPlayer(player);
        playerView.setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER);
        player.addListener(new Player.Listener() {
            @Override public void onPlaybackStateChanged(int state) {
                if (state == Player.STATE_READY) {
                    loading.setVisibility(View.GONE);
                    tunePending = false;
                } else if (state == Player.STATE_BUFFERING) {
                    if (tunePending || current != null) loading.setVisibility(View.VISIBLE);
                } else if (state == Player.STATE_IDLE) {
                    loading.setVisibility(View.GONE);
                }
            }

            @Override public void onPlayerError(PlaybackException e) {
                loading.setVisibility(View.GONE);
                tunePending = false;
                showStatus("Stream unavailable — zap to retry", 3500);
            }
        });
    }

    @Override protected void onPause() {
        if (current != null)
            prefs().edit().putInt(PREF_LAST, current.number).apply();
        super.onPause();
    }

    @Override protected void onDestroy() {
        ui.removeCallbacksAndMessages(null);
        if (player != null) {
            player.release();
            player = null;
        }
        super.onDestroy();
    }

    // ---------- data ----------

    private void onChannels(List<IptvChannel> list) {
        // Keep only the allowed broadcast languages.
        list.removeIf(c -> {
            c.languages.removeIf(l -> !ALLOWED_LANGS.contains(l));
            return c.languages.isEmpty();
        });
        for (int i = 0; i < list.size(); i++) list.get(i).number = i + 1;
        channels = list;
        buildGroups();
        refreshAdapters();
        prefetchLogos();
        if (current == null) {
            int last = prefs().getInt(PREF_LAST, 1);
            IptvChannel ch = byNumber(last);
            tune(ch != null ? ch : channels.isEmpty() ? null : channels.get(0));
        }
        if (channelsLoading) {
            channelsLoading = false;
            showStatus("Channels updated", 2000);
        } else {
            statusBar.setVisibility(View.GONE);
        }
    }

    private void onChannelsError(String msg) {
        channelsLoading = false;
        if (channels.isEmpty()) {
            chName.setText("No channels");
            chSub.setText(msg);
        }
        showStatus(msg, 4000);
    }

    private void prefetchLogos() {
        List<String> urls = new ArrayList<>(channels.size());
        for (IptvChannel c : channels) {
            if (c.logoUrl != null && !c.logoUrl.isEmpty()) urls.add(c.logoUrl);
        }
        BitmapLoader.prefetch(this, urls, LOGO_PREFETCH);
    }

    private SharedPreferences prefs() {
        return getSharedPreferences(PREFS, MODE_PRIVATE);
    }

    private void buildGroups() {
        Set<String> cats = new LinkedHashSet<>();
        Set<String> langs = new LinkedHashSet<>();
        for (IptvChannel c : channels) {
            cats.addAll(c.categories);
            langs.addAll(c.languages);
        }
        categories.clear();
        categories.addAll(cats);
        categories.sort(String.CASE_INSENSITIVE_ORDER);
        languages.clear();
        languages.addAll(langs);
        languages.sort(String.CASE_INSENSITIVE_ORDER);
        if (!categories.contains(selectedGroup)) selectedGroup = "";
        if (!languages.contains(selectedGroup)) selectedGroup = "";
    }

    private void refreshAdapters() {
        rebuildFiltered();
        updateModeChips();
        groupList.setAdapter(new GroupAdapter(groupNames()));
        channelList.setAdapter(new ChannelAdapter(filtered));
        int gi = groupNames().indexOf(selectedGroup);
        if (gi >= 0) groupList.setSelection(gi);
        if (current != null) {
            int ci = filtered.indexOf(current);
            if (ci >= 0) channelList.setSelection(ci);
        }
    }

    /** Group rows shown in the left rail; "" is the pseudo "All" entry. */
    private List<String> groupNames() {
        List<String> names = new ArrayList<>();
        names.add("");
        names.addAll(mode == Mode.CATEGORY ? categories : languages);
        return names;
    }

    private void rebuildFiltered() {
        filtered.clear();
        if (selectedGroup.isEmpty()) {
            filtered.addAll(channels);
            return;
        }
        for (IptvChannel c : channels) {
            Set<String> src = mode == Mode.CATEGORY ? c.categories : c.languages;
            for (String g : src) {
                if (g.equalsIgnoreCase(selectedGroup)) {
                    filtered.add(c);
                    break;
                }
            }
        }
    }

    private void selectGroup(String group) {
        selectedGroup = group == null ? "" : group;
        rebuildFiltered();
        channelList.setAdapter(new ChannelAdapter(filtered));
    }

    // ---------- guide UI ----------

    private void setupGuide() {
        modeCat.setOnClickListener(v -> setMode(Mode.CATEGORY));
        modeLang.setOnClickListener(v -> setMode(Mode.LANGUAGE));
        setupChipFocus(modeCat);
        setupChipFocus(modeLang);
        btnRefresh.setOnFocusChangeListener((v, has) ->
                btnRefresh.setTextColor(has ? 0xFFC8FF3D : 0xFF9A9A9A));
        btnRefresh.setOnClickListener(v -> {
            channelsLoading = true;
            showStatus("Refreshing channels…", 0);
            IptvRepository.refresh(this, new IptvRepository.Callback() {
                @Override public void onChannels(List<IptvChannel> c) {
                    channelsLoading = false;
                    onChannels(c);
                }
                @Override public void onError(String m) { onChannelsError(m); }
            });
        });

        groupList.setOnItemClickListener((p, v, pos, id) -> {
            String g = (String) p.getItemAtPosition(pos);
            selectedGroup = g;
            rebuildFiltered();
            channelList.setAdapter(new ChannelAdapter(filtered));
            highlightGroup(pos);
        });
        channelList.setOnItemClickListener((p, v, pos, id) -> {
            IptvChannel ch = (IptvChannel) p.getItemAtPosition(pos);
            tune(ch);
            hideGuide();
        });
    }

    private void setMode(Mode m) {
        if (mode == m) return;
        mode = m;
        selectedGroup = "";
        updateModeChips();
        groupList.setAdapter(new GroupAdapter(groupNames()));
        rebuildFiltered();
        channelList.setAdapter(new ChannelAdapter(filtered));
    }

    private void updateModeChips() {
        styleChip(modeCat, mode == Mode.CATEGORY);
        styleChip(modeLang, mode == Mode.LANGUAGE);
    }

    private void styleChip(TextView chip, boolean active) {
        if (active) {
            chip.setBackgroundResource(R.drawable.bg_chip_active);
            chip.setTextColor(0xFF101408);
        } else {
            chip.setBackgroundResource(R.drawable.bg_chip);
            chip.setTextColor(chip.isFocused() ? 0xFFC8FF3D : 0xFF9A9A9A);
        }
    }

    private void setupChipFocus(TextView chip) {
        chip.setOnFocusChangeListener((v, has) -> {
            boolean active = (chip == modeCat && mode == Mode.CATEGORY)
                    || (chip == modeLang && mode == Mode.LANGUAGE);
            if (!active) chip.setTextColor(has ? 0xFFC8FF3D : 0xFF9A9A9A);
        });
    }

    private void highlightGroup(int pos) {
        // Adapter refresh keeps focus; just ensure selection visible.
        groupList.setSelection(pos);
    }

    private void showGuide() {
        if (guideOpen || channels.isEmpty()) return;
        guideOpen = true;
        guidePanel.setVisibility(View.VISIBLE);
        guidePanel.setAlpha(0f);
        guidePanel.animate().alpha(1f).setDuration(180).start();
        int sel = groupNames().indexOf(selectedGroup);
        groupList.setAdapter(new GroupAdapter(groupNames()));
        groupList.setSelection(Math.max(0, sel));
        if (channelList.getAdapter() instanceof BaseAdapter)
            ((BaseAdapter) channelList.getAdapter()).notifyDataSetChanged();
        // Resume focus on the currently playing channel when possible.
        int ci = current == null ? -1 : filtered.indexOf(current);
        if (ci >= 0) {
            channelList.requestFocus();
            channelList.setSelection(ci);
        } else {
            groupList.requestFocus();
        }
    }

    private void hideGuide() {
        if (!guideOpen) return;
        guideOpen = false;
        guidePanel.animate().cancel();
        guidePanel.setVisibility(View.GONE);
        guidePanel.setAlpha(1f);
    }

    private boolean guideVisible() { return guideOpen; }

    // ---------- tuning ----------

    private IptvChannel byNumber(int n) {
        return byNumberIn(channels, n);
    }

    private IptvChannel byNumberIn(List<IptvChannel> list, int n) {
        for (IptvChannel c : list) if (c.number == n) return c;
        return null;
    }

    /** The list CH±/number dial navigates: the selected guide group, or all. */
    private List<IptvChannel> activeChannels() {
        return selectedGroup.isEmpty() ? channels : filtered;
    }

    private void tune(IptvChannel ch) {
        if (ch == null || ch.streamUrl == null || ch.streamUrl.isEmpty()) {
            showStatus("Channel unavailable", 2500);
            return;
        }
        if (current == ch) {
            if (player != null && !player.isPlaying()) player.play();
            return;
        }
        current = ch;
        tunePending = true;
        loading.setVisibility(View.VISIBLE);

        String ua = ch.userAgent != null && !ch.userAgent.isEmpty()
                ? ch.userAgent : DEFAULT_UA;
        DataSource.Factory http = new DefaultHttpDataSource.Factory()
                .setUserAgent(ua)
                .setAllowCrossProtocolRedirects(true)
                .setConnectTimeoutMs(8000)
                .setReadTimeoutMs(80000);
        DataSource.Factory dsf = new DefaultDataSource.Factory(this, http);

        MediaItem item = MediaItem.fromUri(ch.streamUrl);
        String u = ch.streamUrl.toLowerCase(java.util.Locale.ROOT);
        MediaSource ms = u.contains(".m3u8")
                ? new HlsMediaSource.Factory(dsf).createMediaSource(item)
                : new ProgressiveMediaSource.Factory(dsf).createMediaSource(item);

        if (player != null) {
            player.setMediaSource(ms);
            player.prepare();
            player.play();
        }

        chNumber.setText("CH " + ch.number);
        chName.setText(ch.displayName());
        chSub.setText(ch.subtitle());
        if (ch.logoUrl != null && !ch.logoUrl.isEmpty()) {
            chLogo.setVisibility(View.VISIBLE);
            BitmapLoader.load(this, ch.logoUrl, 144, 80, bmp -> {
                if (bmp != null) {
                    chLogo.setImageBitmap(bmp);
                } else {
                    chLogo.setImageDrawable(null);
                }
            });
        } else {
            chLogo.setImageDrawable(null);
        }
        prefs().edit().putInt(PREF_LAST, ch.number).apply();
        showInfoBar();
    }

    /** Reveal the channel info bar and restart its auto-hide timer. */
    private void showInfoBar() {
        if (infoBar == null) return;
        infoBar.setVisibility(View.VISIBLE);
        infoBar.setAlpha(1f);
        infoBar.animate().cancel();
        ui.removeCallbacks(infoHide);
        ui.postDelayed(infoHide, INFO_HIDE_MS);
    }

    // ---------- numeric dial ----------

    private void setupDial() {
        // nothing extra; keys handled in dispatchKeyEvent
    }

    private void onDigit(int d) {
        if (dial.length() >= DIAL_MAX) dial.setLength(0);
        dial.append(d);
        chDial.setText(dial.toString() + "_");
        chDial.setVisibility(View.VISIBLE);
        ui.removeCallbacks(dialTimeout);
        ui.postDelayed(dialTimeout, DIAL_TIMEOUT_MS);
    }

    private void tuneDial() {
        if (dial.length() == 0) return;
        int n = Integer.parseInt(dial.toString());
        dial.setLength(0);
        chDial.setVisibility(View.GONE);
        IptvChannel ch = byNumberIn(activeChannels(), n);
        if (ch != null) tune(ch);
        else showStatus("No channel " + n
                + (selectedGroup.isEmpty() ? "" : " in " + selectedGroup), 2000);
    }

    // ---------- keys ----------

    @Override public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getAction() == KeyEvent.ACTION_DOWN) showInfoBar();
        if (e.getAction() == KeyEvent.ACTION_DOWN && !e.isLongPress()) {
            int code = e.getKeyCode();
            if (code >= KeyEvent.KEYCODE_0 && code <= KeyEvent.KEYCODE_9) {
                onDigit(code - KeyEvent.KEYCODE_0);
                return true;
            }
            switch (code) {
                case KeyEvent.KEYCODE_DPAD_CENTER:
                case KeyEvent.KEYCODE_ENTER:
                case KeyEvent.KEYCODE_NUMPAD_ENTER:
                    if (dial.length() > 0) { tuneDial(); return true; }
                    if (!guideOpen) { showGuide(); return true; }
                    break;
                case KeyEvent.KEYCODE_DEL:
                    if (dial.length() > 0) {
                        dial.deleteCharAt(dial.length() - 1);
                        if (dial.length() == 0) chDial.setVisibility(View.GONE);
                        else chDial.setText(dial.toString() + "_");
                        ui.removeCallbacks(dialTimeout);
                        if (dial.length() > 0) ui.postDelayed(dialTimeout, DIAL_TIMEOUT_MS);
                        return true;
                    }
                    break;
                case KeyEvent.KEYCODE_CHANNEL_UP:
                    zap(1);
                    return true;
                case KeyEvent.KEYCODE_CHANNEL_DOWN:
                    zap(-1);
                    return true;
                case KeyEvent.KEYCODE_MEDIA_NEXT:
                    zap(1);
                    return true;
                case KeyEvent.KEYCODE_MEDIA_PREVIOUS:
                    zap(-1);
                    return true;
                case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
                    if (player != null) {
                        player.setPlayWhenReady(!player.getPlayWhenReady());
                        return true;
                    }
                    break;
                case KeyEvent.KEYCODE_MENU:
                    if (guideOpen) hideGuide(); else showGuide();
                    return true;
                case KeyEvent.KEYCODE_BACK:
                    if (dial.length() > 0) {
                        dial.setLength(0);
                        chDial.setVisibility(View.GONE);
                        ui.removeCallbacks(dialTimeout);
                        return true;
                    }
                    if (guideOpen) { hideGuide(); return true; }
                    break;
                case KeyEvent.KEYCODE_DPAD_UP:
                    if (guideOpen) {
                        if (groupList.hasFocus()
                                && groupList.getSelectedItemPosition() <= 0) {
                            focusHeaderChip();
                            return true;
                        }
                        if (channelList.hasFocus()
                                && channelList.getSelectedItemPosition() <= 0) {
                            groupList.requestFocus();
                            return true;
                        }
                    }
                    break;
                case KeyEvent.KEYCODE_DPAD_DOWN:
                    if (guideOpen && isHeaderFocused()) {
                        groupList.requestFocus();
                        return true;
                    }
                    break;
                case KeyEvent.KEYCODE_DPAD_LEFT:
                    if (guideOpen) {
                        if (channelList.hasFocus()) {
                            focusGroupForChannel();
                            return true;
                        }
                        if (isHeaderFocused()) {
                            cycleHeader(-1);
                            return true;
                        }
                    }
                    break;
                case KeyEvent.KEYCODE_DPAD_RIGHT:
                    if (guideOpen) {
                        if (groupList.hasFocus()) {
                            channelList.requestFocus();
                            return true;
                        }
                        if (isHeaderFocused()) {
                            cycleHeader(1);
                            return true;
                        }
                    }
                    break;
                default:
                    break;
            }
        }
        return super.dispatchKeyEvent(e);
    }

    private void zap(int delta) {
        List<IptvChannel> list = activeChannels();
        if (list.isEmpty()) return;
        int idx = current == null ? -1 : list.indexOf(current);
        int next = idx < 0 ? (delta > 0 ? 0 : list.size() - 1)
                : (idx + delta + list.size()) % list.size();
        tune(list.get(next));
    }

    private boolean isHeaderFocused() {
        View f = getCurrentFocus();
        return f == modeCat || f == modeLang || f == btnRefresh;
    }

    private void focusHeaderChip() {
        TextView chip = mode == Mode.CATEGORY ? modeCat : modeLang;
        chip.requestFocus();
    }

    private void focusGroupForChannel() {
        groupList.requestFocus();
        groupList.setSelection(Math.max(0, groupNames().indexOf(selectedGroup)));
    }

    private void cycleHeader(int delta) {
        View f = getCurrentFocus();
        View[] chips = {modeCat, modeLang, btnRefresh};
        int idx = -1;
        for (int i = 0; i < chips.length; i++) if (f == chips[i]) idx = i;
        if (idx < 0) { modeCat.requestFocus(); return; }
        idx = (idx + delta + chips.length) % chips.length;
        chips[idx].requestFocus();
    }

    // ---------- misc ----------

    private void showStatus(String msg, long autoHideMs) {
        statusBar.setText(msg);
        statusBar.setVisibility(View.VISIBLE);
        ui.removeCallbacks(statusHide);
        if (autoHideMs > 0) ui.postDelayed(statusHide, autoHideMs);
    }

    // ---------- adapters ----------

    private final class GroupAdapter extends BaseAdapter {
        private final List<String> items;
        GroupAdapter(List<String> items) { this.items = items; }
        @Override public int getCount() { return items.size(); }
        @Override public Object getItem(int p) { return items.get(p); }
        @Override public long getItemId(int p) { return p; }
        @Override public View getView(int pos, View convert, ViewGroup parent) {
            TextView tv;
            if (convert instanceof TextView) {
                tv = (TextView) convert;
            } else {
                tv = (TextView) getLayoutInflater()
                        .inflate(R.layout.item_group, parent, false);
            }
            String g = items.get(pos);
            int n = g.isEmpty() ? channels.size() : countForGroup(g);
            tv.setText(g.isEmpty() ? "All channels  ·  " + n : g + "  ·  " + n);
            boolean sel = g.equalsIgnoreCase(selectedGroup);
            tv.setTextColor(sel ? 0xFFC8FF3D : 0xFF9A9A9A);
            return tv;
        }
    }

    private int countForGroup(String g) {
        int n = 0;
        for (IptvChannel c : channels) {
            Set<String> src = mode == Mode.CATEGORY ? c.categories : c.languages;
            for (String s : src) if (s.equalsIgnoreCase(g)) { n++; break; }
        }
        return n;
    }

    private final class ChannelAdapter extends BaseAdapter {
        private final List<IptvChannel> items;
        ChannelAdapter(List<IptvChannel> items) { this.items = items; }
        @Override public int getCount() { return items.size(); }
        @Override public Object getItem(int p) { return items.get(p); }
        @Override public long getItemId(int p) { return p; }
        @Override public View getView(int pos, View convert, ViewGroup parent) {
            View row = convert;
            if (row == null) {
                row = getLayoutInflater().inflate(R.layout.item_channel, parent, false);
            }
            IptvChannel ch = items.get(pos);
            ((TextView) row.findViewById(R.id.chNum)).setText(String.valueOf(ch.number));
            TextView nameTv = row.findViewById(R.id.chName);
            nameTv.setText(ch.displayName());
            nameTv.setTextColor(ch == current ? 0xFFC8FF3D : 0xFFF5F5F5);
            ((TextView) row.findViewById(R.id.chSub)).setText(ch.subtitle());
            ImageView logo = row.findViewById(R.id.chLogo);
            if (ch.logoUrl != null && !ch.logoUrl.isEmpty()) {
                logo.setVisibility(View.VISIBLE);
                BitmapLoader.load(LiveTvActivity.this, ch.logoUrl, 104, 60,
                        bmp -> logo.setImageBitmap(bmp));
            } else {
                logo.setVisibility(View.INVISIBLE);
                logo.setImageDrawable(null);
            }
            return row;
        }
    }
}
