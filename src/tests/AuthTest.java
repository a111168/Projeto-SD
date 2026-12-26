package tests;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

import client.ServiceException;
import client.TaskServiceClient;
import protocol.ErrorCode;
import protocol.MessageType;
import protocol.ProtocolIO;
import protocol.TaggedConnection;
import protocol.TaskGraph;
import server.AccountManager;
import server.CoordinatorServer;
import server.ServerConfig;

/** Testes de registo, login e isolamento entre clientes, contra um servidor real em localhost. */
public final class AuthTest {
    private interface Action {
        void run() throws Exception;
    }

    private static int port;
    private static int failures = 0;

    public static void main(String[] args) throws Exception {
        CoordinatorServer server = new CoordinatorServer(
                new ServerConfig(0, 1, 100, 500, "admin", "segredo"));
        port = server.getPort();
        new Thread(() -> {
            try {
                server.run();
            } catch (IOException e) {
                // Servidor fechado no fim dos testes.
            }
        }).start();

        test("registo e login", AuthTest::registerAndLogin);
        test("credenciais erradas", AuthTest::wrongCredentials);
        test("utilizador repetido", AuthTest::duplicateUser);
        test("login de administrador", AuthTest::adminLogin);
        test("pedido sem login", AuthTest::requestWithoutLogin);
        test("registos simultâneos do mesmo nome", AuthTest::concurrentRegistration);
        test("pedido mal formado não fecha a conexão", AuthTest::malformedRequest);
        test("frame gigante fecha só essa conexão", AuthTest::hugeFrame);
        test("cliente que não lê respostas", AuthTest::slowClient);
        test("as threads das sessões terminam", AuthTest::threadsEnd);

        server.close();
        System.out.println(failures == 0 ? "Todos os testes passaram." : failures + " teste(s) falharam.");
        System.exit(failures == 0 ? 0 : 1);
    }

    private static void registerAndLogin() throws Exception {
        try (TaskServiceClient c = connect()) {
            c.register("ana", "pw", "UM");
            c.login("ana", "pw", "UM");
            expect(ErrorCode.ALREADY_AUTHENTICATED, () -> c.login("ana", "pw", "UM"));
        }
    }

    private static void wrongCredentials() throws Exception {
        try (TaskServiceClient c = connect()) {
            c.register("rui", "pw", "UM");
            expect(ErrorCode.INVALID_CREDENTIALS, () -> c.login("rui", "errada", "UM"));
            expect(ErrorCode.INVALID_CREDENTIALS, () -> c.login("rui", "pw", "outra"));
            expect(ErrorCode.INVALID_CREDENTIALS, () -> c.login("ninguem", "pw", "UM"));
            c.login("rui", "pw", "UM"); // Depois de falhar, ainda é possível entrar.
        }
    }

    private static void duplicateUser() throws Exception {
        try (TaskServiceClient c = connect()) {
            c.register("eva", "pw", "UM");
            expect(ErrorCode.USER_ALREADY_EXISTS, () -> c.register("eva", "nova", "UP"));
            c.login("eva", "pw", "UM"); // O registo original não foi alterado.
        }
    }

    private static void adminLogin() throws Exception {
        try (TaskServiceClient c = connect()) {
            expect(ErrorCode.INVALID_CREDENTIALS, () -> c.adminLogin("admin", "errada"));
            c.adminLogin("admin", "segredo");
        }
    }

    private static void requestWithoutLogin() throws Exception {
        TaskGraph graph = new TaskGraph().addStep(1, "A").setEntryStep(1).setExitStep(1);
        try (TaskServiceClient c = connect()) {
            expect(ErrorCode.NOT_AUTHENTICATED, () -> c.submitTask(graph, Arrays.asList("x")));
        }
    }

    /**
     * Várias threads tentam registar os mesmos nomes pela mesma ordem, diretamente no
     * AccountManager, porque pela rede as colisões seriam demasiado raras para o teste as apanhar.
     */
    private static void concurrentRegistration() throws Exception {
        int names = 20000;
        int numThreads = 8;
        AccountManager accounts = new AccountManager(500);
        int[] successes = new int[numThreads]; // Cada thread só escreve na sua posição.
        List<Thread> threads = new ArrayList<>();
        for (int i = 0; i < numThreads; i++) {
            int id = i;
            Thread t = new Thread(() -> {
                for (int n = 0; n < names; n++) {
                    if (accounts.register("user" + n, "pw", "UM")) {
                        successes[id]++;
                    }
                }
            });
            threads.add(t);
            t.start();
        }
        int sum = 0;
        for (int i = 0; i < numThreads; i++) {
            threads.get(i).join();
            sum += successes[i];
        }
        check(sum == names, "aceites " + sum + " registos para " + names + " nomes");
    }

