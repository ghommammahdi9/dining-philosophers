package fr.cytech.philosopher;

import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
public class PeerHttp {
  private final RestClient client;
  private final java.util.concurrent.atomic.AtomicLong requests =
      new java.util.concurrent.atomic.AtomicLong();

  public long requests() {
    return requests.get();
  }

  public PeerHttp() {
    var f =
        new JdkClientHttpRequestFactory(
            HttpClient.newBuilder().connectTimeout(Duration.ofMillis(700)).build());
    f.setReadTimeout(Duration.ofMillis(1500));
    client = RestClient.builder().requestFactory(f).build();
  }

  public <T> T post(String url, Object body, Class<T> type) {
    requests.incrementAndGet();
    return client.post().uri(url).body(body).retrieve().body(type);
  }

  public <T> T get(String url, Class<T> type) {
    requests.incrementAndGet();
    return client.get().uri(url).retrieve().body(type);
  }
}
