package protocol;

/**
 * Constantes do protocolo binário cliente <-> servidor de coordenação.
 */
public final class MessageType {
    private MessageType() {
    }

    /** Tag reservada exclusivamente para notificações assíncronas do servidor. */
    public static final int NOTIFICATION_TAG = 0;

    // Opcodes de pedidos (Cliente -> Servidor)
    public static final byte REGISTER = 1;
    public static final byte LOGIN = 2;
    public static final byte ADMIN_LOGIN = 3;
    public static final byte SUBMIT_TASK = 4;
    public static final byte CLIENT_STATUS = 5;
    public static final byte ADMIN_STATUS = 6;
    public static final byte ADD_AGENT = 7;
    public static final byte REMOVE_AGENT = 8;
    public static final byte NEW_CLIENT_WINDOW = 9;
    public static final byte NEW_INSTITUTION_WINDOW = 10;

    // Estados de resposta (Servidor -> Cliente)
    public static final byte STATUS_OK = 0;
    public static final byte STATUS_ERROR = 1;

    // Tipos de notificação assíncrona (tag = NOTIFICATION_TAG)
    public static final byte NOTIFY_TASK_BLOCKED = 1;
    public static final byte NOTIFY_TASK_RESUMED = 2;

    // Motivos de bloqueio por falta de tokens
    public static final byte REASON_NONE = 0;
    public static final byte REASON_CLIENT_LIMIT = 1;
    public static final byte REASON_INSTITUTION_LIMIT = 2;
}
