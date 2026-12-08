package fr.cytech.philosopher.graph;

import java.util.*;

/** Message autonome : les sommets appartiennent à cette tâche, les arêtes incluent la frontière. */
public record GraphTask(
    String taskId,
    Operation operation,
    List<Integer> vertices,
    List<Graph.Edge> edges,
    boolean directed,
    Set<Integer> frontier) {
  public enum Operation {
    DEGREES,
    FRONTIER
  }

  public GraphTask {
    if (taskId == null
        || taskId.isBlank()
        || taskId.length() > 200
        || operation == null
        || vertices == null
        || edges == null
        || frontier == null
        || vertices.stream().anyMatch(Objects::isNull)
        || edges.stream().anyMatch(Objects::isNull)
        || frontier.stream().anyMatch(Objects::isNull))
      throw new IllegalArgumentException("Tâche incomplète");
    vertices = List.copyOf(vertices);
    edges = List.copyOf(edges);
    frontier = Set.copyOf(frontier);
    if (new HashSet<>(vertices).size() != vertices.size() || !vertices.containsAll(frontier))
      throw new IllegalArgumentException(
          "Sommets propriétaires uniques et frontière incluse requis");
  }
}
