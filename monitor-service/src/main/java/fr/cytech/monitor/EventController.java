package fr.cytech.monitor;

import fr.cytech.common.Event;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
public class EventController {
  private final EventJournal journal;

  public EventController(EventJournal journal) {
    this.journal = journal;
  }

  @PostMapping("/api/events")
  public Map<String, Object> receive(@RequestBody Event event) {
    return Map.of("accepted", journal.append(event));
  }

  @GetMapping("/api/events")
  public List<Event> events() {
    return journal.events();
  }

  @ExceptionHandler(IllegalArgumentException.class)
  @ResponseStatus(HttpStatus.BAD_REQUEST)
  Map<String, String> invalid(IllegalArgumentException error) {
    return Map.of("error", error.getMessage());
  }
}
