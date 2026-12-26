package ink.suibi.domain;

import java.util.*;

/** Immutable change. Images are referenced by stable IDs, never paths or gallery URIs. */
public final class Record {
  public enum Kind {
    WALLPAPER("wallpaper"),
    SECTION("section"),
    NOTE("note"),
    DIAGRAM("diagram");
    public final String type;

    Kind(String type) {
      this.type = type;
    }
  }

  public final Kind kind;
  public final List<IndexMark> marks;
  public final Diagram diagram;

  public static final UUID GLOBAL = new UUID(0, 0);
  public final UUID space, id, art;
  public final String title, body;
  public final long modified;
  public final boolean deleted;
  public final List<Figure> figures;
  public final int strength;

  public Record(UUID space, UUID id, String title, String body, long modified, boolean deleted) {
    this(space, id, title, body, modified, deleted, Collections.emptyList(), null, 0);
  }

  public Record(
      UUID space,
      UUID id,
      String title,
      String body,
      long modified,
      boolean deleted,
      List<Figure> figures,
      UUID art,
      int strength) {
    this(space, id, title, body, modified, deleted, figures, art, strength, null);
  }

  private Record(
      UUID space,
      UUID id,
      String title,
      String body,
      long modified,
      boolean deleted,
      List<Figure> figures,
      UUID art,
      int strength,
      Diagram diagram) {
    this(
        space,
        id,
        title,
        body,
        modified,
        deleted,
        figures,
        art,
        strength,
        diagram,
        Collections.emptyList());
  }

  private Record(
      UUID space,
      UUID id,
      String title,
      String body,
      long modified,
      boolean deleted,
      List<Figure> figures,
      UUID art,
      int strength,
      Diagram diagram,
      List<IndexMark> marks) {
    this.diagram = diagram;
    this.kind =
        diagram != null
            ? Kind.DIAGRAM
            : GLOBAL.equals(space) ? Kind.WALLPAPER : id == null ? Kind.SECTION : Kind.NOTE;
    this.space = space;
    this.id = id;
    this.title = title;
    this.body = body;
    this.modified = modified;
    this.deleted = deleted;
    this.figures = Collections.unmodifiableList(new ArrayList<>(figures));
    this.art = art;
    this.strength = strength;
    this.marks = Collections.unmodifiableList(new ArrayList<>(marks));
    if (!marks.isEmpty()) {
      Set<UUID> ids = new HashSet<>(), targets = new HashSet<>();
      boolean column = false;
      for (IndexMark mark : marks) {
        if (!mark.applies(this)
            || !ids.add(mark.id)
            || (mark.object != null && !targets.add(mark.object))
            || (mark.target == IndexMark.Target.COLUMN && column))
          throw new IllegalArgumentException("Invalid index reference");
        if (mark.target == IndexMark.Target.COLUMN) column = true;
      }
    }
  }

  public static Record diagram(
      UUID space, UUID id, String title, Diagram diagram, long modified, boolean deleted) {
    if (space == null
        || GLOBAL.equals(space)
        || id == null
        || title == null
        || title.trim().isEmpty()
        || diagram == null) throw new IllegalArgumentException("Invalid diagram");
    return new Record(
        space, id, title.trim(), "", modified, deleted, Collections.emptyList(), null, 0, diagram);
  }

  public Record withMarks(List<IndexMark> marks) {
    return new Record(
        space, id, title, body, modified, deleted, figures, art, strength, diagram, marks);
  }

  public Record version(long modified, boolean deleted) {
    return new Record(
        space, id, title, body, modified, deleted, figures, art, strength, diagram, marks);
  }

  public boolean sameContent(Record other) {
    return kind == other.kind
        && title.equals(other.title)
        && body.equals(other.body)
        && figures.equals(other.figures)
        && marks.equals(other.marks)
        && diagram == other.diagram
        && deleted == other.deleted
        && strength == other.strength
        && Objects.equals(art, other.art);
  }

  public static Record section(UUID space, String name, UUID art) {
    if (GLOBAL.equals(space)) throw new IllegalArgumentException("Reserved scope");
    return new Record(
        space,
        null,
        name.trim(),
        "",
        System.currentTimeMillis(),
        false,
        Collections.emptyList(),
        art,
        0);
  }

  public static Record wallpaper(UUID art, int strength) {
    return new Record(
        GLOBAL,
        null,
        "",
        "",
        System.currentTimeMillis(),
        false,
        Collections.emptyList(),
        art,
        strength);
  }

  public String excerpt() {
    String text =
        body.substring(0, Math.min(200, body.length()))
            .replace(String.valueOf(Figure.OBJECT), "")
            .trim();
    return text.isEmpty() && !figures.isEmpty() ? "图片随笔" : text;
  }
}
