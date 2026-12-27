package ink.suibi.vault;

import ink.suibi.domain.Record;
import ink.suibi.domain.Store;
import java.io.*;
import java.util.*;

/**
 * Read compatibility for the short-lived attachment and grouped snapshot formats. No attachment
 * contents, names or page positions are retained after replay. The original frames stay in the
 * journal and are copied in full by key changes.
 */
final class LegacyRecords {
  static final int FILES = 20, POSITION = 21, GROUP = 22, CHUNK = 23;
  private static final int BLOCK = 1024 * 1024, MAX = 12 * BLOCK;
  private final Set<UUID> partitions = new HashSet<>();
  private final Map<UUID, UUID> owners = new HashMap<>();
  private UUID blockSet, partition;
  private int length;

  static final class UnknownVersion extends IOException {}

  void section(UUID scope) {
    partitions.add(scope);
  }

  void discard() {
    // A cancelled import can leave verified chunks without a final manifest.
    partition = blockSet = null;
    length = 0;
  }

  void accept(byte[] payload, Store.Receiver out) throws IOException {
    DataInputStream in = new DataInputStream(new ByteArrayInputStream(payload));
    int type = in.readUnsignedByte(), version = in.readUnsignedShort();
    if (version != 1 && !(type == FILES && version == 2)) throw new UnknownVersion();
    if (type == GROUP) {
      int count = in.readInt();
      if (count < 1 || count > 16) throw new IOException("Invalid group size");
      List<Record> records = new ArrayList<>(count);
      for (int i = 0; i < count; i++) {
        int n = in.readInt();
        if (n < 1 || n > in.available()) throw new IOException("Invalid snapshot size");
        byte[] bytes = new byte[n];
        in.readFully(bytes);
        try {
          records.add(RecordCodec.decode(bytes));
        } finally {
          Arrays.fill(bytes, (byte) 0);
        }
      }
      if (in.available() != 0) throw new IOException("Trailing snapshot data");
      out.receiveGroup(records);
      return;
    }
    UUID scope = RecordCodec.id(in);
    if (!partitions.contains(scope)) throw new IOException("Unknown attachment partition");
    if (type == POSITION) {
      UUID id = RecordCodec.id(in);
      int page = in.readInt(), scroll = in.readInt();
      if (!scope.equals(owners.get(id))
          || page < 0
          || scroll < 0
          || scroll > 10000
          || in.available() != 0) throw new IOException("Invalid attachment position");
      return;
    }
    if (type == CHUNK) {
      UUID id = RecordCodec.id(in);
      int offset = in.readInt(), size = in.available();
      if (offset == 0) {
        blockSet = id;
        partition = scope;
        length = 0;
      }
      if (!id.equals(blockSet)
          || !scope.equals(partition)
          || offset != length
          || offset % BLOCK != 0
          || size < 1
          || size > BLOCK
          || size > MAX - length) throw new IOException("Invalid attachment block");
      length += size;
      return;
    }
    if (type != FILES) throw new UnknownVersion();
    boolean split = version == 2;
    if (split
        && (!RecordCodec.id(in).equals(blockSet) || !scope.equals(partition) || length <= BLOCK))
      throw new IOException("Missing attachment blocks");
    in.readLong(); // Creation time.
    int count = in.readInt(), used = 0;
    if (count < 1 || count > 24) throw new IOException("Bad attachment count");
    Set<UUID> ids = new HashSet<>();
    for (int i = 0; i < count; i++) {
      UUID id = RecordCodec.id(in);
      String name = in.readUTF(), format = in.readUTF();
      int size = in.readInt();
      if (owners.containsKey(id)
          || !ids.add(id)
          || name.trim().isEmpty()
          || name.length() > 1024
          || !format.matches("[A-Z]{1,16}|文本|RTF 源码")
          || size < 0
          || size > MAX - used
          || (!split && in.skipBytes(size) != size))
        throw new IOException("Invalid attachment entry");
      used += size;
    }
    if (in.available() != 0 || (split && used != length))
      throw new IOException("Attachment size mismatch");
    for (UUID id : ids) owners.put(id, scope);
    discard();
  }
}
