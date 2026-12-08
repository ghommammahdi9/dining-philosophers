package fr.cytech.philosopher;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import fr.cytech.common.Event;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;

class HttpCohortTest {
  @org.junit.jupiter.api.io.TempDir java.nio.file.Path guards;

  @Test
  void threeRealSpringServicesTransferTokensAndProgress() throws Exception {
    var contexts = new ArrayList<ConfigurableApplicationContext>();
    var events = new CopyOnWriteArrayList<Event>();
    var active = new AtomicInteger();
    var violations = new AtomicInteger();
    var json = new ObjectMapper();
    var sink = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    sink.createContext(
        "/api/events",
        exchange -> {
          try {
            var e = json.readValue(exchange.getRequestBody(), Event.class);
            events.add(e);
            if (e.state().equals("EATING") && active.incrementAndGet() != 1)
              violations.incrementAndGet();
            if (e.state().equals("DONE")) active.decrementAndGet();
            exchange.sendResponseHeaders(204, -1);
          } finally {
            exchange.close();
          }
        });
    sink.start();
    int[] ports = new int[3];
    for (int i = 0; i < 3; i++)
      try (var s = new ServerSocket(0)) {
        ports[i] = s.getLocalPort();
      }
    String peers =
        String.join(",", Arrays.stream(ports).mapToObj(p -> "http://127.0.0.1:" + p).toList());
    try {
      for (int i = 0; i < 3; i++)
        contexts.add(
            new SpringApplicationBuilder(PhilosopherApplication.class)
                .run(
                    "--server.address=127.0.0.1",
                    "--server.port=" + ports[i],
                    "--app.id=" + i,
                    "--app.peers=" + peers,
                    "--app.mode=token",
                    "--app.guard-dir=" + guards,
                    "--app.epoch=integration-" + ports[0],
                    "--app.monitor=http://127.0.0.1:" + sink.getAddress().getPort(),
                    "--app.kafka-enabled=false",
                    "--app.think-min=5",
                    "--app.think-max=10",
                    "--app.eat-min=10",
                    "--app.eat-max=20",
                    "--spring.main.banner-mode=off",
                    "--logging.level.root=ERROR"));
      var http = new PeerHttp();
      for (int port : ports)
        http.post("http://127.0.0.1:" + port + "/api/start", Map.of(), Void.class);
      long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(18);
      while (System.nanoTime() < until) {
        if (contexts.stream()
            .allMatch(
                c ->
                    ((Number) c.getBean(Philosopher.class).snapshot().get("meals")).longValue()
                        >= 2)) break;
        Thread.sleep(50);
      }
      for (var c : contexts) {
        var s = c.getBean(Philosopher.class).snapshot();
        assertTrue(((Number) s.get("meals")).longValue() >= 2, s.toString());
        assertEquals("", s.get("error"));
      }
      assertEquals(0, violations.get(), events.toString());
      assertTrue(
          events.stream()
                  .filter(e -> e.state().equals("EATING"))
                  .map(Event::philosopherId)
                  .distinct()
                  .count()
              == 3);
    } finally {
      for (var c : contexts) c.getBean(Philosopher.class).stop();
      for (var c : contexts) c.close();
      sink.stop(0);
    }
  }
}
