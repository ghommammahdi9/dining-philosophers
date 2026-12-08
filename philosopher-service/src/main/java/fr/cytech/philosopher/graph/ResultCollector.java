package fr.cytech.philosopher.graph;

import java.util.*;

/** Registre d'acceptation borné à un calcul, sans somme pouvant être répétée. */
public final class ResultCollector {
  private final Set<String> expected;
  private final Map<String, GraphResult> results = new LinkedHashMap<>();

  public ResultCollector(Set<String> expected) {
    this.expected = Set.copyOf(expected);
  }

  public synchronized boolean accept(GraphResult result) {
    if (!expected.contains(result.taskId()))
      throw new IllegalArgumentException("Résultat d'une tâche inconnue");
    return results.putIfAbsent(result.taskId(), result) == null;
  }

  public synchronized List<GraphResult> results() {
    return List.copyOf(results.values());
  }
}
