package fr.cytech.philosopher;

import fr.cytech.common.*;
import jakarta.annotation.PreDestroy;
import java.util.*;
import java.util.concurrent.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class Philosopher {
  private final int id;
  private final List<String> peers;
  private final String supervisor, zk, epoch;
  private final long thinkMin, thinkMax, eatMin, eatMax;
  private final LamportClock clock = new LamportClock();
  public final TokenProtocol protocol;
  private final PeerHttp http;
  private final EventPublisher events;
  private final ExecutorService executor = Executors.newSingleThreadExecutor();

  private volatile Thread worker;
  private volatile boolean stopRequested;
  private boolean active;
  private String mode, state = "THINKING", error = "";
  private long meals, waitMillis, eventSequence;
  private volatile ZooKeeperDining zoo;

  public Philosopher(
      PeerHttp http,
      EventPublisher events,
      @Value("${app.id}") int id,
      @Value("${app.peers}") String peers,
      @Value("${app.epoch}") String epoch,
      @Value("${app.mode}") String mode,
      @Value("${app.supervisor}") String supervisor,
      @Value("${app.zk}") String zk,
      @Value("${app.think-min}") long thinkMin,
      @Value("${app.think-max}") long thinkMax,
      @Value("${app.eat-min}") long eatMin,
      @Value("${app.eat-max}") long eatMax,
      @Value("${app.guard-dir:${java.io.tmpdir}/dining-token-guards}") String guardDir) {
    this.id = id;
    this.peers = Arrays.stream(peers.split(",")).map(String::trim).toList();
    if (id < 0
        || id >= this.peers.size()
        || this.peers.size() < 2
        || new HashSet<>(this.peers).size() != this.peers.size()
        || !epoch.matches("[A-Za-z0-9-]+")
        || thinkMin < 0
        || thinkMax < thinkMin
        || eatMin < 0
        || eatMax < eatMin) throw new IllegalArgumentException("Configuration invalide");
    this.http = http;
    this.events = events;
    this.epoch = epoch;
    this.mode = mode;
    this.supervisor = supervisor;
    this.zk = zk;
    this.thinkMin = thinkMin;
    this.thinkMax = thinkMax;
    this.eatMin = eatMin;
    this.eatMax = eatMax;
    if (mode.equals("token")) TokenBootGuard.claim(java.nio.file.Path.of(guardDir), epoch, id);
    protocol = new TokenProtocol(id, this.peers, epoch, clock, http);
  }

  public synchronized boolean start(String requested) {
    if (active) return false;
    String selected = requested == null ? mode : requested;
    if (!List.of("spoiled", "naive", "unsafe", "locked", "token", "zookeeper").contains(selected))
      throw new IllegalArgumentException("Algorithme inconnu");
    if (!mode.equals(selected))
      throw new IllegalStateException("Changement d’algorithme : redémarrer toute la cohorte");
    mode = selected;
    active = true;
    stopRequested = false;
    error = "";
    executor.submit(this::loop);
    return true;
  }

  public synchronized void stop() {
    stopRequested = true;
    if (worker != null) worker.interrupt();
  }

  private void transition(String next) {
    Event e;
    synchronized (this) {
      state = next;
      e =
          new Event(
              epoch + ":" + id + ":" + (++eventSequence),
              id,
              next,
              clock.tick(),
              System.currentTimeMillis());
    }
    events.publish(e);
  }

  private void sleep(long min, long max) throws InterruptedException {
    Thread.sleep(min == max ? min : ThreadLocalRandom.current().nextLong(min, max + 1));
  }

  private void meal() throws Exception {
    if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
    transition("EATING");
    sleep(eatMin, eatMax);
    synchronized (this) {
      meals++;
    }
    transition("DONE");
  }

  private boolean granted(String path, Object body) {
    Map<?, ?> reply = http.post(supervisor + path, body, Map.class);
    return Boolean.TRUE.equals(reply.get("granted"));
  }

  private void centralized(long startedAt) throws Exception {
    try {
      if (mode.equals("naive")) {
        for (int fork : new int[] {id, (id + 1) % peers.size()}) {
          boolean acquired = false;
          while (!acquired) {
            Map<?, ?> availability = http.get(supervisor + "/api/forks/" + fork, Map.class);
            if (Boolean.TRUE.equals(availability.get("available")))
              acquired = granted("/api/forks/one", Map.of("id", id, "fork", fork));
            if (!acquired) Thread.sleep(25);
          }
        }
      } else
        while (!granted("/api/forks/pair?mode=" + mode, Map.of("id", id, "fork", 0)))
          Thread.sleep(25);
      addWait(startedAt);
      meal();
    } finally {
      http.post(supervisor + "/api/forks/release", Map.of("id", id, "fork", 0), Void.class);
    }
  }

  private void loop() {
    worker = Thread.currentThread();
    try {
      while (!stopRequested && !Thread.currentThread().isInterrupted()) {
        transition("THINKING");
        sleep(thinkMin, thinkMax);
        transition("HUNGRY");
        long start = System.nanoTime();
        switch (mode) {
          case "token" -> {
            var r = protocol.acquire();
            try {
              addWait(start);
              meal();
            } finally {
              protocol.release(r);
            }
          }
          case "zookeeper" -> {
            if (zoo == null) zoo = new ZooKeeperDining(zk, epoch);
            zoo.eat(
                () -> {
                  addWait(start);
                  meal();
                });
          }
          case "spoiled" -> {
            addWait(start);
            meal();
          }
          default -> centralized(start);
        }
      }
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    } catch (Exception e) {
      synchronized (this) {
        error = e.getClass().getSimpleName() + ": " + e.getMessage();
      }
      transition("ERROR");
    } finally {
      synchronized (this) {
        worker = null;
        active = false;
        if (error.isEmpty()) state = "THINKING";
      }
    }
  }

  private synchronized void addWait(long start) {
    waitMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
  }

  public synchronized Map<String, Object> snapshot() {
    var s = new LinkedHashMap<String, Object>();
    s.put("id", id);
    s.put("epoch", epoch);
    s.put("mode", mode);
    s.put("state", state);
    s.put("active", active);
    s.put("clock", clock.value());
    s.put("meals", meals);
    s.put("waitMillis", waitMillis);
    s.put("error", error);
    s.put("monitorFailures", events.failures());
    s.put("httpRequests", http.requests());
    s.put("admission", protocol.admission.snapshot());
    return s;
  }

  @PreDestroy
  public void close() {
    stop();
    executor.shutdownNow();
    try {
      executor.awaitTermination(6, TimeUnit.SECONDS);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
    if (zoo != null) zoo.close();
  }
}
