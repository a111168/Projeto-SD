package protocol;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;

/**
 * Representação e serialização binária de um grafo dirigido acíclico (DAG) de etapas.
 * Cada etapa tem um identificador único dentro do grafo e um tipo (ex.: "A", "B", "C").
 */
public final class TaskGraph {
    public static final class Edge {
        private final int fromStepId;
        private final int toStepId;

        public Edge(int fromStepId, int toStepId) {
            this.fromStepId = fromStepId;
            this.toStepId = toStepId;
        }

        public int getFromStepId() {
            return fromStepId;
        }

        public int getToStepId() {
            return toStepId;
        }
    }

    private final Map<Integer, String> steps = new HashMap<>();
    private final List<Edge> edges = new ArrayList<>();
    private Integer entryStepId;
    private Integer exitStepId;

    public TaskGraph addStep(int stepId, String stepType) {
        if (stepType == null || stepType.isEmpty()) {
            throw new IllegalArgumentException("Tipo de etapa inválido");
        }
        if (steps.containsKey(stepId)) {
            throw new IllegalArgumentException("Etapa duplicada com id: " + stepId);
        }
        steps.put(stepId, stepType);
        return this;
    }

    public TaskGraph addEdge(int fromStepId, int toStepId) {
        edges.add(new Edge(fromStepId, toStepId));
        return this;
    }

    public TaskGraph setEntryStep(int stepId) {
        this.entryStepId = stepId;
        return this;
    }

    public TaskGraph setExitStep(int stepId) {
        this.exitStepId = stepId;
        return this;
    }

    public Map<Integer, String> getSteps() {
        return Collections.unmodifiableMap(steps);
    }

    public List<Edge> getEdges() {
        return Collections.unmodifiableList(edges);
    }

    public Integer getEntryStepId() {
        return entryStepId;
    }

    public Integer getExitStepId() {
        return exitStepId;
    }

    public Set<String> getStepTypes() {
        return Collections.unmodifiableSet(new HashSet<>(steps.values()));
    }

