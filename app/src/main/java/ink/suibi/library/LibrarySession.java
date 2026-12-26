package ink.suibi.library;

import ink.suibi.domain.Book;
import ink.suibi.domain.Record;
import ink.suibi.index.ContentIndex;
import ink.suibi.vault.EncryptedStore;
import ink.suibi.vault.Storage;
import java.io.IOException;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Owns one unlocked book, its transient index and write recovery. Operated on a single writer. */
public final class LibrarySession implements AutoCloseable {
  // Only sealed drafts may survive an automatic lock. Never keep their contents or the key.
  private static final Map<String, byte[]> interrupted = new ConcurrentHashMap<>();
  public final EncryptedStore store;
  public final Book book;
  public final String path;
  public final ChapterIndex chapters;
  public final ContentIndex index;

  public LibrarySession(Storage source, char[] key, boolean create, String path)
      throws IOException {
    store = create ? EncryptedStore.create(source, key) : EncryptedStore.unlock(source, key);
    this.path = path;
    book = new Book(store);
    chapters = new ChapterIndex(book);
    index = new ContentIndex(book, chapters::parse);
    try {
      for (Book.Section s : book.sections()) index.prepare(s.id);
    } catch (RuntimeException e) {
      close();
      throw e;
    }
  }

  public static boolean hasDraft(String path) {
    return interrupted.containsKey(path);
  }

  public Record recover() {
    byte[] held = interrupted.get(path);
    if (held == null) return null;
    try {
      Record draft = store.recoverDraft(held);
      if (book.sections().stream().anyMatch(s -> s.id.equals(draft.space))) return draft;
    } catch (IOException ignored) {
      /* A different vault at the same path. */
    }
    return null;
  }

  public void commit(Record record, boolean trash) throws IOException {
    Record previous = book.get(record.space, record.id);
    if (previous != null && previous.deleted) return;
    book.put(record);
    if (trash) book.trash(record.space, record.id, true);
    interrupted.remove(path);
    index.prepare(record.space);
  }

  public boolean finish(Record pending) {
    try {
      if (pending != null) commit(pending, false);
      return true;
    } catch (Exception failure) {
      try {
        interrupted.put(path, store.protectDraft(pending));
      } catch (Exception ignored) {
        /* The last committed version remains untouched. */
      }
      return false;
    } finally {
      close();
    }
  }

  @Override
  public void close() {
    index.close();
    chapters.clear();
    book.close();
  }
}
