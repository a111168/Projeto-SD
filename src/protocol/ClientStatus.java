package protocol;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Resposta ao pedido CLIENT_STATUS: consumo de tokens do cliente e da sua
 * instituição face aos limites atuais, e lista de tarefas em curso do cliente.
 */
public final class ClientStatus {
    private final String username;
    private final String institution;
    private final int stepTokenCost;
    private final int clientTokensUsed;
    private final int clientTokenLimit;
    private final int institutionTokensUsed;
    private final int institutionTokenLimit;
    private final List<TaskInfo> activeTasks;

    public ClientStatus(
            String username,
            String institution,
            int stepTokenCost,
            int clientTokensUsed,
            int clientTokenLimit,
            int institutionTokensUsed,
            int institutionTokenLimit,
            List<TaskInfo> activeTasks) {
        if (username == null || institution == null) {
            throw new IllegalArgumentException("username e institution não podem ser null");
        }
        this.username = username;
        this.institution = institution;
        this.stepTokenCost = stepTokenCost;
        this.clientTokensUsed = clientTokensUsed;
        this.clientTokenLimit = clientTokenLimit;
        this.institutionTokensUsed = institutionTokensUsed;
        this.institutionTokenLimit = institutionTokenLimit;
        this.activeTasks = (activeTasks != null)
                ? Collections.unmodifiableList(new ArrayList<>(activeTasks))
                : Collections.emptyList();
    }

    public String getUsername() {
        return username;
    }

    public String getInstitution() {
        return institution;
    }

    public int getStepTokenCost() {
        return stepTokenCost;
    }

    public int getClientTokensUsed() {
        return clientTokensUsed;
    }

    public int getClientTokenLimit() {
        return clientTokenLimit;
    }

    public int getInstitutionTokensUsed() {
        return institutionTokensUsed;
    }

    public int getInstitutionTokenLimit() {
        return institutionTokenLimit;
    }

    public List<TaskInfo> getActiveTasks() {
        return activeTasks;
    }

    public void serialize(DataOutputStream out) throws IOException {
        ProtocolIO.writeString(out, username);
        ProtocolIO.writeString(out, institution);
        out.writeInt(stepTokenCost);
        out.writeInt(clientTokensUsed);
        out.writeInt(clientTokenLimit);
        out.writeInt(institutionTokensUsed);
        out.writeInt(institutionTokenLimit);
        out.writeInt(activeTasks.size());
        for (TaskInfo task : activeTasks) {
            task.serialize(out);
        }
    }

    public static ClientStatus deserialize(DataInputStream in) throws IOException {
        String username = ProtocolIO.readString(in);
        String institution = ProtocolIO.readString(in);
        int stepTokenCost = in.readInt();
        int clientTokensUsed = in.readInt();
        int clientTokenLimit = in.readInt();
        int institutionTokensUsed = in.readInt();
        int institutionTokenLimit = in.readInt();

        int taskCount = in.readInt();
        if (taskCount < 0) {
            throw new IOException("Número de tarefas inválido: " + taskCount);
        }
        List<TaskInfo> tasks = new ArrayList<>(taskCount);
        for (int i = 0; i < taskCount; i++) {
            tasks.add(TaskInfo.deserialize(in));
        }

        return new ClientStatus(
                username,
                institution,
                stepTokenCost,
                clientTokensUsed,
                clientTokenLimit,
                institutionTokensUsed,
                institutionTokenLimit,
                tasks);
    }

    @Override
    public String toString() {
        return "ClientStatus{username='" + username + "'"
                + ", institution='" + institution + "'"
                + ", T=" + stepTokenCost
                + ", clientTokens=" + clientTokensUsed + "/" + clientTokenLimit
                + ", institutionTokens=" + institutionTokensUsed + "/" + institutionTokenLimit
                + ", activeTasks=" + activeTasks + "}";
    }
}
