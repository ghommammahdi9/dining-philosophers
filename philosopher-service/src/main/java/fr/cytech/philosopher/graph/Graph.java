package fr.cytech.philosopher.graph;

import java.util.*;

/** Graphe en mémoire. Les arêtes parallèles et les boucles sont conservées. */
public record Graph(List<Integer> vertices, List<Edge> edges, boolean directed) {
  public record Edge(int from, int to) {}

  public Graph {
    if (vertices == null
        || edges == null
        || vertices.stream().anyMatch(Objects::isNull)
        || edges.stream().anyMatch(Objects::isNull))
      throw new IllegalArgumentException("vertices et edges sont requis, sans valeur null");
    vertices = List.copyOf(vertices);
    edges = List.copyOf(edges);
    Set<Integer> known = new HashSet<>(vertices);
    if (known.size() != vertices.size())
      throw new IllegalArgumentException("Les identifiants des sommets doivent être uniques");
    for (Edge edge : edges)
      if (!known.contains(edge.from()) || !known.contains(edge.to()))
        throw new IllegalArgumentException("Toute extrémité doit être un sommet du graphe");
  }

  public void requireVertex(int vertex) {
    if (!vertices.contains(vertex))
      throw new IllegalArgumentException("Sommet inconnu : " + vertex);
  }
}