    private static void malformedRequest() throws Exception {
        try (TaggedConnection c = new TaggedConnection(new Socket("localhost", port))) {
            c.send(1, new byte[0]);
            check(errorOf(c.receive().getData()) == ErrorCode.INVALID_ARGUMENT, "pedido vazio");
            // Uma String que anuncia 2 GB mas não traz conteúdo.
            c.send(2, new byte[] {MessageType.LOGIN, 0x7f, -1, -1, -1});
            check(errorOf(c.receive().getData()) == ErrorCode.INVALID_ARGUMENT, "String falsa");
            // A biblioteca cliente já recusa nomes vazios, mas o servidor não pode confiar nisso.
            c.send(3, registerRequest(""));
            check(errorOf(c.receive().getData()) == ErrorCode.INVALID_ARGUMENT, "nome vazio");
            c.send(4, registerRequest("depois-do-erro"));
            check(c.receive().getData()[0] == MessageType.STATUS_OK, "a conexão devia continuar");
        }
    }

    private static void hugeFrame() throws Exception {
        try (Socket socket = new Socket("localhost", port); TaskServiceClient other = connect()) {
            DataOutputStream out = new DataOutputStream(socket.getOutputStream());
            out.writeInt(1);
            out.writeInt(Integer.MAX_VALUE);
            out.flush();
            check(socket.getInputStream().read() == -1, "a conexão devia ter sido fechada");
            other.register("vizinho", "pw", "UM");
        }
    }

    /** Envia muitos pedidos sem ler, confirma que os outros clientes não são afetados e lê tudo no fim. */
    private static void slowClient() throws Exception {
        int total = 200000;
        // Pedidos com enchimento, para encherem os buffers TCP e o envio ficar mesmo bloqueado.
        byte[] request = new byte[200];
        request[0] = MessageType.SUBMIT_TASK;
        try (TaggedConnection slow = new TaggedConnection(new Socket("localhost", port))) {
            Lock lock = new ReentrantLock();
            int[] sent = {0};
            Thread sender = new Thread(() -> {
                try {
                    for (int i = 1; i <= total; i++) {
                        slow.send(i, request);
                        lock.lock();
                        try {
                            sent[0] = i;
                        } finally {
                            lock.unlock();
                        }
                    }
                } catch (IOException e) {
                    System.out.println("  envio interrompido: " + e.getMessage());
                }
            });
            sender.start();

            // Espera até o envio parar, sinal de que o servidor deixou de ler deste cliente.
            int before = -1;
            int now = 0;
            while (now != before && now < total) {
                before = now;
                Thread.sleep(500);
                lock.lock();
                try {
                    now = sent[0];
                } finally {
                    lock.unlock();
                }
            }
            check(now < total, "o servidor devia ter deixado de ler");

            long start = System.currentTimeMillis();
            try (TaskServiceClient other = connect()) {
                other.register("rapido", "pw", "UM");
                other.login("rapido", "pw", "UM");
            }
            check(System.currentTimeMillis() - start < 1000, "outro cliente ficou à espera");

            for (int i = 1; i <= total; i++) {
                check(slow.receive().getTag() == i, "resposta perdida ou fora de ordem: " + i);
            }
            sender.join();
        }
        // Agora um cliente lento que sai sem nunca ler.
        TaggedConnection rude = new TaggedConnection(new Socket("localhost", port));
        Thread sender = new Thread(() -> {
            try {
                for (int i = 1; i <= total; i++) {
                    rude.send(i, request);
                }
            } catch (IOException e) {
                // Esperado: a conexão é fechada a meio.
            }
        });
        sender.start();
        Thread.sleep(1000);
        rude.close();
        sender.join();
    }

    private static void threadsEnd() throws Exception {
        for (int i = 0; i < 50 && countSessionThreads() > 0; i++) {
            Thread.sleep(100);
        }
        check(countSessionThreads() == 0, countSessionThreads() + " threads de sessão por terminar");
    }

    private static int countSessionThreads() {
        int count = 0;
        for (Thread t : Thread.getAllStackTraces().keySet()) {
            if (t.getName().startsWith("session-")) {
                count++;
            }
        }
        return count;
    }

    private static TaskServiceClient connect() throws IOException {
        return new TaskServiceClient("localhost", port);
    }

    private static byte[] registerRequest(String username) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeByte(MessageType.REGISTER);
        ProtocolIO.writeString(out, username);
        ProtocolIO.writeString(out, "pw");
        ProtocolIO.writeString(out, "UM");
        return bytes.toByteArray();
    }

    private static ErrorCode errorOf(byte[] response) {
        return response[0] == MessageType.STATUS_ERROR ? ErrorCode.fromCode(response[1]) : null;
    }

    private static void test(String name, Action action) {
        try {
            action.run();
            System.out.println("OK     " + name);
        } catch (Exception | AssertionError e) {
            failures++;
            System.out.println("FALHOU " + name + ": " + e);
        }
    }

    private static void expect(ErrorCode code, Action action) throws Exception {
        try {
            action.run();
        } catch (ServiceException e) {
            check(e.getErrorCode() == code, "esperado " + code + ", recebido " + e.getErrorCode());
            return;
        }
        check(false, "esperado o erro " + code);
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
