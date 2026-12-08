package fr.cytech.philosopher.graph;

import jakarta.annotation.PreDestroy;
import java.net.URI;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.stereotype.Service;

/** Master embarqué dans un philosophe. Un propriétaire par sommet, une acceptation par tâche. */
@Service
public class GraphMaster implements AutoCloseable {
  public record DegreesResponse(
      Map<Integer, GraphAlgorithms.Degree> degrees,
      long elapsedNanos,
      long sequentialNanos,
      int tasks,
      int attempts,
      boolean referenceMatches) {}

  public record ReachabilityResponse(
      boolean reachable,
      long elapsedNanos,
      long sequentialNanos,
      int tasks,
      int attempts,
      int levels,
      int visited,
      boolean referenceMatches) {}

  public static class WorkersUnavailable extends RuntimeException {
    public WorkersUnavailable(String message, Throwable cause) {
      super(message, cause);
    }
  }

  private final WorkerTransport transport;
  private final ExecutorService executor = Executors.newFixedThreadPool(16);
  private final AtomicLong completed = new AtomicLong(),
      failed = new AtomicLong(),
      totalTasks = new AtomicLong(),
      totalAttempts = new AtomicLong(),
      totalNanos = new AtomicLong();
  private volatile Map<String, Object> last = Map.of();

  public GraphMaster(WorkerTransport transport) {
    this.transport = transport;
  }

  public DegreesResponse degrees(Graph graph, List<String> workers) {
    Objects.requireNonNull(graph, "graph");
    List<String> urls = validateWorkers(workers);
    long sequentialStart = System.nanoTime();
    var reference = GraphAlgorithms.degrees(graph);
    long sequentialNanos = System.nanoTime() - sequentialStart;
    long start = System.nanoTime();
    AtomicInteger attempts = new AtomicInteger();
    try {
      List<GraphTask> tasks =
          partitions(
              graph,
              urls.size(),
              new HashSet<>(graph.vertices()),
              UUID.randomUUID().toString(),
              GraphTask.Operation.DEGREES);
      List<GraphResult> results = execute(tasks, urls, attempts, new HashSet<>(graph.vertices()));
      Map<Integer, GraphAlgorithms.Degree> degrees = new TreeMap<>();
      for (GraphResult result : results)
        for (var entry : result.degrees().entrySet())
          if (degrees.putIfAbsent(entry.getKey(), entry.getValue()) != null)
            throw new IllegalStateException("Deux partitions revendiquent le même sommet");
      if (!degrees.equals(reference))
        throw new IllegalStateException(
            "Le résultat distribué diffère de la référence séquentielle");
      long elapsed = System.nanoTime() - start;
      var response =
          new DegreesResponse(
              Collections.unmodifiableMap(degrees),
              elapsed,
              sequentialNanos,
              tasks.size(),
              attempts.get(),
              true);
      record("degrees", tasks.size(), attempts.get(), elapsed);
      return response;
    } catch (RuntimeException error) {
      failed.incrementAndGet();
      throw error;
    }
  }

  public ReachabilityResponse reachable(Graph graph, List<String> workers, int source, int target) {
    Objects.requireNonNull(graph, "graph");
    List<String> urls = validateWorkers(workers);
    graph.requireVertex(source);
    graph.requireVertex(target);
    long sequentialStart = System.nanoTime();
    boolean reference = GraphAlgorithms.reachable(graph, source, target);
    long sequentialNanos = System.nanoTime() - sequentialStart;
    long start = System.nanoTime();
    AtomicInteger attempts = new AtomicInteger();
    Set<Integer> known = new HashSet<>(graph.vertices()), visited = new HashSet<>();
    Set<Integer> frontier = new HashSet<>(Set.of(source));
    visited.add(source);
    String jobId = UUID.randomUUID().toString();
    boolean found = source == target;
    int levels = 0, taskCount = 0;
    try {
      while (!frontier.isEmpty() && !found) {
        List<GraphTask> tasks =
            partitions(
                graph,
                urls.size(),
                frontier,
                jobId + "-level-" + levels,
                GraphTask.Operation.FRONTIER);
        taskCount += tasks.size();
        Set<Integer> next = new HashSet<>();
        for (GraphResult result : execute(tasks, urls, attempts, known))
          next.addAll(result.neighbors());
        next.removeAll(visited);
        visited.addAll(next);
        found = next.contains(target);
        frontier = next;
        levels++;
      }
      if (found != reference)
        throw new IllegalStateException("BFS distribué différent de la référence séquentielle");
      long elapsed = System.nanoTime() - start;
      var response =
          new ReachabilityResponse(
              found,
              elapsed,
              sequentialNanos,
              taskCount,
              attempts.get(),
              levels,
              visited.size(),
              true);
      record("reachable", taskCount, attempts.get(), elapsed);
      return response;
    } catch (RuntimeException error) {
      failed.incrementAndGet();
      throw error;
    }
  }

