package protocol;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

/**
 * Resumo do estado de uma tarefa em curso, usado nas respostas de CLIENT_STATUS e ADMIN_STATUS.
 */
public final class TaskInfo {
    private final long taskId;
    private final String ownerUsername;
    private final String institution;
    private final int totalSteps;
    private final int completedSteps;
    private final int runningSteps;
    private final boolean blockedOnTokens;
    private final Notification.BlockReason blockReason;

    public TaskInfo(
            long taskId,
            String ownerUsername,
            String institution,
            int totalSteps,
            int completedSteps,
            int runningSteps,
            boolean blockedOnTokens,
            Notification.BlockReason blockReason) {
        if (ownerUsername == null || institution == null) {
            throw new IllegalArgumentException("ownerUsername e institution não podem ser null");
        }
        this.taskId = taskId;
        this.ownerUsername = ownerUsername;
        this.institution = institution;
        this.totalSteps = totalSteps;
        this.completedSteps = completedSteps;
        this.runningSteps = runningSteps;
        this.blockedOnTokens = blockedOnTokens;
        this.blockReason = (blockedOnTokens && blockReason != null)
                ? blockReason
                : Notification.BlockReason.NONE;
    }

    public long getTaskId() {
        return taskId;
    }

    public String getOwnerUsername() {
        return ownerUsername;
    }

    public String getInstitution() {
        return institution;
    }

    public int getTotalSteps() {
        return totalSteps;
    }

    public int getCompletedSteps() {
        return completedSteps;
    }

    public int getRunningSteps() {
        return runningSteps;
    }

    public boolean isBlockedOnTokens() {
        return blockedOnTokens;
    }

    public Notification.BlockReason getBlockReason() {
        return blockReason;
    }

    public void serialize(DataOutputStream out) throws IOException {
        out.writeLong(taskId);
        ProtocolIO.writeString(out, ownerUsername);
        ProtocolIO.writeString(out, institution);
        out.writeInt(totalSteps);
        out.writeInt(completedSteps);
        out.writeInt(runningSteps);
        out.writeBoolean(blockedOnTokens);
        byte reasonByte;
        switch (blockReason) {
            case CLIENT_LIMIT:
                reasonByte = MessageType.REASON_CLIENT_LIMIT;
                break;
            case INSTITUTION_LIMIT:
                reasonByte = MessageType.REASON_INSTITUTION_LIMIT;
                break;
            default:
                reasonByte = MessageType.REASON_NONE;
                break;
        }
        out.writeByte(reasonByte);
    }

    public static TaskInfo deserialize(DataInputStream in) throws IOException {
        long taskId = in.readLong();
        String ownerUsername = ProtocolIO.readString(in);
        String institution = ProtocolIO.readString(in);
        int totalSteps = in.readInt();
        int completedSteps = in.readInt();
        int runningSteps = in.readInt();
        boolean blockedOnTokens = in.readBoolean();
        byte reasonByte = in.readByte();

        Notification.BlockReason reason;
        if (reasonByte == MessageType.REASON_CLIENT_LIMIT) {
            reason = Notification.BlockReason.CLIENT_LIMIT;
        } else if (reasonByte == MessageType.REASON_INSTITUTION_LIMIT) {
            reason = Notification.BlockReason.INSTITUTION_LIMIT;
        } else {
            reason = Notification.BlockReason.NONE;
        }

        return new TaskInfo(
                taskId,
                ownerUsername,
                institution,
                totalSteps,
                completedSteps,
                runningSteps,
                blockedOnTokens,
                reason);
    }

    @Override
    public String toString() {
        String state = blockedOnTokens ? ("BLOCKED(" + blockReason + ")") : "RUNNING";
        return "TaskInfo{taskId=" + taskId
                + ", owner='" + ownerUsername + "'"
                + ", institution='" + institution + "'"
                + ", progress=" + completedSteps + "/" + totalSteps
                + ", runningSteps=" + runningSteps
                + ", state=" + state + "}";
    }
}
