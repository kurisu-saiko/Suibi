package ink.suibi.vault;

import static ink.suibi.vault.VaultDirectory.Slot.*;

import ink.suibi.domain.Book;
import java.io.IOException;
import java.nio.CharBuffer;
import java.util.Arrays;

/**
 * Re-encrypt and verify the entire journal before switching the live filename. Serialized with
 * other writes.
 */
public final class KeyChange {
  private KeyChange() {}

  public static final class StaleFiles extends IOException {}

  public static final class CleanupNeeded extends IOException {}

  public static final class InterruptedSwap extends IOException {}

  public static void replace(EncryptedStore active, char[] current, char[] next)
      throws IOException {
    try {
      if (!Passphrases.valid(CharBuffer.wrap(next)) || Arrays.equals(current, next))
        throw new IllegalArgumentException("Invalid replacement");
      Storage source = active.source();
      active.checkSnapshot(source);
      try (EncryptedStore reader = EncryptedStore.unlock(source, current)) {
        VaultDirectory dir = source.directory();
        if (dir.exists(STAGING) || dir.exists(ORIGINAL)) throw new StaleFiles();
        Storage staged = dir.file(STAGING, true);
        boolean swapping = false;
        try {
          try (EncryptedStore writer = EncryptedStore.create(staged, next.clone())) {
            reader.copyInto(writer);
            active.checkSnapshot(source);
            reader.checkSnapshot(source);
            verify(staged, next, writer);
            active.checkSnapshot(dir.file(CURRENT, false));
            swapping = true;
            install(dir, next, active, writer);
          }
        } finally {
          if (!swapping) dir.remove(STAGING);
        }
      }
    } finally {
      Arrays.fill(current, '\0');
      Arrays.fill(next, '\0');
    }
  }

  private static void verify(Storage file, char[] next, EncryptedStore expected)
      throws IOException {
    expected.checkSnapshot(file);
    try (Book check = new Book(EncryptedStore.unlock(file, next.clone()))) {
      if (check.readOnly()) throw new EncryptedStore.Conflict();
    }
    expected.checkSnapshot(file);
  }

  private static void install(
      VaultDirectory dir, char[] next, EncryptedStore old, EncryptedStore fresh)
      throws IOException {
    try {
      dir.move(CURRENT, ORIGINAL);
      old.checkSnapshot(dir.file(ORIGINAL, false));
      dir.move(STAGING, CURRENT);
      verify(dir.file(CURRENT, false), next, fresh);
    } catch (IOException | RuntimeException failure) {
      // A provider can report an error after a rename. Inspect both paths before rollback.
      try {
        if (dir.exists(ORIGINAL)) {
          old.checkSnapshot(dir.file(ORIGINAL, false));
          if (dir.exists(CURRENT)) {
            if (dir.exists(STAGING)) throw new IOException("Conflicting paths");
            dir.move(CURRENT, STAGING);
          }
          dir.move(ORIGINAL, CURRENT);
        }
        old.checkSnapshot(dir.file(CURRENT, false));
        if (dir.exists(STAGING)) dir.remove(STAGING);
      } catch (IOException | RuntimeException rollback) {
        throw new InterruptedSwap();
      }
      throw failure;
    }
    try {
      old.checkSnapshot(dir.file(ORIGINAL, false));
      dir.remove(ORIGINAL);
    } catch (IOException | RuntimeException cleanup) {
      throw new CleanupNeeded();
    }
  }
}
