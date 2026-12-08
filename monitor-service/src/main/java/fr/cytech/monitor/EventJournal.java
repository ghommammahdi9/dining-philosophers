package fr.cytech.monitor;

import fr.cytech.common.Event;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/** Historique en mémoire borné : déduplication pendant la fenêtre de rétention seulement. */
@Component
public class EventJournal {
  private final int limit;
  private final LinkedHashMap<String, Event> events = new LinkedHashMap<>();
  private long duplicates;
  private long evictions;

  public EventJournal(@Value("${app.history-limit:10000}") int limit) {
    if (limit < 1) throw new IllegalArgumentException("history-limit doit être positif");
    this.limit = limit;
  }

  public synchronized boolean append(Event event) {
    if (event == null
        || event.eventId() == null
        || event.eventId().isBlank()
        || event.philosopherId() < 0
        || event.clock() < 0
        || event.state() == null
        || !Set.of("HUNGRY", "EATING", "DONE", "THINKING", "ERROR").contains(event.state()))
      throw new IllegalArgumentException("Événement invalide");
    if (events.containsKey(event.eventId())) {
      duplicates++;
      return false;
    }
    events.put(event.eventId(), event);
    if (events.size() > limit) {
      events.remove(events.keySet().iterator().next());
      evictions++;
    }
    return true;
  }

  /** Ce tri est une convention d'affichage ; il ne démontre pas une causalité entre processus. */
  public synchronized List<Event> events() {
    return events.values().stream()
        .sorted(
            Comparator.comparingLong(Event::clock)
                .thenComparingInt(Event::philosopherId)
                .thenComparing(Event::eventId))
        .toList();
  }

  public synchronized long duplicates() {
    return duplicates;
  }

  public synchronized long evictions() {
    return evictions;
  }
}
