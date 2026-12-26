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
  private final Map<UUID, Record> notes = new LinkedHashMap<>();
  private volatile boolean closed;

  public Book(Store store) throws IOException {
    this.store = store;
    try {
      store.replay(
          r -> {
            check(r);
            apply(r);
          });
    } catch (IOException | RuntimeException e) {
      close();
      throw e;
    }
  }

  public static final class Section {
    public final UUID id;
    public final String name;
    public final int count;

    Section(Record r, int n) {
      id = r.space;
      name = r.title;
      count = n;
    }
  }

  public boolean readOnly() {
    return closed || store.readOnly();
  }

  public synchronized List<Section> sections() {
    Map<UUID, Integer> counts = new LinkedHashMap<>();
    for (Record r : notes.values())
      if (!r.deleted) counts.put(r.space, counts.getOrDefault(r.space, 0) + 1);
    List<Section> out = new ArrayList<>();
    for (Record r : sections.values()) out.add(new Section(r, counts.getOrDefault(r.space, 0)));
    return out;
  }

  public synchronized String name(UUID scope) {
    return require(scope).title;
  }

  public synchronized List<Record> list(UUID scope, boolean trash) {
    require(scope);
    List<Record> result = new ArrayList<>();
    for (Record r : notes.values()) if (r.space.equals(scope) && r.deleted == trash) result.add(r);
    result.sort((a, b) -> Long.compare(b.modified, a.modified));
    return result;
  }

  public synchronized Record get(UUID scope, UUID id) {
    require(scope);
    Record r = notes.get(id);
    if (r != null && !scope.equals(r.space)) throw new SecurityException("Partition mismatch");
    return r;
  }

  public void section(UUID id, String name) throws IOException {
    if (name.trim().isEmpty()) throw new IllegalArgumentException("Missing partition name");
    commit(Record.section(id, name));
  }

  public void save(UUID scope, UUID id, String title, String body) throws IOException {
    if (id == null) throw new IllegalArgumentException();
    Record old = get(scope, id);
    if (old != null) {
      if (old.deleted) throw new IllegalStateException("Restore before editing");
      if (title.equals(old.title) && body.equals(old.body)) return;
    }
    commit(new Record(scope, id, title, body, System.currentTimeMillis(), false));
  }

  public void trash(UUID scope, UUID id, boolean trash) throws IOException {
    Record r = get(scope, id);
    if (r == null) throw new IllegalArgumentException("No such note");
    if (r.deleted != trash)
      commit(new Record(scope, id, r.title, r.body, System.currentTimeMillis(), trash));
  }

  private Record require(UUID id) {
    Record r = sections.get(id);
    if (r == null || closed) throw new IllegalStateException("Missing partition");
    return r;
  }

  private synchronized void check(Record r) throws IOException {
    if (closed || r.space == null) throw new IOException("Invalid partition");
    if (r.id == null) {
      if (r.title.trim().isEmpty() || r.deleted || !r.body.isEmpty())
        throw new IOException("Bad name");
    } else {
      Record prev = notes.get(r.id);
      if (!sections.containsKey(r.space) || (prev != null && !prev.space.equals(r.space)))
        throw new IOException("Invalid ownership");
    }
  }

  private synchronized void apply(Record r) {
    if (r.id == null) sections.put(r.space, r);
    else notes.put(r.id, r);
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
    notes.clear();
    sections.clear();
    store.close();
  }
}
