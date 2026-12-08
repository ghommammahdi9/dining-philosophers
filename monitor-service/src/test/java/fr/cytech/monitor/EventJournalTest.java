package fr.cytech.monitor;

import static org.assertj.core.api.Assertions.*;

import fr.cytech.common.Event;
import org.junit.jupiter.api.Test;

class EventJournalTest {
  @Test
  void duplicateDeliveriesDoNotCreateDuplicateEventsAndLogicalOrderIsDeterministic() {
    EventJournal journal = new EventJournal(10);
    Event first = new Event("b", 1, "HUNGRY", 5, 1000);
    Event second = new Event("a", 0, "EATING", 5, 999);
    assertThat(journal.append(first)).isTrue();
    assertThat(journal.append(first)).isFalse();
    journal.append(second);
    assertThat(journal.events()).containsExactly(second, first);
    assertThat(journal.duplicates()).isEqualTo(1);
  }

  @Test
  void boundedJournalKeepsDeduplicationWithinRetentionWindow() {
    EventJournal journal = new EventJournal(2);
    journal.append(new Event("1", 0, "HUNGRY", 1, 1));
    journal.append(new Event("2", 0, "EATING", 2, 2));
    journal.append(new Event("3", 0, "DONE", 3, 3));
    assertThat(journal.events()).extracting(Event::eventId).containsExactly("2", "3");
    assertThat(journal.evictions()).isEqualTo(1);
  }

  @Test
  void invalidEventsAreRejected() {
    EventJournal journal = new EventJournal(10);
    assertThatThrownBy(() -> journal.append(new Event("", 0, "DONE", 1, 1)))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> journal.append(new Event("null-state", 0, null, 1, 1)))
        .isInstanceOf(IllegalArgumentException.class);
    assertThatThrownBy(() -> journal.append(new Event("x", 0, "BAD", 1, 1)))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
