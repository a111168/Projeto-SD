package server;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

import protocol.ErrorCode;
import protocol.Frame;
import protocol.MessageType;
import protocol.ProtocolIO;
import protocol.TaggedConnection;

/**
 * Sessão de um cliente ligado, com duas threads:
 *  - a leitora recebe os pedidos e trata-os;
 *  - a escritora é a única que escreve neste socket, a partir da Outbox.
 */
final class ClientSession {
    /** Respostas por escrever a partir das quais se deixa de ler pedidos deste cliente. */
    private static final int MAX_QUEUED_RESPONSES = 64;

    /** Antes do login só são aceites pedidos pequenos, para limitar a memória usada. */
    private static final int MAX_FRAME_BEFORE_LOGIN = 64 * 1024;

    private final TaggedConnection conn;
    private final ServerConfig config;
    private final AccountManager accounts;
    private final Outbox outbox = new Outbox(MAX_QUEUED_RESPONSES);

    // Só a thread leitora usa estes dois campos, por isso não precisam de lock.
    private User user = null;
    private boolean admin = false;

    ClientSession(TaggedConnection conn, ServerConfig config, AccountManager accounts) {
        this.conn = conn;
        this.config = config;
        this.accounts = accounts;
    }

    void start() {
        new Thread(this::writerLoop, "session-writer").start();
        new Thread(this::readerLoop, "session-reader").start();
    }

    private void readerLoop() {
        try {
            while (outbox.awaitSpace()) {
                int maxSize = isAuthenticated()
                        ? TaggedConnection.MAX_FRAME_SIZE
                        : MAX_FRAME_BEFORE_LOGIN;
                Frame request = conn.receive(maxSize);
                if (request.getTag() == MessageType.NOTIFICATION_TAG) {
                    throw new IOException("Tag reservada a notificações usada num pedido");
                }
                handle(request);
            }
        } catch (IOException | InterruptedException e) {
            // O cliente saiu ou violou o protocolo: a sessão termina.
        } finally {
            close();
        }
    }

    private void writerLoop() {
        try {
            Frame frame;
            while ((frame = outbox.take()) != null) {
                conn.send(frame);
            }
        } catch (IOException | InterruptedException e) {
            // Já não é possível escrever para este cliente: a sessão termina.
        } finally {
            close();
        }
    }

    /**
     * Chamado pelas duas threads: a primeira a terminar obriga a outra a terminar.
     * Fechar a Outbox acorda quem espera nela, e fechar o socket acorda quem está
     * bloqueado a ler ou a escrever.
     */
    private void close() {
        outbox.close();
        try {
            conn.close();
        } catch (IOException e) {
            // Nada a fazer: o socket já não vai ser usado.
        }
    }

    private boolean isAuthenticated() {
        return user != null || admin;
    }

    private void handle(Frame request) throws IOException {
        int tag = request.getTag();
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(request.getData()));
        try {
            byte operation = in.readByte();
            switch (operation) {
                case MessageType.REGISTER:
                    handleRegister(tag, in);
                    break;
                case MessageType.LOGIN:
                    handleLogin(tag, in);
                    break;
                case MessageType.ADMIN_LOGIN:
                    handleAdminLogin(tag, in);
                    break;
                default:
                    handleAuthenticated(tag, operation);
                    break;
            }
        } catch (IOException e) {
            // O frame chegou inteiro, só o conteúdo é inválido: a conexão continua utilizável.
            replyError(tag, ErrorCode.INVALID_ARGUMENT, "Pedido mal formado");
        }
    }

    private void handleRegister(int tag, DataInputStream in) throws IOException {
        String username = ProtocolIO.readString(in);
        String password = ProtocolIO.readString(in);
        String institution = ProtocolIO.readString(in);

        if (username.isEmpty() || password.isEmpty() || institution.isEmpty()) {
            replyError(tag, ErrorCode.INVALID_ARGUMENT,
                    "Nome, palavra-passe e instituição são obrigatórios");
        } else if (accounts.register(username, password, institution)) {
            replyOk(tag);
        } else {
            replyError(tag, ErrorCode.USER_ALREADY_EXISTS, "Já existe um utilizador com esse nome");
        }
    }

    private void handleLogin(int tag, DataInputStream in) throws IOException {
        String username = ProtocolIO.readString(in);
        String password = ProtocolIO.readString(in);
        String institution = ProtocolIO.readString(in);

        if (isAuthenticated()) {
            replyError(tag, ErrorCode.ALREADY_AUTHENTICATED, "Esta conexão já está autenticada");
            return;
        }
        user = accounts.authenticate(username, password, institution);
        if (user != null) {
            replyOk(tag);
        } else {
            replyError(tag, ErrorCode.INVALID_CREDENTIALS, "Credenciais inválidas");
        }
    }

    private void handleAdminLogin(int tag, DataInputStream in) throws IOException {
        String username = ProtocolIO.readString(in);
        String password = ProtocolIO.readString(in);

        if (isAuthenticated()) {
            replyError(tag, ErrorCode.ALREADY_AUTHENTICATED, "Esta conexão já está autenticada");
            return;
        }
        admin = config.adminUsername.equals(username) && config.adminPassword.equals(password);
        if (admin) {
            replyOk(tag);
        } else {
            replyError(tag, ErrorCode.INVALID_CREDENTIALS, "Credenciais inválidas");
        }
    }

    /** Todas as operações que exigem login passam por aqui. */
    private void handleAuthenticated(int tag, byte operation) throws IOException {
        if (!isAuthenticated()) {
            replyError(tag, ErrorCode.NOT_AUTHENTICATED, "É necessário autenticar primeiro");
            return;
        }
        // Próximas fases: tarefas, agentes, janelas e consulta de estado.
        replyError(tag, ErrorCode.INVALID_ARGUMENT, "Operação não suportada: " + operation);
    }

    private void replyOk(int tag) {
        outbox.put(new Frame(tag, new byte[] {MessageType.STATUS_OK}));
    }

    private void replyError(int tag, ErrorCode code, String message) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeByte(MessageType.STATUS_ERROR);
        out.writeByte(code.getCode());
        ProtocolIO.writeString(out, message);
        out.flush();
        outbox.put(new Frame(tag, bytes.toByteArray()));
    }
}
