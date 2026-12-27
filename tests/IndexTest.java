package ink.suibi.tests;

import static ink.suibi.tests.BookTest.*;
import static ink.suibi.vault.VaultDirectory.Slot.*;

import ink.suibi.domain.*;
import ink.suibi.domain.Record;
import ink.suibi.index.*;
import ink.suibi.index.Entry.*;
import ink.suibi.text.Reading;
import ink.suibi.vault.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

public final class IndexTest {
  private static UUID id() {
    return UUID.randomUUID();
  }

  private static Record sheet(UUID space, UUID doc, String title, Table t, IndexMark... labels) {
    return Record.diagram(
            space, doc, title, Diagram.chart(Chart.backed(Chart.Style.TABLE, t)), 1, false)
        .withMarks(Arrays.asList(labels));
  }

  private static IndexMark mark(
      IndexMark.Target type, UUID target, String kind, String name, String aliases) {
    return new IndexMark(id(), type, target, 0, 0, kind, name, aliases);
  }

  private static Table cast() {
    List<Table.Column> cols = new ArrayList<>();
    for (String title : new String[] {"编号", "姓名", "别名", "身份", "外貌", "类型"})
      cols.add(new Table.Column(id(), title));
    List<Table.Row> rows = new ArrayList<>();
    for (int i = 1; i <= 1000; i++) {
      Map<UUID, String> data = new LinkedHashMap<>();
      data.put(cols.get(0).id, String.format(Locale.ROOT, "%04d", i));
      data.put(cols.get(1).id, i == 17 || i == 81 ? "林夕" : "姓名" + i);
      if (i == 17) data.put(cols.get(2).id, "小林、夜莺，Ray");
      data.put(cols.get(3).id, "身份" + i);
      data.put(cols.get(4).id, "样貌" + i);
      if (i == 89) data.put(cols.get(5).id, "道具");
      rows.add(new Table.Row(id(), data));
    }
    return new Table(cols, rows);
  }

  private static void large() throws Exception {
    try (Book book = new Book(new InMemory());
        ContentIndex index = new ContentIndex(book)) {
      book.section(a, "桑城");
      book.section(b, "新城");
      UUID doc = id();
      Table t = cast();
      book.put(sheet(a, doc, "人设表", t));
      index.prepare(a);
      check(index.entries(a, doc).size() == 1001);
      check(index.lookup(a, "角色", "林夕").size() == 2);
      check(index.lookup(b, "角色", "林夕").isEmpty());
      check(index.lookup(a, "角色", "林").isEmpty());
      Entry e = index.lookup(a, "角色", "夜莺").get(0);
      check(e.kindSource == KindSource.DOCUMENT_TITLE && !e.manual);
      check(index.row(a, doc, 89).kindSource == KindSource.TYPE_COLUMN);
      check(e.ref.part == Part.ROW && e.number == 17 && e.serial.equals("0017"));
      check(e.ref.target.equals(t.rows.get(16).id));
      check(index.lookup(a, "角色", " ＲＡＹ ").get(0) == e);
      check(index.lookup(a, doc, "角色", "0017").get(0) == e);
      check(index.lookup(a, id(), "角色", "0017").isEmpty());
      check(index.serial(a, doc, "0017").get(0) == e && index.serial(a, doc, "林夕").isEmpty());
      check(index.serial(a, doc, "17").isEmpty());
      check(Ref.parse(e.ref.toString()).equals(e.ref));
      fails(IllegalArgumentException.class, () -> Ref.parse("v2/" + e.ref));
      fails(IllegalArgumentException.class, () -> IndexMark.Target.fromCode(0));
      check(index.lookup(a, "道具", "姓名89").size() == 1);
      check(index.row(a, doc, 17) == e && index.row(a, doc, 0) == null);
      check(index.row(a, doc, 81).ref.target != e.ref.target);
      Extract data = index.read(a, e.ref);
      check(data.fields.size() == 6 && data.text.equals("林夕"));
      check(data.field(t.columns.get(4).id).equals("样貌17"));
      check(data.field(id()) == null);
      fails(SecurityException.class, () -> index.read(b, e.ref));
      fails(SecurityException.class, () -> index.describe(b, e.ref));
      fails(UnsupportedOperationException.class, () -> data.fields.clear());
      check(index.entries(b, doc).isEmpty());
      check(index.row(b, doc, 17) == null);
      check(index.read(b, new Ref(b, doc, Part.ROW, e.ref.target)) == null);
      check(index.read(a, new Ref(a, doc, Part.NODE, e.ref.target)) == null);
      for (int i = 0; i < 10000; i++) {
        if (index.lookup(a, "角色", "小林").get(0) != e || index.row(a, doc, 17) != e)
          throw new AssertionError("Unexpected rebuild");
      }
      t = t.moveRow(16, 905).set(905, 1, "林沐").set(905, 2, "晚风").set(905, 4, "灰衣").rename(4, "形象");
      book.put(sheet(a, doc, "更名人设表", t));
      Extract after = index.read(a, e.ref);
      check(after.entry.number == 906 && after.entry.source.equals("更名人设表"));
      check(after.entry.name.equals("林沐") && after.field(t.columns.get(4).id).equals("灰衣"));
      check(after.fields.get(4).name.equals("形象"));
      check(index.lookup(a, null, "夜莺").isEmpty() && index.lookup(a, null, "林夕").size() == 1);
      check(index.row(a, doc, 906).ref.equals(e.ref) && !index.row(a, doc, 17).ref.equals(e.ref));
      book.trash(a, doc, true);
      check(index.read(a, e.ref) == null && index.entries(a, null).isEmpty());
      book.trash(a, doc, false);
      check(index.describe(a, e.ref).number == 906);
      book.put(sheet(a, doc, "人设表", t.removeRow(905)));
      check(index.read(a, e.ref) == null && index.row(a, doc, 906) != null);
      check(index.lookup(a, null, "晚风").isEmpty());
      index.close();
      fails(IllegalStateException.class, () -> index.read(a, e.ref));
    }
  }

