package fr.cytech.monitor;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

/** Agrégation d'observation : ne participe jamais aux décisions d'attribution. */
@RestController
public class DashboardController {
  private final List<String> peers;
  private final String supervisor;
  private final EventJournal journal;
  private final RestClient http;

  public DashboardController(
      @Value("${app.peers:http://localhost:8200,http://localhost:8201,http://localhost:8202}")
          String peers,
      @Value("${app.supervisor:http://localhost:8180}") String supervisor,
      EventJournal journal) {
    this.peers =
        Arrays.stream(peers.split(",")).map(String::trim).filter(s -> !s.isBlank()).toList();
    this.supervisor = supervisor;
    this.journal = journal;
    var factory =
        new JdkClientHttpRequestFactory(
            HttpClient.newBuilder().connectTimeout(Duration.ofMillis(300)).build());
    factory.setReadTimeout(Duration.ofMillis(500));
    this.http = RestClient.builder().requestFactory(factory).build();
  }

  @GetMapping("/api/dashboard")
  public Map<String, Object> dashboard() {
    List<Map<String, Object>> philosophers = new ArrayList<>();
    for (String peer : peers) {
      var item = new LinkedHashMap<String, Object>();
      item.put("url", peer);
      item.put("state", fetch(peer + "/api/state"));
      item.put("tokens", fetch(peer + "/api/tokens"));
      philosophers.add(item);
    }
    return Map.of(
        "philosophers",
        philosophers,
        "supervisor",
        fetch(supervisor.isBlank() ? "" : supervisor + "/api/state"),
        "graph",
        peers.isEmpty() ? Map.of() : fetch(peers.get(0) + "/api/graph/metrics"),
        "events",
        journal.events(),
        "duplicates",
        journal.duplicates(),
        "evictions",
        journal.evictions());
  }

  @PostMapping("/api/cohort/start")
  public Map<String, Object> start(@RequestParam(defaultValue = "spoiled") String mode) {
    if (!Set.of("spoiled", "naive", "unsafe", "locked", "token", "zookeeper").contains(mode))
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Mode inconnu");
    // Précontrôle : aucun POST si un membre est indisponible ou configuré autrement.
    for (String peer : peers) {
      Object value = fetch(peer + "/api/state");
      if (!(value instanceof Map<?, ?> state) || state.containsKey("unavailable"))
        throw new ResponseStatusException(HttpStatus.CONFLICT, "Cohorte incomplète");
      if (!mode.equals(state.get("mode")))
        throw new ResponseStatusException(
            HttpStatus.CONFLICT, "Nouvelle cohorte requise pour changer de mode");
      if (Boolean.TRUE.equals(state.get("active")))
        throw new ResponseStatusException(HttpStatus.CONFLICT, "Une boucle est déjà active");
    }
    return control("/api/start");
  }

  @PostMapping("/api/cohort/stop")
  public Map<String, Object> stop() {
    return control("/api/stop");
  }

  private Map<String, Object> control(String path) {
    var result = new LinkedHashMap<String, Object>();
    for (String peer : peers) {
      try {
        Object reply = http.post().uri(peer + path).retrieve().body(Object.class);
        result.put(peer, reply == null ? Map.of("sent", true) : reply);
      } catch (RuntimeException error) {
        result.put(peer, Map.of("error", error.getClass().getSimpleName()));
      }
    }
    return result;
  }

  private Object fetch(String url) {
    if (url.isBlank()) return Map.of();
    try {
      Object result = http.get().uri(url).retrieve().body(Object.class);
      return result == null ? Map.of() : result;
    } catch (RuntimeException error) {
      return Map.of("unavailable", true, "error", error.getClass().getSimpleName());
    }
  }
}
