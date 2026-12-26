package ink.suibi.vault;

import ink.suibi.domain.Diagram;
import ink.suibi.domain.IndexMark;
import ink.suibi.domain.Record;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.UUID;

/** Binary contract checks. The fixed offsets are part of the schema, independent of enum order. */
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
    check(bytes[0] == 7 && bytes[47] == 0 && bytes[48] == 2 && bytes[49] == 1);
    check(ByteBuffer.wrap(bytes).getInt(50) == 1);
    byte[] legacy = bytes.clone();
    legacy[48] = 1;
    legacy[49] = 2;
    check(RecordCodec.decode(legacy).diagram.model == Diagram.Model.MIND_MAP);
    legacy[48] = 2;
    invalid(legacy);
    Record chart =
        Record.diagram(space, id, "A", Diagram.start(Diagram.Model.CHART, "A"), 1, false);
    byte[] sample = RecordCodec.encode(chart);
    check(sample[49] == 3 && sample[50] == 1);
    byte[] sheet =
        RecordCodec.encode(
            Record.diagram(
                space,
                id,
                "A",
                Diagram.chart(chart.diagram.chart.with(ink.suibi.domain.Chart.Style.TABLE)),
                2,
                false));
    check(sheet[48] == 3 && sheet[49] == 3 && sheet[50] == 4);
    check(Arrays.equals(RecordCodec.encode(RecordCodec.decode(sheet)), sheet));
    for (int index : new int[] {48, 49, 50, 51, sheet.length - 1}) {
      byte[] wrong = sheet.clone();
      wrong[index] = 99;
      invalid(wrong);
    }
    invalid(Arrays.copyOf(sheet, sheet.length - 1));
    sample[50] = 4;
    invalid(sample);
    sample[50] = 99;
    invalid(sample);
    UUID root = doc.diagram.nodes.keySet().iterator().next();
    Diagram linked =
        doc.diagram.add(
            new Diagram.Node(UUID.randomUUID(), "B", 2, 3, Diagram.Shape.TOPIC, Diagram.Tone.ROSE),
            root);
    byte[] directed = RecordCodec.encode(Record.diagram(space, id, "A", linked, 1, false));
    check(RecordCodec.decode(directed).diagram.edges.values().iterator().next().directed);
    directed[directed.length - 1] = 2;
    invalid(directed);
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
    Record plain = new Record(space, id, "a", "abcd", 1, false);
    IndexMark mark =
        new IndexMark(UUID.randomUUID(), IndexMark.Target.TEXT, null, 1, 3, "K", "N", "");
    Record marked = plain.withMarks(java.util.Collections.singletonList(mark));
    byte[] labeled = RecordCodec.encode(marked);
    check(
        labeled[0] == 8
            && labeled[1] == 0
            && labeled[2] == 1
            && labeled[23] == 1
            && labeled[46] == 2);
    check(
        Arrays.equals(Arrays.copyOfRange(labeled, 46, labeled.length), RecordCodec.encode(plain)));
    check(RecordCodec.decode(labeled).sameContent(marked));
    for (int offset : new int[] {2, 3, 23, 24, 28, 32, 46}) {
      byte[] bad = labeled.clone();
      bad[offset] = 99;
      invalid(bad);
    }
    invalid(Arrays.copyOf(labeled, labeled.length - 1));
    invalid(Arrays.copyOf(labeled, labeled.length + 1));
    System.out.println("PASS schema: " + count + " assertions");
  }
}
