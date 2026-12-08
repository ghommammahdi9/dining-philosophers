package fr.cytech.philosopher;

import java.io.IOException;
import java.nio.file.*;

/** Marqueur durable minimal : interdit une deuxième initialisation des jetons pour (epoch,id). */
public final class TokenBootGuard {
  private TokenBootGuard() {}

  public static void claim(Path directory, String epoch, int id) {
    try {
      Files.createDirectories(directory);
      Files.writeString(
          directory.resolve(epoch + "-" + id + ".started"),
          "État volatil : reprise individuelle interdite\n",
          StandardOpenOption.CREATE_NEW,
          StandardOpenOption.WRITE);
    } catch (IOException e) {
      throw new IllegalStateException(
          "Amorçage jetons refusé : marqueur existant ou inaccessible. Arrêter toute la cohorte et"
              + " changer d’epoch.",
          e);
    }
  }
}
