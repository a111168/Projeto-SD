package server;

/**
 * Parâmetros configuráveis do servidor. Imutável, por isso pode ser partilhado
 * entre threads sem lock.
 */
public final class ServerConfig {
    public final int port;
    /** T: tokens consumidos por cada etapa. */
    public final int tokensPerStep;
    /** LC: limite de tokens por cliente em cada janela. */
    public final int clientLimit;
    /** LI: limite de tokens por instituição em cada janela. */
    public final int institutionLimit;
    public final String adminUsername;
    public final String adminPassword;

    public ServerConfig(int port, int tokensPerStep, int clientLimit, int institutionLimit,
                        String adminUsername, String adminPassword) {
        if (port < 0 || port > 65535) {
            throw new IllegalArgumentException("Porto inválido: " + port);
        }
        if (tokensPerStep <= 0) {
            throw new IllegalArgumentException("T tem de ser positivo");
        }
        // Com um limite inferior a T nenhuma etapa poderia alguma vez executar.
        if (clientLimit < tokensPerStep || institutionLimit < tokensPerStep) {
            throw new IllegalArgumentException("LC e LI têm de ser pelo menos T");
        }
        if (adminUsername.isEmpty() || adminPassword.isEmpty()) {
            throw new IllegalArgumentException("Credenciais de administrador vazias");
        }
        this.port = port;
        this.tokensPerStep = tokensPerStep;
        this.clientLimit = clientLimit;
        this.institutionLimit = institutionLimit;
        this.adminUsername = adminUsername;
        this.adminPassword = adminPassword;
    }

    public static ServerConfig fromArgs(String[] args) {
        if (args.length != 6) {
            throw new IllegalArgumentException("Número de argumentos inválido");
        }
        return new ServerConfig(
                Integer.parseInt(args[0]),
                Integer.parseInt(args[1]),
                Integer.parseInt(args[2]),
                Integer.parseInt(args[3]),
                args[4],
                args[5]);
    }
}