  private static void markdown() throws Exception {
    final int[] parses = {0};
    try (Book book = new Book(new InMemory());
        ContentIndex index =
            new ContentIndex(
                book,
                r -> {
                  parses[0]++;
                  return Reading.parse(r.body);
                })) {
      book.section(a, "远行");
      String body =
          "# 【主线】归途\n\n"
              + "过河。\n\n"
              + "## 伏笔：旧桥\n\n"
              + "石板刻字。\n\n"
              + "# 【时间点：初雪】\n\n"
              + "冬至。\n\n"
              + "| 序号 | 姓名 | 别名 | 特征 |\n"
              + "|---|---|---|---|\n"
              + "| 007 | **秋白** | 秋、白 | 蓝\\|灰 |\n"
              + "| 008 | 顾岩 | 石头 | 长发 |\n\n"
              + "|名称|类型|\n"
              + "|---|---|\n"
              + "|铜铃|道具|\n";
      book.save(a, note, "细纲", body);
      Entry main = index.lookup(a, "主线", "归途").get(0);
      check(main.kindSource == KindSource.PREFIX && !main.manual);
      String passage = index.read(a, main.ref).text;
      check(passage.contains("石板刻字") && !passage.contains("冬至"));
      String clue = index.read(a, index.lookup(a, "伏笔", "旧桥").get(0).ref).text;
      check(clue.contains("石板刻字") && !clue.contains("过河") && !clue.contains("冬至"));
      check(index.lookup(a, "时间点", "初雪").size() == 1);
      Entry row = index.lookup(a, "角色", "秋白").get(0);
      check(row.kindSource == KindSource.NAME_HEADER && !row.manual);
      check(row.serial.equals("007") && row.ref.part == Part.MARKDOWN_ROW);
      check(index.lookup(a, null, "白").get(0) == row && index.lookup(a, "角色", "007").get(0) == row);
      check(index.markdownRow(a, note, 1, 1) == row && index.row(a, note, 1) == null);
      Extract x = index.read(a, row.ref);
      check(x.fields.get(3).value.equals("蓝|灰"));
      check(x.fields.get(1).value.equals("秋白") && x.fields.size() == 4);
      check(index.markdownRow(a, note, 2, 1) == index.lookup(a, "道具", "铜铃").get(0));
      check(index.markdownRow(a, note, 1, 2).name.equals("顾岩"));
      check(index.markdownRow(a, note, 0, 1) == null);
      check(parses[0] == 1);
      book.save(a, id(), "插曲", "阴天");
      check(index.describe(a, row.ref) == row && parses[0] == 2);
      book.save(a, note, "改名", body.replace("秋白", "白露"));
      check(index.read(a, row.ref) == null && parses[0] == 3);
      check(index.lookup(a, "角色", "白露").size() == 1);
    }
  }

