package ink.suibi.vault;

import static ink.suibi.vault.VaultDirectory.Slot.*;

import ink.suibi.domain.Book;
import java.io.IOException;
import java.util.Arrays;

/** Create a separate writable vault, with a fresh header, without opening the source for writes. */
public final class VerifiedCopy {
  private VerifiedCopy() {}

  public static final class Occupied extends IOException {}

  public static void create(EncryptedStore source, VaultDirectory destination, char[] phrase)
      throws IOException {
    try {
      if (!source.readOnly() || source.verifiedRecords() == 0) throw new EncryptedStore.Conflict();
      for (VaultDirectory.Slot slot : VaultDirectory.Slot.values())
        if (destination.exists(slot)) throw new Occupied();
      try (EncryptedStore reader = EncryptedStore.unlock(source.source(), phrase.clone())) {
        Storage staged = destination.file(RECOVERING, true);
        try (EncryptedStore writer = EncryptedStore.create(staged, phrase.clone())) {
          source.copyVerified(reader, writer);
          writer.checkSnapshot(staged);
          try (EncryptedStore check = EncryptedStore.unlock(staged, phrase.clone());
              Book book = new Book(check)) {
            if (book.readOnly() || check.verifiedRecords() != source.verifiedRecords())
              throw new EncryptedStore.Conflict();
          }
          writer.checkSnapshot(staged);
          destination.move(RECOVERING, CURRENT);
          writer.checkSnapshot(destination.file(CURRENT, false));
        }
        // A failed write leaves only our separately named scratch file. Never delete or
        // rename a pre-existing file, including after an ambiguous provider error.
      }
    } finally {
      Arrays.fill(phrase, '\0');
    }
  }
}
