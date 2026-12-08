package fr.cytech.philosopher;

import fr.cytech.common.LamportClock;
import java.util.*;

/** Réseau HTTP hors des moniteurs Java ; retries conservent demande et transfert. */
public final class TokenProtocol {
  public record Move(int token, Admission.Request request) {}

  public record Delivery(TokenStore.Transfer transfer, long clock) {}

  public record Ack(long clock) {}

  private final int id;
  private final List<String> peers;
  private final PeerHttp http;
  private final LamportClock clock;
  private final long timeoutNanos;
  public final Admission admission;
  public final TokenStore tokens;

  public TokenProtocol(
      int id, List<String> peers, String epoch, LamportClock clock, PeerHttp http) {
    this(id, peers, epoch, clock, http, java.time.Duration.ofSeconds(30));
  }

  TokenProtocol(
      int id,
      List<String> peers,
      String epoch,
      LamportClock clock,
      PeerHttp http,
      java.time.Duration timeout) {
    this.timeoutNanos = timeout.toNanos();
    this.id = id;
    this.peers = peers;
    this.http = http;
    this.clock = clock;
    this.admission = new Admission(id, peers.size(), epoch, clock);
    this.tokens = new TokenStore(id, peers.size(), epoch);
  }

  public void move(Move m) {
    flush();
    clock.receive(m.request().timestamp());
    TokenStore.Transfer t;
    synchronized (admission) {
      if (!admission.hasGranted(m.request()))
        throw new IllegalStateException("Admission non accordée");
      t = tokens.prepare(m.token(), m.request().id());
    }
    deliver(t);
  }

  private void deliver(TokenStore.Transfer t) {
    var ack =
        http.post(
            peers.get(t.to()) + "/api/tokens/receive", new Delivery(t, clock.tick()), Ack.class);
    clock.receive(ack.clock());
    tokens.acknowledged(t);
  }

  public Ack receive(Delivery d) {
    clock.receive(d.clock());
    tokens.receive(d.transfer());
    return new Ack(clock.tick());
  }

  public void flush() {
    for (var t : tokens.pending())
      try {
        deliver(t);
      } catch (RuntimeException ignored) {
        /* reste dans l'outbox */
      }
  }

  public Admission.Request acquire() throws InterruptedException {
    var request = admission.begin();
    var grants = new HashSet<Integer>();
    grants.add(id);
    long deadline = System.nanoTime() + timeoutNanos;
    try {
      while (grants.size() < peers.size()) {
        interrupted();
        for (int i = 0; i < peers.size(); i++)
          if (!grants.contains(i)) {
            try {
              var reply =
                  http.post(peers.get(i) + "/api/protocol/request", request, Admission.Reply.class);
              clock.receive(reply.clock());
              if (reply.granted()) grants.add(i);
            } catch (RuntimeException ignored) {
            }
          }
        flush();
        if (System.nanoTime() > deadline)
          throw new IllegalStateException("Admission timeout : cohorte indisponible");
        Thread.sleep(25);
      }
      admission.enter(request);
      // Règle automatique : les deux plus petits identifiants ; aucun voisinage.
      while (!tokens.owned().keySet().containsAll(List.of(0, 1))) {
        interrupted();
        for (int token = 0; token < 2; token++)
          if (!tokens.owned().containsKey(token))
            for (int peer = 0; peer < peers.size(); peer++)
              if (peer != id)
                try {
                  http.post(
                      peers.get(peer) + "/api/tokens/move", new Move(token, request), Void.class);
                } catch (RuntimeException ignored) {
                }
        flush();
        if (System.nanoTime() > deadline)
          throw new IllegalStateException("Jeton incertain : aucune recréation");
        Thread.sleep(25);
      }
      return request;
    } catch (RuntimeException | InterruptedException e) {
      release(request);
      throw e;
    }
  }

  public void release(Admission.Request request) {
    admission.finish();
    for (int i = 0; i < peers.size(); i++)
      if (i != id) {
        boolean done = false;
        for (int retry = 0; retry < 3 && !done; retry++)
          try {
            http.post(peers.get(i) + "/api/protocol/release", request, Void.class);
            done = true;
          } catch (RuntimeException ignored) {
          }
        if (!done) throw new IllegalStateException("Libération non confirmée : arrêter la cohorte");
      }
    flush();
  }

  private void interrupted() throws InterruptedException {
    if (Thread.currentThread().isInterrupted()) throw new InterruptedException();
  }
}
