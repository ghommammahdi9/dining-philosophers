package fr.cytech.philosopher.graph;

import java.util.*;
import org.springframework.stereotype.Service;

/** Worker présent dans chaque philosophe. Aucun compteur global de degrés n'est modifié. */
@Service
public class GraphWorker {
  private record Cached(GraphTask task, GraphResult result) {}

  // Cache borné. L'éviction est sûre : les calculs sont sans effets de bord.
  private final Map<String, Cached> recent = new LinkedHashMap<>();
  private static final int CAPACITY = 64;
  private static final long MAX_CACHED_UNITS = 200_000;
  private long cachedUnits;

  public synchronized GraphResult execute(GraphTask task) {
    Objects.requireNonNull(task, "task");
    Cached existing = recent.get(task.taskId());
    if (existing != null) {
      if (!existing.task().equals(task))
        throw new IllegalArgumentException("taskId réutilisé avec une charge différente");
      return existing.result();
    }
    GraphResult result =
        switch (task.operation()) {
          case DEGREES ->
              new GraphResult(
                  task.taskId(),
                  GraphAlgorithms.degrees(task.vertices(), task.edges(), task.directed()),
                  Set.of());
          case FRONTIER ->
              new GraphResult(
                  task.taskId(),
                  Map.of(),
                  GraphAlgorithms.neighbors(task.frontier(), task.edges(), task.directed()));
        };
    recent.put(task.taskId(), new Cached(task, result));
    cachedUnits += units(task);
    while (recent.size() > CAPACITY || cachedUnits > MAX_CACHED_UNITS) {
      Cached removed = recent.remove(recent.keySet().iterator().next());
      cachedUnits -= units(removed.task());
    }
    return result;
  }

  private static long units(GraphTask task) {
    return (long) task.vertices().size() + task.edges().size() + task.frontier().size();
  }
}
