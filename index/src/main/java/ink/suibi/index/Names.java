package ink.suibi.index;

import ink.suibi.index.Entry.KindSource;
import java.util.*;

/** Only explicit labels and document conventions determine a topic. Never guess from the prose. */
public final class Names {
  public static final List<String> KINDS =
      Collections.unmodifiableList(
          Arrays.asList("角色", "道具", "时间点", "线索", "主线", "伏笔", "地点", "事件", "其他"));
  private static final String[][] LABELS = {
    {"角色", "人设", "人物", "姓名", "角色名", "人物名", "角色姓名", "姓名表"},
    {"道具", "物品", "物品名", "道具名", "装备"},
    {"时间点", "时间", "日期", "时间线", "时间轴"},
    {"线索"},
    {"主线", "主线剧情"},
    {"伏笔"},
    {"地点", "场景", "位置"},
    {"事件", "剧情"}
  };

  static String category(String value) {
    String label = value.trim();
    for (String[] row : LABELS) for (String name : row) if (name.equals(label)) return row[0];
    return null;
  }

  static String type(String text, String fallback) {
    for (String[] row : LABELS) for (String name : row) if (text.contains(name)) return row[0];
    return fallback;
  }

  static final class Label {
    final String kind, name;
    final KindSource source;

    Label(String kind, String name, KindSource source) {
      this.kind = kind;
      this.name = name;
      this.source = source;
    }
  }

  static Label split(String value, String fallback) {
    String v = value.trim();
    if (v.startsWith("【") || v.startsWith("[")) v = v.substring(1);
    int cut = -1;
    for (int i = 0; i < Math.min(v.length(), 8); i++)
      if ("】]:：|｜· ".indexOf(v.charAt(i)) >= 0) {
        cut = i;
        break;
      }
    if (cut > 0) {
      String category = category(v.substring(0, cut));
      if (category != null) {
        String label = v.substring(cut + 1).trim();
        int end = label.indexOf('】');
        if (end < 0) end = label.indexOf(']');
        if (end > 0) label = label.substring(0, end);
        if (!label.isEmpty()) return new Label(category, label, KindSource.PREFIX);
      }
    }
    return new Label(fallback, value.trim(), KindSource.STRUCTURE);
  }

  static List<String> aliases(String... lists) {
    Set<String> result = new LinkedHashSet<>();
    for (String list : lists)
      if (!list.isEmpty())
        for (String a : list.split("[,，、;；|｜\\r\\n]"))
          if (!a.trim().isEmpty()) result.add(a.trim());
    return new ArrayList<>(result);
  }

  static final class Columns {
    int name = -1, serial = -1, aliases = -1, kind = -1;
    final String category;
    final KindSource kindSource;

    Columns(List<String> headers, String title, int explicit) {
      String inferred = type(title, null);
      int best = 0;
      for (int i = 0; i < headers.size(); i++) {
        String h = ContentIndex.key(headers.get(i));
        if (Arrays.asList("序号", "编号", "id", "no.", "序列号", "角色编号", "物品编号", "道具编号").contains(h)) {
          serial = i;
          continue;
        }
        if (Arrays.asList("类别", "分类", "类型", "索引类型").contains(h)) {
          kind = i;
          continue;
        }
        if (Arrays.asList("别名", "别称", "又名", "化名", "昵称", "alias").contains(h)) {
          aliases = i;
          continue;
        }
        int rank =
            Arrays.asList("姓名", "角色名", "人物名", "物品名", "道具名", "角色姓名", "角色名称", "道具名称", "物品名称")
                    .contains(h)
                ? 4
                : Arrays.asList("名称", "名字", "标题", "name", "索引名").contains(h)
                    ? 3
                    : category(h) != null ? 2 : 1;
        if (rank > best) {
          best = rank;
          name = i;
        }
      }
      if (explicit >= 0) name = explicit;
      if (name < 0) name = 0;
      if (inferred != null) {
        category = inferred;
        kindSource = KindSource.DOCUMENT_TITLE;
      } else {
        String header = type(headers.get(name), null);
        category = header == null ? "表格行" : header;
        kindSource = header == null ? KindSource.STRUCTURE : KindSource.NAME_HEADER;
      }
    }
  }
}
