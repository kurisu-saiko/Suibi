package ink.suibi.vault;

import ink.suibi.domain.Diagram;
import ink.suibi.domain.Record;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.UUID;

/** Binary contract checks. The fixed offsets are part of schema v1, independent of enum order. */
public final class SchemaTest {
  private static int count;

  private static void check(boolean ok) {
    if (!ok) throw new AssertionError();
    count++;
  }

  private static void invalid(byte[] data) throws Exception {
    try {
      RecordCodec.decode(data);
      throw new AssertionError("Invalid schema accepted");
    } catch (IOException expected) {
      count++;
    }
  }

  public static void main(String[] args) throws Exception {
    UUID space = new UUID(1, 2), id = new UUID(3, 4);
    Record doc =
        Record.diagram(space, id, "A", Diagram.start(Diagram.Model.MIND_MAP, "Z"), 378, true);
    byte[] bytes = RecordCodec.encode(doc);
    check(bytes[0] == 7 && bytes[47] == 0 && bytes[48] == 1 && bytes[49] == 1);
    check(ByteBuffer.wrap(bytes).getInt(50) == 1);
    check(bytes[86] == 1 && bytes[87] == 1);
    Record read = RecordCodec.decode(bytes);
    check(read.deleted && read.space.equals(space) && read.id.equals(id) && read.modified == 378);
    check(Arrays.equals(RecordCodec.encode(read), bytes));
    for (int index : new int[] {0, 48, 49, 50, 86, 87, bytes.length - 1}) {
      byte[] changed = bytes.clone();
      changed[index] = 99;
      invalid(changed);
    }
    invalid(ByteBuffer.wrap(bytes.clone()).putDouble(70, Double.POSITIVE_INFINITY).array());
    invalid(Arrays.copyOf(bytes, bytes.length - 1));
    invalid(Arrays.copyOf(bytes, bytes.length + 1));
    check(RecordCodec.encode(Record.section(space, "s", null))[0] == 1);
    check(RecordCodec.encode(new Record(space, id, "a", "b", 1, false))[0] == 2);
    check(RecordCodec.encode(Record.wallpaper(null, 20))[0] == 4);
    check(RecordCodec.encode(Record.section(space, "s", id))[0] == 5);
    System.out.println("PASS schema: " + count + " assertions");
  }
}
