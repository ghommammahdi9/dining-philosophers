package fr.cytech.supervisor;

import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class ForksController {
  private final Forks forks;

  public ForksController(@Value("${app.count:3}") int n) {
    forks = new Forks(n);
  }

  public record Ask(int id, int fork) {}

  @GetMapping("/forks/{fork}")
  public Map<String, Object> available(@PathVariable int fork) {
    return Map.of("available", forks.available(fork));
  }

  @PostMapping("/forks/one")
  public Map<String, Object> one(@RequestBody Ask a) {
    return Map.of("granted", forks.one(a.id(), a.fork()));
  }

  @PostMapping("/forks/pair")
  public Map<String, Object> pair(
      @RequestBody Ask a, @RequestParam(defaultValue = "locked") String mode) {
    if (!List.of("unsafe", "locked").contains(mode))
      throw new IllegalArgumentException("mode inconnu");
    return Map.of(
        "granted",
        mode.equals("unsafe") ? forks.pairUnsafe(a.id(), Thread::yield) : forks.pairLocked(a.id()));
  }

  @PostMapping("/forks/release")
  public void release(@RequestBody Ask a) {
    forks.release(a.id());
  }

  @GetMapping("/state")
  public Map<String, Object> state() {
    return Map.of("forks", forks.owners(), "deadlock", forks.deadlock());
  }

  @ExceptionHandler(IllegalArgumentException.class)
  @ResponseStatus(org.springframework.http.HttpStatus.BAD_REQUEST)
  public Map<String, String> invalid(Exception e) {
    return Map.of("error", e.getMessage());
  }
}
