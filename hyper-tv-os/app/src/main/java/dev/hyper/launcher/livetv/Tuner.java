package dev.hyper.launcher.livetv;

/**
 * Decides which stream to open and when to give up on it. Free of Android classes.
 * Every load gets an attempt number, and reports about an older attempt are ignored,
 * so a slow stream cannot disturb the channel that replaced it.
 */
final class Tuner {

    /** How long the remote must rest before a zap loads. */
    static final long ZAP_MS = 300;
    /** Longest wait for a picture, at the start or after a stall. */
    static final long STALL_MS = 15_000;

    /** The player side. */
    interface Output {
        void load(Channel channel, Channel.Source source, int attempt);

        /** Every source of the channel failed. */
        void unavailable(Channel channel);
    }

    /** A single timer: starting it replaces the task that was waiting. */
    interface Timer {
        void start(long ms, Runnable task);

        void cancel();
    }

    private final Output output;
    private final Timer timer;
    private Channel channel;
    private int source, attempt;
    private boolean waiting, gaveUp;

    Tuner(Output output, Timer timer) {
        this.output = output;
        this.timer = timer;
    }

    /** The chosen channel, which may not have loaded yet. Null before the first one. */
    Channel channel() {
        return channel;
    }

    /** Selects a channel and loads it once the remote rests. */
    void zap(Channel next) {
        select(next);
        timer.start(ZAP_MS, () -> open(0));
    }

    /** Selects a channel and loads it now. */
    void play(Channel next) {
        select(next);
        open(0);
    }

    /** Tries the channel again if it was given up on. False when there was nothing to do. */
    boolean retry() {
        if (!gaveUp) return false;
        play(channel);
        return true;
    }

    /** Ends the current attempt. The channel stays selected. */
    void stop() {
        attempt++;
        gaveUp = false;
        timer.cancel();
    }

    /** The picture is moving. False when the report is out of date. */
    boolean playing(int id) {
        if (id != attempt) return false;
        waiting = false;
        timer.cancel();
        return true;
    }

    void buffering(int id) {
        if (id == attempt && !waiting) await();
    }

    void failed(int id) {
        if (id == attempt) open(source + 1);
    }

    private void select(Channel next) {
        stop();
        channel = next;
    }

    private void open(int index) {
        attempt++;
        source = index;
        if (index >= channel.sources.size()) {
            gaveUp = true;
            timer.cancel();
            output.unavailable(channel);
            return;
        }
        await();
        output.load(channel, channel.sources.get(index), attempt);
    }

    private void await() {
        waiting = true;
        timer.start(STALL_MS, () -> open(source + 1));
    }
}
