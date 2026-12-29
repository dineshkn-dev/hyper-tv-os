package dev.hyper.launcher.livetv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.json.JSONException;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class ChannelStoreTest {

    /** Deliberately out of number order. */
    private static final String JSON = "["
            + entry(2, "Beta", "Tamil") + "," + entry(1, "Alpha", "Tamil") + ","
            + entry(3, "Gamma", "Tamil") + ","
            + "{\"number\":4,\"name\":\"Alpha\",\"group\":\"Telugu\",\"logo\":\"l\",\"sources\":["
            + "{\"url\":\"u1\",\"headers\":{\"Referer\":\"r\"}},{\"url\":\"u2\",\"headers\":{}}]}]";

    private final Map<String, String> saved = new HashMap<>();
    private final ChannelStore.KeyValue kv = new ChannelStore.KeyValue() {
        @Override public String get(String key) {
            return saved.get(key);
        }

        @Override public void put(String key, String value) {
            saved.put(key, value);
        }
    };

    private static String entry(int number, String name, String group) {
        return "{\"number\":" + number + ",\"name\":\"" + name + "\",\"group\":\"" + group
                + "\",\"logo\":\"\",\"sources\":[{\"url\":\"u\",\"headers\":{}}]}";
    }

    private ChannelStore store() throws JSONException {
        return ChannelStore.parse(JSON, kv);
    }

    private static List<String> names(List<Channel> list) {
        List<String> out = new ArrayList<>();
        for (Channel c : list) out.add(c.group + "/" + c.name);
        return out;
    }

    @Test public void findsByNumber() throws JSONException {
        assertEquals("Gamma", store().byNumber(3).name);
        assertNull(store().byNumber(9));
    }

    @Test public void parsesSourcesAndHeaders() throws JSONException {
        Channel c = store().inGroup("Telugu").get(0);
        assertEquals(4, c.number);
        assertEquals("l", c.logo);
        assertEquals(2, c.sources.size());
        assertEquals("u1", c.sources.get(0).url);
        assertEquals("r", c.sources.get(0).headers.get("Referer"));
        assertTrue(c.sources.get(1).headers.isEmpty());
    }

    @Test public void groupIsInNumberOrder() throws JSONException {
        assertEquals(List.of("Tamil/Alpha", "Tamil/Beta", "Tamil/Gamma"),
                names(store().inGroup("Tamil")));
        assertTrue(store().inGroup("Kannada").isEmpty());
    }

    @Test public void stepWraps() throws JSONException {
        ChannelStore s = store();
        List<Channel> l = s.inGroup("Tamil");
        assertEquals("Alpha", s.step(l, l.get(2), 1).name);
        assertEquals("Gamma", s.step(l, l.get(0), -1).name);
        assertEquals("Beta", s.step(l, l.get(0), 4).name);
    }

    @Test public void stepFromOutsideTheListEntersAtAnEnd() throws JSONException {
        ChannelStore s = store();
        List<Channel> l = s.inGroup("Tamil");
        Channel other = s.inGroup("Telugu").get(0);
        assertEquals("Alpha", s.step(l, other, 1).name);
        assertEquals("Gamma", s.step(l, other, -1).name);
        assertEquals("Alpha", s.step(l, null, 1).name);
    }

    @Test public void stepOnEmptyListIsNull() throws JSONException {
        assertNull(store().step(Collections.emptyList(), null, 1));
    }

    @Test public void missingLastFallsBackToFirst() throws JSONException {
        assertEquals("Alpha", store().last().name);
        saved.put("liveLast", "Tamil/Removed");
        assertEquals("Tamil/Alpha", names(List.of(store().last())).get(0));
    }

    @Test public void lastIsRememberedByGroupAndName() throws JSONException {
        ChannelStore s = store();
        s.setLast(s.inGroup("Telugu").get(0));
        assertEquals("Telugu/Alpha", saved.get("liveLast"));
        assertEquals(4, store().last().number);
    }

    @Test public void lastWithNoChannelsIsNull() throws JSONException {
        assertNull(ChannelStore.parse("[]", kv).last());
    }

    @Test public void favouriteToggles() throws JSONException {
        ChannelStore s = store();
        Channel gamma = s.inGroup("Tamil").get(2);
        Channel telugu = s.inGroup("Telugu").get(0);
        s.toggleFavourite(telugu);
        s.toggleFavourite(gamma);
        assertTrue(s.isFavourite(gamma));
        assertEquals(List.of("Tamil/Gamma", "Telugu/Alpha"),
                names(store().inGroup(ChannelStore.FAVOURITES)));
        s.toggleFavourite(gamma);
        assertFalse(s.isFavourite(gamma));
        assertEquals(List.of("Telugu/Alpha"), names(store().inGroup("Favourites")));
    }

    @Test public void missingFavouriteIsIgnored() throws JSONException {
        saved.put("liveFavourites", "Tamil/Removed\nTamil/Beta");
        assertEquals(List.of("Tamil/Beta"), names(store().inGroup("Favourites")));
    }

    @Test public void groupsAreInScreenOrder() {
        assertEquals(java.util.Arrays.asList(
                "Favourites", "Tamil", "Telugu", "Kannada", "Hindi Music"), ChannelStore.GROUPS);
    }
}
