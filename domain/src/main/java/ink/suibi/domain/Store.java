package ink.suibi.domain;

import java.io.IOException;

/** Called by one writer, never by a view. All changes are committed before returning. */
public interface Store extends AutoCloseable {
  interface Receiver {
    void receive(Record record) throws IOException;

    /** A legacy multi-document snapshot must be validated in full before exposing any part. */
    default void receiveGroup(java.util.List<Record> records) throws IOException {
      throw new IOException("Group replay unsupported");
    }
  }

  void replay(Receiver receiver) throws IOException;

  void append(Record change) throws IOException;

  boolean readOnly();

  @Override
  void close();
}
