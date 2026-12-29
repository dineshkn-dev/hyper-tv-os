package dev.hyper.launcher.livetv;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class TunerTest {

    /** What the tuner asked of the screen, for example "load a1" or "unavailable A". */
    private final List<String> calls = new ArrayList<>();
    private int attempt;

    private final Tuner.Output output = new Tuner.Output() {
        @Override public void load(Channel channel, Channel.Source source, int id) {
            calls.add("load " + source.url);
            attempt = id;
        }

        @Override public void unavailable(Channel channel) {
            calls.add("unavailable " + channel.name);
        }
    };

    /** One timer on a clock the test moves by hand. */
    private static final class FakeTimer implements Tuner.Timer {
        private long now, due;
        private Runnable task;

        @Override public void start(long ms, Runnable next) {
            due = now + ms;
            task = next;
        }

        @Override public void cancel() {
            task = null;
        }

        void advance(long ms) {
            long end = now + ms;
            while (task != null && due <= end) {
                now = due;
                Runnable run = task;
                task = null;
                run.run();
            }
            now = end;
        }
    }

    private final FakeTimer timer = new FakeTimer();
    private final Tuner tuner = new Tuner(output, timer);
    private final Channel a = channel("A", "a1", "a2");
    private final Channel b = channel("B", "b1");
    private final Channel c = channel("C", "c1");

    private static Channel channel(String name, String... urls) {
        List<Channel.Source> sources = new ArrayList<>();
        for (String url : urls) sources.add(new Channel.Source(url, Collections.emptyMap()));
        return new Channel(1, name, "Tamil", "", sources);
    }

    private void assertCalls(String... expected) {
        assertEquals(Arrays.asList(expected), calls);
    }

    @Test public void playLoadsAtOnce() {
        tuner.play(a);
        assertCalls("load a1");
    }

    @Test public void onlyTheLastOfFastZapsLoads() {
        tuner.zap(a);
        timer.advance(299);
        tuner.zap(b);
        timer.advance(299);
        tuner.zap(c);
        assertEquals(c, tuner.channel());
        timer.advance(299);
        assertCalls();
        timer.advance(1);
        assertCalls("load c1");
    }

    @Test public void errorsMoveThroughTheSourcesAndThenGiveUp() {
        tuner.play(a);
        tuner.failed(attempt);
        assertCalls("load a1", "load a2");
        tuner.failed(attempt);
        assertCalls("load a1", "load a2", "unavailable A");
        timer.advance(60_000);
        assertEquals(3, calls.size());
    }

    @Test public void silenceFor15SecondsCountsAsAnError() {
        tuner.play(a);
        timer.advance(14_999);
        assertCalls("load a1");
        timer.advance(1);
        assertCalls("load a1", "load a2");
        timer.advance(15_000);
        assertCalls("load a1", "load a2", "unavailable A");
    }

    @Test public void playingStopsTheClock() {
        tuner.play(b);
        assertTrue(tuner.playing(attempt));
        timer.advance(60_000);
        assertCalls("load b1");
    }

    @Test public void stallAfterPlayingIsTimedFromItsStart() {
        tuner.play(b);
        tuner.playing(attempt);
        timer.advance(60_000);
        tuner.buffering(attempt);
        timer.advance(10_000);
        // A repeated report must not extend the wait.
        tuner.buffering(attempt);
        timer.advance(5_000);
        assertCalls("load b1", "unavailable B");
    }

    @Test public void shortStallIsForgiven() {
        tuner.play(b);
        tuner.playing(attempt);
        tuner.buffering(attempt);
        timer.advance(14_000);
        tuner.playing(attempt);
        timer.advance(60_000);
        assertCalls("load b1");
    }

    @Test public void eventsOfTheOldChannelAreIgnoredWhileZapping() {
        tuner.play(a);
        int old = attempt;
        tuner.zap(b);
        tuner.failed(old);
        tuner.buffering(old);
        assertFalse(tuner.playing(old));
        assertCalls("load a1");
        timer.advance(300);
        assertCalls("load a1", "load b1");
        tuner.failed(old);
        assertFalse(tuner.playing(old));
        assertCalls("load a1", "load b1");
        // The late "playing" must not have stopped the clock of the new channel.
        timer.advance(15_000);
        assertCalls("load a1", "load b1", "unavailable B");
    }

    @Test public void oneSourceFailingTwiceSkipsNothing() {
        tuner.play(a);
        int first = attempt;
        tuner.failed(first);
        tuner.failed(first);
        assertCalls("load a1", "load a2");
    }

    @Test public void playAfterGivingUpStartsOverAtTheFirstSource() {
        assertFalse(tuner.gaveUp());
        tuner.play(a);
        tuner.failed(attempt);
        assertFalse(tuner.gaveUp());
        tuner.failed(attempt);
        assertTrue(tuner.gaveUp());
        tuner.play(tuner.channel());
        assertFalse(tuner.gaveUp());
        assertCalls("load a1", "load a2", "unavailable A", "load a1");
    }

    @Test public void zapLeavesTheFailedState() {
        tuner.play(b);
        tuner.failed(attempt);
        tuner.zap(c);
        assertFalse(tuner.gaveUp());
        timer.advance(300);
        assertCalls("load b1", "unavailable B", "load c1");
    }

    @Test public void stopSilencesEverythingAndKeepsTheChannel() {
        tuner.play(a);
        int old = attempt;
        tuner.zap(b);
        tuner.stop();
        timer.advance(60_000);
        tuner.failed(old);
        assertCalls("load a1");
        assertEquals(b, tuner.channel());
        tuner.play(tuner.channel());
        assertCalls("load a1", "load b1");
    }

    @Test public void channelWithoutSourcesIsUnavailable() {
        assertNull(tuner.channel());
        tuner.play(channel("Empty"));
        assertCalls("unavailable Empty");
    }
}