  private static void writing() throws Exception {
    try (Book book = new Book(new InMemory());
        ContentIndex index = new ContentIndex(book)) {
      book.section(a, "社区走访");
      book.save(a, note, "周记", "下周再访，记得带上旧照片。");
      List<Entry> plain = index.entries(a, note);
      check(plain.size() == 1 && plain.get(0).ref.part == Part.DOCUMENT);
      check(plain.get(0).kindSource == KindSource.STRUCTURE);
      UUID doc = id();
      String text =
          "## 【线索】旧照片\n\n|编号|姓名|类型|负责|\n|---|---|---|---|\n"
              + "|0017|林夕||采访|\n|0081|林夕|角色|摄影|\n\n## 后记\n\n|名称|用途|\n|---|---|\n|相册|展示|\n";
      book.save(a, doc, "采访通讯录", text);
      Entry first = index.serial(a, doc, "0017").get(0);
      Entry second = index.serial(a, doc, "0081").get(0);
      check(index.lookup(a, "角色", "林夕").size() == 2);
      check(first.kindSource == KindSource.NAME_HEADER && !first.manual);
      check(second.kindSource == KindSource.TYPE_COLUMN && !second.manual);
      check(!first.ref.equals(second.ref) && index.serial(a, doc, "17").isEmpty());
      check(index.read(a, second.ref).fields.get(3).value.equals("摄影"));
      check(index.lookup(a, "线索", "旧照片").get(0).kindSource == KindSource.PREFIX);
      check(index.lookup(a, "小节", "后记").get(0).kindSource == KindSource.STRUCTURE);
      check(index.markdownRow(a, doc, 2, 1).kindSource == KindSource.STRUCTURE);
      book.save(a, doc, "活动地点", text);
      check(index.describe(a, first.ref).kindSource == KindSource.DOCUMENT_TITLE);
      check(index.describe(a, first.ref).kind.equals("地点"));
      check(index.describe(a, second.ref).kindSource == KindSource.TYPE_COLUMN);
      check(index.describe(a, second.ref).kind.equals("角色"));
      book.save(a, doc, "采访通讯录", text.replace("摄影", "校对"));
      check(index.describe(a, first.ref).kindSource == KindSource.NAME_HEADER);
      check(index.describe(a, second.ref) == null);
      check(
          index.read(a, index.serial(a, doc, "0081").get(0).ref).fields.get(3).value.equals("校对"));
    }
  }

