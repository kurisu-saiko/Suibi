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
  private Record paper=Record.wallpaper(null,25);
  public synchronized Record wallpaper(){return paper;}
  public void wallpaper(UUID image,int strength) throws IOException {
    if(strength<5||strength>60)throw new IllegalArgumentException();
    commit(Record.wallpaper(image,strength));
  }
  public synchronized UUID art(UUID section){return require(section).art;}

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
    public final UUID id,art;
    public final String name;
    public final int count;

    Section(Record r, int n) {
      id = r.space; art=r.art;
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
    Record old=sections.get(id);
    section(id,name,old==null?null:old.art);
  }

  public void section(UUID id,String name,UUID art)throws IOException {
    if (name.trim().isEmpty()) throw new IllegalArgumentException("Missing partition name");
    commit(Record.section(id, name, art));
  }

  public void save(UUID scope, UUID id, String title, String body) throws IOException {
    save(scope,id,title,body,java.util.Collections.emptyList());
  }
  public void save(UUID scope,UUID id,String title,String body,List<Figure> figures)throws IOException {
    if (id == null) throw new IllegalArgumentException();
    Record old = get(scope, id);
    if (old != null) {
      if (old.deleted) throw new IllegalStateException("Restore before editing");
      if (title.equals(old.title) && body.equals(old.body) && figures.equals(old.figures)) return;
    }
    commit(new Record(scope, id, title, body, System.currentTimeMillis(), false,figures,null,0));
  }

  public void trash(UUID scope, UUID id, boolean trash) throws IOException {
    Record r = get(scope, id);
    if (r == null) throw new IllegalArgumentException("No such note");
    if (r.deleted != trash)
      commit(new Record(scope, id, r.title, r.body, System.currentTimeMillis(), trash,r.figures,null,0));
  }

  private Record require(UUID id) {
    Record r = sections.get(id);
    if (r == null || closed) throw new IllegalStateException("Missing partition");
    return r;
  }

  private synchronized void check(Record r) throws IOException {
    if (closed || r.space == null) throw new IOException("Invalid partition");
    if(r.art!=null)checkPhoto(r.space,r.art);
    if(Record.GLOBAL.equals(r.space)){
      if(r.id!=null||r.strength<5||r.strength>60||!r.figures.isEmpty()) throw new IOException("Bad wallpaper");
      return;
    }
    if (r.id == null) {
      if (r.title.trim().isEmpty() || r.deleted || !r.body.isEmpty())
        throw new IOException("Bad name");
    } else {
      int last=-1;
      for(Figure f:r.figures){
        if(f.offset<=last || f.offset>=r.body.length() ||r.body.charAt(f.offset)!=Figure.OBJECT)
          throw new IOException("Bad inline image position");
        checkPhoto(r.space,f.image);
        last=f.offset;
      }
      Record prev = notes.get(r.id);
      if (!sections.containsKey(r.space) || (prev != null && !prev.space.equals(r.space)))
        throw new IOException("Invalid ownership");
    }
  }

  private void checkPhoto(UUID scope, UUID image) throws IOException{
    if(!(store instanceof Pictures) || !((Pictures)store).belongs(scope,image))
      throw new IOException("Image does not belong to partition");
  }

  private synchronized void apply(Record r) {
    if(Record.GLOBAL.equals(r.space)){paper=r;return;}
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
