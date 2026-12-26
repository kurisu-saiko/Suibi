package ink.suibi.vault;

import static ink.suibi.vault.RecordCodec.*;

import ink.suibi.domain.IndexMark;
import ink.suibi.domain.IndexMark.Target;
import java.io.*;
import java.util.*;

/** The original document follows this prefix in the same authenticated frame. */
final class IndexMarkCodec {
  static final int TYPE = 8;

  static void write(DataOutputStream out, List<IndexMark> marks) throws IOException {
    out.writeByte(TYPE);
    out.writeShort(1);
    out.writeInt(marks.size());
    for (IndexMark m : marks) {
      putId(out, m.id);
      out.writeByte(m.target.code);
      if (m.target == Target.TEXT) {
        out.writeInt(m.start);
        out.writeInt(m.end);
      } else putId(out, m.object);
      putText(out, m.kind);
      putText(out, m.name);
      putText(out, m.aliases);
    }
  }

  static List<IndexMark> read(DataInputStream in) throws IOException {
    if (in.readUnsignedShort() != 1) throw new IOException("Unknown index version");
    int n = in.readInt();
    if (n < 1 || n > in.available() / 39) throw new IOException("Bad mark count");
    List<IndexMark> marks = new ArrayList<>();
    for (int i = 0; i < n; i++) {
      UUID key = id(in);
      Target type = Target.fromCode(in.readUnsignedByte());
      UUID ref = null;
      int start = 0, end = 0;
      if (type == Target.TEXT) {
        start = in.readInt();
        end = in.readInt();
      } else ref = id(in);
      marks.add(new IndexMark(key, type, ref, start, end, text(in), text(in), text(in)));
    }
    return marks;
  }
}
