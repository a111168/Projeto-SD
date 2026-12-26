package protocol;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.Socket;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Conexão TCP com enquadramento (framing) e tags sobre DataInputStream/DataOutputStream.
 *
 * Usa locks independentes para leitura e escrita, permitindo enviar e receber
 * em simultâneo sobre a mesma ligação TCP sem misturar bytes de frames diferentes.
 */
public final class TaggedConnection implements AutoCloseable {
    /** Tamanho máximo dos dados de um frame, para um tamanho inválido não esgotar a memória. */
    public static final int MAX_FRAME_SIZE = 16 * 1024 * 1024;

    private final Socket socket;
    private final DataInputStream in;
    private final DataOutputStream out;
    private final Lock readLock = new ReentrantLock();
    private final Lock writeLock = new ReentrantLock();

    public TaggedConnection(Socket socket) throws IOException {
        this.socket = socket;
        this.in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
        this.out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
    }

    public void send(Frame frame) throws IOException {
        send(frame.getTag(), frame.getData());
    }

    public void send(int tag, byte[] data) throws IOException {
        byte[] payload = (data != null) ? data : new byte[0];
        if (payload.length > MAX_FRAME_SIZE) {
            throw new IOException("Mensagem demasiado grande: " + payload.length + " bytes");
        }
        writeLock.lock();
        try {
            out.writeInt(tag);
            out.writeInt(payload.length);
            out.write(payload);
            out.flush();
        } finally {
            writeLock.unlock();
        }
    }

    public Frame receive() throws IOException {
        return receive(MAX_FRAME_SIZE);
    }

    /** Recebe um frame, rejeitando-o antes de reservar memória se exceder maxSize. */
    public Frame receive(int maxSize) throws IOException {
        readLock.lock();
        try {
            int tag = in.readInt();
            int len = in.readInt();
            if (len < 0 || len > maxSize) {
                throw new IOException("Tamanho de frame inválido: " + len);
            }
            byte[] data = new byte[len];
            in.readFully(data);
            return new Frame(tag, data);
        } finally {
            readLock.unlock();
        }
    }

    @Override
    public void close() throws IOException {
        // Fecha diretamente o socket sem adquirir readLock para desbloquear
        // imediatamente qualquer thread presa em in.readInt().
        socket.close();
    }
}
