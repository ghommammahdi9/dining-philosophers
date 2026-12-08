package fr.cytech.philosopher;

import java.util.*;

/** La suppression locale précède l'envoi. Outbox conservée tant que l'ACK est incertain. */
public final class TokenStore {
  public record Transfer(
      String epoch, int token, long version, int from, int to, String transferId) {}

  private final String epoch;
  private final int id, n;
  private final Map<Integer, Long> owned = new TreeMap<>(), versions = new HashMap<>();
  private final Map<String, Transfer> outbox = new LinkedHashMap<>();

  public TokenStore(int id, int n, String epoch) {
    this.id = id;
    this.n = n;
    this.epoch = epoch;
    owned.put(id, 0L);
    versions.put(id, 0L);
  }

  public synchronized Transfer prepare(int token, int target) {
    if (token < 0 || token >= n || target < 0 || target >= n || target == id)
      throw new IllegalArgumentException("Transfert invalide");
    Long v = owned.remove(token);
    if (v == null)
      return outbox.values().stream()
          .filter(t -> t.token() == token && t.to() == target)
          .findFirst()
          .orElseThrow(() -> new IllegalStateException("Jeton absent"));
    long next = Math.incrementExact(v);
    versions.put(token, next);
    String key = epoch + ":" + token + ":" + next + ":" + id + ":" + target;
    var t = new Transfer(epoch, token, next, id, target, key);
    outbox.put(key, t);
    return t;
  }

  public synchronized void receive(Transfer t) {
    if (t == null
        || !epoch.equals(t.epoch())
        || t.to() != id
        || t.from() < 0
        || t.from() >= n
        || t.from() == id
        || t.token() < 0
        || t.token() >= n
        || t.version() < 1
        || !Objects.equals(
            t.transferId(),
            epoch + ":" + t.token() + ":" + t.version() + ":" + t.from() + ":" + id))
      throw new IllegalArgumentException("Transfert étranger ou invalide");
    if (t.version() <= versions.getOrDefault(t.token(), -1L)) return;
    if (owned.containsKey(t.token())) throw new IllegalStateException("Jeton déjà possédé");
    versions.put(t.token(), t.version());
    owned.put(t.token(), t.version());
  }

  public synchronized void acknowledged(Transfer t) {
    outbox.remove(t.transferId(), t);
  }

  public synchronized Map<Integer, Long> owned() {
    return Map.copyOf(owned);
  }

  public synchronized List<Transfer> pending() {
    return List.copyOf(outbox.values());
  }

  public synchronized Map<String, Object> snapshot() {
    return Map.of("owner", id, "owned", owned(), "outgoing", pending());
  }
}
