package protocol;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Resposta ao pedido ADMIN_STATUS: configuração de tokens, agentes registados,
 * tarefas em curso no sistema e consumos de clientes e instituições.
 */
public final class AdminStatus {
    public static final class ClientUsage {
        private final String username;
        private final String institution;
        private final int tokensUsed;
        private final int tokenLimit;

        public ClientUsage(String username, String institution, int tokensUsed, int tokenLimit) {
            if (username == null || institution == null) {
                throw new IllegalArgumentException("username e institution não podem ser null");
            }
            this.username = username;
            this.institution = institution;
            this.tokensUsed = tokensUsed;
            this.tokenLimit = tokenLimit;
        }

        public String getUsername() {
            return username;
        }

        public String getInstitution() {
            return institution;
        }

        public int getTokensUsed() {
            return tokensUsed;
        }

        public int getTokenLimit() {
            return tokenLimit;
        }

        public void serialize(DataOutputStream out) throws IOException {
            ProtocolIO.writeString(out, username);
            ProtocolIO.writeString(out, institution);
            out.writeInt(tokensUsed);
            out.writeInt(tokenLimit);
        }

        public static ClientUsage deserialize(DataInputStream in) throws IOException {
            String username = ProtocolIO.readString(in);
            String institution = ProtocolIO.readString(in);
            int tokensUsed = in.readInt();
            int tokenLimit = in.readInt();
            return new ClientUsage(username, institution, tokensUsed, tokenLimit);
        }

        @Override
        public String toString() {
            return "ClientUsage{username='" + username + "'"
                    + ", institution='" + institution + "'"
                    + ", tokens=" + tokensUsed + "/" + tokenLimit + "}";
        }
    }

    public static final class InstitutionUsage {
        private final String institution;
        private final int tokensUsed;
        private final int tokenLimit;

        public InstitutionUsage(String institution, int tokensUsed, int tokenLimit) {
            if (institution == null) {
                throw new IllegalArgumentException("institution não pode ser null");
            }
            this.institution = institution;
            this.tokensUsed = tokensUsed;
            this.tokenLimit = tokenLimit;
        }

        public String getInstitution() {
            return institution;
        }

        public int getTokensUsed() {
            return tokensUsed;
        }

        public int getTokenLimit() {
            return tokenLimit;
        }

        public void serialize(DataOutputStream out) throws IOException {
            ProtocolIO.writeString(out, institution);
            out.writeInt(tokensUsed);
            out.writeInt(tokenLimit);
        }

        public static InstitutionUsage deserialize(DataInputStream in) throws IOException {
            String institution = ProtocolIO.readString(in);
            int tokensUsed = in.readInt();
            int tokenLimit = in.readInt();
            return new InstitutionUsage(institution, tokensUsed, tokenLimit);
        }

        @Override
        public String toString() {
            return "InstitutionUsage{institution='" + institution + "'"
                    + ", tokens=" + tokensUsed + "/" + tokenLimit + "}";
        }
    }

    private final int stepTokenCost;
    private final int clientTokenLimit;
    private final int institutionTokenLimit;
    private final List<AgentInfo> agents;
    private final List<TaskInfo> activeTasks;
    private final List<ClientUsage> clients;
    private final List<InstitutionUsage> institutions;

    public AdminStatus(
            int stepTokenCost,
            int clientTokenLimit,
            int institutionTokenLimit,
            List<AgentInfo> agents,
            List<TaskInfo> activeTasks,
            List<ClientUsage> clients,
            List<InstitutionUsage> institutions) {
        this.stepTokenCost = stepTokenCost;
        this.clientTokenLimit = clientTokenLimit;
        this.institutionTokenLimit = institutionTokenLimit;
        this.agents = (agents != null)
                ? Collections.unmodifiableList(new ArrayList<>(agents))
                : Collections.emptyList();
        this.activeTasks = (activeTasks != null)
                ? Collections.unmodifiableList(new ArrayList<>(activeTasks))
                : Collections.emptyList();
        this.clients = (clients != null)
                ? Collections.unmodifiableList(new ArrayList<>(clients))
                : Collections.emptyList();
        this.institutions = (institutions != null)
                ? Collections.unmodifiableList(new ArrayList<>(institutions))
                : Collections.emptyList();
    }

    public int getStepTokenCost() {
        return stepTokenCost;
    }

    public int getClientTokenLimit() {
        return clientTokenLimit;
    }

    public int getInstitutionTokenLimit() {
        return institutionTokenLimit;
    }

    public List<AgentInfo> getAgents() {
        return agents;
    }

    public List<TaskInfo> getActiveTasks() {
        return activeTasks;
    }

    public List<ClientUsage> getClients() {
        return clients;
    }

    public List<InstitutionUsage> getInstitutions() {
        return institutions;
    }

    public void serialize(DataOutputStream out) throws IOException {
        out.writeInt(stepTokenCost);
        out.writeInt(clientTokenLimit);
        out.writeInt(institutionTokenLimit);

        out.writeInt(agents.size());
        for (AgentInfo agent : agents) {
            agent.serialize(out);
        }

        out.writeInt(activeTasks.size());
        for (TaskInfo task : activeTasks) {
            task.serialize(out);
        }

        out.writeInt(clients.size());
        for (ClientUsage client : clients) {
            client.serialize(out);
        }

        out.writeInt(institutions.size());
        for (InstitutionUsage institution : institutions) {
            institution.serialize(out);
        }
    }

    public static AdminStatus deserialize(DataInputStream in) throws IOException {
        int stepTokenCost = in.readInt();
        int clientTokenLimit = in.readInt();
        int institutionTokenLimit = in.readInt();

        int agentCount = in.readInt();
        if (agentCount < 0) {
            throw new IOException("Número de agentes inválido: " + agentCount);
        }
        List<AgentInfo> agents = new ArrayList<>(agentCount);
        for (int i = 0; i < agentCount; i++) {
            agents.add(AgentInfo.deserialize(in));
        }

        int taskCount = in.readInt();
        if (taskCount < 0) {
            throw new IOException("Número de tarefas inválido: " + taskCount);
        }
        List<TaskInfo> tasks = new ArrayList<>(taskCount);
        for (int i = 0; i < taskCount; i++) {
            tasks.add(TaskInfo.deserialize(in));
        }

        int clientCount = in.readInt();
        if (clientCount < 0) {
            throw new IOException("Número de clientes inválido: " + clientCount);
        }
        List<ClientUsage> clients = new ArrayList<>(clientCount);
        for (int i = 0; i < clientCount; i++) {
            clients.add(ClientUsage.deserialize(in));
        }

        int instCount = in.readInt();
        if (instCount < 0) {
            throw new IOException("Número de instituições inválido: " + instCount);
        }
        List<InstitutionUsage> institutions = new ArrayList<>(instCount);
        for (int i = 0; i < instCount; i++) {
            institutions.add(InstitutionUsage.deserialize(in));
        }

        return new AdminStatus(
                stepTokenCost,
                clientTokenLimit,
                institutionTokenLimit,
                agents,
                tasks,
                clients,
                institutions);
    }

    @Override
    public String toString() {
        return "AdminStatus{T=" + stepTokenCost
                + ", Lc=" + clientTokenLimit
                + ", Li=" + institutionTokenLimit
                + ", agents=" + agents
                + ", activeTasks=" + activeTasks
                + ", clients=" + clients
                + ", institutions=" + institutions + "}";
    }
}
