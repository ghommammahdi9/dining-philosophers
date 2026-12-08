package fr.cytech.philosopher.graph;

import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
public class GraphController {
  public record DegreesRequest(Graph graph, List<String> workers) {}

  public record ReachabilityRequest(
      Graph graph, List<String> workers, Integer source, Integer target) {}

  private final GraphMaster master;
  private final GraphWorker worker;

  public GraphController(GraphMaster master, GraphWorker worker) {
    this.master = master;
    this.worker = worker;
  }

  @PostMapping("/api/graph/degrees")
  public GraphMaster.DegreesResponse degrees(@RequestBody DegreesRequest request) {
    if (request.graph() == null) throw new IllegalArgumentException("graph est requis");
    return master.degrees(request.graph(), request.workers());
  }

  @PostMapping("/api/graph/reachable")
  public GraphMaster.ReachabilityResponse reachable(@RequestBody ReachabilityRequest request) {
    if (request.graph() == null || request.source() == null || request.target() == null)
      throw new IllegalArgumentException("graph, source et target sont requis");
    return master.reachable(request.graph(), request.workers(), request.source(), request.target());
  }

  @PostMapping("/internal/graph/task")
  public GraphResult task(@RequestBody GraphTask task) {
    return worker.execute(task);
  }

  @GetMapping("/api/graph/metrics")
  public Map<String, Object> metrics() {
    return master.metrics();
  }

  @ExceptionHandler(IllegalArgumentException.class)
  @ResponseStatus(HttpStatus.BAD_REQUEST)
  public Map<String, String> invalid(IllegalArgumentException error) {
    return Map.of("error", error.getMessage());
  }

  @ExceptionHandler(GraphMaster.WorkersUnavailable.class)
  @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
  public Map<String, String> unavailable(GraphMaster.WorkersUnavailable error) {
    return Map.of("error", error.getMessage());
  }
}
