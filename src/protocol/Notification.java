package protocol;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

/**
 * Notificação assíncrona enviada pelo servidor (tag = MessageType.NOTIFICATION_TAG)
 * quando uma tarefa bloqueia por falta de tokens ou retoma a execução.
 */
public final class Notification {
    public enum Type {
        TASK_BLOCKED,
        TASK_RESUMED
    }

    public enum BlockReason {
        NONE,
        CLIENT_LIMIT,
        INSTITUTION_LIMIT
    }

    private final Type type;
    private final long taskId;
    private final int requestTag;
    private final BlockReason reason;

    public Notification(Type type, long taskId, int requestTag, BlockReason reason) {
        this.type = type;
        this.taskId = taskId;
        this.requestTag = requestTag;
        this.reason = (reason != null) ? reason : BlockReason.NONE;
    }

    public Type getType() {
        return type;
    }

    public long getTaskId() {
        return taskId;
    }

    public int getRequestTag() {
        return requestTag;
    }

    public BlockReason getReason() {
        return reason;
    }

    public void serialize(DataOutputStream out) throws IOException {
        out.writeByte(type == Type.TASK_BLOCKED
                ? MessageType.NOTIFY_TASK_BLOCKED
                : MessageType.NOTIFY_TASK_RESUMED);
        out.writeLong(taskId);
        out.writeInt(requestTag);
        if (type == Type.TASK_BLOCKED) {
            byte reasonByte;
            switch (reason) {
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
    }

    public static Notification deserialize(DataInputStream in) throws IOException {
        byte eventType = in.readByte();
        long taskId = in.readLong();
        int requestTag = in.readInt();

        if (eventType == MessageType.NOTIFY_TASK_BLOCKED) {
            byte reasonByte = in.readByte();
            BlockReason reason;
            if (reasonByte == MessageType.REASON_CLIENT_LIMIT) {
                reason = BlockReason.CLIENT_LIMIT;
            } else if (reasonByte == MessageType.REASON_INSTITUTION_LIMIT) {
                reason = BlockReason.INSTITUTION_LIMIT;
            } else {
                reason = BlockReason.NONE;
            }
            return new Notification(Type.TASK_BLOCKED, taskId, requestTag, reason);
        }

        if (eventType == MessageType.NOTIFY_TASK_RESUMED) {
            return new Notification(Type.TASK_RESUMED, taskId, requestTag, BlockReason.NONE);
        }

        throw new IOException("Tipo de notificação desconhecido: " + eventType);
    }

    @Override
    public String toString() {
        if (type == Type.TASK_BLOCKED) {
            return "Notification{type=TASK_BLOCKED, taskId=" + taskId
                    + ", requestTag=" + requestTag + ", reason=" + reason + "}";
        }
        return "Notification{type=TASK_RESUMED, taskId=" + taskId
                + ", requestTag=" + requestTag + "}";
    }
}
