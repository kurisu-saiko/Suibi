package ink.suibi.vault;

import static ink.suibi.vault.RecordCodec.*;

import ink.suibi.domain.Chart;
import ink.suibi.domain.Diagram;
import ink.suibi.domain.Diagram.*;
import java.io.*;
import java.util.*;

/**
 * Versioned payload for record 7, including the legacy flowchart reader. See docs/数据格式.md for the
 * byte layout.
 */
final class DiagramCodec {
  private DiagramCodec() {}

  static void write(DataOutputStream out, Diagram graph) throws IOException {
    if (graph.chart != null && graph.chart.table != null) {
      out.writeShort(TableCodec.VERSION);
      out.writeByte(Model.CHART.code);
      TableCodec.write(out, graph.chart);
      return;
    }
    out.writeShort(Diagram.SCHEMA);
    out.writeByte(graph.model.code);
    if (graph.model == Model.CHART) {
      out.writeByte(graph.chart.style.code);
      out.writeInt(graph.chart.data.size());
      for (Chart.Datum d : graph.chart.data) {
        putId(out, d.id);
        putText(out, d.label);
        putText(out, d.number());
      }
      return;
    }
    out.writeInt(graph.nodes.size());
    for (Node node : graph.nodes.values()) {
      putId(out, node.id);
      out.writeDouble(node.x);
      out.writeDouble(node.y);
      out.writeByte(node.shape.code);
      out.writeByte(node.tone.code);
      putText(out, node.text);
    }
    out.writeInt(graph.edges.size());
    for (Edge e : graph.edges.values()) {
      putId(out, e.id);
      putId(out, e.from);
      putId(out, e.to);
      putText(out, e.text);
      out.writeBoolean(e.directed);
    }
  }

  private static Diagram chart(DataInputStream in) throws IOException {
    int style = in.readUnsignedByte();
    for (Chart.Style type : Chart.Style.values())
      if (type.code == style && type != Chart.Style.TABLE) {
        int n = count(in, 24);
        List<Chart.Datum> data = new ArrayList<>();
        for (int i = 0; i < n; i++) data.add(new Chart.Datum(id(in), text(in), text(in)));
        return Diagram.chart(new Chart(type, data));
      }
    throw new IOException("Unknown chart style");
  }

  private static Shape shape(int code) throws IOException {
    for (Shape s : Shape.values()) if (s.code == code) return s;
    throw new IOException("Unknown shape");
  }

  private static Tone tone(int code) throws IOException {
    for (Tone t : Tone.values()) if (t.code == code) return t;
    throw new IOException("Unknown tone");
  }

  // Bound a collection by the authenticated bytes remaining, not by an arbitrary item limit.
  static int count(DataInputStream in, int minimum) throws IOException {
    int value = in.readInt();
    if (value < 0 || value > in.available() / minimum)
      throw new IOException("Invalid collection length");
    return value;
  }

  static Diagram read(DataInputStream in) throws IOException {
    int version = in.readUnsignedShort();
    if (version == TableCodec.VERSION) {
      if (in.readUnsignedByte() != Model.CHART.code) throw new IOException("Expected table chart");
      return TableCodec.read(in);
    }
    if (version != 1 && version != Diagram.SCHEMA)
      throw new IOException("Unsupported diagram schema");
    int kind = in.readUnsignedByte();
    if (version == 2 && kind == Model.CHART.code) return chart(in);
    boolean legacyFlow = version == 1 && kind == 2;
    if (!legacyFlow && kind != Model.MIND_MAP.code) throw new IOException("Unknown diagram type");
    List<Node> nodes = new ArrayList<>();
    List<Edge> edges = new ArrayList<>();
    int n = count(in, 38);
    for (int i = 0; i < n; i++) {
      UUID id = id(in);
      double x = in.readDouble(), y = in.readDouble();
      Shape shape = shape(in.readUnsignedByte());
      Tone tone = tone(in.readUnsignedByte());
      nodes.add(new Node(id, text(in), x, y, shape, tone));
    }
    int m = count(in, version == 1 ? 52 : 53);
    for (int i = 0; i < m; i++) {
      UUID edge = id(in), from = id(in), to = id(in);
      String label = text(in);
      int arrow = version == 1 ? (legacyFlow ? 1 : 0) : in.readUnsignedByte();
      if (arrow > 1) throw new IOException("Invalid arrow flag");
      edges.add(new Edge(edge, from, to, label, arrow == 1));
    }
    return new Diagram(Model.MIND_MAP, nodes, edges);
  }
}
