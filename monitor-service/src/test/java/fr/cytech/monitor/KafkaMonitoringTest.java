package fr.cytech.monitor;

import static org.assertj.core.api.Assertions.*;
import static org.awaitility.Awaitility.await;

import com.fasterxml.jackson.databind.ObjectMapper;
import fr.cytech.common.Event;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.StringSerializer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.utility.DockerImageName;

/** Test externe volontairement opt-in : RUN_KAFKA_TESTS=true mvn -pl monitor-service -am test. */
@EnabledIfEnvironmentVariable(named = "RUN_KAFKA_TESTS", matches = "true")
class KafkaMonitoringTest {
  @Test
  void realKafkaDeliversAndJournalDeduplicates() throws Exception {
    try (var kafka = new KafkaContainer(DockerImageName.parse("apache/kafka:3.9.1"))) {
      kafka.start();
      try (var context =
          new SpringApplicationBuilder(MonitorApplication.class)
              .run(
                  "--server.port=0",
                  "--app.kafka-enabled=true",
                  "--app.peers=",
                  "--app.supervisor=",
                  "--spring.kafka.bootstrap-servers=" + kafka.getBootstrapServers(),
                  "--app.consumer-group=monitor-test-" + UUID.randomUUID())) {
        var props = new HashMap<String, Object>();
        props.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, kafka.getBootstrapServers());
        props.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        props.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer.class);
        var factory = new DefaultKafkaProducerFactory<String, String>(props);
        try {
          var producer = new KafkaTemplate<String, String>(factory);
          var event =
              new Event(UUID.randomUUID().toString(), 1, "DONE", 9, System.currentTimeMillis());
          String payload = context.getBean(ObjectMapper.class).writeValueAsString(event);
          producer.send("philosopher-events", "1", payload).get(20, TimeUnit.SECONDS);
          producer.send("philosopher-events", "1", payload).get(20, TimeUnit.SECONDS);
          var journal = context.getBean(EventJournal.class);
          await()
              .atMost(Duration.ofSeconds(30))
              .untilAsserted(
                  () -> {
                    assertThat(journal.events()).containsExactly(event);
                    assertThat(journal.duplicates()).isEqualTo(1);
                  });
        } finally {
          factory.destroy();
        }
      }
    }
  }
}
