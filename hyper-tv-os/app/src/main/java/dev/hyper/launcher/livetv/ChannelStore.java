package dev.hyper.launcher.livetv;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The channel list, favourites and last watched channel. Free of Android classes. */
public final class ChannelStore {

    /** A group made of the favourite channels, not one found in the list. */
    public static final String FAVOURITES = "Favourites";

    /** Every group, in the order the screen offers them. */
    public static final List<String> GROUPS = Collections.unmodifiableList(
            Arrays.asList(FAVOURITES, "Tamil", "Telugu", "Kannada", "Hindi Music"));

    private static final String FAVOURITES_KEY = "liveFavourites";
    private static final String LAST_KEY = "liveLast";

    /** Where favourites and the last channel are kept. */
    public interface KeyValue {
        /** The saved value, or null when there is none. */
        String get(String key);

        void put(String key, String value);
    }

    private final List<Channel> channels;
    private final KeyValue saved;

    ChannelStore(List<Channel> channels, KeyValue saved) {
        this.channels = new ArrayList<>(channels);
        this.channels.sort(Comparator.comparingInt(c -> c.number));
        this.saved = saved;
    }

    /** Reads the format of assets/channels.json. */
    static ChannelStore parse(String json, KeyValue saved) throws JSONException {
        JSONArray array = new JSONArray(json);
        List<Channel> channels = new ArrayList<>();
        for (int i = 0; i < array.length(); i++) {
            JSONObject o = array.getJSONObject(i);
            JSONArray s = o.getJSONArray("sources");
            List<Channel.Source> sources = new ArrayList<>();
            for (int j = 0; j < s.length(); j++) {
                JSONObject source = s.getJSONObject(j);
                Map<String, String> headers = new LinkedHashMap<>();
                JSONObject h = source.optJSONObject("headers");
                if (h != null) {
                    for (Iterator<String> it = h.keys(); it.hasNext(); ) {
                        String key = it.next();
                        headers.put(key, h.getString(key));
                    }
                }
                sources.add(new Channel.Source(source.getString("url"),
                        Collections.unmodifiableMap(headers)));
            }
            channels.add(new Channel(o.getInt("number"), o.getString("name"),
                    o.getString("group"), o.optString("logo"),
                    Collections.unmodifiableList(sources)));
        }
        return new ChannelStore(channels, saved);
    }

    /** Channels of one group, or the favourites, in number order. */
    public List<Channel> inGroup(String group) {
        boolean favourites = FAVOURITES.equals(group);
        Set<String> keys = favourites ? favourites() : null;
        List<Channel> out = new ArrayList<>();
        for (Channel c : channels)
            if (favourites ? keys.contains(c.key()) : c.group.equals(group)) out.add(c);
        return out;
    }

    /** The channel with this number, or null. */
    public Channel byNumber(int number) {
        for (Channel c : channels)
            if (c.number == number) return c;
        return null;
    }

    /**
     * The channel delta places from current, wrapping at both ends. When current is not
     * in the list, going up enters at the first channel and going down at the last.
     * Null when the list is empty.
     */
    public Channel step(List<Channel> list, Channel current, int delta) {
        if (list.isEmpty()) return null;
        for (int i = 0; current != null && i < list.size(); i++)
            if (list.get(i).key().equals(current.key()))
                return list.get(Math.floorMod(i + delta, list.size()));
        return list.get(delta < 0 ? list.size() - 1 : 0);
    }

    public boolean isFavourite(Channel channel) {
        return favourites().contains(channel.key());
    }

    public void toggleFavourite(Channel channel) {
        Set<String> keys = favourites();
        if (!keys.remove(channel.key())) keys.add(channel.key());
        saved.put(FAVOURITES_KEY, String.join("\n", keys));
    }

    /** The last watched channel, else the first one. Null when there are no channels. */
    public Channel last() {
        String key = saved.get(LAST_KEY);
        for (Channel c : channels)
            if (c.key().equals(key)) return c;
        return channels.isEmpty() ? null : channels.get(0);
    }

    public void setLast(Channel channel) {
        saved.put(LAST_KEY, channel.key());
    }

    private Set<String> favourites() {
        String value = saved.get(FAVOURITES_KEY);
        Set<String> out = new LinkedHashSet<>();
        if (value != null && !value.isEmpty()) out.addAll(Arrays.asList(value.split("\n")));
        return out;
    }
}
