package fr.cytech.philosopher.graph;

import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/** Délais bornés : une absence de réponse permet une nouvelle tentative ailleurs. */
@Component
public class HttpWorkerTransport implements WorkerTransport {
  private final RestClient http;

  public HttpWorkerTransport() {
    var client = HttpClient.newBuilder().connectTimeout(Duration.ofMillis(1200)).build();
    var requests = new JdkClientHttpRequestFactory(client);
    requests.setReadTimeout(Duration.ofMillis(1800));
    http = RestClient.builder().requestFactory(requests).build();
  }

  @Override
  public GraphResult execute(String workerUrl, GraphTask task) {
    return http.post()
        .uri(workerUrl + "/internal/graph/task")
        .body(task)
        .retrieve()
        .body(GraphResult.class);
  }
}
