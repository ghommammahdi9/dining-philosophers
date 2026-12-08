package fr.cytech.philosopher;

import fr.cytech.common.LamportClock;
import java.util.*;

/** Ricart–Agrawala avec réponses différées obtenues par retransmission HTTP. */
public final class Admission {
  public record Request(String epoch, int id, long sequence, long timestamp)
      implements Comparable<Request> {
    public int compareTo(Request r) {
      int c = Long.compare(timestamp, r.timestamp);
      return c != 0 ? c : Integer.compare(id, r.id);
    }
  }

  public record Reply(boolean granted, long clock) {}

  private final int id, n;
  private final String epoch;
  private final LamportClock clock;
  private long sequence;
  private Request own;
  private boolean entered;
  private final Map<Integer, Long> completed = new HashMap<>();
  private final Map<Integer, Request> requests = new HashMap<>();
  private final Set<Request> grants = new HashSet<>();

  public Admission(int id, int n, String epoch, LamportClock clock) {
    this.id = id;
    this.n = n;
    this.epoch = epoch;
    this.clock = clock;
  }

  public synchronized Request begin() {
    if (own != null) throw new IllegalStateException("Demande active");
    own = new Request(epoch, id, ++sequence, clock.tick());
    return own;
  }

  private void valid(Request r) {
    if (r == null
        || !epoch.equals(r.epoch())
        || r.id() < 0
        || r.id() >= n
        || r.sequence() < 1
        || r.timestamp() < 1)
      throw new IllegalArgumentException("Demande invalide ou epoch différente");
  }

  public synchronized Reply request(Request r) {
    valid(r);
    clock.receive(r.timestamp());
    if (r.sequence() <= completed.getOrDefault(r.id(), 0L)) return new Reply(false, clock.tick());
    Request previous = requests.get(r.id());
    if (previous != null && (!previous.equals(r)))
      throw new IllegalArgumentException("Une demande à la fois par pair");
    requests.put(r.id(), r);
    boolean grant = grants.contains(r) || (!entered && (own == null || r.compareTo(own) < 0));
    if (grant) grants.add(r);
    return new Reply(grant, clock.tick());
  }

  public synchronized boolean hasGranted(Request r) {
    return grants.contains(r);
  }

  public synchronized void enter(Request r) {
    if (!Objects.equals(own, r)) throw new IllegalStateException();
    entered = true;
  }

  public synchronized void finish() {
    own = null;
    entered = false;
    clock.tick();
  }

  public synchronized void release(Request r) {
    valid(r);
    clock.receive(r.timestamp());
    completed.merge(r.id(), r.sequence(), Math::max);
    requests.computeIfPresent(r.id(), (k, v) -> v.sequence() <= r.sequence() ? null : v);
    grants.removeIf(v -> v.id() == r.id() && v.sequence() <= r.sequence());
  }

  public synchronized Map<String, Object> snapshot() {
    var s = new LinkedHashMap<String, Object>();
    s.put("own", own);
    s.put("entered", entered);
    s.put("requests", new ArrayList<>(requests.values()));
    s.put("completed", Map.copyOf(completed));
    return s;
  }
}
