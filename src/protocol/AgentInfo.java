package protocol;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

/**
 * Informação sobre um agente registado no servidor de coordenação.
 */
public final class AgentInfo {
    public enum State {
        ACTIVE((byte) 0),
        REMOVING((byte) 1);

        private final byte code;

        State(byte code) {
            this.code = code;
        }

        public byte getCode() {
            return code;
        }

        public static State fromCode(byte code) throws IOException {
            for (State state : values()) {
                if (state.code == code) {
                    return state;
                }
            }
            throw new IOException("Estado de agente desconhecido: " + code);
        }
    }

    private final int agentId;
    private final String stepType;
    private final String host;
    private final int port;
    private final int maxConcurrent;
    private final int activeRpcs;
    private final State state;

    public AgentInfo(
            int agentId,
            String stepType,
            String host,
            int port,
            int maxConcurrent,
            int activeRpcs,
            State state) {
        if (stepType == null || host == null || state == null) {
            throw new IllegalArgumentException("stepType, host e state não podem ser null");
        }
        this.agentId = agentId;
        this.stepType = stepType;
        this.host = host;
        this.port = port;
        this.maxConcurrent = maxConcurrent;
        this.activeRpcs = activeRpcs;
        this.state = state;
    }

    public int getAgentId() {
        return agentId;
    }

    public String getStepType() {
        return stepType;
    }

    public String getHost() {
        return host;
    }

    public int getPort() {
        return port;
    }

    public int getMaxConcurrent() {
        return maxConcurrent;
    }

    public int getActiveRpcs() {
        return activeRpcs;
    }

    public State getState() {
        return state;
    }

    public void serialize(DataOutputStream out) throws IOException {
        out.writeInt(agentId);
        ProtocolIO.writeString(out, stepType);
        ProtocolIO.writeString(out, host);
        out.writeInt(port);
        out.writeInt(maxConcurrent);
        out.writeInt(activeRpcs);
        out.writeByte(state.getCode());
    }

    public static AgentInfo deserialize(DataInputStream in) throws IOException {
        int agentId = in.readInt();
        String stepType = ProtocolIO.readString(in);
        String host = ProtocolIO.readString(in);
        int port = in.readInt();
        int maxConcurrent = in.readInt();
        int activeRpcs = in.readInt();
        State state = State.fromCode(in.readByte());
        return new AgentInfo(agentId, stepType, host, port, maxConcurrent, activeRpcs, state);
    }

    @Override
    public String toString() {
        return "AgentInfo{id=" + agentId
                + ", type='" + stepType + "'"
                + ", endpoint=" + host + ":" + port
                + ", load=" + activeRpcs + "/" + maxConcurrent
                + ", state=" + state + "}";
    }
}
