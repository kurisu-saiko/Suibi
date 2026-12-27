package ink.suibi.ui.reading;

import ink.suibi.index.Entry;
import ink.suibi.index.Entry.KindSource;

/** Presentation only. Queries and filters always use the original kind. */
final class EntryLabels {
  private EntryLabels() {}

  static boolean inferred(Entry e) {
    return e.kindSource == KindSource.NAME_HEADER || e.kindSource == KindSource.DOCUMENT_TITLE;
  }

  static String label(Entry e) {
    return inferred(e) ? "表格行" : e.kind;
  }

  static String explanation(Entry e) {
    switch (e.kindSource) {
      case DOCUMENT_TITLE:
        return "根据文档标题推断为「" + e.kind + "」";
      case NAME_HEADER:
        return "根据表头推断为「" + e.kind + "」";
      case TYPE_COLUMN:
        return "类型来自表格中的类型列";
      case INDEX_COLUMN:
        return "类型来自指定的索引列";
      case PREFIX:
        return e.ref.part == Entry.Part.SECTION ? "类型来自小节标题" : "类型来自文字前缀";
      case MARK:
        return "已手动标记";
      default:
        return "";
    }
  }
}
