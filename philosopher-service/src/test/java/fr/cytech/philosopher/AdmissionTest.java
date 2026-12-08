package fr.cytech.philosopher;

import static org.junit.jupiter.api.Assertions.*;

import fr.cytech.common.LamportClock;
import org.junit.jupiter.api.Test;

class AdmissionTest {
  @Test
  void simultaneousRequestsOrderedAndRetriesIdempotent() {
    var a = new Admission(0, 3, "e", new LamportClock());
    var b = new Admission(1, 3, "e", new LamportClock());
    var ra = a.begin();
    var rb = b.begin();
    assertTrue(b.request(ra).granted());
    assertFalse(a.request(rb).granted());
    assertTrue(b.request(ra).granted());
    a.finish();
    assertTrue(a.request(rb).granted());
    b.release(ra);
    assertFalse(b.request(ra).granted());
  }

  @Test
  void staleReleaseCannotCancelNewRequest() {
    var a = new Admission(0, 3, "e", new LamportClock());
    var b = new Admission(1, 3, "e", new LamportClock());
    var old = a.begin();
    assertTrue(b.request(old).granted());
    a.finish();
    b.release(old);
    var fresh = a.begin();
    assertTrue(b.request(fresh).granted());
    b.release(old);
    assertTrue(b.hasGranted(fresh));
  }

  @Test
  void invalidEpochRejected() {
    var a = new Admission(0, 3, "e", new LamportClock());
    assertThrows(
        IllegalArgumentException.class, () -> a.request(new Admission.Request("wrong", 1, 1, 1)));
  }
}
