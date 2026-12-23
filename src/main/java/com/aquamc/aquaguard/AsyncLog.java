package com.aquamc.aquaguard;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/**
 * Bounded asynchronous line log. offer() never blocks: when the queue is full the line is dropped and counted.
 * A single worker drains the queue in batches, so the file is written in a few large writes instead of one open per line.
 */
public final class AsyncLog {

    public interface Sink {
        void write(List<String> lines) throws IOException;
        default void close() throws IOException { }
    }

    private static final int BATCH = 500;

    private final BlockingQueue<String> queue;
    private final Sink sink;
    private final Consumer<String> onError;
    private final AtomicLong dropped = new AtomicLong();
    private final AtomicLong written = new AtomicLong();
    private final AtomicLong errors = new AtomicLong();
    private volatile boolean running;
    private Thread worker;

    public AsyncLog(Sink sink, int capacity, Consumer<String> onError) {
        if (capacity < 1) throw new IllegalArgumentException("capacity");
        this.queue = new ArrayBlockingQueue<>(capacity);
        this.sink = sink;
        this.onError = onError;
    }

    /** Never blocks. Returns false (and counts a drop) when the queue is full. */
    public boolean offer(String line) {
        boolean ok = queue.offer(line);
        if (!ok) dropped.incrementAndGet();
        return ok;
    }

    public long dropped() { return dropped.get(); }
    public long written() { return written.get(); }
    public long errors() { return errors.get(); }
    public int pending() { return queue.size(); }

    /** Writes everything queued right now. Used by the worker and by tests. */
    public synchronized void drainNow() {
        while (true) {
            List<String> batch = new ArrayList<>(BATCH);
            queue.drainTo(batch, BATCH);
            if (batch.isEmpty()) return;
            try {
                sink.write(batch);
                written.addAndGet(batch.size());
            } catch (IOException | RuntimeException e) {
                errors.incrementAndGet();
                onError.accept(e.toString());
            }
        }
    }

    public synchronized void start() {
        if (running) return;
        running = true;
        worker = new Thread(() -> {
            while (running) {
                if (queue.isEmpty()) {
                    try { Thread.sleep(50); } catch (InterruptedException e) { Thread.currentThread().interrupt(); return; }
                }
                drainNow();
            }
        }, "AquaGuard-FlagLog");
        worker.setDaemon(true);
        worker.start();
    }

    /** Stops the worker, writes what is left, and closes the sink. */
    public void stop() {
        running = false;
        if (worker != null) {
            try { worker.join(2000); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        }
        drainNow();
        try { sink.close(); } catch (IOException e) { onError.accept(e.toString()); }
    }
}
