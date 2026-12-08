package fr.cytech.philosopher.graph;

import static org.junit.jupiter.api.Assertions.*;

import java.util.*;
import org.junit.jupiter.api.Test;

class GraphAlgorithmsTest {
  private final Graph graph =
      new Graph(
          List.of(0, 1, 2, 3),
          List.of(
              new Graph.Edge(0, 1),
              new Graph.Edge(0, 1),
              new Graph.Edge(1, 1),
              new Graph.Edge(1, 2),
              new Graph.Edge(2, 0)),
          true);

  @Test
  void directedDegreesPreserveLoopsParallelArcsAndIsolatedVertex() {
    var result = GraphAlgorithms.degrees(graph);
    assertEquals(new GraphAlgorithms.Degree(1, 2, 3), result.get(0));
    assertEquals(new GraphAlgorithms.Degree(3, 2, 5), result.get(1));
    assertEquals(new GraphAlgorithms.Degree(1, 1, 2), result.get(2));
    assertEquals(new GraphAlgorithms.Degree(0, 0, 0), result.get(3));
  }

  @Test
  void undirectedLoopCountsTwiceAndCrossPartitionEdgeOncePerEndpoint() {
    var undirected = new Graph(graph.vertices(), graph.edges(), false);
    assertEquals(5, GraphAlgorithms.degrees(undirected).get(1).total());
    assertEquals(
        10,
        GraphAlgorithms.degrees(undirected).values().stream()
            .mapToInt(GraphAlgorithms.Degree::total)
            .sum());
  }

  @Test
  void reachabilityHandlesCyclesZeroLengthPathAndUnreachableTarget() {
    assertTrue(GraphAlgorithms.reachable(graph, 0, 2));
    assertTrue(GraphAlgorithms.reachable(graph, 2, 2));
    assertFalse(GraphAlgorithms.reachable(graph, 0, 3));
    assertThrows(IllegalArgumentException.class, () -> GraphAlgorithms.reachable(graph, 0, 99));
  }

  @Test
  void rejectsUnknownEndpointsAndDuplicateVertices() {
    assertThrows(
        IllegalArgumentException.class,
        () -> new Graph(List.of(1), List.of(new Graph.Edge(1, 2)), true));
    assertThrows(IllegalArgumentException.class, () -> new Graph(List.of(1, 1), List.of(), true));
    assertThrows(IllegalArgumentException.class, () -> new Graph(null, List.of(), true));
  }
}
