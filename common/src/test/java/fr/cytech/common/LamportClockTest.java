package fr.cytech.common;

import static org.junit.jupiter.api.Assertions.*;

import java.util.concurrent.*;
import org.junit.jupiter.api.Test;

class LamportClockTest {
  @Test
  void recevoirAvanceEtEmissionIncremente() {
    var c = new LamportClock();
    assertEquals(1, c.tick());
    assertEquals(11, c.receive(10));
    assertEquals(12, c.receive(2));
    assertEquals(12, c.value());
    assertThrows(IllegalArgumentException.class, () -> c.receive(-1));
  }

  @Test
  void threadsNePerdentPasIncrements() throws Exception {
    var c = new LamportClock();
    var pool = Executors.newFixedThreadPool(8);
    try {
      var tasks = new java.util.ArrayList<Callable<Void>>();
      for (int i = 0; i < 1000; i++)
        tasks.add(
            () -> {
              c.tick();
              return null;
            });
      for (var f : pool.invokeAll(tasks)) f.get();
      assertEquals(1000, c.value());
    } finally {
      pool.shutdownNow();
    }
  }
}
