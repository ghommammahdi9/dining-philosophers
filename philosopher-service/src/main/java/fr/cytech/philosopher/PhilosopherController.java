package fr.cytech.philosopher;

import java.util.*;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class PhilosopherController {
  private final Philosopher p;

  public PhilosopherController(Philosopher p) {
    this.p = p;
  }

  @GetMapping("/state")
  public Map<String, Object> state() {
    return p.snapshot();
  }

  @PostMapping("/start")
  public ResponseEntity<?> start(@RequestParam(required = false) String mode) {
    return p.start(mode)
        ? ResponseEntity.accepted().build()
        : ResponseEntity.status(409).body(Map.of("error", "Déjà actif"));
  }

  @PostMapping("/stop")
  public void stop() {
    p.stop();
  }

  @PostMapping("/protocol/request")
  public Admission.Reply request(@RequestBody Admission.Request r) {
    return p.protocol.admission.request(r);
  }

  @PostMapping("/protocol/release")
  public void release(@RequestBody Admission.Request r) {
    p.protocol.admission.release(r);
  }

  @GetMapping("/tokens")
  public Map<String, Object> tokens() {
    return p.protocol.tokens.snapshot();
  }

  @PostMapping("/tokens/move")
  public void move(@RequestBody TokenProtocol.Move m) {
    p.protocol.move(m);
  }

  @PostMapping("/tokens/receive")
  public TokenProtocol.Ack receive(@RequestBody TokenProtocol.Delivery d) {
    return p.protocol.receive(d);
  }

  @ExceptionHandler(IllegalArgumentException.class)
  @ResponseStatus(HttpStatus.BAD_REQUEST)
  public Map<String, String> bad(Exception e) {
    return Map.of("error", e.getMessage());
  }

  @ExceptionHandler(IllegalStateException.class)
  @ResponseStatus(HttpStatus.CONFLICT)
  public Map<String, String> conflict(Exception e) {
    return Map.of("error", e.getMessage());
  }
}
