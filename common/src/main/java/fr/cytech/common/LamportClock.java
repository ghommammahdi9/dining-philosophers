package fr.cytech.common;

/** Horloge de Lamport atomique pour tous les threads d'un même processus. */
public final class LamportClock {
  private long value;

  public synchronized long tick() {
    return value = Math.incrementExact(value);
  }

  public synchronized long receive(long remote) {
    if (remote < 0) throw new IllegalArgumentException("Horloge négative");
    return value = Math.incrementExact(Math.max(value, remote));
  }

  public synchronized long value() {
    return value;
  }
}
