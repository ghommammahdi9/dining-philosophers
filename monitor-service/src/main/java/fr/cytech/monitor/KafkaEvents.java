package fr.cytech.monitor;

import com.fasterxml.jackson.databind.ObjectMapper;
import fr.cytech.common.Event;
import org.apache.kafka.clients.admin.NewTopic;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "app.kafka-enabled", havingValue = "true")
public class KafkaEvents {
  private static final Logger LOG = LoggerFactory.getLogger(KafkaEvents.class);
  private final EventJournal journal;
  private final ObjectMapper json;

  public KafkaEvents(EventJournal journal, ObjectMapper json) {
    this.journal = journal;
    this.json = json;
  }

  @Bean
  public NewTopic eventTopic(@Value("${app.event-topic:philosopher-events}") String topic) {
    return TopicBuilder.name(topic).partitions(3).replicas(1).build();
  }

  @KafkaListener(
      topics = "${app.event-topic:philosopher-events}",
      groupId = "${app.consumer-group:monitor}")
  public void receive(String payload) {
    try {
      journal.append(json.readValue(payload, Event.class));
    } catch (Exception error) {
      LOG.warn("Événement Kafka rejeté : {}", error.getMessage());
    }
  }
}
