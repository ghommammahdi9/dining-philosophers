package fr.cytech.philosopher.graph;

import java.util.*;

/** Résultat pur ; le Master l'accepte une seule fois grâce à son identifiant. */
public record GraphResult(
    String taskId, Map<Integer, GraphAlgorithms.Degree> degrees, Set<Integer> neighbors) {
  public GraphResult {
    if (taskId == null || degrees == null || neighbors == null)
      throw new IllegalArgumentException("Résultat incomplet");
    degrees = Map.copyOf(degrees);
    neighbors = Set.copyOf(neighbors);
  }
}
