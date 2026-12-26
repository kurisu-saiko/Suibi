package ink.suibi.vault;

import static java.nio.charset.StandardCharsets.UTF_8;

import ink.suibi.domain.Figure;
import ink.suibi.domain.IndexMark;
import ink.suibi.domain.Record;
import java.io.*;
import java.util.*;

final class RecordCodec {
  private static final int SECTION = 1,
      NOTE = 2,
      WALLPAPER = 4,
      COVER = 5,
      ILLUSTRATED = 6,
      DIAGRAM = 7;
  static final int PICTURE = 3;

  private static int type(Record record) throws IOException {
    switch (record.kind) {
      case DIAGRAM:
        return DIAGRAM;
      case WALLPAPER:
        return WALLPAPER;
      case SECTION:
        return record.art == null ? SECTION : COVER;
      case NOTE:
        return record.figures.isEmpty() ? NOTE : ILLUSTRATED;
      default:
        throw new IOException("Unsupported document");
    }
  }

  static final int LIMIT = 8 * 1024 * 1024;

  static byte[] encode(Record r) throws IOException {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (DataOutputStream out = new DataOutputStream(bytes)) {
      // Kinds 1 and 2 retain the original text-only wire format. Kind 3 is binary media.
      if (!r.marks.isEmpty()) IndexMarkCodec.write(out, r.marks);
      int kind = type(r);
      out.writeByte(kind);
      putId(out, r.space);
      if (r.id != null) putId(out, r.id);
      out.writeLong(r.modified);
      out.writeBoolean(r.deleted);
      putText(out, r.title);
      if (kind == DIAGRAM) DiagramCodec.write(out, r.diagram);
      else putText(out, r.body);
      if (kind == WALLPAPER) out.writeInt(r.strength);
      if (kind == WALLPAPER || kind == COVER) {
        out.writeBoolean(r.art != null);
        if (r.art != null) putId(out, r.art);
      }
      if (kind == ILLUSTRATED) {
        out.writeInt(r.figures.size());
        for (Figure f : r.figures) {
          out.writeInt(f.offset);
          putId(out, f.image);
        }
      }
    }
    if (bytes.size() > LIMIT) throw new IOException("Record is too large");
    return bytes.toByteArray();
  }

  static Record decode(byte[] bytes) throws IOException {
    try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes))) {
      int kind = in.readUnsignedByte();
      List<IndexMark> marks = null;
      if (kind == IndexMarkCodec.TYPE) {
        marks = IndexMarkCodec.read(in);
        kind = in.readUnsignedByte();
        if (kind != NOTE && kind != ILLUSTRATED && kind != DIAGRAM)
          throw new IOException("Invalid marked document");
      }
      if (kind < SECTION || kind == PICTURE || kind > DIAGRAM)
        throw new IOException("Unknown record");
      UUID partition = id(in);
      UUID note = kind == NOTE || kind == ILLUSTRATED || kind == DIAGRAM ? id(in) : null;
      long time = in.readLong();
      boolean deleted = in.readBoolean();
      String title = text(in);
      if (kind == DIAGRAM) {
        try {
          Record diagram =
              Record.diagram(partition, note, title, DiagramCodec.read(in), time, deleted);
          if (in.available() != 0) throw new IOException("Trailing diagram fields");
          return marks == null ? diagram : diagram.withMarks(marks);
        } catch (IllegalArgumentException e) {
          throw new IOException("Invalid diagram", e);
        }
      }
      String body = text(in);
      int strength = kind == WALLPAPER ? in.readInt() : 0;
      UUID art = (kind == WALLPAPER || kind == COVER) && in.readBoolean() ? id(in) : null;
      List<Figure> figures = new ArrayList<>();
      if (kind == ILLUSTRATED) {
        int count = in.readInt();
        if (count < 1 || count > in.available() / 20) throw new IOException("Invalid image count");
        for (int i = 0; i < count; i++) figures.add(new Figure(in.readInt(), id(in)));
      }
      Record result =
          new Record(partition, note, title, body, time, deleted, figures, art, strength);
      if (in.available() != 0) throw new IOException("Invalid record");
      return marks == null ? result : result.withMarks(marks);
    } catch (IllegalArgumentException bad) {
      throw new IOException("Invalid index", bad);
    }
  }

  static void putId(DataOutputStream out, UUID u) throws IOException {
    out.writeLong(u.getMostSignificantBits());
    out.writeLong(u.getLeastSignificantBits());
  }

  static UUID id(DataInputStream in) throws IOException {
    return new UUID(in.readLong(), in.readLong());
  }

  static void putText(DataOutputStream out, String value) throws IOException {
    byte[] t = value.getBytes(UTF_8);
    out.writeInt(t.length);
    out.write(t);
  }

  static String text(DataInputStream in) throws IOException {
    int len = in.readInt();
    if (len < 0 || len > in.available()) throw new IOException("Invalid UTF-8 length");
    byte[] t = new byte[len];
    in.readFully(t);
    return new String(t, UTF_8);
  }
}
