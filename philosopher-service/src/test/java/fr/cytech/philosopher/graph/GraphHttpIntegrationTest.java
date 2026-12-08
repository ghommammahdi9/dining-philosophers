package fr.cytech.philosopher.graph;

import static org.junit.jupiter.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.kafka.KafkaAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;

@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    classes = GraphHttpIntegrationTest.TestApp.class,
    properties = {"spring.main.banner-mode=off", "logging.level.root=WARN"})
class GraphHttpIntegrationTest {
  @Configuration(proxyBeanMethods = false)
  @EnableAutoConfiguration(exclude = KafkaAutoConfiguration.class)
  @Import({GraphController.class, GraphMaster.class, GraphWorker.class, HttpWorkerTransport.class})
  static class TestApp {}

  private static ConfigurableApplicationContext worker1, worker2;
  private static List<String> workers;
  @LocalServerPort int port;
  @Autowired TestRestTemplate http;

  @BeforeAll
  static void startWorkers() {
    worker1 = start();
    worker2 = start();
    workers = List.of(url(worker1), url(worker2));
  }

  private static ConfigurableApplicationContext start() {
    return new SpringApplicationBuilder(TestApp.class)
        .properties("spring.main.banner-mode=off", "logging.level.root=WARN")
        .run("--server.port=0");
  }

  private static String url(ConfigurableApplicationContext context) {
    return "http://localhost:"
        + ((ServletWebServerApplicationContext) context).getWebServer().getPort();
  }

  @AfterAll
  static void stopWorkers() {
    if (worker1 != null) worker1.close();
    if (worker2 != null) worker2.close();
  }

  @Test
  void threeSpringBootInstancesExchangeTasksAndMatchSequentialReference() {
    Graph graph =
        new Graph(
            List.of(0, 1, 2, 3),
            List.of(
                new Graph.Edge(0, 1),
                new Graph.Edge(1, 2),
                new Graph.Edge(2, 0),
                new Graph.Edge(1, 1)),
            true);
    var response =
        http.postForEntity(
            "/api/graph/degrees",
            new GraphController.DegreesRequest(graph, workers),
            GraphMaster.DegreesResponse.class);
    assertEquals(HttpStatus.OK, response.getStatusCode());
    assertEquals(GraphAlgorithms.degrees(graph), response.getBody().degrees());
    assertEquals(2, response.getBody().tasks());
    var bfs =
        http.postForEntity(
            "/api/graph/reachable",
            new GraphController.ReachabilityRequest(graph, workers, 0, 2),
            GraphMaster.ReachabilityResponse.class);
    assertEquals(HttpStatus.OK, bfs.getStatusCode());
    assertTrue(bfs.getBody().reachable());
    assertTrue(bfs.getBody().referenceMatches());
    var absent =
        http.postForEntity(
            "/api/graph/reachable",
            new GraphController.ReachabilityRequest(graph, workers, 0, 3),
            GraphMaster.ReachabilityResponse.class);
    assertFalse(absent.getBody().reachable());
  }

  @Test
  void delayedHttpResultIsIgnoredAndTaskRetriesOnLiveWorker() throws Exception {
    HttpServer slow = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
    ExecutorService handler = Executors.newSingleThreadExecutor();
    slow.setExecutor(handler);
    slow.createContext(
        "/internal/graph/task",
        exchange -> {
          try {
            var mapper = new ObjectMapper();
            GraphTask task = mapper.readValue(exchange.getRequestBody(), GraphTask.class);
            Thread.sleep(2400);
            byte[] body = mapper.writeValueAsBytes(new GraphWorker().execute(task));
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
          } catch (InterruptedException error) {
            Thread.currentThread().interrupt();
          } catch (java.io.IOException ignored) {
            /* Le client a expiré ; aucun callback n'agrège cette réponse. */
          } finally {
            exchange.close();
          }
        });
    slow.start();
    try {
      Graph graph = new Graph(List.of(0, 1), List.of(new Graph.Edge(0, 1)), false);
      var response =
          http.postForEntity(
              "/api/graph/degrees",
              new GraphController.DegreesRequest(
                  graph,
                  List.of("http://127.0.0.1:" + slow.getAddress().getPort(), workers.get(0))),
              GraphMaster.DegreesResponse.class);
      assertEquals(HttpStatus.OK, response.getStatusCode());
      assertEquals(GraphAlgorithms.degrees(graph), response.getBody().degrees());
      assertEquals(3, response.getBody().attempts());
    } finally {
      slow.stop(0);
      handler.shutdownNow();
    }
  }

  @Test
  void invalidGraphAndMissingSourceAreBadRequests() {
    Map<String, Object> invalid =
        Map.of(
            "graph",
            Map.of(
                "vertices",
                List.of(0),
                "edges",
                List.of(Map.of("from", 0, "to", 1)),
                "directed",
                true),
            "workers",
            workers);
    assertEquals(
        HttpStatus.BAD_REQUEST,
        http.postForEntity("/api/graph/degrees", invalid, String.class).getStatusCode());
    Graph graph = new Graph(List.of(0), List.of(), true);
    assertEquals(
        HttpStatus.BAD_REQUEST,
        http.postForEntity(
                "/api/graph/reachable",
                new GraphController.ReachabilityRequest(graph, workers, null, 0),
                String.class)
            .getStatusCode());
  }
}
