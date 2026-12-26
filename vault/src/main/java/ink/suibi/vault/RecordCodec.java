package ink.suibi.vault;

import static java.nio.charset.StandardCharsets.UTF_8;

import ink.suibi.domain.Record;
import java.io.*;
import java.util.*;
import ink.suibi.domain.Figure;

final class RecordCodec {
  static final int LIMIT = 8 * 1024 * 1024;

  static byte[] encode(Record r) throws IOException {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (DataOutputStream out = new DataOutputStream(bytes)) {
      // Kinds 1 and 2 retain the original text-only wire format. Kind 3 is binary media.
      int kind=Record.GLOBAL.equals(r.space)?4:r.id==null?(r.art==null?1:5):(r.figures.isEmpty()?2:6);
      out.writeByte(kind);
      putId(out, r.space);
      if (r.id != null) putId(out, r.id);
      out.writeLong(r.modified);
      out.writeBoolean(r.deleted);
      putText(out, r.title);
      putText(out, r.body);
      if(kind==4) out.writeInt(r.strength);
      if(kind==4||kind==5) {
        out.writeBoolean(r.art!=null);
        if(r.art!=null) putId(out,r.art);
      }
      if(kind==6) {
        out.writeInt(r.figures.size());
        for(Figure f:r.figures) {out.writeInt(f.offset);putId(out,f.image);}
      }
    }
    if (bytes.size() > LIMIT) throw new IOException("Note is too large");
    return bytes.toByteArray();
  }

  static Record decode(byte[] bytes) throws IOException {
    try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes))) {
      int kind = in.readUnsignedByte();
      if (kind<1 || kind==3 || kind>6) throw new IOException("Unknown record");
      UUID partition = id(in);
      UUID note = kind == 2 || kind==6 ? id(in) : null;
      long time = in.readLong();
      boolean deleted = in.readBoolean();
      String title=text(in),body=text(in);
      int strength=kind==4?in.readInt():0;
      UUID art=(kind==4||kind==5)&&in.readBoolean()?id(in):null;
      List<Figure> figures=new ArrayList<>();
      if(kind==6) {
        int count=in.readInt();
        if(count<1||count>in.available()/20) throw new IOException("Invalid image count");
        for(int i=0;i<count;i++)figures.add(new Figure(in.readInt(),id(in)));
      }
      Record result = new Record(partition,note,title,body,time,deleted,figures,art,strength);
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
