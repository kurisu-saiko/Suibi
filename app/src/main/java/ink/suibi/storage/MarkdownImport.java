package ink.suibi.storage;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.OpenableColumns;
import ink.suibi.domain.Record;
import ink.suibi.text.MarkdownFile;
import java.io.*;
import java.util.List;
import java.util.UUID;

/** One-shot, user-selected local content. No persistent URI grant and no resource fetching. */
public final class MarkdownImport {
  private MarkdownImport() {}

  public static final int REQUEST = 44;
  private static final String STORAGE = "com.android.externalstorage.documents";
  private static final String DOWNLOADS = "com.android.providers.downloads.documents";
  private static final String MEDIA = "com.android.providers.media.documents";

  public static Intent picker() {
    return new Intent(Intent.ACTION_OPEN_DOCUMENT)
        .addCategory(Intent.CATEGORY_OPENABLE)
        .setType("*/*")
        .putExtra(Intent.EXTRA_LOCAL_ONLY, true)
        .putExtra(
            DocumentsContract.EXTRA_INITIAL_URI,
            DocumentsContract.buildDocumentUri(STORAGE, "primary:Download"))
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
  }

  public static boolean local(Uri uri) {
    if (uri == null || !"content".equals(uri.getScheme())) return false;
    String authority = uri.getAuthority();
    // Some system pickers return a MediaStore item instead of a DocumentsProvider URI.
    // Do not accept media picker, cloud, collection, or arbitrary file manager paths.
    if ("media".equals(authority)) {
      List<String> path = uri.getPathSegments();
      return path.size() == 3
          && ("external_primary".equals(path.get(0)) || "external".equals(path.get(0)))
          && ("file".equals(path.get(1)) || "downloads".equals(path.get(1)))
          && path.get(2).matches("[0-9]+");
    }
    if (!STORAGE.equals(authority) && !DOWNLOADS.equals(authority) && !MEDIA.equals(authority))
      return false;
    try {
      String id = DocumentsContract.getDocumentId(uri);
      if (DOWNLOADS.equals(authority)) return !id.isEmpty();
      if (MEDIA.equals(authority)) return id.matches("document:[0-9]+");
      return id.startsWith("primary:") && id.length() > "primary:".length();
    } catch (IllegalArgumentException bad) {
      return false;
    }
  }

  private static String name(ContentResolver resolver, Uri uri) {
    try (Cursor c =
        resolver.query(uri, new String[] {OpenableColumns.DISPLAY_NAME}, null, null, null)) {
      if (c != null && c.moveToFirst()) {
        int column = c.getColumnIndex(OpenableColumns.DISPLAY_NAME);
        String name = column < 0 ? null : c.getString(column);
        if (name != null && !name.trim().isEmpty()) return name;
      }
    }
    if (STORAGE.equals(uri.getAuthority())) {
      String path = DocumentsContract.getDocumentId(uri).substring("primary:".length());
      return path.substring(path.lastIndexOf('/') + 1);
    }
    return null;
  }

  public static Record read(ContentResolver resolver, Uri uri, UUID section) throws IOException {
    if (!local(uri)) throw new IOException("无法确认文件来自本机。请从系统文件选择器侧栏进入「内部存储」或「下载」重选");
    final String filename;
    try {
      filename = name(resolver, uri);
    } catch (SecurityException e) {
      throw denied(e);
    } catch (RuntimeException e) {
      throw new IOException("无法读取文件信息，请从系统文件选择器重选", e);
    }
    if (filename == null) throw new IOException("无法取得文件名，请从系统文件选择器的「下载」目录重选");
    try (InputStream in = resolver.openInputStream(uri)) {
      MarkdownFile item = MarkdownFile.read(filename, in);
      return new Record(
          section, UUID.randomUUID(), item.title, item.source, System.currentTimeMillis(), false);
    } catch (MarkdownFile.Invalid e) {
      throw e;
    } catch (SecurityException e) {
      throw denied(e);
    } catch (FileNotFoundException e) {
      throw new IOException("找不到所选文件，请确认文件仍在本机并重新选择", e);
    } catch (IOException | RuntimeException e) {
      throw new IOException("文件读取失败，请检查文件能否在本机打开", e);
    }
  }

  private static IOException denied(SecurityException cause) {
    return new IOException("未获得读取权限，请重新选择文件并授权", cause);
  }
}
