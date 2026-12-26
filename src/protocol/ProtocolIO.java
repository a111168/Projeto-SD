package protocol;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Utilitários de serialização binária sobre DataInputStream e DataOutputStream.
 *
 * Usa prefixo de tamanho (int) + bytes UTF-8 para Strings, evitando o limite
 * de 65535 bytes imposto por DataOutputStream.writeUTF.
 */
public final class ProtocolIO {
    private ProtocolIO() {
    }

    public static void writeString(DataOutputStream out, String value) throws IOException {
        if (value == null) {
            throw new IllegalArgumentException("String não pode ser null");
        }
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        out.writeInt(bytes.length);
        out.write(bytes);
    }

    public static String readString(DataInputStream in) throws IOException {
        int len = in.readInt();
        if (len < 0 || len > TaggedConnection.MAX_FRAME_SIZE) {
            throw new IOException("Tamanho de String inválido: " + len);
        }
        byte[] bytes = new byte[len];
        in.readFully(bytes);
        return new String(bytes, StandardCharsets.UTF_8);
    }

    public static void writeStringList(DataOutputStream out, List<String> list) throws IOException {
        if (list == null) {
            throw new IllegalArgumentException("Lista de Strings não pode ser null");
        }
        out.writeInt(list.size());
        for (String item : list) {
            writeString(out, item);
        }
    }

    public static List<String> readStringList(DataInputStream in) throws IOException {
        int count = in.readInt();
        if (count < 0) {
            throw new IOException("Tamanho de lista inválido: " + count);
        }
        // Sem capacidade inicial: count vem da rede e pode ser falso.
        List<String> list = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            list.add(readString(in));
        }
        return list;
    }
}

