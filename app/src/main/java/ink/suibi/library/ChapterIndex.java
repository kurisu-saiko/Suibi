package ink.suibi.library;

import ink.suibi.domain.Book;
import ink.suibi.domain.Record;
import ink.suibi.text.Reading;
import java.text.Collator;
import java.util.*;

/** Session-scoped index over immutable records. No paths or derived metadata are saved to disk. */
public final class ChapterIndex {
  public enum Order {
    CREATED,
    TITLE,
    MODIFIED
  }

  private final Book book;
  private final Map<Record, Reading.Summary> summaries =
      Collections.synchronizedMap(new WeakHashMap<>());

  public ChapterIndex(Book book) {
    this.book = book;
  }

  public Reading.Summary summary(Record note) {
    if (note.kind != Record.Kind.NOTE) throw new IllegalArgumentException("Expected a chapter");
    Reading.Summary cached = summaries.get(note);
    if (cached != null) return cached;
    return parse(note).summary;
  }

  Reading parse(Record note) {
    Reading value = Reading.parse(note.body);
    summaries.put(note, value.summary);
    return value;
  }

  void clear() {
    summaries.clear();
  }

  public void prepare() {
    for (Book.Section s : book.sections()) total(s.id);
  }

  public long total(UUID scope) {
    long words = 0;
    for (Record note : book.inCreationOrder(scope, Record.Kind.NOTE, false))
      words += summary(note).words;
    return words;
  }

  public static String title(Record record) {
    if (!record.title.trim().isEmpty()) return record.title.trim();
    String body = record.excerpt().trim();
    int split = body.indexOf('\n');
    if (split >= 0) body = body.substring(0, split);
    body = body.replaceFirst("^#{1,6}\\s+", "").trim();
    return body.isEmpty() ? "无标题" : body;
  }

  public List<Record> entries(UUID scope, Record.Kind kind, Order order) {
    if (order == Order.MODIFIED) return book.documents(scope, kind, false);
    List<Record> values = book.inCreationOrder(scope, kind, false);
    if (order == Order.TITLE) {
      Collator cmp = Collator.getInstance(Locale.CHINA);
      values.sort((a, b) -> cmp.compare(title(a), title(b)));
    }
    return values;
  }
}
