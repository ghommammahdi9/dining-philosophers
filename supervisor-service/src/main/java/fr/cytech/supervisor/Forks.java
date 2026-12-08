package fr.cytech.supervisor;

import java.util.*;

/** Trois expériences : attribution individuelle, paire incorrecte, paire atomique. */
public class Forks {
  private final int[] owner;
  private final boolean[] waiting;

  public Forks(int n) {
    if (n < 2) throw new IllegalArgumentException();
    owner = new int[n];
    Arrays.fill(owner, -1);
    waiting = new boolean[n];
  }

  private void check(int id) {
    if (id < 0 || id >= owner.length) throw new IllegalArgumentException("Identifiant invalide");
  }

  public synchronized boolean available(int fork) {
    check(fork);
    return owner[fork] == -1;
  }

  public synchronized boolean one(int id, int fork) {
    check(id);
    check(fork);
    if (owner[fork] == id) return true;
    if (owner[fork] != -1) {
      waiting[id] = true;
      return false;
    }
    owner[fork] = id;
    waiting[id] = false;
    return true;
  }

  /** Volontairement incorrect : test et écritures ne sont pas dans une section atomique. */
  public boolean pairUnsafe(int id, Runnable afterCheck) {
    check(id);
    int right = (id + 1) % owner.length;
    if (owner[id] != -1 || owner[right] != -1) return false;
    afterCheck.run();
    owner[id] = id;
    owner[right] = id;
    return true;
  }

  /** Le moniteur Java couvre à la fois la vérification ET la réservation. */
  public synchronized boolean pairLocked(int id) {
    check(id);
    int right = (id + 1) % owner.length;
    if (owner[id] != -1 || owner[right] != -1) return false;
    owner[id] = id;
    owner[right] = id;
    return true;
  }

  public synchronized void release(int id) {
    check(id);
    for (int i = 0; i < owner.length; i++) if (owner[i] == id) owner[i] = -1;
    waiting[id] = false;
  }

  public synchronized List<Integer> owners() {
    return Arrays.stream(owner).boxed().toList();
  }

  /** Détecte le scénario circulaire canonique : chacun tient sa gauche et attend sa droite. */
  public synchronized boolean deadlock() {
    for (int i = 0; i < owner.length; i++) if (owner[i] != i || !waiting[i]) return false;
    return true;
  }
}
