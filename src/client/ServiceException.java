package client;

import protocol.ErrorCode;

/**
 * Erro lógico devolvido pelo servidor (ex.: credenciais inválidas, não autenticado,
 * tipo de etapa sem agentes registados). Distinto de IOException (erro de rede).
 */
public class ServiceException extends Exception {
    private static final long serialVersionUID = 1L;
    private final ErrorCode errorCode;

    public ServiceException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }

    public ErrorCode getErrorCode() {
        return errorCode;
    }
}
