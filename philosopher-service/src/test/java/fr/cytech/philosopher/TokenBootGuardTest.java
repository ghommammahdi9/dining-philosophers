package fr.cytech.philosopher;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TokenBootGuardTest {
  @TempDir Path temp;

  @Test
  void refusesRestartInSameEpochAndIdentity() {
    TokenBootGuard.claim(temp, "e", 0);
    assertThrows(IllegalStateException.class, () -> TokenBootGuard.claim(temp, "e", 0));
    TokenBootGuard.claim(temp, "e", 1);
    TokenBootGuard.claim(temp, "fresh", 0);
  }
}
