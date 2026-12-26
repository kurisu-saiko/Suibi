package ink.suibi.index;

import ink.suibi.domain.Book;
import ink.suibi.domain.Record;
import ink.suibi.index.Entry.*;
import ink.suibi.text.Reading;
import java.text.Normalizer;
import java.util.*;
import java.util.function.Function;

/** Session-bound, read-only exact lookup. Every operation validates partition and freshness. */
public final class ContentIndex implements IndexReader, AutoCloseable {
  private final Book book;
  private boolean closed;
  private final Map<UUID, Partition> scopes = new HashMap<>();
  private final Function<Record, Reading> parser;

  public ContentIndex(Book book) {
    this(book, r -> Reading.parse(r.body));
  }

  public ContentIndex(Book book, Function<Record, Reading> parser) {
    this.book = Objects.requireNonNull(book);
    this.parser = Objects.requireNonNull(parser);
  }

  static String key(String text) {
    return Normalizer.normalize(text.trim(), Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
  }

  private final class Partition {
    long revision = -1;
    final Map<UUID, Record> records = new LinkedHashMap<>();
    final Map<UUID, List<Hit>> sources = new LinkedHashMap<>();
    final Map<Ref, Hit> hits = new HashMap<>();
    final Map<String, Set<Entry>> names = new HashMap<>();
    final Map<UUID, Map<Long, Entry>> rows = new HashMap<>();

    void bind(Hit h, boolean add) {
      Entry e = h.entry;
      if (add) hits.put(e.ref, h);
      else hits.remove(e.ref);
      if (add && (e.ref.part == Part.ROW || e.ref.part == Part.MARKDOWN_ROW))
        rows.computeIfAbsent(e.ref.document, k -> new HashMap<>())
            .put(address(e.table, e.number), e);
      List<String> keys = new ArrayList<>(e.aliases);
      keys.add(e.name);
      keys.add(e.serial);
      for (String s : keys) {
        String normalized = key(s);
        if (normalized.isEmpty()) continue;
        if (add) names.computeIfAbsent(normalized, k -> new LinkedHashSet<>()).add(e);
        else {
          Set<Entry> group = names.get(normalized);
          if (group != null) {
            group.remove(e);
            if (group.isEmpty()) names.remove(normalized);
          }
        }
      }
    }

    void sync(List<Record> docs, long rev) {
      Set<UUID> gone = new HashSet<>(records.keySet());
      for (Record r : docs) {
        gone.remove(r.id);
        if (records.get(r.id) == r) continue;
        List<Hit> fresh = new Extractor(r).build(parser);
        remove(r.id);
        records.put(r.id, r);
        sources.put(r.id, fresh);
        for (Hit h : fresh) bind(h, true);
      }
      for (UUID id : gone) remove(id);
      revision = rev;
    }

    void remove(UUID id) {
      records.remove(id);
      rows.remove(id);
      List<Hit> previous = sources.remove(id);
      if (previous != null) for (Hit h : previous) bind(h, false);
    }
  }

  private Partition current(UUID scope) {
    if (closed) throw new IllegalStateException("Index closed");
    long rev = book.revision(scope);
    Partition p = scopes.computeIfAbsent(scope, s -> new Partition());
    while (p.revision != rev) {
      p.sync(book.inCreationOrder(scope, null, false), rev);
      rev = book.revision(scope);
    }
    return p;
  }

  public synchronized void prepare(UUID scope) {
    current(scope);
  }

  /** Returns all matches including duplicates. null kind selects all kinds for an exact name. */
  public synchronized List<Entry> lookup(UUID scope, String kind, String name) {
    return lookup(scope, null, kind, name);
  }

  public synchronized List<Entry> lookup(UUID scope, UUID document, String kind, String name) {
    Partition p = current(scope);
    List<Entry> out = new ArrayList<>();
    for (Entry e : p.names.getOrDefault(key(name), Collections.emptySet()))
      if ((document == null || e.ref.document.equals(document))
          && (kind == null || e.kind.equals(kind))) out.add(e);
    return Collections.unmodifiableList(out);
  }

  public synchronized List<Entry> serial(UUID scope, UUID document, String exact) {
    Objects.requireNonNull(document);
    String code = key(exact);
    List<Entry> out = new ArrayList<>();
    for (Entry e : current(scope).names.getOrDefault(code, Collections.emptySet()))
      if (document.equals(e.ref.document) && !e.serial.isEmpty() && key(e.serial).equals(code))
        out.add(e);
    return Collections.unmodifiableList(out);
  }

  public synchronized List<Entry> entries(UUID scope, UUID document) {
    Partition p = current(scope);
    List<Entry> result = new ArrayList<>();
    if (document != null) {
      for (Hit h : p.sources.getOrDefault(document, Collections.emptyList())) result.add(h.entry);
    } else for (List<Hit> list : p.sources.values()) for (Hit h : list) result.add(h.entry);
    return Collections.unmodifiableList(result);
  }

  private static long address(int table, int row) {
    return ((long) table << 32) | (row & 0xffffffffL);
  }

  public synchronized Entry row(UUID scope, UUID document, int number) {
    return current(scope)
        .rows
        .getOrDefault(document, Collections.emptyMap())
        .get(address(0, number));
  }

  public synchronized Entry markdownRow(UUID scope, UUID document, int table, int number) {
    return table <= 0
        ? null
        : current(scope)
            .rows
            .getOrDefault(document, Collections.emptyMap())
            .get(address(table, number));
  }

  public synchronized Entry describe(UUID scope, Ref ref) {
    if (!ref.scope.equals(scope)) throw new SecurityException("Partition mismatch");
    Hit hit = current(scope).hits.get(ref);
    return hit == null ? null : hit.entry;
  }

  public synchronized Extract read(UUID scope, Ref ref) {
    if (!ref.scope.equals(scope)) throw new SecurityException("Partition mismatch");
    Hit hit = current(scope).hits.get(ref);
    return hit == null ? null : hit.read.get();
  }

  public synchronized void close() {
    closed = true;
    scopes.clear();
  }
}
