package tests;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.locks.Condition;
import java.util.concurrent.locks.Lock;
import java.util.concurrent.locks.ReentrantLock;

import client.ServiceException;
import client.TaskServiceClient;
import protocol.AdminStatus;
import protocol.AgentInfo;
import protocol.ClientStatus;
import protocol.ErrorCode;
import protocol.Frame;
import protocol.MessageType;
import protocol.Notification;
import protocol.ProtocolIO;
import protocol.TaggedConnection;
import protocol.TaskGraph;
import protocol.TaskInfo;

/**
 * Testes automatizados da Fase 1 (protocolo binário, serialização, validação de DAG,
 * TaggedConnection, Demultiplexer multi-threaded, notificações assíncronas e TaskServiceClient).
 */
public final class Phase1Test {
    private static int passed = 0;

    public static void main(String[] args) throws Exception {
        testProtocolIOAndLargeStrings();
        testTaskGraphValidationAndSerialization();
        testDtoSerializationRoundTrips();
        testClientAllOperationsErrorsConcurrencyAndNotifications();
        System.out.println("Fase 1: todos os " + passed + " testes passaram.");
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError("Falha no teste: " + message);
        }
    }

    private static void expectIllegalArgument(Runnable action, String description) {
        try {
            action.run();
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError("Esperada IllegalArgumentException para: " + description);
    }

    private static void testProtocolIOAndLargeStrings() throws IOException {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 80_000; i++) {
            sb.append('á');
        }
        String big = sb.toString();
        List<String> input = Arrays.asList("", "olá mundo", big);

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(baos);
        ProtocolIO.writeStringList(out, input);
        out.flush();

        DataInputStream in = new DataInputStream(new ByteArrayInputStream(baos.toByteArray()));
        List<String> decoded = ProtocolIO.readStringList(in);
        check(input.equals(decoded), "ProtocolIO deve suportar listas com strings > 65535 bytes e UTF-8");
        passed++;
    }

    private static void testTaskGraphValidationAndSerialization() throws IOException {
        // Grafo do enunciado: Input -> 1(A) -> {2(B), 3(C)} -> 4(A) -> Output
        TaskGraph diamond = new TaskGraph()
                .addStep(1, "A")
                .addStep(2, "B")
                .addStep(3, "C")
                .addStep(4, "A")
                .addEdge(1, 2)
                .addEdge(1, 3)
                .addEdge(2, 4)
                .addEdge(3, 4)
                .setEntryStep(1)
                .setExitStep(4);
        diamond.validate();
        check(diamond.getStepTypes().size() == 3, "Tipos distintos no grafo do enunciado devem ser A, B, C");

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(baos);
        diamond.serialize(out);
        out.flush();

        TaskGraph decoded = TaskGraph.deserialize(new DataInputStream(new ByteArrayInputStream(baos.toByteArray())));
        decoded.validate();
        check(decoded.getSteps().equals(diamond.getSteps()), "Etapas desserializadas devem coincidir");
        check(decoded.getEdges().size() == 4, "Número de arestas desserializadas deve ser 4");
        check(decoded.getEntryStepId().equals(1) && decoded.getExitStepId().equals(4),
                "Entrada e saída devem coincidir");

        // Grafo com 1 única etapa (entry == exit)
        TaskGraph single = new TaskGraph()
                .addStep(10, "X")
                .setEntryStep(10)
                .setExitStep(10);
        single.validate();

        // Casos inválidos
        expectIllegalArgument(() -> new TaskGraph().validate(), "grafo vazio");

        expectIllegalArgument(() -> new TaskGraph()
                .addStep(1, "A")
                .addEdge(1, 1)
                .setEntryStep(1)
                .setExitStep(1)
                .validate(), "auto-ciclo");

        expectIllegalArgument(() -> new TaskGraph()
                .addStep(1, "A").addStep(2, "B")
                .addEdge(1, 2).addEdge(1, 2)
                .setEntryStep(1).setExitStep(2)
                .validate(), "aresta duplicada");

        expectIllegalArgument(() -> new TaskGraph()
                .addStep(1, "A").addStep(2, "B").addStep(3, "C")
                .addEdge(1, 2).addEdge(2, 3).addEdge(3, 2)
                .setEntryStep(1).setExitStep(3)
                .validate(), "ciclo interno");

        expectIllegalArgument(() -> new TaskGraph()
                .addStep(1, "A").addStep(2, "B").addStep(3, "C")
                .addEdge(1, 3).addEdge(2, 3)
                .setEntryStep(1).setExitStep(3)
                .validate(), "segunda etapa sem dependências (órfã)");

        expectIllegalArgument(() -> new TaskGraph()
                .addStep(1, "A").addStep(2, "B").addStep(3, "C")
                .addEdge(1, 2).addEdge(1, 3)
                .setEntryStep(1).setExitStep(2)
                .validate(), "ramo morto sem caminho para a saída");

        expectIllegalArgument(() -> new TaskGraph()
                .addStep(1, "A").addStep(2, "B").addStep(3, "C")
                .addEdge(1, 2).addEdge(2, 3)
                .setEntryStep(1).setExitStep(2)
                .validate(), "etapa de saída com arestas de saída");

        passed++;
    }

    private static void testDtoSerializationRoundTrips() throws IOException {
        Notification blocked = new Notification(
                Notification.Type.TASK_BLOCKED, 42L, 7, Notification.BlockReason.INSTITUTION_LIMIT);
        Notification resumed = new Notification(
                Notification.Type.TASK_RESUMED, 42L, 7, Notification.BlockReason.NONE);

        TaskInfo taskInfo = new TaskInfo(
                42L, "alice", "UMinho", 4, 2, 1, true, Notification.BlockReason.CLIENT_LIMIT);
        AgentInfo agentInfo = new AgentInfo(3, "A", "127.0.0.1", 9001, 4, 2, AgentInfo.State.REMOVING);

        ClientStatus clientStatus = new ClientStatus(
                "alice", "UMinho", 5, 15, 20, 40, 100, Collections.singletonList(taskInfo));
        AdminStatus adminStatus = new AdminStatus(
                5, 20, 100,
                Collections.singletonList(agentInfo),
                Collections.singletonList(taskInfo),
                Collections.singletonList(new AdminStatus.ClientUsage("alice", "UMinho", 15, 20)),
                Collections.singletonList(new AdminStatus.InstitutionUsage("UMinho", 40, 100)));

        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(baos);
        blocked.serialize(out);
        resumed.serialize(out);
        clientStatus.serialize(out);
        adminStatus.serialize(out);
        out.flush();

        DataInputStream in = new DataInputStream(new ByteArrayInputStream(baos.toByteArray()));
        Notification dBlocked = Notification.deserialize(in);
        check(dBlocked.getType() == Notification.Type.TASK_BLOCKED
                && dBlocked.getTaskId() == 42L
                && dBlocked.getRequestTag() == 7
                && dBlocked.getReason() == Notification.BlockReason.INSTITUTION_LIMIT,
                "Notification TASK_BLOCKED incorreta");

        Notification dResumed = Notification.deserialize(in);
        check(dResumed.getType() == Notification.Type.TASK_RESUMED
                && dResumed.getTaskId() == 42L
                && dResumed.getRequestTag() == 7
                && dResumed.getReason() == Notification.BlockReason.NONE,
                "Notification TASK_RESUMED incorreta");

        ClientStatus dClient = ClientStatus.deserialize(in);
        check(dClient.getUsername().equals("alice")
                && dClient.getInstitution().equals("UMinho")
                && dClient.getStepTokenCost() == 5
                && dClient.getClientTokensUsed() == 15
                && dClient.getClientTokenLimit() == 20
                && dClient.getInstitutionTokensUsed() == 40
                && dClient.getInstitutionTokenLimit() == 100
                && dClient.getActiveTasks().size() == 1
                && dClient.getActiveTasks().get(0).isBlockedOnTokens()
                && dClient.getActiveTasks().get(0).getBlockReason() == Notification.BlockReason.CLIENT_LIMIT,
                "ClientStatus incorreto");

        AdminStatus dAdmin = AdminStatus.deserialize(in);
        check(dAdmin.getStepTokenCost() == 5
                && dAdmin.getAgents().size() == 1
                && dAdmin.getAgents().get(0).getAgentId() == 3
                && dAdmin.getAgents().get(0).getState() == AgentInfo.State.REMOVING
                && dAdmin.getActiveTasks().size() == 1
                && dAdmin.getClients().size() == 1
                && dAdmin.getClients().get(0).getTokensUsed() == 15
                && dAdmin.getInstitutions().size() == 1
                && dAdmin.getInstitutions().get(0).getInstitution().equals("UMinho"),
                "AdminStatus incorreto");
        passed++;
    }

    private static byte[] okPayload(PayloadWriter writer) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(baos);
        out.writeByte(MessageType.STATUS_OK);
        if (writer != null) {
            writer.write(out);
        }
        out.flush();
        return baos.toByteArray();
    }

    private static byte[] errorPayload(ErrorCode code, String msg) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(baos);
        out.writeByte(MessageType.STATUS_ERROR);
        out.writeByte(code.getCode());
        ProtocolIO.writeString(out, msg);
        out.flush();
        return baos.toByteArray();
    }

    @FunctionalInterface
    private interface PayloadWriter {
        void write(DataOutputStream out) throws IOException;
    }

    private static final class Box<T> {
        T value;
    }

    private static void testClientAllOperationsErrorsConcurrencyAndNotifications() throws Exception {
        final Lock gateLock = new ReentrantLock();
        final Condition slowTaskReceived = gateLock.newCondition();
        final Condition releaseSlowTask = gateLock.newCondition();
        final boolean[] state = new boolean[] { false, false }; // [slowArrived, allowRelease]

        try (ServerSocket serverSocket = new ServerSocket(0)) {
            int port = serverSocket.getLocalPort();

            Thread stubServer = new Thread(() -> {
                try (Socket clientSocket = serverSocket.accept();
                        TaggedConnection conn = new TaggedConnection(clientSocket)) {
                    while (true) {
                        Frame frame = conn.receive();
                        int tag = frame.getTag();
                        DataInputStream in = new DataInputStream(new ByteArrayInputStream(frame.getData()));
                        byte op = in.readByte();

                        switch (op) {
                            case MessageType.REGISTER: {
                                String user = ProtocolIO.readString(in);
                                ProtocolIO.readString(in);
                                ProtocolIO.readString(in);
                                if ("duplicate".equals(user)) {
                                    conn.send(tag, errorPayload(ErrorCode.USER_ALREADY_EXISTS, "já existe"));
                                } else {
                                    conn.send(tag, okPayload(null));
                                }
                                break;
                            }
                            case MessageType.LOGIN: {
                                ProtocolIO.readString(in);
                                ProtocolIO.readString(in);
                                ProtocolIO.readString(in);
                                conn.send(tag, okPayload(null));
                                break;
                            }
                            case MessageType.ADMIN_LOGIN: {
                                ProtocolIO.readString(in);
                                ProtocolIO.readString(in);
                                conn.send(tag, okPayload(null));
                                break;
                            }
                            case MessageType.SUBMIT_TASK: {
                                TaskGraph graph = TaskGraph.deserialize(in);
                                graph.validate();
                                List<String> input = ProtocolIO.readStringList(in);
                                if (!input.isEmpty() && "SLOW".equals(input.get(0))) {
                                    Thread asyncWorker = new Thread(() -> {
                                        try {
                                            // Envia notificação de bloqueio enquanto o pedido espera
                                            ByteArrayOutputStream nb = new ByteArrayOutputStream();
                                            new Notification(
                                                    Notification.Type.TASK_BLOCKED,
                                                    99L,
                                                    tag,
                                                    Notification.BlockReason.CLIENT_LIMIT)
                                                    .serialize(new DataOutputStream(nb));
                                            conn.send(MessageType.NOTIFICATION_TAG, nb.toByteArray());

                                            gateLock.lock();
                                            try {
                                                state[0] = true;
                                                slowTaskReceived.signalAll();
                                                while (!state[1]) {
                                                    releaseSlowTask.await();
                                                }
                                            } finally {
                                                gateLock.unlock();
                                            }

                                            ByteArrayOutputStream nr = new ByteArrayOutputStream();
                                            new Notification(
                                                    Notification.Type.TASK_RESUMED,
                                                    99L,
                                                    tag,
                                                    Notification.BlockReason.NONE)
                                                    .serialize(new DataOutputStream(nr));
                                            conn.send(MessageType.NOTIFICATION_TAG, nr.toByteArray());

                                            conn.send(tag, okPayload(out -> ProtocolIO.writeStringList(
                                                    out, Arrays.asList("DONE_SLOW"))));
                                        } catch (Exception ignored) {
                                        }
                                    });
                                    asyncWorker.start();
                                } else if (!input.isEmpty() && "CANCEL_ME".equals(input.get(0))) {
                                    // Responde tarde para testar descarte após interrupção
                                    Thread delayed = new Thread(() -> {
                                        try {
                                            Thread.sleep(100);
                                            conn.send(tag, okPayload(out -> ProtocolIO.writeStringList(
                                                    out, Collections.singletonList("LATE"))));
                                        } catch (Exception ignored) {
                                        }
                                    });
                                    delayed.start();
                                } else {
                                    conn.send(tag, okPayload(out -> ProtocolIO.writeStringList(
                                            out, Arrays.asList("OUT:" + input.get(0)))));
                                }
                                break;
                            }
                            case MessageType.CLIENT_STATUS: {
                                ClientStatus cs = new ClientStatus(
                                        "alice", "UMinho", 2, 4, 10, 8, 50, Collections.emptyList());
                                conn.send(tag, okPayload(cs::serialize));
                                break;
                            }
                            case MessageType.ADMIN_STATUS: {
                                AdminStatus as = new AdminStatus(
                                        2, 10, 50,
                                        Collections.singletonList(
                                                new AgentInfo(7, "A", "localhost", 9001, 2, 1, AgentInfo.State.ACTIVE)),
                                        Collections.emptyList(),
                                        Collections.emptyList(),
                                        Collections.emptyList());
                                conn.send(tag, okPayload(as::serialize));
                                break;
                            }
                            case MessageType.ADD_AGENT: {
                                String stepType = ProtocolIO.readString(in);
                                String host = ProtocolIO.readString(in);
                                int agentPort = in.readInt();
                                int maxC = in.readInt();
                                check("A".equals(stepType) && "localhost".equals(host) && agentPort == 9001 && maxC == 2,
                                        "Payload de ADD_AGENT incorreto");
                                conn.send(tag, okPayload(out -> out.writeInt(7)));
                                break;
                            }
                            case MessageType.REMOVE_AGENT: {
                                int id = in.readInt();
                                check(id == 7, "agentId em REMOVE_AGENT incorreto");
                                conn.send(tag, okPayload(null));
                                break;
                            }
                            case MessageType.NEW_CLIENT_WINDOW: {
                                check("alice".equals(ProtocolIO.readString(in)), "username em NEW_CLIENT_WINDOW");
                                conn.send(tag, okPayload(null));
                                break;
                            }
                            case MessageType.NEW_INSTITUTION_WINDOW: {
                                check("UMinho".equals(ProtocolIO.readString(in)), "institution em NEW_INSTITUTION_WINDOW");
                                conn.send(tag, okPayload(null));
                                break;
                            }
                            default:
                                conn.send(tag, errorPayload(ErrorCode.INTERNAL_ERROR, "opcode desconhecido"));
                        }
                    }
                } catch (IOException ignored) {
                    // Ligação fechada pelo cliente no fim do teste.
                }
            }, "phase1-stub-server");
            stubServer.start();

            final Lock notifLock = new ReentrantLock();
            final Condition notifCond = notifLock.newCondition();
            final List<Notification> receivedNotifications = new ArrayList<>();

            try (TaskServiceClient client = new TaskServiceClient("127.0.0.1", port, n -> {
                notifLock.lock();
                try {
                    receivedNotifications.add(n);
                    notifCond.signalAll();
                } finally {
                    notifLock.unlock();
                }
            })) {
                // 1. Operações básicas + erro lógico
                client.register("alice", "secret", "UMinho");
                try {
                    client.register("duplicate", "secret", "UMinho");
                    throw new AssertionError("Esperava ServiceException(USER_ALREADY_EXISTS)");
                } catch (ServiceException ex) {
                    check(ex.getErrorCode() == ErrorCode.USER_ALREADY_EXISTS, "ErrorCode esperado USER_ALREADY_EXISTS");
                }
                client.login("alice", "secret", "UMinho");
                client.adminLogin("admin", "adminpass");

                // 2. Operações de gestão de agentes e janelas
                int agentId = client.addAgent("A", "localhost", 9001, 2);
                check(agentId == 7, "addAgent deve devolver o agentId enviado pelo servidor");
                AdminStatus adminStatus = client.getAdminStatus();
                check(adminStatus.getAgents().size() == 1 && adminStatus.getAgents().get(0).getAgentId() == 7,
                        "getAdminStatus deve conter o agente 7");
                client.removeAgent(7);
                client.startNewClientWindow("alice");
                client.startNewInstitutionWindow("UMinho");

                // 3. Concorrência multi-threaded + notificações assíncronas na mesma conexão TCP
                TaskGraph simpleGraph = new TaskGraph()
                        .addStep(1, "A")
                        .setEntryStep(1)
                        .setExitStep(1);

                final Box<List<String>> slowResult = new Box<>();
                final Box<Throwable> slowError = new Box<>();

                Thread slowThread = new Thread(() -> {
                    try {
                        slowResult.value = client.submitTask(simpleGraph, Collections.singletonList("SLOW"));
                    } catch (Throwable t) {
                        slowError.value = t;
                    }
                });
                slowThread.start();

                // Esperar que o servidor receba o pedido lento
                gateLock.lock();
                try {
                    while (!state[0]) {
                        slowTaskReceived.await();
                    }
                } finally {
                    gateLock.unlock();
                }

                // Enquanto slowThread está bloqueada, outro pedido na MESMA ligação tem de responder imediatamente!
                ClientStatus statusWhileBlocked = client.getClientStatus();
                check("alice".equals(statusWhileBlocked.getUsername()) && statusWhileBlocked.getClientTokensUsed() == 4,
                        "Pedido concorrente getClientStatus deve completar sem esperar pelo pedido lento");

                List<String> fastOutput = client.submitTask(simpleGraph, Collections.singletonList("FAST"));
                check(Collections.singletonList("OUT:FAST").equals(fastOutput),
                        "Pedido concorrente rápido deve receber a sua resposta correta");

                // Libertar o pedido lento
                gateLock.lock();
                try {
                    state[1] = true;
                    releaseSlowTask.signalAll();
                } finally {
                    gateLock.unlock();
                }

                slowThread.join(5000);
                check(!slowThread.isAlive() && slowError.value == null, "Thread lenta deve terminar sem erros");
                check(Collections.singletonList("DONE_SLOW").equals(slowResult.value),
                        "Resposta da thread lenta deve coincidir");

                // Confirmar entrega das 2 notificações (TASK_BLOCKED -> TASK_RESUMED)
                notifLock.lock();
                try {
                    long deadline = System.currentTimeMillis() + 3000;
                    while (receivedNotifications.size() < 2 && System.currentTimeMillis() < deadline) {
                        notifCond.awaitNanos(100_000_000L);
                    }
                    check(receivedNotifications.size() == 2, "Esperadas 2 notificações assíncronas");
                    check(receivedNotifications.get(0).getType() == Notification.Type.TASK_BLOCKED
                            && receivedNotifications.get(0).getReason() == Notification.BlockReason.CLIENT_LIMIT,
                            "1ª notificação deve ser TASK_BLOCKED(CLIENT_LIMIT)");
                    check(receivedNotifications.get(1).getType() == Notification.Type.TASK_RESUMED,
                            "2ª notificação deve ser TASK_RESUMED");
                } finally {
                    notifLock.unlock();
                }

                // 4. Interrupção em espera não deve corromper a conexão para pedidos seguintes
                final boolean[] interruptedFlag = new boolean[] { false };
                Thread cancelledThread = new Thread(() -> {
                    try {
                        client.submitTask(simpleGraph, Collections.singletonList("CANCEL_ME"));
                    } catch (InterruptedException e) {
                        interruptedFlag[0] = true;
                    } catch (Exception ignored) {
                    }
                });
                cancelledThread.start();
                Thread.sleep(20);
                cancelledThread.interrupt();
                cancelledThread.join(3000);
                check(interruptedFlag[0], "Thread interrompida deve lançar InterruptedException");

                Thread.sleep(150); // dar tempo à resposta tardia de chegar e ser descartada
                List<String> afterCancel = client.submitTask(simpleGraph, Collections.singletonList("AFTER"));
                check(Collections.singletonList("OUT:AFTER").equals(afterCancel),
                        "Pedidos após cancelamento devem continuar a funcionar normalmente");
            }

            stubServer.join(3000);
        }
        passed++;
    }
}
