package ink.suibi.storage;

import android.content.ContentResolver;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import android.system.ErrnoException;
import android.system.Os;
import ink.suibi.vault.Storage;
import ink.suibi.vault.VaultDirectory;
import ink.suibi.vault.VaultDirectory.Slot;
import java.io.FileDescriptor;
import java.io.IOException;

/** Only the built-in primary local volume is supported. No cloud document providers. */
public final class FolderStorage implements Storage {
  private static final String AUTHORITY = "com.android.externalstorage.documents";
  public static final String NAME = "vault.enc";
  private final ContentResolver resolver;
  private final Uri document;
  private final Directory directory;

  public static Intent picker() {
    return new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE)
        .putExtra(Intent.EXTRA_LOCAL_ONLY, true)
        .putExtra(
            DocumentsContract.EXTRA_INITIAL_URI,
            DocumentsContract.buildDocumentUri(AUTHORITY, "primary:Documents"))
        .addFlags(
            Intent.FLAG_GRANT_READ_URI_PERMISSION
                | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
  }

  public static boolean local(Uri tree) {
    if (tree == null
        || !"content".equals(tree.getScheme())
        || !AUTHORITY.equals(tree.getAuthority())
        || !DocumentsContract.isTreeUri(tree)) return false;
    String path = DocumentsContract.getTreeDocumentId(tree);
    return path.startsWith("primary:") && path.length() > 8;
  }

  public static String label(Uri tree) {
    return local(tree) ? DocumentsContract.getTreeDocumentId(tree).substring(8) : "";
  }

  public static class AlreadyExists extends IOException {}

  public static class Missing extends IOException {}

  /** Inspect a proposed copy destination without running recovery or renaming any file. */
  public static VaultDirectory destination(ContentResolver resolver, Uri tree) {
    if (!local(tree)) throw new SecurityException();
    return new Directory(resolver, tree);
  }

  private static Uri find(ContentResolver r, Uri tree, Slot slot) throws IOException {
    if (!local(tree)) throw new SecurityException();
    Uri children =
        DocumentsContract.buildChildDocumentsUriUsingTree(
            tree, DocumentsContract.getTreeDocumentId(tree));
    Uri result = null;
    try (Cursor c =
        r.query(
            children,
            new String[] {
              Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE
            },
            null,
            null,
            null)) {
      if (c == null) throw new IOException("Unavailable folder");
      while (c.moveToNext()) {
        if (!slot.name.equalsIgnoreCase(c.getString(1))) continue;
        if (result != null || Document.MIME_TYPE_DIR.equals(c.getString(2)))
          throw new AlreadyExists();
        result = DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0));
      }
    }
    return result;
  }

  public static FolderStorage choose(ContentResolver r, Uri tree, boolean create)
      throws IOException {
    if (!local(tree)) throw new SecurityException();
    Directory d = new Directory(r, tree);
    d.recover();
    if (create && d.exists(Slot.STAGING)) throw new AlreadyExists();
    return d.file(Slot.CURRENT, create);
  }

  private static final class Directory implements VaultDirectory {
    final ContentResolver resolver;
    final Uri tree;

    Directory(ContentResolver resolver, Uri tree) {
      this.resolver = resolver;
      this.tree = tree;
    }

    public boolean exists(Slot slot) throws IOException {
      return find(resolver, tree, slot) != null;
    }

    public FolderStorage file(Slot slot, boolean create) throws IOException {
      Uri file = find(resolver, tree, slot);
      if (create) {
        if (file != null) throw new AlreadyExists();
        Uri dir =
            DocumentsContract.buildDocumentUriUsingTree(
                tree, DocumentsContract.getTreeDocumentId(tree));
        file =
            DocumentsContract.createDocument(resolver, dir, "application/octet-stream", slot.name);
        if (file == null || !file.equals(find(resolver, tree, slot)))
          throw new IOException("Cannot create vault");
      }
      if (file == null) throw new Missing();
      return new FolderStorage(this, file);
    }

    public void move(Slot from, Slot to) throws IOException {
      if (exists(to)) throw new AlreadyExists();
      Uri doc = file(from, false).document;
      Uri renamed = DocumentsContract.renameDocument(resolver, doc, to.name);
      if (renamed == null || exists(from) || !exists(to)) throw new IOException("Cannot rename");
    }

    public void remove(Slot slot) throws IOException {
      if (slot == Slot.CURRENT) throw new IOException("Cannot remove live vault");
      if (!DocumentsContract.deleteDocument(resolver, file(slot, false).document) || exists(slot))
        throw new IOException("Cannot clean up temporary file");
    }
  }

  private FolderStorage(Directory d, Uri doc) {
    this.directory = d;
    this.resolver = d.resolver;
    this.document = doc;
  }

  public boolean hasTemporaryFiles() throws IOException {
    return directory.exists(Slot.ORIGINAL) || directory.exists(Slot.STAGING);
  }

  @Override
  public VaultDirectory directory() {
    return directory;
  }

  @Override
  public Access open(boolean write) throws IOException {
    // 'rw' deliberately avoids truncation. No sequential-only remote providers.
    ParcelFileDescriptor pfd = resolver.openFileDescriptor(document, write ? "rw" : "r");
    if (pfd == null) throw new IOException("Cannot open vault");
    return new Access() {
      final FileDescriptor fd = pfd.getFileDescriptor();

      @Override
      public long size() throws IOException {
        try {
          return Os.fstat(fd).st_size;
        } catch (ErrnoException e) {
          throw new IOException(e);
        }
      }

      @Override
      public void read(long pos, byte[] data) throws IOException {
        transfer(pos, data, false);
      }

      @Override
      public void write(long pos, byte[] data) throws IOException {
        if (!write || size() != pos) throw new IOException("Vault changed");
        transfer(pos, data, true);
      }

      private void transfer(long start, byte[] bytes, boolean writing) throws IOException {
        int offset = 0;
        try {
          while (offset < bytes.length) {
            int len = bytes.length - offset;
            int n =
                writing
                    ? Os.pwrite(fd, bytes, offset, len, start + offset)
                    : Os.pread(fd, bytes, offset, len, start + offset);
            if (n < 1) throw new IOException("Incomplete transfer");
            offset += n;
          }
        } catch (ErrnoException e) {
          throw new IOException(e);
        }
      }

      @Override
      public void sync() throws IOException {
        try {
          Os.fsync(fd);
        } catch (ErrnoException e) {
          throw new IOException(e);
        }
      }

      @Override
      public void close() throws IOException {
        pfd.close();
      }
    };
  }
}
