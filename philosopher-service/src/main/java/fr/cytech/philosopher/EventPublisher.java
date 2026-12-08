package fr.cytech.philosopher;

import com.fasterxml.jackson.databind.ObjectMapper;
import fr.cytech.common.Event;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

@Component
public class EventPublisher {
  private final PeerHttp http;
  private final KafkaTemplate<String, String> kafka;
  private final ObjectMapper json;
  private final boolean enabled;
  private final String monitor;
  private final java.util.concurrent.atomic.AtomicLong failures =
      new java.util.concurrent.atomic.AtomicLong();

  public EventPublisher(
      PeerHttp http,
      KafkaTemplate<String, String> kafka,
      ObjectMapper json,
      @Value("${app.kafka-enabled:false}") boolean enabled,
      @Value("${app.monitor}") String monitor) {
    this.http = http;
    this.kafka = kafka;
    this.json = json;
    this.enabled = enabled;
    this.monitor = monitor;
  }

  public void publish(Event e) {
    try {
      if (enabled)
        kafka
            .send(
                "philosopher-events", String.valueOf(e.philosopherId()), json.writeValueAsString(e))
            .whenComplete(
                (r, x) -> {
                  if (x != null) failures.incrementAndGet();
                });
      else http.post(monitor + "/api/events", e, Void.class);
    } catch (Exception x) {
      failures.incrementAndGet();
    }
  }

  public long failures() {
    return failures.get();
  }
}
