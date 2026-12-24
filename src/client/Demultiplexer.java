package client;

import java.io.EOFException;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

import protocol.Frame;
import protocol.MessageType;
import protocol.TaggedConnection;

/**
 * Desmultiplexador do lado cliente sobre uma única TaggedConnection.
 *
 * Mantém uma única thread leitora que encaminha cada frame para a fila e Condition
 * específicas da sua tag, acordando apenas a thread à espera dessa tag.
 */
public final class Demultiplexer implements AutoCloseable {
    private static final class Entry {
        final Queue<byte[]> queue = new ArrayDeque<>();
        final Condition cond;
        int waiters = 0;

        Entry(Condition cond) {
            this.cond = cond;
        }
    }

    private final TaggedConnection conn;
    private final Lock lock = new ReentrantLock();
    private final Map<Integer, Entry> entries = new HashMap<>();
    private final Set<Integer> cancelledTags = new HashSet<>();
    private IOException exception = null;
    private boolean closed = false;
    private Thread readerThread;

    public Demultiplexer(TaggedConnection conn) {
        this.conn = conn;
    }

    private Entry getOrCreateEntry(int tag) {
        Entry entry = entries.get(tag);
        if (entry == null) {
            entry = new Entry(lock.newCondition());
            entries.put(tag, entry);
        }
        return entry;
    }

    public void start() {
        lock.lock();
        try {
            if (readerThread != null) {
                return;
            }
            readerThread = new Thread(this::readerLoop, "client-demux-reader");
            readerThread.start();
        } finally {
            lock.unlock();
        }
    }

    private void readerLoop() {
        try {
            while (true) {
                Frame frame = conn.receive(); // Fora do lock do mapa!
                lock.lock();
                try {
                    int tag = frame.getTag();
                    if (tag != MessageType.NOTIFICATION_TAG && cancelledTags.remove(tag)) {
                        continue;
                    }
                    Entry entry = getOrCreateEntry(tag);
                    entry.queue.add(frame.getData());
                    entry.cond.signal();
                } finally {
                    lock.unlock();
                }
            }
        } catch (IOException ex) {
            lock.lock();
            try {
                if (exception == null) {
                    exception = ex;
                }
                for (Entry entry : entries.values()) {
                    entry.cond.signalAll();
                }
            } finally {
                lock.unlock();
            }
        }
    }

    public void send(int tag, byte[] data) throws IOException {
        conn.send(tag, data);
    }

    public byte[] receive(int tag) throws IOException, InterruptedException {
        lock.lock();
        try {
            Entry entry = getOrCreateEntry(tag);
            entry.waiters++;
            try {
                while (entry.queue.isEmpty() && exception == null && !closed) {
                    entry.cond.await();
                }
                byte[] data = entry.queue.poll();
                if (data != null) {
                    return data;
                }
                if (exception != null) {
                    throw exception;
                }
                throw new EOFException("Ligação fechada");
            } catch (InterruptedException ie) {
                if (tag != MessageType.NOTIFICATION_TAG) {
                    if (entry.queue.isEmpty() && entry.waiters == 1 && exception == null && !closed) {
                        cancelledTags.add(tag);
                    } else if (entry.waiters == 1) {
                        entry.queue.clear();
                    }
                }
                throw ie;
            } finally {
                entry.waiters--;
                if (tag != MessageType.NOTIFICATION_TAG
                        && entry.waiters == 0
                        && entry.queue.isEmpty()) {
                    entries.remove(tag);
                }
            }
        } finally {
            lock.unlock();
        }
    }

    @Override
    public void close() throws IOException {
        lock.lock();
        try {
            closed = true;
            cancelledTags.clear();
            for (Entry entry : entries.values()) {
                entry.cond.signalAll();
            }
        } finally {
            lock.unlock();
        }
        conn.close();
    }
}
