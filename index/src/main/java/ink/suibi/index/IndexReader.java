package ink.suibi.index;

import java.util.List;
import java.util.UUID;

/** Read-only contract for consumers. A request always names its partition. */
public interface IndexReader {
  List<Entry> lookup(UUID scope, String kind, String exact);

  List<Entry> lookup(UUID scope, UUID document, String kind, String exact);

  List<Entry> serial(UUID scope, UUID document, String exact);

  List<Entry> entries(UUID scope, UUID document);

  Entry row(UUID scope, UUID document, int oneBased);

  Entry markdownRow(UUID scope, UUID document, int table, int oneBased);

  Entry describe(UUID scope, Entry.Ref ref);

  Entry.Extract read(UUID scope, Entry.Ref ref);
}
