package fr.cytech.supervisor;

import static org.junit.jupiter.api.Assertions.*;

import java.util.concurrent.*;
import org.junit.jupiter.api.Test;

class ForksTest {
  @Test
  void naiveCircularWaitReproducible() {
    var f = new Forks(3);
    for (int i = 0; i < 3; i++) assertTrue(f.one(i, i));
    for (int i = 0; i < 3; i++) assertFalse(f.one(i, (i + 1) % 3));
    assertTrue(f.deadlock());
  }

  @Test
  void protectedPairNeverSharesAFork() throws Exception {
    var f = new Forks(3);
    var pool = Executors.newFixedThreadPool(12);
    var active = new java.util.concurrent.atomic.AtomicInteger();
    try {
      var tasks = new java.util.ArrayList<Callable<Void>>();
      for (int i = 0; i < 300; i++) {
        int id = i % 3;
        tasks.add(
            () -> {
              if (f.pairLocked(id)) {
                assertEquals(1, active.incrementAndGet());
                Thread.yield();
                active.decrementAndGet();
                f.release(id);
              }
              return null;
            });
      }
      for (var r : pool.invokeAll(tasks)) r.get();
      assertEquals(java.util.List.of(-1, -1, -1), f.owners());
    } finally {
      pool.shutdownNow();
    }
  }

  @Test
  void unsafePairDemonstratesCheckThenAct() throws Exception {
    var f = new Forks(3);
    var barrier = new CyclicBarrier(2);
    var pool = Executors.newFixedThreadPool(2);
    try {
      var a =
          pool.submit(
              () ->
                  f.pairUnsafe(
                      0,
                      () -> {
                        try {
                          barrier.await(2, TimeUnit.SECONDS);
                        } catch (Exception e) {
                          throw new RuntimeException(e);
                        }
                      }));
      var b =
          pool.submit(
              () ->
                  f.pairUnsafe(
                      1,
                      () -> {
                        try {
                          barrier.await(2, TimeUnit.SECONDS);
                        } catch (Exception e) {
                          throw new RuntimeException(e);
                        }
                      }));
      assertTrue(a.get());
      assertTrue(b.get());
    } finally {
      pool.shutdownNow();
    }
  }
}
