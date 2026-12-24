package protocol;

/**
 * Códigos de erro lógicos devolvidos pelo servidor nas respostas STATUS_ERROR.
 */
public enum ErrorCode {
    NOT_AUTHENTICATED((byte) 1),
    FORBIDDEN((byte) 2),
    INVALID_CREDENTIALS((byte) 3),
    USER_ALREADY_EXISTS((byte) 4),
    INVALID_DAG((byte) 5),
    UNKNOWN_STEP_TYPE((byte) 6),
    AGENT_NOT_FOUND((byte) 7),
    AGENT_ALREADY_REMOVING((byte) 8),
    ENTITY_NOT_FOUND((byte) 9),
    INTERNAL_ERROR((byte) 10),
    INVALID_ARGUMENT((byte) 11),
    AGENT_CONNECTION_FAILED((byte) 12),
    ALREADY_AUTHENTICATED((byte) 13),
    UNKNOWN((byte) 127);

    private final byte code;

    ErrorCode(byte code) {
        this.code = code;
    }

    public byte getCode() {
        return code;
    }

    public static ErrorCode fromCode(byte code) {
        for (ErrorCode value : values()) {
            if (value.code == code) {
                return value;
            }
        }
        return UNKNOWN;
    }
}
