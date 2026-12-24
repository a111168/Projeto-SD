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

import protocol.AdminStatus;
import protocol.ClientStatus;
import protocol.ErrorCode;
import protocol.MessageType;
import protocol.Notification;
import protocol.ProtocolIO;
import protocol.TaggedConnection;
import protocol.TaskGraph;

/**
 * Biblioteca cliente (independente da interface com o utilizador).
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
        requireNonEmpty(host, "host");
        validatePort(port);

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

    private static void requireNonEmpty(String value, String fieldName) {
        if (value == null || value.isEmpty()) {
            throw new IllegalArgumentException(fieldName + " não pode ser null ou vazio");
        }
    }

    private static void validatePort(int port) {
        if (port < 1 || port > 65535) {
            throw new IllegalArgumentException("Porto inválido: " + port);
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
        requireNonEmpty(username, "username");
        requireNonEmpty(password, "password");
        requireNonEmpty(institution, "institution");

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
        requireNonEmpty(username, "username");
        requireNonEmpty(password, "password");
        requireNonEmpty(institution, "institution");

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
        requireNonEmpty(username, "username");
        requireNonEmpty(password, "password");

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
        if (input == null) {
            throw new IllegalArgumentException("A lista de input não pode ser null");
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

    public ClientStatus getClientStatus()
            throws IOException, ServiceException, InterruptedException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(baos);
        out.writeByte(MessageType.CLIENT_STATUS);
        out.flush();

        DataInputStream resp = sendRequest(baos.toByteArray());
        return ClientStatus.deserialize(resp);
    }

    public AdminStatus getAdminStatus()
            throws IOException, ServiceException, InterruptedException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(baos);
        out.writeByte(MessageType.ADMIN_STATUS);
        out.flush();

        DataInputStream resp = sendRequest(baos.toByteArray());
        return AdminStatus.deserialize(resp);
    }

    public int addAgent(String stepType, String host, int port, int maxConcurrent)
            throws IOException, ServiceException, InterruptedException {
        requireNonEmpty(stepType, "stepType");
        requireNonEmpty(host, "host");
        validatePort(port);
        if (maxConcurrent <= 0) {
            throw new IllegalArgumentException("maxConcurrent tem de ser positivo: " + maxConcurrent);
        }

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(baos);
        out.writeByte(MessageType.ADD_AGENT);
        ProtocolIO.writeString(out, stepType);
        ProtocolIO.writeString(out, host);
        out.writeInt(port);
        out.writeInt(maxConcurrent);
        out.flush();

        DataInputStream resp = sendRequest(baos.toByteArray());
        return resp.readInt();
    }

    public void removeAgent(int agentId)
            throws IOException, ServiceException, InterruptedException {
        if (agentId < 0) {
            throw new IllegalArgumentException("agentId inválido: " + agentId);
        }

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(baos);
        out.writeByte(MessageType.REMOVE_AGENT);
        out.writeInt(agentId);
        out.flush();

        sendRequest(baos.toByteArray());
    }

    public void startNewClientWindow(String username)
            throws IOException, ServiceException, InterruptedException {
        requireNonEmpty(username, "username");

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(baos);
        out.writeByte(MessageType.NEW_CLIENT_WINDOW);
        ProtocolIO.writeString(out, username);
        out.flush();

        sendRequest(baos.toByteArray());
    }

    public void startNewInstitutionWindow(String institution)
            throws IOException, ServiceException, InterruptedException {
        requireNonEmpty(institution, "institution");

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(baos);
        out.writeByte(MessageType.NEW_INSTITUTION_WINDOW);
        ProtocolIO.writeString(out, institution);
        out.flush();

        sendRequest(baos.toByteArray());
    }

    @Override
    public void close() throws IOException {
        demux.close();
        if (Thread.currentThread() != notificationThread) {
            notificationThread.interrupt();
        }
    }
}
