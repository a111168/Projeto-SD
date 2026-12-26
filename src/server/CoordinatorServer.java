package server;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;

import protocol.TaggedConnection;

/** Servidor de coordenação: aceita conexões e cria uma sessão para cada cliente. */
public final class CoordinatorServer implements AutoCloseable {
    private final ServerConfig config;
    private final AccountManager accounts;
    private final ServerSocket serverSocket;

    public CoordinatorServer(ServerConfig config) throws IOException {
        this.config = config;
        this.accounts = new AccountManager(config.institutionLimit);
        this.serverSocket = new ServerSocket(config.port);
    }

    /** Porto real, útil nos testes quando se pede o porto 0 (qualquer porto livre). */
    public int getPort() {
        return serverSocket.getLocalPort();
    }

    /** Aceita clientes até o ServerSocket ser fechado, situação em que lança IOException. */
    public void run() throws IOException {
        while (true) {
            Socket socket = serverSocket.accept();
            try {
                new ClientSession(new TaggedConnection(socket), config, accounts).start();
            } catch (IOException e) {
                // Falhou só este cliente: o servidor continua a aceitar os outros.
                socket.close();
            }
        }
    }

    /** Deixa de aceitar clientes novos. As sessões abertas continuam até o cliente sair. */
    @Override
    public void close() throws IOException {
        serverSocket.close();
    }

    public static void main(String[] args) throws IOException {
        ServerConfig config;
        try {
            config = ServerConfig.fromArgs(args);
        } catch (IllegalArgumentException e) {
            System.err.println("Erro: " + e.getMessage());
            System.err.println("Uso: java server.CoordinatorServer <porto> <T> <LC> <LI> <admin> <password>");
            System.exit(1);
            return;
        }
        try (CoordinatorServer server = new CoordinatorServer(config)) {
            System.out.println("Servidor à escuta no porto " + server.getPort());
            server.run();
        }
    }
}
