package fr.cytech.philosopher;

import static org.junit.jupiter.api.Assertions.*;

import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.apache.curator.test.TestingServer;
import org.junit.jupiter.api.Test;

class ZooKeeperDiningTest {
  @Test
  void separateClientsNeverEatTogether() throws Exception {
    try (var server = new TestingServer();
        var a = new ZooKeeperDining(server.getConnectString(), "test");
        var b = new ZooKeeperDining(server.getConnectString(), "test")) {
      var active = new AtomicInteger();
      var pool = Executors.newFixedThreadPool(2);
      try {
        var tasks = new java.util.ArrayList<Callable<Void>>();
        for (int i = 0; i < 8; i++) {
          var z = i % 2 == 0 ? a : b;
          tasks.add(
              () -> {
                z.eat(
                    () -> {
                      assertEquals(1, active.incrementAndGet());
                      Thread.sleep(10);
                      active.decrementAndGet();
                    });
                return null;
              });
        }
        for (var f : pool.invokeAll(tasks)) f.get(10, TimeUnit.SECONDS);
      } finally {
        pool.shutdownNow();
      }
    }
  }

  @Test
  void connectionLossInterruptsSimulation() throws Exception {
    try (var server = new TestingServer();
        var z = new ZooKeeperDining(server.getConnectString(), "loss")) {
      var entered = new CountDownLatch(1);
      var aborted = new CountDownLatch(1);
      var pool = Executors.newSingleThreadExecutor();
      try {
        pool.submit(
            () -> {
              try {
                z.eat(
                    () -> {
                      entered.countDown();
                      Thread.sleep(30000);
                    });
              } catch (Exception expected) {
                aborted.countDown();
              }
            });
        assertTrue(entered.await(8, TimeUnit.SECONDS));
        server.stop();
        assertTrue(aborted.await(10, TimeUnit.SECONDS));
        assertFalse(z.valid());
      } finally {
        pool.shutdownNow();
      }
    }
  }

  @Test
  void actualSessionExpirationAbortsOldMealAndNewSessionCanLock() throws Exception {
    try (var server = new TestingServer();
        var z = new ZooKeeperDining(server.getConnectString(), "expired")) {
      var entered = new CountDownLatch(1);
      var aborted = new CountDownLatch(1);
      var lost = new CountDownLatch(1);
      var field = ZooKeeperDining.class.getDeclaredField("client");
      field.setAccessible(true);
      var client = (org.apache.curator.framework.CuratorFramework) field.get(z);
      client
          .getConnectionStateListenable()
          .addListener(
              (c, state) -> {
                if (state == org.apache.curator.framework.state.ConnectionState.LOST)
                  lost.countDown();
              });
      var pool = Executors.newSingleThreadExecutor();
      try {
        var task =
            pool.submit(
                () -> {
                  try {
                    z.eat(
                        () -> {
                          entered.countDown();
                          Thread.sleep(30000);
                        });
                  } catch (Exception expected) {
                    aborted.countDown();
                  }
                });
        assertTrue(entered.await(8, TimeUnit.SECONDS));
        org.apache.curator.test.KillSession.kill(client.getZookeeperClient().getZooKeeper());
        assertTrue(lost.await(10, TimeUnit.SECONDS));
        assertTrue(aborted.await(10, TimeUnit.SECONDS));
        task.get(5, TimeUnit.SECONDS);
        assertTrue(client.blockUntilConnected(10, TimeUnit.SECONDS));
        z.eat(() -> {});
      } finally {
        pool.shutdownNow();
      }
    }
  }
}
