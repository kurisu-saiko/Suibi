package ink.suibi.vault;

import static ink.suibi.vault.RecordCodec.*;

import ink.suibi.domain.Diagram;
import ink.suibi.domain.Diagram.*;
import java.io.*;
import java.util.*;

/** Payload schema 1 of record type 7. See docs/数据格式.md for the byte layout. */
final class DiagramCodec {
  private DiagramCodec() {}

  static void write(DataOutputStream out, Diagram graph) throws IOException {
    out.writeShort(Diagram.SCHEMA);
    out.writeByte(graph.model.code);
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
    }
  }

  private static Model model(int code) throws IOException {
    for (Model m : Model.values()) if (m.code == code) return m;
    throw new IOException("Unknown diagram type");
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
  private static int count(DataInputStream in, int minimum) throws IOException {
    int value = in.readInt();
    if (value < 0 || value > in.available() / minimum)
      throw new IOException("Invalid collection length");
    return value;
  }

  static Diagram read(DataInputStream in) throws IOException {
    if (in.readUnsignedShort() != Diagram.SCHEMA)
      throw new IOException("Unsupported diagram schema");
    Model type = model(in.readUnsignedByte());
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
    int m = count(in, 52);
    for (int i = 0; i < m; i++) edges.add(new Edge(id(in), id(in), id(in), text(in)));
    return new Diagram(type, nodes, edges);
  }
}
