package fr.cytech.philosopher.graph;

import java.util.*;

/** Référence séquentielle sans réseau, utilisable pour vérifier le calcul distribué. */
public final class GraphAlgorithms {
  private GraphAlgorithms() {}

  public record Degree(int in, int out, int total) {}

  public static Map<Integer, Degree> degrees(Graph graph) {
    return degrees(graph.vertices(), graph.edges(), graph.directed());
  }

  static Map<Integer, Degree> degrees(
      List<Integer> owned, List<Graph.Edge> edges, boolean directed) {
    Map<Integer, int[]> counters = new LinkedHashMap<>();
    owned.forEach(v -> counters.put(v, new int[3]));
    for (Graph.Edge edge : edges) {
      int[] from = counters.get(edge.from()), to = counters.get(edge.to());
      if (from != null) {
        if (directed) from[1]++;
        from[2]++;
      }
      if (to != null) {
        if (directed) to[0]++;
        to[2]++;
      }
    }
    Map<Integer, Degree> result = new LinkedHashMap<>();
    counters.forEach((v, counts) -> result.put(v, new Degree(counts[0], counts[1], counts[2])));
    return Collections.unmodifiableMap(result);
  }

  public static boolean reachable(Graph graph, int source, int target) {
    graph.requireVertex(source);
    graph.requireVertex(target);
    Map<Integer, List<Integer>> adjacency = new HashMap<>();
    graph.vertices().forEach(v -> adjacency.put(v, new ArrayList<>()));
    for (Graph.Edge edge : graph.edges()) {
      adjacency.get(edge.from()).add(edge.to());
      if (!graph.directed()) adjacency.get(edge.to()).add(edge.from());
    }
    Set<Integer> visited = new HashSet<>();
    ArrayDeque<Integer> queue = new ArrayDeque<>();
    visited.add(source);
    queue.add(source);
    while (!queue.isEmpty()) {
      int current = queue.remove();
      if (current == target) return true;
      for (int neighbor : adjacency.get(current)) if (visited.add(neighbor)) queue.add(neighbor);
    }
    return false;
  }

  static Set<Integer> neighbors(Set<Integer> frontier, List<Graph.Edge> edges, boolean directed) {
    Set<Integer> result = new TreeSet<>();
    for (Graph.Edge edge : edges) {
      if (frontier.contains(edge.from())) result.add(edge.to());
      if (!directed && frontier.contains(edge.to())) result.add(edge.from());
    }
    return Set.copyOf(result);
  }
}