  private static void persisted() throws Exception {
    RotationTest.Fileset dir = new RotationTest.Fileset(Files.createTempDirectory("suibi-index"));
    try {
      FileStorage file = dir.file(CURRENT, true);
      UUID tab = id(), map = id(), edge = id(), n1 = id(), n2 = id();
      Table t =
          new Chart(Chart.Style.TABLE, Collections.emptyList())
              .table
              .set(2, 0, "125")
              .set(2, 2, "鸢尾花")
              .set(1, 2, "怀表");
      IndexMark col = mark(IndexMark.Target.COLUMN, t.columns.get(2).id, "道具", "", "");
      IndexMark row = mark(IndexMark.Target.ROW, t.rows.get(2).id, "线索", "遗物", "花瓣");
      IndexMark node = mark(IndexMark.Target.NODE, n1, "地点", "高塔", "观星楼");
      IndexMark link = mark(IndexMark.Target.EDGE, edge, "主线", "相识", "");
      String body = "句首藏在墙后的信句尾";
      IndexMark line = new IndexMark(id(), IndexMark.Target.TEXT, null, 2, 8, "伏笔", "来信", "黄昏暗号");
      Ref ref = new Ref(a, note, Part.PASSAGE, line.id);
      Record marked =
          new Record(a, note, "一", body, 1, false).withMarks(Collections.singletonList(line));
      fails(IllegalArgumentException.class, () -> marked.withMarks(Arrays.asList(line, line)));
      fails(
          IllegalArgumentException.class,
          () -> marked.withMarks(Collections.singletonList(line.range(4, 99))));
      fails(IllegalArgumentException.class, () -> sheet(a, tab, "表", t.removeRow(2), row));
      fails(
          IllegalArgumentException.class,
          () ->
              sheet(
                  a,
                  tab,
                  "表",
                  t,
                  col,
                  mark(IndexMark.Target.COLUMN, t.columns.get(1).id, "角色", "", "")));
      Diagram.Node first =
          new Diagram.Node(n1, "塔楼", 0, 0, Diagram.Shape.TOPIC, Diagram.Tone.THEME);
      Diagram.Node second =
          new Diagram.Node(n2, "【时间点】子时", 45, 95, Diagram.Shape.TOPIC, Diagram.Tone.THEME);
      Diagram diagram =
          new Diagram(
              Diagram.Model.MIND_MAP,
              Arrays.asList(first, second),
              Collections.singletonList(new Diagram.Edge(edge, n1, n2, "相遇")));
      EncryptedStore active = EncryptedStore.create(file, TEST.toCharArray());
      try (Book book = new Book(active);
          ContentIndex index = new ContentIndex(book)) {
        book.section(a, "卷一");
        book.put(marked);
        book.put(sheet(a, tab, "物证", t, col, row));
        book.put(
            Record.diagram(a, map, "线索图", diagram, 1, false).withMarks(Arrays.asList(node, link)));
        check(index.read(a, ref).text.equals("藏在墙后的信"));
        check(
            index.describe(a, ref).kindSource == KindSource.MARK && index.describe(a, ref).manual);
        check(index.lookup(a, "伏笔", "黄昏暗号").size() == 1);
        check(index.row(a, tab, 1) == null && index.row(a, tab, 2).kind.equals("道具"));
        check(index.lookup(a, "道具", "怀表").get(0).number == 2);
        check(index.lookup(a, "线索", "花瓣").get(0).number == 3);
        check(index.lookup(a, "线索", "鸢尾花").get(0).name.equals("遗物"));
        check(active.recoverDraft(active.protectDraft(marked)).marks.get(0).id.equals(line.id));
        String raw = new String(Files.readAllBytes(file.file), StandardCharsets.UTF_8);
        check(!raw.contains("黄昏暗号") && !raw.contains("观星楼") && !raw.contains("鸢尾花"));
        KeyChange.replace(active, TEST.toCharArray(), RotationTest.NEW_KEY.toCharArray());
      }
      try (Book book = new Book(EncryptedStore.unlock(file, RotationTest.NEW_KEY.toCharArray()));
          ContentIndex index = new ContentIndex(book)) {
        check(!book.readOnly() && index.read(a, ref).text.equals("藏在墙后的信"));
        check(index.row(a, tab, 3).ref.target.equals(t.rows.get(2).id));
        check(
            index.row(a, tab, 2).kindSource == KindSource.INDEX_COLUMN
                && index.row(a, tab, 2).manual);
        check(index.row(a, tab, 3).kindSource == KindSource.MARK && index.row(a, tab, 3).manual);
        check(index.lookup(a, "道具", "怀表").size() == 1 && index.lookup(a, "线索", "花瓣").size() == 1);
        Entry tower = index.lookup(a, "地点", "观星楼").get(0);
        Entry time = index.lookup(a, "时间点", "子时").get(0);
        Entry route = index.lookup(a, "主线", "相识").get(0);
        check(tower.kindSource == KindSource.MARK && route.kindSource == KindSource.MARK);
        check(time.kindSource == KindSource.PREFIX && !time.manual);
        check(index.read(a, tower.ref).related.equals(Collections.singletonList(route.ref)));
        Extract result = index.read(a, route.ref);
        check(result.related.equals(Arrays.asList(tower.ref, time.ref)));
        check(result.text.contains("→") && result.text.contains("相遇"));
        check(index.lookup(a, null, "塔楼").size() == 1);
        UUID bar = id();
        Chart.Datum datum = new Chart.Datum(id(), "药草", "3");
        Chart chart = new Chart(Chart.Style.BAR, Collections.singletonList(datum));
        book.put(Record.diagram(a, bar, "道具数量", Diagram.chart(chart), 1, false));
        Ref key = index.row(a, bar, 1).ref;
        check(index.read(a, key).fields.get(1).value.equals("3"));
        book.put(
            Record.diagram(a, bar, "道具数量", Diagram.chart(chart.with(Chart.Style.TABLE)), 1, false));
        check(index.read(a, key).entry.name.equals("药草"));
        file.fail = true;
        long rev = book.revision(a);
        fails(java.io.IOException.class, () -> book.trash(a, note, true));
        check(book.revision(a) == rev && index.read(a, ref) != null);
      }
    } finally {
      dir.dispose();
    }
  }

  public static void main(String[] args) throws Exception {
    large();
    markdown();
    writing();
    persisted();
    System.out.println("IndexTest OK (" + assertions + " assertions)");
  }
}
