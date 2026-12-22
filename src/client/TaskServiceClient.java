package client;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.Socket;
import java.util.List;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

import protocol.ErrorCode;
import protocol.MessageType;
import protocol.Notification;
import protocol.ProtocolIO;
import protocol.TaggedConnection;
import protocol.TaskGraph;

/**
 * Início da biblioteca cliente (independente da UI).
 *
 * Mantém uma única ligação TCP ao servidor de coordenação através de um Demultiplexer,
 * suportando múltiplas threads concorrentes a submeter pedidos e uma thread dedicada
 * para despachar notificações assíncronas (tag = 0).
 */
public final class TaskServiceClient implements AutoCloseable {
    private final Demultiplexer demux;
    private final Lock tagLock = new ReentrantLock();
    private int nextTag = 1;

    private final Lock listenerLock = new ReentrantLock();
    private NotificationListener notificationListener;
    private final Thread notificationThread;

    public TaskServiceClient(String host, int port) throws IOException {
        this(host, port, null);
    }

    public TaskServiceClient(String host, int port, NotificationListener listener) throws IOException {
        this.notificationListener = listener;
        Socket socket = new Socket(host, port);
        try {
            TaggedConnection conn = new TaggedConnection(socket);
            this.demux = new Demultiplexer(conn);
        } catch (IOException e) {
            socket.close();
            throw e;
        }

        this.demux.start();
        this.notificationThread = new Thread(this::notificationLoop, "client-notification-dispatcher");
        this.notificationThread.start();
    }

    public void setNotificationListener(NotificationListener listener) {
        listenerLock.lock();
        try {
            this.notificationListener = listener;
        } finally {
            listenerLock.unlock();
        }
    }

    private int allocateTag() {
        tagLock.lock();
        try {
            int tag = nextTag;
            nextTag = (nextTag == Integer.MAX_VALUE) ? 1 : nextTag + 1;
            return tag;
        } finally {
            tagLock.unlock();
        }
    }

    /**
     * Envia um pedido já serializado, aguarda a resposta com a mesma tag e valida
     * o cabeçalho STATUS_OK / STATUS_ERROR.
     */
    private DataInputStream sendRequest(byte[] requestPayload)
            throws IOException, ServiceException, InterruptedException {
        int tag = allocateTag();
        demux.send(tag, requestPayload);
        byte[] responsePayload = demux.receive(tag);

        DataInputStream in = new DataInputStream(new ByteArrayInputStream(responsePayload));
        byte status = in.readByte();
        if (status == MessageType.STATUS_OK) {
            return in;
        }
        if (status == MessageType.STATUS_ERROR) {
            ErrorCode code = ErrorCode.fromCode(in.readByte());
            String message = ProtocolIO.readString(in);
            throw new ServiceException(code, message);
        }
        throw new IOException("Estado de resposta desconhecido: " + status);
    }

    private void notificationLoop() {
        try {
            while (true) {
                byte[] payload = demux.receive(MessageType.NOTIFICATION_TAG);
                DataInputStream in = new DataInputStream(new ByteArrayInputStream(payload));
                Notification notification = Notification.deserialize(in);

                NotificationListener listener;
                listenerLock.lock();
                try {
                    listener = this.notificationListener;
                } finally {
                    listenerLock.unlock();
                }

                if (listener != null) {
                    listener.onNotification(notification);
                }
            }
        } catch (IOException | InterruptedException ignored) {
            // Termina naturalmente quando a ligação é fechada.
        }
    }

    public void register(String username, String password, String institution)
            throws IOException, ServiceException, InterruptedException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(baos);
        out.writeByte(MessageType.REGISTER);
        ProtocolIO.writeString(out, username);
        ProtocolIO.writeString(out, password);
        ProtocolIO.writeString(out, institution);
        out.flush();

        sendRequest(baos.toByteArray());
    }

    public void login(String username, String password, String institution)
            throws IOException, ServiceException, InterruptedException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(baos);
        out.writeByte(MessageType.LOGIN);
        ProtocolIO.writeString(out, username);
        ProtocolIO.writeString(out, password);
        ProtocolIO.writeString(out, institution);
        out.flush();

        sendRequest(baos.toByteArray());
    }

    public void adminLogin(String username, String password)
            throws IOException, ServiceException, InterruptedException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(baos);
        out.writeByte(MessageType.ADMIN_LOGIN);
        ProtocolIO.writeString(out, username);
        ProtocolIO.writeString(out, password);
        out.flush();

        sendRequest(baos.toByteArray());
    }

    public List<String> submitTask(TaskGraph graph, List<String> input)
            throws IOException, ServiceException, InterruptedException {
        if (graph == null) {
            throw new IllegalArgumentException("O grafo da tarefa não pode ser null");
        }
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(baos);
        out.writeByte(MessageType.SUBMIT_TASK);
        graph.serialize(out);
        ProtocolIO.writeStringList(out, input);
        out.flush();

        DataInputStream resp = sendRequest(baos.toByteArray());
        return ProtocolIO.readStringList(resp);
    }

    // Próximos passos da Parte 1 (seguindo exatamente o mesmo padrão de sendRequest):
    // - getClientStatus()
    // - getAdminStatus()
    // - addAgent(type, host, port, maxConcurrent)
    // - removeAgent(agentId)
    // - startNewClientWindow(username)
    // - startNewInstitutionWindow(institution)

    @Override
    public void close() throws IOException {
        demux.close();
        if (Thread.currentThread() != notificationThread) {
            notificationThread.interrupt();
        }
    }
}
