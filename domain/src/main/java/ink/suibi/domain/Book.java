package ink.suibi.domain;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Domain projection. The IO executor serializes writes. Reads only lock the short map updates. */
public final class Book implements AutoCloseable {
  private final Store store;
  private final Map<UUID, Record> sections = new LinkedHashMap<>();
  private final Map<UUID, Record> documents = new LinkedHashMap<>();
  private volatile boolean closed;
  private final Map<UUID, Long> revisions = new LinkedHashMap<>();

  /** Only a successfully applied document snapshot invalidates the derived index. */
  public synchronized long revision(UUID scope) {
    require(scope);
    return revisions.getOrDefault(scope, 0L);
  }

  private Record paper = Record.wallpaper(null, 25);

  public synchronized Record wallpaper() {
    return paper;
  }

  public void wallpaper(UUID image, int strength) throws IOException {
    if (strength < 5 || strength > 60) throw new IllegalArgumentException();
    commit(Record.wallpaper(image, strength));
  }

  public synchronized UUID art(UUID section) {
    return require(section).art;
  }

  public Book(Store store) throws IOException {
    this.store = store;
    try {
      store.replay(
          new Store.Receiver() {
            public void receive(Record r) throws IOException {
              check(r);
              apply(r);
            }

            public void receiveGroup(List<Record> changes) throws IOException {
              if (changes.isEmpty()) throw new IOException("Empty group");
              java.util.Set<UUID> ids = new java.util.HashSet<>();
              UUID scope = changes.get(0).space;
              for (Record r : changes) {
                check(r);
                Record previous = documents.get(r.id);
                if (r.id == null
                    || r.deleted
                    || !r.space.equals(scope)
                    || !ids.add(r.id)
                    || (previous != null && previous.deleted))
                  throw new IOException("Inconsistent group");
              }
              for (Record r : changes) apply(r);
            }
          });
    } catch (IOException | RuntimeException e) {
      close();
      throw e;
    }
  }

  public static final class Section {
    public final UUID id, art;
    public final String name;
    public final int count;

    Section(Record r, int n) {
      id = r.space;
      art = r.art;
      name = r.title;
      count = n;
    }
  }

  public boolean readOnly() {
    return closed || store.readOnly();
  }

  public synchronized List<Section> sections() {
    Map<UUID, Integer> counts = new LinkedHashMap<>();
    for (Record r : documents.values())
      if (r.kind == Record.Kind.NOTE && !r.deleted)
        counts.put(r.space, counts.getOrDefault(r.space, 0) + 1);
    List<Section> out = new ArrayList<>();
    for (Record r : sections.values()) out.add(new Section(r, counts.getOrDefault(r.space, 0)));
    return out;
  }

  public synchronized String name(UUID scope) {
    return require(scope).title;
  }

  public List<Record> list(UUID scope, boolean trash) {
    return documents(scope, Record.Kind.NOTE, trash);
  }

  public List<Record> diagrams(UUID scope, boolean trash) {
    return documents(scope, Record.Kind.DIAGRAM, trash);
  }

  /** A null kind selects all document types, always within one partition. */
  public synchronized List<Record> documents(UUID scope, Record.Kind kind, boolean trash) {
    List<Record> result = inCreationOrder(scope, kind, trash);
    result.sort((a, b) -> Long.compare(b.modified, a.modified));
    return result;
  }

  /** LinkedHashMap preserves the original insertion order even when a chapter is edited. */
  public synchronized List<Record> inCreationOrder(UUID scope, Record.Kind kind, boolean trash) {
    require(scope);
    List<Record> result = new ArrayList<>();
    for (Record r : documents.values())
      if ((kind == null || r.kind == kind) && r.space.equals(scope) && r.deleted == trash)
        result.add(r);
    return result;
  }

  public synchronized Record get(UUID scope, UUID id) {
    require(scope);
    Record r = documents.get(id);
    if (r != null && !scope.equals(r.space)) throw new SecurityException("Partition mismatch");
    return r;
  }

