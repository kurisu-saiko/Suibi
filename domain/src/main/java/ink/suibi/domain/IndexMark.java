package ink.suibi.domain;

import java.util.*;

/** Author-supplied meaning, stored in the same encrypted snapshot as the target. */
public final class IndexMark {
  public enum Target {
    TEXT(1),
    ROW(2),
    NODE(3),
    EDGE(4),
    COLUMN(5);
    public final int code;

    Target(int code) {
      this.code = code;
    }

    public static Target fromCode(int code) {
      for (Target t : values()) if (t.code == code) return t;
      throw new IllegalArgumentException("Unsupported index target");
    }
  }

  public final UUID id, object;
  public final Target target;
  public final int start, end;
  public final String kind, name, aliases;

  public IndexMark(
      UUID id,
      Target target,
      UUID object,
      int start,
      int end,
      String kind,
      String name,
      String aliases) {
    if (id == null
        || target == null
        || kind == null
        || kind.trim().isEmpty()
        || name == null
        || aliases == null
        || (target == Target.TEXT
            ? (object != null || start < 0 || start >= end || name.trim().isEmpty())
            : (object == null || start != 0 || end != 0)))
      throw new IllegalArgumentException("Invalid mark");
    this.id = id;
    this.target = target;
    this.object = object;
    this.start = start;
    this.end = end;
    this.kind = kind.trim();
    this.name = name.trim();
    this.aliases = aliases.trim();
  }

  @Override
  public boolean equals(Object other) {
    if (!(other instanceof IndexMark)) return false;
    IndexMark m = (IndexMark) other;
    return id.equals(m.id)
        && target == m.target
        && Objects.equals(object, m.object)
        && start == m.start
        && end == m.end
        && kind.equals(m.kind)
        && name.equals(m.name)
        && aliases.equals(m.aliases);
  }

  @Override
  public int hashCode() {
    return id.hashCode();
  }

  public IndexMark range(int from, int to) {
    if (from == start && to == end) return this;
    return new IndexMark(id, target, object, from, to, kind, name, aliases);
  }

  public boolean applies(Record doc) {
    if (target == Target.TEXT) return doc.kind == Record.Kind.NOTE && end <= doc.body.length();
    Diagram g = doc.diagram;
    if (g == null) return false;
    if (target == Target.NODE) return g.nodes.containsKey(object);
    if (target == Target.EDGE) return g.edges.containsKey(object);
    if (g.chart == null) return false;
    Table sheet = g.chart.table;
    if (target == Target.ROW)
      return sheet == null ? g.chart.indexOf(object) >= 0 : sheet.index(object) >= 0;
    if (sheet != null) for (Table.Column c : sheet.columns) if (c.id.equals(object)) return true;
    return false;
  }
}
