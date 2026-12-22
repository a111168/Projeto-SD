package protocol;

/**
 * Unidade de transporte do protocolo: uma tag de correlação e os bytes da payload.
 */
public final class Frame {
    private final int tag;
    private final byte[] data;

    public Frame(int tag, byte[] data) {
        this.tag = tag;
        this.data = (data != null) ? data : new byte[0];
    }

    public int getTag() {
        return tag;
    }

    public byte[] getData() {
        return data;
    }
}
