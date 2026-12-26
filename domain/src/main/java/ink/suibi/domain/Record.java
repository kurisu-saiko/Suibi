package ink.suibi.domain;

import java.util.UUID;

/** Immutable change. A partition has no note ID. No cleartext goes into filenames. */
public final class Record {
  public final UUID space, id;
  public final String title, body;
  public final long modified;
  public final boolean deleted;

  public Record(UUID space, UUID id, String title, String body, long modified, boolean deleted) {
    this.space = space;
    this.id = id;
    this.title = title;
    this.body = body;
    this.modified = modified;
    this.deleted = deleted;
  }

  public static Record section(UUID id, String name) {
    return new Record(id, null, name.trim(), "", System.currentTimeMillis(), false);
  }
}
