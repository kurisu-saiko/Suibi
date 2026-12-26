package ink.suibi.domain;

import java.io.IOException;

/** Called by one writer, never by a view. All changes are committed before returning. */
public interface Store extends AutoCloseable {
  interface Receiver {
    void receive(Record record) throws IOException;
  }

  void replay(Receiver receiver) throws IOException;

  void append(Record change) throws IOException;

  boolean readOnly();

  @Override
  void close();
}
