package ink.suibi.domain;

import java.util.*;

/**
 * Immutable graph payload. Geometry lives in density-independent world coordinates. The viewport,
 * selection, preview bitmaps and theme are deliberately not part of it.
 */
public final class Diagram {
  public static final int SCHEMA = 1;

  // Stable wire values. Never persist a Java ordinal or a translated label.
  public enum Model {
    MIND_MAP(1),
    FLOWCHART(2);
    public final int code;

    Model(int code) {
      this.code = code;
    }
  }

  public enum Shape {
    TOPIC(1),
    STEP(2),
    DECISION(3),
    TERMINAL(4);
    public final int code;

    Shape(int code) {
      this.code = code;
    }
  }

  public enum Tone {
    THEME(1),
    BLUE(2),
    JADE(3),
    ROSE(4),
    VIOLET(5);
    public final int code;

    Tone(int code) {
      this.code = code;
    }
  }

  public static final class Node {
    public final UUID id;
    public final String text;
    public final double x, y;
    public final Shape shape;
    public final Tone tone;

    public Node(UUID id, String text, double x, double y, Shape shape, Tone tone) {
      if (id == null
          || text == null
          || text.trim().isEmpty()
          || shape == null
          || tone == null
          || !Double.isFinite(x)
          || !Double.isFinite(y)
          || Math.abs(x) > 1e12
          || Math.abs(y) > 1e12) throw new IllegalArgumentException("Invalid node");
      this.id = id;
      this.text = text;
      this.x = x;
      this.y = y;
      this.shape = shape;
      this.tone = tone;
    }

    public Node move(double x, double y) {
      return new Node(id, text, x, y, shape, tone);
    }

    public Node edit(String label, Shape style, Tone color) {
      return new Node(id, label, x, y, style, color);
    }
  }

  public static final class Edge {
    public final UUID id, from, to;
    public final String text;

    public Edge(UUID id, UUID from, UUID to, String text) {
      if (id == null || from == null || to == null || from.equals(to) || text == null)
        throw new IllegalArgumentException("Invalid edge");
      this.id = id;
      this.from = from;
      this.to = to;
      this.text = text;
    }

    public Edge label(String text) {
      return new Edge(id, from, to, text);
    }
  }

  public final Model model;
  public final Map<UUID, Node> nodes;
  public final Map<UUID, Edge> edges;

  public Diagram(Model model, Collection<Node> nodes, Collection<Edge> edges) {
    this.model = Objects.requireNonNull(model);
    Map<UUID, Node> n = new LinkedHashMap<>();
    Map<UUID, Edge> e = new LinkedHashMap<>();
    for (Node node : nodes)
      if (n.put(node.id, node) != null) throw new IllegalArgumentException("Duplicate node");
    Set<List<UUID>> links = new HashSet<>();
    for (Edge link : edges) {
      if (!n.containsKey(link.from)
          || !n.containsKey(link.to)
          || n.containsKey(link.id)
          || e.put(link.id, link) != null
          || !links.add(Arrays.asList(link.from, link.to)))
        throw new IllegalArgumentException("Duplicate or dangling edge");
      if (model == Model.MIND_MAP) links.add(Arrays.asList(link.to, link.from));
    }
    this.nodes = Collections.unmodifiableMap(n);
    this.edges = Collections.unmodifiableMap(e);
  }

  public static Diagram start(Model model, String topic) {
    Node root =
        new Node(
            UUID.randomUUID(),
            topic,
            0,
            0,
            model == Model.MIND_MAP ? Shape.TOPIC : Shape.TERMINAL,
            Tone.THEME);
    return new Diagram(model, Collections.singletonList(root), Collections.emptyList());
  }

  /** Add a free node or create an attached branch in one change. */
  public Diagram add(Node node, UUID parent) {
    List<Node> all = new ArrayList<>(nodes.values());
    all.add(node);
    List<Edge> connections = new ArrayList<>(edges.values());
    if (parent != null) connections.add(new Edge(UUID.randomUUID(), parent, node.id, ""));
    return new Diagram(model, all, connections);
  }

  public Diagram update(Node node) {
    if (!nodes.containsKey(node.id)) throw new IllegalArgumentException("Unknown node");
    Map<UUID, Node> all = new LinkedHashMap<>(nodes);
    all.put(node.id, node);
    return new Diagram(model, all.values(), edges.values());
  }

  public Diagram link(Edge edge) {
    Map<UUID, Edge> all = new LinkedHashMap<>(edges);
    all.put(edge.id, edge);
    return new Diagram(model, nodes.values(), all.values());
  }

  public Diagram remove(UUID id) {
    Map<UUID, Node> n = new LinkedHashMap<>(nodes);
    n.remove(id);
    List<Edge> kept = new ArrayList<>();
    for (Edge e : edges.values())
      if (!e.id.equals(id) && !e.from.equals(id) && !e.to.equals(id)) kept.add(e);
    return new Diagram(model, n.values(), kept);
  }
}
