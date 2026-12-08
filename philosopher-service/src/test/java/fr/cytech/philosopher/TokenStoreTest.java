package fr.cytech.philosopher;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class TokenStoreTest {
  @Test
  void lostReplyAndDuplicateDoNotCreateTokens() {
    var a = new TokenStore(0, 3, "e");
    var b = new TokenStore(1, 3, "e");
    var c = new TokenStore(2, 3, "e");
    var t = a.prepare(0, 1);
    assertFalse(a.owned().containsKey(0));
    b.receive(t);
    b.receive(t);
    assertEquals(2, b.owned().size());
    var u = b.prepare(0, 2);
    c.receive(u);
    b.receive(t);
    assertFalse(b.owned().containsKey(0));
    assertTrue(c.owned().containsKey(0));
    assertEquals(t, a.pending().get(0));
  }

  @Test
  void epochAndWrongRecipientRejected() {
    var a = new TokenStore(0, 3, "e");
    assertThrows(
        IllegalArgumentException.class,
        () -> a.receive(new TokenStore.Transfer("bad", 0, 1, 1, 0, "x")));
    assertThrows(
        IllegalArgumentException.class,
        () -> a.receive(new TokenStore.Transfer("e", 0, 1, 1, 2, "y")));
  }
}
