package ink.suibi.vault;

import static ink.suibi.vault.RecordCodec.*;

import ink.suibi.domain.*;
import java.io.*;
import java.util.*;

/** A chart backed by a table stores only the sheet and the active presentation. */
final class TableCodec {
  static final int VERSION = 3;

  private TableCodec() {}

  static void write(DataOutputStream out, Chart chart) throws IOException {
    Table t = chart.table;
    out.writeByte(chart.style.code);
    out.writeInt(t.columns.size());
    for (Table.Column c : t.columns) {
      putId(out, c.id);
      putText(out, c.name);
    }
    out.writeInt(t.rows.size());
    for (Table.Row row : t.rows) {
      putId(out, row.id);
      out.writeInt(row.cells.size());
      for (Map.Entry<UUID, String> e : row.cells.entrySet()) {
        putId(out, e.getKey());
        putText(out, e.getValue());
      }
    }
  }

  static Diagram read(DataInputStream in) throws IOException {
    int code = in.readUnsignedByte();
    Chart.Style style = null;
    for (Chart.Style s : Chart.Style.values()) if (s.code == code) style = s;
    if (style == null) throw new IOException("Unknown chart style");
    int width = DiagramCodec.count(in, 20);
    List<Table.Column> columns = new ArrayList<>();
    for (int i = 0; i < width; i++) columns.add(new Table.Column(id(in), text(in)));
    int height = DiagramCodec.count(in, 20);
    List<Table.Row> rows = new ArrayList<>();
    for (int i = 0; i < height; i++) {
      UUID row = id(in);
      int n = DiagramCodec.count(in, 20);
      if (n > width) throw new IOException("Invalid cell count");
      Map<UUID, String> cells = new LinkedHashMap<>();
      for (int j = 0; j < n; j++) {
        UUID field = id(in);
        String value = text(in);
        if (value.isEmpty() || cells.put(field, value) != null)
          throw new IOException("Invalid cell");
      }
      rows.add(new Table.Row(row, cells));
    }
    return Diagram.chart(Chart.backed(style, new Table(columns, rows)));
  }
}
