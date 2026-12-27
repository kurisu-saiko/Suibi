package ink.suibi.vault;

import java.io.IOException;

/** Only local, same-directory operations. Creation and rename must reject existing destinations. */
public interface VaultDirectory {
  enum Slot {
    CURRENT("vault.enc"),
    STAGING("vault.rekey.new.enc"),
    ORIGINAL("vault.rekey.old.enc"),
    RECOVERING("vault.recovery.tmp.enc");
    public final String name;

    Slot(String name) {
      this.name = name;
    }
  }

  boolean exists(Slot slot) throws IOException;

  Storage file(Slot slot, boolean create) throws IOException;

  void move(Slot from, Slot to) throws IOException;

  void remove(Slot slot) throws IOException;

  /**
   * If the process stopped between renames, put the unmodified original back. Never guess at a
   * staged file.
   */
  default void recover() throws IOException {
    if (!exists(Slot.CURRENT) && exists(Slot.ORIGINAL)) move(Slot.ORIGINAL, Slot.CURRENT);
  }
}