  /**
   * Une arête de frontière figure dans chaque partition concernée ; seules ses incidences possédées
   * comptent.
   */
  private List<GraphTask> partitions(
      Graph graph, int count, Set<Integer> selected, String job, GraphTask.Operation operation) {
    List<List<Integer>> owned = new ArrayList<>();
    for (int i = 0; i < count; i++) owned.add(new ArrayList<>());
    for (int i = 0; i < graph.vertices().size(); i++) {
      int vertex = graph.vertices().get(i);
      if (selected.contains(vertex)) owned.get(i % count).add(vertex);
    }
    List<GraphTask> tasks = new ArrayList<>();
    for (int i = 0; i < count; i++) {
      if (owned.get(i).isEmpty()) continue;
      Set<Integer> members = new HashSet<>(owned.get(i));
      List<Graph.Edge> edges = new ArrayList<>();
      for (Graph.Edge edge : graph.edges()) {
        boolean relevant =
            operation == GraphTask.Operation.DEGREES
                ? members.contains(edge.from()) || members.contains(edge.to())
                : members.contains(edge.from())
                    || (!graph.directed() && members.contains(edge.to()));
        if (relevant) edges.add(edge);
      }
      tasks.add(
          new GraphTask(
              job + "-partition-" + i,
              operation,
              owned.get(i),
              edges,
              graph.directed(),
              operation == GraphTask.Operation.FRONTIER ? members : Set.of()));
    }
    return tasks;
  }

  private List<GraphResult> execute(
      List<GraphTask> tasks, List<String> urls, AtomicInteger attempts, Set<Integer> known) {
    Set<String> expected = new HashSet<>();
    tasks.forEach(task -> expected.add(task.taskId()));
    ResultCollector collector = new ResultCollector(expected);
    List<CompletableFuture<Void>> futures = new ArrayList<>();
    for (int index = 0; index < tasks.size(); index++) {
      GraphTask task = tasks.get(index);
      int firstWorker = index % urls.size();
      futures.add(
          CompletableFuture.runAsync(
              () -> {
                RuntimeException lastError = null;
                int limit = Math.max(3, urls.size());
                for (int attempt = 0; attempt < limit; attempt++) {
                  attempts.incrementAndGet();
                  try {
                    GraphResult result =
                        transport.execute(urls.get((firstWorker + attempt) % urls.size()), task);
                    validateResult(task, result, known);
                    collector.accept(result);
                    return;
                  } catch (RuntimeException error) {
                    lastError = error;
                  }
                }
                throw new WorkersUnavailable(
                    "Échec de la tâche " + task.taskId() + " après " + limit + " tentatives",
                    lastError);
              },
              executor));
    }
    try {
      CompletableFuture.allOf(futures.toArray(CompletableFuture[]::new)).join();
    } catch (CompletionException error) {
      futures.forEach(future -> future.cancel(true));
      if (error.getCause() instanceof RuntimeException cause) throw cause;
      throw error;
    }
    return collector.results();
  }

  private static void validateResult(GraphTask task, GraphResult result, Set<Integer> known) {
    if (result == null || !task.taskId().equals(result.taskId()))
      throw new IllegalArgumentException("Identifiant du résultat inattendu");
    if (task.operation() == GraphTask.Operation.DEGREES) {
      if (!result.neighbors().isEmpty()
          || !result.degrees().keySet().equals(new HashSet<>(task.vertices())))
        throw new IllegalArgumentException(
            "Le résultat doit contenir exactement les sommets de la partition");
      for (GraphAlgorithms.Degree degree : result.degrees().values()) {
        if (degree.in() < 0
            || degree.out() < 0
            || degree.total() < 0
            || (task.directed() && (long) degree.in() + degree.out() != degree.total())
            || (!task.directed() && (degree.in() != 0 || degree.out() != 0)))
          throw new IllegalArgumentException("Degré incohérent");
      }
    } else if (!result.degrees().isEmpty() || !known.containsAll(result.neighbors())) {
      throw new IllegalArgumentException("Voisins inconnus ou résultat BFS incohérent");
    }
  }

  private static List<String> validateWorkers(List<String> workers) {
    if (workers == null || workers.isEmpty() || workers.size() > 32)
      throw new IllegalArgumentException("Entre 1 et 32 URL de Workers sont requises");
    List<String> normalized = new ArrayList<>();
    for (String worker : workers) {
      if (worker == null) throw new IllegalArgumentException("URL Worker manquante");
      URI uri;
      try {
        uri = URI.create(worker);
      } catch (RuntimeException error) {
        throw new IllegalArgumentException("URL Worker invalide", error);
      }
      if (!("http".equals(uri.getScheme()) || "https".equals(uri.getScheme()))
          || uri.getHost() == null
          || uri.getUserInfo() != null
          || uri.getQuery() != null
          || uri.getFragment() != null)
        throw new IllegalArgumentException("Une URL HTTP(S) de Worker est requise");
      String base = worker.replaceAll("/+$", "");
      if (normalized.contains(base)) throw new IllegalArgumentException("URL de Worker répétée");
      normalized.add(base);
    }
    return List.copyOf(normalized);
  }

  private void record(String operation, int tasks, int attempts, long elapsed) {
    completed.incrementAndGet();
    totalTasks.addAndGet(tasks);
    totalAttempts.addAndGet(attempts);
    totalNanos.addAndGet(elapsed);
    last =
        Map.of(
            "operation", operation, "tasks", tasks, "attempts", attempts, "elapsedNanos", elapsed);
  }

  public Map<String, Object> metrics() {
    return Map.of(
        "completed",
        completed.get(),
        "failed",
        failed.get(),
        "tasks",
        totalTasks.get(),
        "attempts",
        totalAttempts.get(),
        "elapsedNanos",
        totalNanos.get(),
        "last",
        last);
  }

  @Override
  @PreDestroy
  public void close() {
    executor.shutdownNow();
  }
}
