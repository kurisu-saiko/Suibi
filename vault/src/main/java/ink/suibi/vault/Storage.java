package ink.suibi.vault;

import java.io.IOException;

/** Re-open by location on each transaction to notice revoked access and moved files. */
public interface Storage {
  Access open(boolean write) throws IOException;

  default VaultDirectory directory() throws IOException {
    throw new IOException("Storage cannot replace the vault");
  }

  interface Access extends AutoCloseable {
    long size() throws IOException;

    void read(long start, byte[] target) throws IOException;

    void write(long start, byte[] data) throws IOException;

    void sync() throws IOException;

    @Override
    void close() throws IOException;
  }
}
