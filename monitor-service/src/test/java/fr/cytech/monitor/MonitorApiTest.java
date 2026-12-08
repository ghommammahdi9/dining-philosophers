package fr.cytech.monitor;

import static org.assertj.core.api.Assertions.*;

import fr.cytech.common.Event;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;

@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = {"app.kafka-enabled=false", "app.peers=", "app.supervisor="})
class MonitorApiTest {
  @Autowired TestRestTemplate http;

  @Test
  void receiveDuplicateAndListTheEventOnce() {
    Event event = new Event(UUID.randomUUID().toString(), 0, "DONE", 7, 100);
    assertThat(http.postForEntity("/api/events", event, String.class).getStatusCode())
        .isEqualTo(HttpStatus.OK);
    assertThat(http.postForEntity("/api/events", event, String.class).getBody()).contains("false");
    String response = http.getForObject("/api/events", String.class);
    assertThat(response.indexOf(event.eventId())).isEqualTo(response.lastIndexOf(event.eventId()));
    assertThat(response).contains(event.eventId());
  }

  @Test
  void invalidModeIsRejected() {
    assertThat(
            http.postForEntity("/api/cohort/start?mode=invalid", null, String.class)
                .getStatusCode())
        .isEqualTo(HttpStatus.BAD_REQUEST);
  }

  @Test
  void invalidEventReturns400AndDashboardStillAvailable() {
    assertThat(
            http.postForEntity("/api/events", new Event("", 0, "DONE", 1, 1), String.class)
                .getStatusCode())
        .isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(http.getForEntity("/api/dashboard", String.class).getStatusCode())
        .isEqualTo(HttpStatus.OK);
    assertThat(http.getForEntity("/", String.class).getBody()).contains("Philosophes");
  }
}
