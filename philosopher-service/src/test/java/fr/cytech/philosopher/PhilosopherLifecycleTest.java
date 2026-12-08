package fr.cytech.philosopher;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class PhilosopherLifecycleTest {
  @Test
  void immediateStopAlwaysClearsActive() {
    var p =
        new Philosopher(
            mock(PeerHttp.class),
            mock(EventPublisher.class),
            0,
            "http://a,http://b",
            "life",
            "spoiled",
            "http://s",
            "localhost:2181",
            100,
            100,
            100,
            100,
            "unused");
    try {
      for (int i = 0; i < 100; i++) {
        assertTrue(p.start(null));
        p.stop();
        await().atMost(Duration.ofSeconds(2)).until(() -> !((Boolean) p.snapshot().get("active")));
      }
    } finally {
      p.close();
    }
  }

  @Test
  void changingAlgorithmRequiresFreshCohort() {
    var p =
        new Philosopher(
            mock(PeerHttp.class),
            mock(EventPublisher.class),
            0,
            "http://a,http://b",
            "life",
            "spoiled",
            "http://s",
            "localhost:2181",
            0,
            0,
            0,
            0,
            "unused");
    try {
      assertThrows(IllegalStateException.class, () -> p.start("token"));
    } finally {
      p.close();
    }
  }

  @Test
  void centralModeReportsMeasuredWaitingTime() {
    var http = mock(PeerHttp.class);
    org.mockito.Mockito.when(
            http.post(
                org.mockito.ArgumentMatchers.contains("/pair"),
                org.mockito.ArgumentMatchers.any(),
                org.mockito.ArgumentMatchers.eq(java.util.Map.class)))
        .thenAnswer(
            call -> {
              Thread.sleep(40);
              return java.util.Map.of("granted", true);
            });
    var p =
        new Philosopher(
            http,
            mock(EventPublisher.class),
            0,
            "http://a,http://b",
            "life",
            "locked",
            "http://s",
            "localhost:2181",
            0,
            0,
            1000,
            1000,
            "unused");
    try {
      p.start(null);
      await().atMost(Duration.ofSeconds(2)).until(() -> p.snapshot().get("state").equals("EATING"));
      assertTrue(
          ((Number) p.snapshot().get("waitMillis")).longValue() >= 35, p.snapshot().toString());
    } finally {
      p.close();
    }
  }
}