  public void section(UUID id, String name) throws IOException {
    Record old = sections.get(id);
    section(id, name, old == null ? null : old.art);
  }

  public void section(UUID id, String name, UUID art) throws IOException {
    if (name.trim().isEmpty()) throw new IllegalArgumentException("Missing partition name");
    commit(Record.section(id, name, art));
  }

  public void save(UUID scope, UUID id, String title, String body) throws IOException {
    save(scope, id, title, body, java.util.Collections.emptyList());
  }

  public void save(UUID scope, UUID id, String title, String body, List<Figure> figures)
      throws IOException {
    put(new Record(scope, id, title, body, System.currentTimeMillis(), false, figures, null, 0));
  }

  /** One typed create/update path for text, rich notes and graphs. */
  public void put(Record document) throws IOException {
    if (document.id == null
        || document.deleted
        || (document.kind != Record.Kind.NOTE && document.kind != Record.Kind.DIAGRAM))
      throw new IllegalArgumentException("Expected active document");
    Record old = get(document.space, document.id);
    if (old != null) {
      if (old.deleted) throw new IllegalStateException("Restore before editing");
      if (old.kind != document.kind)
        throw new IllegalArgumentException("Document type cannot change");
      if (old.sameContent(document)) return;
    }
    commit(document.version(System.currentTimeMillis(), false));
  }

  public void trash(UUID scope, UUID id, boolean trash) throws IOException {
    Record r = get(scope, id);
    if (r == null) throw new IllegalArgumentException("No such document");
    if (r.deleted != trash) commit(r.version(System.currentTimeMillis(), trash));
  }

  private Record require(UUID id) {
    Record r = sections.get(id);
    if (r == null || closed) throw new IllegalStateException("Missing partition");
    return r;
  }

  private synchronized void check(Record r) throws IOException {
    if (closed || r.space == null) throw new IOException("Invalid partition");
    if (r.art != null) checkPhoto(r.space, r.art);
    if (Record.GLOBAL.equals(r.space)) {
      if (r.id != null || r.strength < 5 || r.strength > 60 || !r.figures.isEmpty())
        throw new IOException("Bad wallpaper");
      return;
    }
    if (r.id == null) {
      if (r.title.trim().isEmpty() || r.deleted || !r.body.isEmpty())
        throw new IOException("Bad name");
    } else {
      if (r.art != null || r.strength != 0) throw new IOException("Unexpected document fields");
      int last = -1;
      for (Figure f : r.figures) {
        if (f.offset <= last
            || f.offset >= r.body.length()
            || r.body.charAt(f.offset) != Figure.OBJECT)
          throw new IOException("Bad inline image position");
        checkPhoto(r.space, f.image);
        last = f.offset;
      }
      Record prev = documents.get(r.id);
      if (!sections.containsKey(r.space)
          || (prev != null && (!prev.space.equals(r.space) || prev.kind != r.kind)))
        throw new IOException("Invalid ownership");
    }
  }

  private void checkPhoto(UUID scope, UUID image) throws IOException {
    if (!(store instanceof Pictures) || !((Pictures) store).belongs(scope, image))
      throw new IOException("Image does not belong to partition");
  }

  private synchronized void apply(Record r) {
    if (Record.GLOBAL.equals(r.space)) {
      paper = r;
      return;
    }
    if (r.id == null) sections.put(r.space, r);
    else {
      documents.put(r.id, r);
      revisions.put(r.space, revisions.getOrDefault(r.space, 0L) + 1);
    }
  }

  private void commit(Record r) throws IOException {
    check(r);
    if (readOnly()) throw new IOException("Read only");
    store.append(r);
    apply(r);
  }

  @Override
  public synchronized void close() {
    closed = true;
    revisions.clear();
    documents.clear();
    sections.clear();
    paper = Record.wallpaper(null, 25);
    store.close();
  }
}
