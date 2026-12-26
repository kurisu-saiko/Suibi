package ink.suibi.vault;

import static java.nio.charset.StandardCharsets.UTF_8;

import ink.suibi.domain.Record;
import java.io.*;
import java.util.UUID;

final class RecordCodec {
  static final int LIMIT = 8 * 1024 * 1024;

  static byte[] encode(Record r) throws IOException {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (DataOutputStream out = new DataOutputStream(bytes)) {
      out.writeByte(r.id == null ? 1 : 2);
      putId(out, r.space);
      if (r.id != null) putId(out, r.id);
      out.writeLong(r.modified);
      out.writeBoolean(r.deleted);
      putText(out, r.title);
      putText(out, r.body);
    }
    if (bytes.size() > LIMIT) throw new IOException("Note is too large");
    return bytes.toByteArray();
  }

  static Record decode(byte[] bytes) throws IOException {
    try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes))) {
      int kind = in.readUnsignedByte();
      if (kind != 1 && kind != 2) throw new IOException("Unknown record");
      UUID partition = id(in);
      UUID note = kind == 2 ? id(in) : null;
      long time = in.readLong();
      boolean deleted = in.readBoolean();
      Record result = new Record(partition, note, text(in), text(in), time, deleted);
      if (in.available() != 0) throw new IOException("Invalid record");
      return result;
    }
  }

  private static void putId(DataOutputStream out, UUID u) throws IOException {
    out.writeLong(u.getMostSignificantBits());
    out.writeLong(u.getLeastSignificantBits());
  }

  private static UUID id(DataInputStream in) throws IOException {
    return new UUID(in.readLong(), in.readLong());
  }

  private static void putText(DataOutputStream out, String value) throws IOException {
    byte[] t = value.getBytes(UTF_8);
    out.writeInt(t.length);
    out.write(t);
  }

  private static String text(DataInputStream in) throws IOException {
    int len = in.readInt();
    if (len < 0 || len > in.available()) throw new IOException("Invalid UTF-8 length");
    byte[] t = new byte[len];
    in.readFully(t);
    return new String(t, UTF_8);
  }
}
