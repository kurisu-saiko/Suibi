package ink.suibi.index;

import java.util.*;
import java.util.function.Supplier;

/** Small locator without a pointer to the underlying book, table or full chapter. */
public final class Entry {
  public enum Part {
    DOCUMENT,
    SECTION,
    PASSAGE,
    ROW,
    MARKDOWN_ROW,
    NODE,
    EDGE
  }

  /** Provenance of kind in this snapshot. Derived on unlock, never persisted in the vault. */
  public enum KindSource {
    STRUCTURE,
    DOCUMENT_TITLE,
    NAME_HEADER,
    TYPE_COLUMN,
    PREFIX,
    INDEX_COLUMN,
    MARK
  }

  public static final class Ref {
    public final UUID scope, document, target;
    public final Part part;

    public Ref(UUID scope, UUID document, Part part, UUID target) {
      this.scope = Objects.requireNonNull(scope);
      this.document = Objects.requireNonNull(document);
      this.target = Objects.requireNonNull(target);
      this.part = Objects.requireNonNull(part);
    }

    public boolean equals(Object other) {
      if (!(other instanceof Ref)) return false;
      Ref r = (Ref) other;
      return scope.equals(r.scope)
          && document.equals(r.document)
          && target.equals(r.target)
          && part == r.part;
    }

    public int hashCode() {
      return Objects.hash(scope, document, part, target);
    }

    public String toString() {
      return "v1/" + scope + "/" + document + "/" + part.name() + "/" + target;
    }

    public static Ref parse(String address) {
      String[] path = address.split("/", -1);
      if (path.length != 5 || !path[0].equals("v1"))
        throw new IllegalArgumentException("Unknown address version");
      Ref ref =
          new Ref(
              UUID.fromString(path[1]),
              UUID.fromString(path[2]),
              Part.valueOf(path[3]),
              UUID.fromString(path[4]));
      if (!ref.toString().equals(address))
        throw new IllegalArgumentException("Noncanonical address");
      return ref;
    }
  }

  public static final class Field {
    public final UUID column;
    public final String name, value;

    Field(UUID id, String name, String value) {
      this.column = id;
      this.name = name;
      this.value = value;
    }
  }

  public static final class Extract {
    public final Entry entry;
    public final String text;
    public final List<Field> fields;
    public final List<Ref> related;

    Extract(Entry e, String text, List<Field> fields, List<Ref> related) {
      this.entry = e;
      this.text = text;
      this.fields = Collections.unmodifiableList(fields);
      this.related = Collections.unmodifiableList(related);
    }

    public String field(UUID column) {
      for (Field f : fields) if (column.equals(f.column)) return f.value;
      return null;
    }
  }

  public final Ref ref;
  public final String source, kind, name, serial;
  public final KindSource kindSource;
  public final List<String> aliases;

  /** One-based display position. Text ranges use UTF-16, end exclusive. */
  public final int number, start, end, table;

  public final boolean manual;

  Entry(
      Ref ref,
      String source,
      String kind,
      String name,
      String serial,
      List<String> aliases,
      int position,
      int start,
      int end,
      KindSource kindSource,
      int table) {
    this.table = table;
    this.ref = ref;
    this.source = source;
    this.kind = kind;
    this.name = name;
    this.serial = serial;
    this.aliases = Collections.unmodifiableList(new ArrayList<>(aliases));
    number = position;
    this.start = start;
    this.end = end;
    this.kindSource = Objects.requireNonNull(kindSource);
    this.manual = kindSource == KindSource.MARK || kindSource == KindSource.INDEX_COLUMN;
  }

  public String position() {
    switch (ref.part) {
      case MARKDOWN_ROW:
        return "表 " + table + " · 第 " + number + " 行";
      case ROW:
        return "第 " + number + " 行";
      case NODE:
        return "节点 " + number;
      case EDGE:
        return "连线 " + number;
      case SECTION:
        return "小节 " + number;

      case PASSAGE:
        return "正文 " + (start + 1) + "–" + end;
      default:
        return "全文";
    }
  }

  static final class Hit {
    final Entry entry;
    final Supplier<Extract> read;

    Hit(Entry entry, Supplier<Extract> read) {
      this.entry = entry;
      this.read = read;
    }
  }
}
