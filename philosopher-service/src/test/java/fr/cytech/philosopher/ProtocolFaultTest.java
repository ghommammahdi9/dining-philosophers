package fr.cytech.philosopher;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import fr.cytech.common.LamportClock;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;

class ProtocolFaultTest {
  @Test
  void uncertainDeliveryRemovesSenderAndRetransmitsSameTransfer() {
    PeerHttp network = mock(PeerHttp.class);
    var a = new TokenProtocol(0, List.of("a", "b", "c"), "e", new LamportClock(), network);
    var request = new Admission.Request("e", 1, 1, 1);
    assertTrue(a.admission.request(request).granted());
    doThrow(new IllegalStateException("réponse perdue"))
        .when(network)
        .post(eq("b/api/tokens/receive"), any(), eq(TokenProtocol.Ack.class));
    assertThrows(IllegalStateException.class, () -> a.move(new TokenProtocol.Move(0, request)));
    assertFalse(a.tokens.owned().containsKey(0));
    var pending = a.tokens.pending().get(0);
    a.flush();
    assertEquals(pending, a.tokens.pending().get(0));
    verify(network, times(2))
        .post(
            eq("b/api/tokens/receive"),
            argThat(
                body -> body instanceof TokenProtocol.Delivery d && d.transfer().equals(pending)),
            eq(TokenProtocol.Ack.class));
  }

  @Test
  void partitionNeverAllowsAdmission() throws Exception {
    PeerHttp network = mock(PeerHttp.class);
    when(network.post(contains("/request"), any(), eq(Admission.Reply.class)))
        .thenThrow(new IllegalStateException("partition"));
    var a = new TokenProtocol(0, List.of("a", "b", "c"), "e", new LamportClock(), network);
    var pool = Executors.newSingleThreadExecutor();
    try {
      var task =
          pool.submit(
              () -> {
                try {
                  a.acquire();
                  fail("Admission impossible sans quorum total");
                } catch (InterruptedException expected) {
                }
              });
      Thread.sleep(150);
      assertEquals(false, a.admission.snapshot().get("entered"));
      assertTrue(a.tokens.owned().containsKey(0));
      task.cancel(true);
    } finally {
      pool.shutdownNow();
      assertTrue(pool.awaitTermination(4, TimeUnit.SECONDS));
    }
  }

  @Test
  void inactiveDonorRetriesOldOutboxWhenNewRequesterArrives() {
    PeerHttp network = mock(PeerHttp.class);
    var donor = new TokenProtocol(0, List.of("a", "b", "c"), "e", new LamportClock(), network);
    var recipient = new TokenStore(1, 3, "e");
    var first = new Admission.Request("e", 1, 1, 1);
    donor.admission.request(first);
    when(network.post(eq("b/api/tokens/receive"), any(), eq(TokenProtocol.Ack.class)))
        .thenThrow(new IllegalStateException("partition"))
        .thenAnswer(
            call -> {
              var delivery = (TokenProtocol.Delivery) call.getArgument(1);
              recipient.receive(delivery.transfer());
              return new TokenProtocol.Ack(20);
            });
    assertThrows(IllegalStateException.class, () -> donor.move(new TokenProtocol.Move(0, first)));
    donor.admission.release(first);
    var second = new Admission.Request("e", 2, 1, 10);
    donor.admission.request(second);
    try {
      donor.move(new TokenProtocol.Move(0, second));
    } catch (IllegalStateException expected) {
    }
    assertTrue(
        donor.tokens.pending().isEmpty(), "Le donneur inactif doit vider son ancien transfert");
    assertTrue(recipient.owned().containsKey(0));
  }

  @Test
  void deadlineAbandonsWithoutRecreatingAnyToken() {
    PeerHttp network = mock(PeerHttp.class);
    when(network.post(contains("/request"), any(), eq(Admission.Reply.class)))
        .thenThrow(new IllegalStateException("timeout HTTP"));
    var a =
        new TokenProtocol(
            0,
            List.of("a", "b", "c"),
            "e",
            new LamportClock(),
            network,
            java.time.Duration.ofMillis(70));
    assertThrows(IllegalStateException.class, a::acquire);
    assertEquals(Map.of(0, 0L), a.tokens.owned());
    assertFalse((Boolean) a.admission.snapshot().get("entered"));
    assertTrue(a.tokens.pending().isEmpty());
  }
}
