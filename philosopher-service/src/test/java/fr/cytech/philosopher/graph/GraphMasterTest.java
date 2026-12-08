package fr.cytech.philosopher.graph;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class GraphMasterTest {
  private static Graph sample(boolean directed) {
    return new Graph(
        List.of(0, 1, 2, 3, 4),
        List.of(
            new Graph.Edge(0, 1),
            new Graph.Edge(0, 1),
            new Graph.Edge(1, 1),
            new Graph.Edge(1, 2),
            new Graph.Edge(2, 0),
            new Graph.Edge(3, 4)),
        directed);
  }

  @Test
  void partitionIncludesCrossingEdgesButAssemblesEachVertexOnlyOnce() {
    GraphWorker worker = new GraphWorker();
    WorkerTransport transport = (url, task) -> worker.execute(task);
    try (GraphMaster master = new GraphMaster(transport)) {
      for (boolean directed : List.of(true, false)) {
        var result =
            master.degrees(sample(directed), List.of("http://w1", "http://w2", "http://w3"));
        assertEquals(GraphAlgorithms.degrees(sample(directed)), result.degrees());
        assertEquals(3, result.tasks());
        assertEquals(3, result.attempts());
      }
    }
  }

  @Test
  void failedWorkerRetriesSameTaskIdOnAlternativeWorker() {
    GraphWorker worker = new GraphWorker();
    List<String> failedIds = new CopyOnWriteArrayList<>();
    List<String> retriedIds = new CopyOnWriteArrayList<>();
    WorkerTransport transport =
        (url, task) -> {
          if (url.equals("http://failed")) {
            failedIds.add(task.taskId());
            throw new IllegalStateException("connexion interrompue");
          }
          retriedIds.add(task.taskId());
          return worker.execute(task);
        };
    try (GraphMaster master = new GraphMaster(transport)) {
      var result = master.degrees(sample(true), List.of("http://failed", "http://ok"));
      assertEquals(GraphAlgorithms.degrees(sample(true)), result.degrees());
      assertEquals(3, result.attempts());
      assertTrue(retriedIds.containsAll(failedIds));
    }
  }

  @Test
  void allWorkersUnavailableNeverReturnsPartialSuccess() {
    WorkerTransport transport = mock(WorkerTransport.class);
    when(transport.execute(anyString(), any())).thenThrow(new IllegalStateException("timeout"));
    try (GraphMaster master = new GraphMaster(transport)) {
      assertThrows(
          GraphMaster.WorkersUnavailable.class,
          () -> master.degrees(sample(true), List.of("http://w1")));
    }
    verify(transport, times(3)).execute(anyString(), any());
  }

  @Test
  void distributedBfsHandlesCyclesDuplicatesAndUnreachableTarget() {
    GraphWorker worker = new GraphWorker();
    try (GraphMaster master = new GraphMaster((url, task) -> worker.execute(task))) {
      assertTrue(
          master.reachable(sample(true), List.of("http://w1", "http://w2"), 0, 2).reachable());
      assertFalse(
          master.reachable(sample(true), List.of("http://w1", "http://w2"), 0, 4).reachable());
      assertTrue(master.reachable(sample(true), List.of("http://w1"), 0, 0).reachable());
      assertTrue(master.reachable(sample(false), List.of("http://w1"), 4, 3).reachable());
    }
  }

  @Test
  void duplicateLateResultCannotDoubleCountAndUnknownIdIsRejected() {
    ResultCollector collector = new ResultCollector(Set.of("task-a"));
    GraphResult result =
        new GraphResult("task-a", Map.of(0, new GraphAlgorithms.Degree(1, 1, 2)), Set.of());
    assertTrue(collector.accept(result));
    assertFalse(collector.accept(result));
    assertEquals(1, collector.results().size());
    assertThrows(
        IllegalArgumentException.class,
        () -> collector.accept(new GraphResult("task-b", Map.of(), Set.of())));
  }

  @Test
  void duplicateTaskIsIdempotentButConflictingPayloadIsRejected() {
    GraphWorker worker = new GraphWorker();
    GraphTask task =
        new GraphTask(
            "same",
            GraphTask.Operation.DEGREES,
            List.of(0),
            List.of(new Graph.Edge(0, 1)),
            true,
            Set.of());
    assertSame(worker.execute(task), worker.execute(task));
    assertThrows(
        IllegalArgumentException.class,
        () ->
            worker.execute(
                new GraphTask(
                    "same", GraphTask.Operation.DEGREES, List.of(0), List.of(), true, Set.of())));
  }

  @Test
  void partitionsExecuteInParallel() throws Exception {
    CyclicBarrier barrier = new CyclicBarrier(3);
    GraphWorker worker = new GraphWorker();
    WorkerTransport transport =
        (url, task) -> {
          try {
            barrier.await(3, TimeUnit.SECONDS);
          } catch (Exception e) {
            throw new IllegalStateException(e);
          }
          return worker.execute(task);
        };
    try (GraphMaster master = new GraphMaster(transport)) {
      assertEquals(
          GraphAlgorithms.degrees(sample(true)),
          master.degrees(sample(true), List.of("http://w1", "http://w2", "http://w3")).degrees());
    }
  }

  @Test
  void wrongResultIdAndMissingVertexTriggerRetryRatherThanSilentCorruption() {
    AtomicInteger attempts = new AtomicInteger();
    GraphWorker worker = new GraphWorker();
    try (GraphMaster master =
        new GraphMaster(
            (url, task) -> {
              if (attempts.getAndIncrement() == 0)
                return new GraphResult("wrong", Map.of(), Set.of());
              if (attempts.get() == 2) return new GraphResult(task.taskId(), Map.of(), Set.of());
              return worker.execute(task);
            })) {
      assertEquals(
          GraphAlgorithms.degrees(sample(true)),
          master.degrees(sample(true), List.of("http://w1")).degrees());
      assertEquals(3, attempts.get());
    }
  }

  @Test
  void emptyGraphHasNoTasksAndInvalidWorkersAreRejected() {
    try (GraphMaster master = new GraphMaster((url, task) -> new GraphWorker().execute(task))) {
      assertTrue(
          master
              .degrees(new Graph(List.of(), List.of(), true), List.of("http://w1"))
              .degrees()
              .isEmpty());
      assertThrows(IllegalArgumentException.class, () -> master.degrees(sample(true), List.of()));
      assertThrows(
          IllegalArgumentException.class,
          () -> master.degrees(sample(true), List.of("file:///tmp")));
    }
  }
}
