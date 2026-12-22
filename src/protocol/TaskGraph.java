package protocol;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;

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

    /**
     * Valida estruturalmente o grafo: presença de entrada/saída, arestas válidas,
     * grau de entrada 0 na etapa inicial e ausência de ciclos (DAG).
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
        Map<Integer, List<Integer>> adj = new HashMap<>();
        for (Integer id : steps.keySet()) {
            inDegree.put(id, 0);
            adj.put(id, new ArrayList<>());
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
            adj.get(from).add(to);
            inDegree.put(to, inDegree.get(to) + 1);
        }

        if (inDegree.get(entryStepId) != 0) {
            throw new IllegalArgumentException("A etapa de entrada não pode ter dependências anteriores");
        }

        // Ordenação topológica (Kahn) para garantir que não existem ciclos
        Queue<Integer> ready = new ArrayDeque<>();
        for (Map.Entry<Integer, Integer> entry : inDegree.entrySet()) {
            if (entry.getValue() == 0) {
                ready.add(entry.getKey());
            }
        }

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
            throw new IllegalArgumentException("O grafo contém ciclos (não é um DAG)");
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
}
