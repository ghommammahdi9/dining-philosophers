package fr.cytech.philosopher;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.apache.curator.framework.*;
import org.apache.curator.framework.recipes.locks.InterProcessMutex;
import org.apache.curator.framework.state.ConnectionState;
import org.apache.curator.retry.ExponentialBackoffRetry;

/** Les locks sont acquis dans l'ordre 0,1 et rendus 1,0. Session perdue => abandon du repas. */
public final class ZooKeeperDining implements AutoCloseable {
  private final CuratorFramework client;
  private final AtomicBoolean valid = new AtomicBoolean();
  private volatile Thread holder;

  public ZooKeeperDining(String connect, String epoch) {
    client =
        CuratorFrameworkFactory.newClient(connect, 6000, 3000, new ExponentialBackoffRetry(100, 3));
    client
        .getConnectionStateListenable()
        .addListener(
            (c, state) -> {
              boolean ok =
                  state == ConnectionState.CONNECTED || state == ConnectionState.RECONNECTED;
              valid.set(ok);
              if (!ok && holder != null) holder.interrupt();
            });
    client.start();
    this.path = "/dining/" + epoch;
  }

  private final String path;

  public synchronized void eat(Interruptible action) throws Exception {
    if (!client.blockUntilConnected(4, TimeUnit.SECONDS))
      throw new IllegalStateException("ZooKeeper indisponible");
    var a = new InterProcessMutex(client, path + "/fork-0");
    var b = new InterProcessMutex(client, path + "/fork-1");
    boolean first = false, second = false;
    holder = Thread.currentThread();
    try {
      first = a.acquire(5, TimeUnit.SECONDS);
      if (!first) throw new IllegalStateException("Attente verrou 0");
      second = b.acquire(5, TimeUnit.SECONDS);
      if (!second || !valid.get()) throw new IllegalStateException("Session non valide");
      action.run();
      if (!valid.get()) throw new IllegalStateException("Session perdue pendant repas");
    } finally {
      try {
        if (second) b.release();
      } finally {
        try {
          if (first) a.release();
        } finally {
          holder = null;
        }
      }
    }
  }

  public boolean valid() {
    return valid.get();
  }

  public interface Interruptible {
    void run() throws Exception;
  }

  @Override
  public void close() {
    client.close();
  }
}
