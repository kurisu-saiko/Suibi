package ink.suibi.storage;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import ink.suibi.domain.Record;
import ink.suibi.text.MarkdownFile;
import java.io.*;
import java.util.UUID;

/** One-shot, user-selected local content. No persistent URI grant and no resource fetching. */
public final class MarkdownImport {
  private MarkdownImport() {}

  public static final int REQUEST = 44;

  public static Intent picker() {
    return new Intent(Intent.ACTION_OPEN_DOCUMENT)
        .addCategory(Intent.CATEGORY_OPENABLE)
        .setType("*/*")
        .putExtra(Intent.EXTRA_LOCAL_ONLY, true)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
  }

  public static boolean local(Uri uri) {
    if (uri == null || !"content".equals(uri.getScheme())) return false;
    if ("com.android.providers.downloads.documents".equals(uri.getAuthority())) return true;
    if (!"com.android.externalstorage.documents".equals(uri.getAuthority())) return false;
    try {
      return DocumentsContract.getDocumentId(uri).startsWith("primary:");
    } catch (IllegalArgumentException bad) {
      return false;
    }
  }

  public static Record read(ContentResolver resolver, Uri uri, UUID section) throws IOException {
    if (!local(uri)) throw new IOException("请从手机内部存储或本机下载目录选择 Markdown 文件");
    String name = null;
    try (Cursor c =
        resolver.query(uri, new String[] {OpenableColumns.DISPLAY_NAME}, null, null, null)) {
      if (c != null && c.moveToFirst()) name = c.getString(0);
    }
    try (InputStream in = resolver.openInputStream(uri)) {
      MarkdownFile item = MarkdownFile.read(name, in);
      return new Record(
          section, UUID.randomUUID(), item.title, item.source, System.currentTimeMillis(), false);
    }
  }
}
