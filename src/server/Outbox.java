package server;

import java.util.ArrayDeque;
import java.util.Queue;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

import protocol.Frame;

/**
 * Fila de mensagens à espera de serem escritas no socket de um cliente.
 *
 * Qualquer thread do servidor pode chamar put(), que nunca espera pelo cliente.
 * Só a thread escritora da sessão chama take(), e só a leitora chama awaitSpace().
 * Como há no máximo uma thread à espera em cada condição, basta signal().
 */
final class Outbox {
    private final int capacity;
    private final Lock lock = new ReentrantLock();
    private final Condition notEmpty = lock.newCondition();
    private final Condition hasSpace = lock.newCondition();
    private final Queue<Frame> queue = new ArrayDeque<>();
    private boolean closed = false;

    Outbox(int capacity) {
        this.capacity = capacity;
    }

    /** Acrescenta uma mensagem. Se a sessão já fechou, a mensagem é descartada. */
    void put(Frame frame) {
        lock.lock();
        try {
            if (closed) {
                return;
            }
            queue.add(frame);
            if (queue.size() == 1) {
                notEmpty.signal(); // A escritora só espera com a fila vazia.
            }
        } finally {
            lock.unlock();
        }
    }

    /** Espera pela próxima mensagem. Devolve null quando a sessão fecha. */
    Frame take() throws InterruptedException {
        lock.lock();
        try {
            while (queue.isEmpty() && !closed) {
                notEmpty.await();
            }
            if (closed) {
                return null;
            }
            Frame frame = queue.poll();
            if (queue.size() == capacity - 1) {
                hasSpace.signal(); // Acabou de passar de cheia a não cheia.
            }
            return frame;
        } finally {
            lock.unlock();
        }
    }

    /**
     * Espera enquanto houver demasiadas mensagens por escrever.
     * Devolve false quando a sessão fecha.
     */
    boolean awaitSpace() throws InterruptedException {
        lock.lock();
        try {
            while (queue.size() >= capacity && !closed) {
                hasSpace.await();
            }
            return !closed;
        } finally {
            lock.unlock();
        }
    }

    void close() {
        lock.lock();
        try {
            closed = true;
            queue.clear();
            notEmpty.signal();
            hasSpace.signal();
        } finally {
            lock.unlock();
        }
    }
}