    /**
     * Valida estruturalmente o grafo:
     * - não vazio, com etapa de entrada e etapa de saída válidas;
     * - arestas entre etapas existentes, sem auto-ciclos nem duplicados;
     * - exatamente uma etapa sem dependências anteriores (a etapa de entrada);
     * - etapa de saída sem dependências posteriores;
     * - ausência de ciclos (ordenação topológica de Kahn);
     * - todas as etapas alcançáveis a partir da entrada e com caminho até à saída.
     */
    public void validate() {
        if (steps.isEmpty()) {
            throw new IllegalArgumentException("O grafo não pode estar vazio");
        }
        if (entryStepId == null || !steps.containsKey(entryStepId)) {
            throw new IllegalArgumentException("Etapa de entrada inválida ou não definida");
        }
        if (exitStepId == null || !steps.containsKey(exitStepId)) {
            throw new IllegalArgumentException("Etapa de saída inválida ou não definida");
        }

        Map<Integer, Integer> inDegree = new HashMap<>();
        Map<Integer, Set<Integer>> adj = new HashMap<>();
        Map<Integer, List<Integer>> revAdj = new HashMap<>();
        for (Integer id : steps.keySet()) {
            inDegree.put(id, 0);
            adj.put(id, new HashSet<>());
            revAdj.put(id, new ArrayList<>());
        }

        for (Edge edge : edges) {
            int from = edge.getFromStepId();
            int to = edge.getToStepId();
            if (!steps.containsKey(from) || !steps.containsKey(to)) {
                throw new IllegalArgumentException("Aresta referencia etapa inexistente: " + from + " -> " + to);
            }
            if (from == to) {
                throw new IllegalArgumentException("Auto-ciclo detetado na etapa: " + from);
            }
            if (!adj.get(from).add(to)) {
                throw new IllegalArgumentException("Aresta duplicada detetada: " + from + " -> " + to);
            }
            revAdj.get(to).add(from);
            inDegree.put(to, inDegree.get(to) + 1);
        }

        if (inDegree.get(entryStepId) != 0) {
            throw new IllegalArgumentException("A etapa de entrada não pode ter dependências anteriores");
        }
        if (!adj.get(exitStepId).isEmpty()) {
            throw new IllegalArgumentException("A etapa de saída não pode ter arestas de saída");
        }

        for (Map.Entry<Integer, Integer> entry : inDegree.entrySet()) {
            if (entry.getValue() == 0 && !entry.getKey().equals(entryStepId)) {
                throw new IllegalArgumentException(
                        "Etapa sem dependências anteriores diferente da entrada: " + entry.getKey());
            }
        }

        // Ordenação topológica (Kahn) para garantir ausência de ciclos e alcance a partir da entrada
        Queue<Integer> ready = new ArrayDeque<>();
        ready.add(entryStepId);

        int visited = 0;
        while (!ready.isEmpty()) {
            int current = ready.poll();
            visited++;
            for (int next : adj.get(current)) {
                int remaining = inDegree.get(next) - 1;
                inDegree.put(next, remaining);
                if (remaining == 0) {
                    ready.add(next);
                }
            }
        }

        if (visited != steps.size()) {
            throw new IllegalArgumentException("O grafo contém ciclos ou etapas inalcançáveis a partir da entrada");
        }

        // Verificar no grafo invertido que todas as etapas têm caminho até à etapa de saída
        Set<Integer> canReachExit = new HashSet<>();
        Queue<Integer> revQueue = new ArrayDeque<>();
        canReachExit.add(exitStepId);
        revQueue.add(exitStepId);
        while (!revQueue.isEmpty()) {
            int current = revQueue.poll();
            for (int prev : revAdj.get(current)) {
                if (canReachExit.add(prev)) {
                    revQueue.add(prev);
                }
            }
        }

        if (canReachExit.size() != steps.size()) {
            throw new IllegalArgumentException("Existem etapas sem caminho até à etapa de saída");
        }
    }

    public void serialize(DataOutputStream out) throws IOException {
        validate();
        out.writeInt(steps.size());
        for (Map.Entry<Integer, String> entry : steps.entrySet()) {
            out.writeInt(entry.getKey());
            ProtocolIO.writeString(out, entry.getValue());
        }

        out.writeInt(edges.size());
        for (Edge edge : edges) {
            out.writeInt(edge.getFromStepId());
            out.writeInt(edge.getToStepId());
        }

        out.writeInt(entryStepId);
        out.writeInt(exitStepId);
    }

    /**
     * Desserializa o grafo sem validar a estrutura de DAG, para que o servidor possa
     * chamar {@link #validate()} e devolver {@link ErrorCode#INVALID_DAG} em caso de erro lógico.
     */
    public static TaskGraph deserialize(DataInputStream in) throws IOException {
        TaskGraph graph = new TaskGraph();

        int numSteps = in.readInt();
        if (numSteps < 0) {
            throw new IOException("Número de etapas inválido: " + numSteps);
        }
        for (int i = 0; i < numSteps; i++) {
            int stepId = in.readInt();
            String stepType = ProtocolIO.readString(in);
            try {
                graph.addStep(stepId, stepType);
            } catch (IllegalArgumentException e) {
                throw new IOException("Grafo inválido na desserialização: " + e.getMessage(), e);
            }
        }

        int numEdges = in.readInt();
        if (numEdges < 0) {
            throw new IOException("Número de arestas inválido: " + numEdges);
        }
        for (int i = 0; i < numEdges; i++) {
            int from = in.readInt();
            int to = in.readInt();
            graph.addEdge(from, to);
        }

        graph.setEntryStep(in.readInt());
        graph.setExitStep(in.readInt());
        return graph;
    }

    @Override
    public String toString() {
        return "TaskGraph{steps=" + steps
                + ", edges=" + edges.size()
                + ", entry=" + entryStepId
                + ", exit=" + exitStepId + "}";
    }
}
