package ink.suibi.tests;

import static ink.suibi.tests.BookTest.*;

import ink.suibi.domain.Book;
import ink.suibi.domain.Chart;
import ink.suibi.domain.Diagram;
import ink.suibi.domain.Diagram.*;
import ink.suibi.domain.Record;
import ink.suibi.domain.Table;
import ink.suibi.domain.Viewport;
import ink.suibi.vault.EncryptedStore;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Domain and file tests independent of Android layout and touch dispatch. */
public final class DiagramTest {
  private static Record graph(UUID scope, UUID id, String title, Diagram diagram) {
    return Record.diagram(scope, id, title, diagram, 1, false);
  }

  public static void main(String[] args) throws Exception {
    viewport();
    tables();
    Diagram root = Diagram.start(Model.MIND_MAP, "主线");
    UUID start = root.nodes.keySet().iterator().next();
    Node branch =
        new Node(UUID.randomUUID(), "人物 🎨\n线索", 213.75, -301.25, Shape.DECISION, Tone.ROSE);
    Diagram tree = root.add(branch, start);
    Edge first = tree.edges.values().iterator().next();
    Diagram named = tree.link(first.label("暗线相遇"));
    check(root.edges.isEmpty() && tree.edges.size() == 1 && first.text.isEmpty());
    check(named.edges.get(first.id).text.equals("暗线相遇"));
    check(named.remove(start).edges.isEmpty() && named.remove(start).nodes.size() == 1);
    check(named.remove(first.id).nodes.size() == 2 && named.remove(first.id).edges.isEmpty());
    check(named.update(branch.move(13, -50)).nodes.get(branch.id).y == -50 && branch.y == -301.25);
    fails(UnsupportedOperationException.class, () -> named.nodes.clear());
    fails(IllegalArgumentException.class, () -> tree.add(branch, null));
    fails(
        IllegalArgumentException.class,
        () -> tree.link(new Edge(UUID.randomUUID(), start, branch.id, "")));
    fails(IllegalArgumentException.class, () -> new Edge(UUID.randomUUID(), start, start, ""));
    fails(
        IllegalArgumentException.class,
        () -> tree.link(new Edge(UUID.randomUUID(), start, UUID.randomUUID(), "")));
    fails(IllegalArgumentException.class, () -> branch.move(Double.NaN, 0));
    fails(IllegalArgumentException.class, () -> branch.move(0, Double.NEGATIVE_INFINITY));
    fails(IllegalArgumentException.class, () -> graph(a, note, "  ", root));
    Diagram flow =
        new Diagram(Model.MIND_MAP, named.nodes.values(), named.edges.values())
            .link(new Edge(UUID.randomUUID(), branch.id, start, "返回"));
    check(flow.edges.size() == 2 && first.directed);
    Edge backwards = first.reverse();
    check(
        backwards.to.equals(first.from)
            && backwards.from.equals(first.to)
            && backwards.id.equals(first.id));
    check(!first.toggle().label("没有箭头").directed);
    fails(IllegalArgumentException.class, () -> flow.link(first.reverse()));
    fails(IllegalArgumentException.class, () -> flow.link(first.toggle()));
    fails(
        IllegalArgumentException.class,
        () -> tree.link(first.toggle()).link(new Edge(UUID.randomUUID(), branch.id, start, "")));
    charts();
    Path path = Files.createTempFile("graph-test", ".enc");
    FileStorage file = new FileStorage(path);
    UUID id = UUID.randomUUID(), second = UUID.randomUUID();
    try {
      EncryptedStore store = EncryptedStore.create(file, TEST.toCharArray());
      try (Book book = new Book(store)) {
        book.section(a, "周末");
        book.section(b, "隔离");
        book.put(graph(a, id, "感情脉络", named));
        book.put(graph(a, second, "时间图", flow));
        book.put(graph(b, UUID.randomUUID(), "感情脉络", root));
        check(book.diagrams(a, false).size() == 2 && book.diagrams(b, false).size() == 1);
        check(book.sections().get(0).count == 0 && book.list(a, false).isEmpty());
        book.save(a, note, "文字", "同一库");
        check(book.documents(a, null, false).size() == 3 && book.list(a, false).size() == 1);
        check(
            book.get(a, id).kind == Record.Kind.DIAGRAM
                && book.get(a, note).kind == Record.Kind.NOTE);
        long before = Files.size(path);
        book.put(graph(a, id, "感情脉络", named));
        fails(SecurityException.class, () -> book.get(b, id));
        fails(SecurityException.class, () -> book.put(graph(b, id, "跨区", root)));
        fails(SecurityException.class, () -> book.trash(b, id, true));
        fails(IllegalArgumentException.class, () -> book.put(graph(a, note, "错误类型", flow)));
        fails(IllegalArgumentException.class, () -> book.save(a, id, "普通文章", ""));
        check(Files.size(path) == before);
        Record draft = store.recoverDraft(store.protectDraft(book.get(a, id)));
        check(draft.diagram.nodes.get(branch.id).text.equals(branch.text));
        book.trash(a, id, true);
        check(
            book.diagrams(a, true).size() == 1
                && book.list(a, true).isEmpty()
                && book.diagrams(b, true).isEmpty());
        fails(IllegalStateException.class, () -> book.put(graph(a, id, "锁定", root)));
      }
      String content = new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
      check(!content.contains("感情脉络") && !content.contains("暗线相遇") && !content.contains("人物"));
      try (Book book = reopen(file)) {
        book.trash(a, id, false);
        Diagram restored = book.get(a, id).diagram;
        check(
            restored.model == Model.MIND_MAP
                && book.get(a, second).diagram.model == Model.MIND_MAP);
        check(book.get(a, second).diagram.edges.size() == 2);
        Node n = restored.nodes.get(branch.id);
        check(
            n.tone == Tone.ROSE
                && n.shape == Shape.DECISION
                && n.x == 213.75
                && n.y == -301.25
                && n.text.equals(branch.text));
        check(
            restored.edges.get(first.id).from.equals(start)
                && restored.edges.get(first.id).text.equals("暗线相遇"));
        book.put(graph(a, id, "改名", restored.update(n.move(-1000, 300))));
        file.fail = true;
        fails(IOException.class, () -> book.put(graph(a, id, "中断", flow)));
        check(book.get(a, id).title.equals("改名"));
      }
      file.fail = false;
      try (Book book = reopen(file)) {
        check(book.readOnly() && book.get(a, id).diagram.nodes.get(branch.id).x == -1000);
        check(book.diagrams(a, false).size() == 2 && book.list(a, false).size() == 1);
      }
    } finally {
      Files.deleteIfExists(path);
    }
    Path unsupported = Files.createTempFile("graph-test-extension", ".enc");
    try {
      FileStorage disk = new FileStorage(unsupported);
      EncryptedStore store = EncryptedStore.create(disk, TEST.toCharArray());
      try (Book book = new Book(store)) {
        book.section(a, "有效分区");
        book.put(graph(a, id, "已确认", tree));
        // Simulate a later writer producing a record the current projection cannot accept.
        store.append(graph(b, id, "不属于该分区", flow));
      }
      byte[] intact = Files.readAllBytes(unsupported);
      try (Book book = reopen(disk)) {
        check(book.readOnly() && book.get(a, id).title.equals("已确认"));
        fails(IOException.class, () -> book.put(graph(a, id, "不可写", tree)));
        check(Arrays.equals(intact, Files.readAllBytes(unsupported)));
      }
    } finally {
      Files.deleteIfExists(unsupported);
    }
    try (Book book = new Book(new InMemory())) {
      book.section(a, "很多图");
      for (int i = 0; i < 2000; i++) book.put(graph(a, UUID.randomUUID(), "自由命名" + i, root));
      check(book.diagrams(a, false).size() == 2000 && book.sections().get(0).count == 0);
    }
    System.out.println("PASS diagrams: " + assertions + " assertions");
  }

  private static void charts() throws Exception {
    Chart.Datum one = new Chart.Datum(UUID.randomUUID(), "秘密数列甲", "12345.67890123456789");
    Chart.Datum two = new Chart.Datum(UUID.randomUUID(), "乙", "-4.0");
    Chart bar = Diagram.start(Model.CHART, "记录").chart.put(one).put(two);
    check(bar.style == Chart.Style.BAR && bar.data.size() == 2);
    check(bar.move(two.id, 0).data.get(0) == two && bar.data.get(0) == one);
    fails(IllegalArgumentException.class, () -> bar.with(Chart.Style.PIE));
    fails(IllegalArgumentException.class, () -> new Chart.Datum(one.id, "a", "NaN"));
    fails(IllegalArgumentException.class, () -> new Chart.Datum(one.id, "a", "1E9999"));
    fails(IllegalArgumentException.class, () -> new Chart.Datum(one.id, " ", "0"));
    fails(
        IllegalArgumentException.class, () -> new Chart(Chart.Style.LINE, Arrays.asList(one, one)));
    fails(UnsupportedOperationException.class, () -> bar.data.clear());
    Chart pie = bar.put(new Chart.Datum(two.id, "乙", "5")).with(Chart.Style.PIE);
    check(pie.data.size() == 2 && pie.indexOf(two.id) == 1 && pie.remove(two.id).data.size() == 1);
    Path path = Files.createTempFile("chart-v2", ".enc");
    FileStorage file = new FileStorage(path);
    try {
      EncryptedStore store = EncryptedStore.create(file, TEST.toCharArray());
      try (Book book = new Book(store)) {
        book.section(a, "图表");
        book.section(b, "独立");
        book.put(graph(a, note, "本月", Diagram.chart(bar)));
        book.put(graph(a, note, "本月", Diagram.chart(pie)));
        check(book.diagrams(b, false).isEmpty() && book.list(a, false).isEmpty());
        fails(SecurityException.class, () -> book.get(b, note));
        check(
            store.recoverDraft(store.protectDraft(book.get(a, note))).diagram.chart.style
                == Chart.Style.PIE);
        book.trash(a, note, true);
      }
      check(!new String(Files.readAllBytes(path), StandardCharsets.UTF_8).contains("秘密数列甲"));
      try (Book book = reopen(file)) {
        book.trash(a, note, false);
        Chart saved = book.get(a, note).diagram.chart;
        check(saved.style == Chart.Style.PIE && saved.data.get(0).id.equals(one.id));
        check(saved.data.get(0).value.equals(one.value) && saved.data.get(1).number().equals("5"));
      }
    } finally {
      Files.deleteIfExists(path);
    }
  }

  private static void tables() throws Exception {
    Table blank = new Chart(Chart.Style.TABLE, Collections.emptyList()).table;
    check(blank.rows.size() == 3 && blank.columns.size() == 3);
    Table t =
        blank
            .set(1, 0, "001")
            .set(1, 1, "3.50")
            .set(1, 2, "雨 🌙\n  文本  ")
            .rename(2, "天气")
            .addColumn("地点")
            .set(1, 3, "  东湖  ")
            .addRow()
            .set(2, 0, "周二")
            .set(2, 1, "-1");
    check(blank.get(1, 0).isEmpty() && t.rows.size() == 4 && t.columns.size() == 4);
    check(t.columns.get(2).id.equals(blank.columns.get(2).id));
    check(t.get(1, 0).equals("001") && t.get(1, 3).equals("  东湖  "));
    check(t.moveRow(1, 0).get(0, 2).equals("雨 🌙\n  文本  "));
    check(t.removeColumn(2).get(1, 2).equals("  东湖  "));
    check(t.removeRow(1).get(1, 0).equals("周二"));
    check(t.set(1, 2, "").rows.get(1).cells.size() == 3);
    fails(
        IllegalArgumentException.class,
        () -> new Table(Arrays.asList(blank.columns.get(0), blank.columns.get(0)), blank.rows));
    fails(IllegalArgumentException.class, () -> new Table(blank.columns, t.rows));
    fails(
        IllegalArgumentException.class,
        () -> blank.removeColumn(0).removeColumn(0).removeColumn(0));
    fails(IllegalArgumentException.class, () -> Chart.backed(Chart.Style.BAR, t.set(1, 1, "文本")));
    fails(IllegalArgumentException.class, () -> Chart.backed(Chart.Style.PIE, t));
    fails(UnsupportedOperationException.class, () -> t.rows.get(1).cells.clear());
    Chart chart = Chart.backed(Chart.Style.TABLE, t).with(Chart.Style.LINE);
    check(chart.data.size() == 2 && chart.data.get(0).id.equals(t.rows.get(1).id));
    Chart.Datum orig = chart.data.get(0);
    Chart formatted = Chart.backed(Chart.Style.LINE, t.set(1, 1, "003.50"));
    check(formatted.put(new Chart.Datum(orig.id, "周一", "3.50")).table.get(1, 1).equals("003.50"));
    Chart changed = chart.put(new Chart.Datum(orig.id, "周一", "20.0")).move(orig.id, 1);
    check(changed.data.get(1).label.equals("周一") && changed.table.get(2, 2).equals("雨 🌙\n  文本  "));
    check(changed.remove(orig.id).table.rows.size() == 3);
    check(changed.with(Chart.Style.TABLE).table.get(2, 1).equals("20.0"));
    Path path = Files.createTempFile("table-test", ".enc");
    FileStorage file = new FileStorage(path);
    try {
      EncryptedStore store = EncryptedStore.create(file, TEST.toCharArray());
      try (Book book = new Book(store)) {
        book.section(a, "表格分区");
        book.section(b, "隔离");
        book.put(graph(a, note, "当地天气", Diagram.chart(chart)));
        check(book.diagrams(b, false).isEmpty() && book.list(a, false).isEmpty());
        fails(SecurityException.class, () -> book.get(b, note));
        Record draft = store.recoverDraft(store.protectDraft(book.get(a, note)));
        check(draft.diagram.chart.table.get(1, 3).equals("  东湖  "));
        book.trash(a, note, true);
      }
      check(!new String(Files.readAllBytes(path), StandardCharsets.UTF_8).contains("东湖"));
      try (Book book = reopen(file)) {
        book.trash(a, note, false);
        Chart restored = book.get(a, note).diagram.chart;
        check(restored.style == Chart.Style.LINE && restored.data.size() == 2);
        check(restored.table.rows.get(1).id.equals(t.rows.get(1).id));
        check(
            restored.table.columns.get(2).name.equals("天气")
                && restored.table.get(1, 2).equals(t.get(1, 2)));
        file.fail = true;
        fails(IOException.class, () -> book.put(graph(a, note, "未写入", Diagram.chart(changed))));
      }
      file.fail = false;
      try (Book book = reopen(file)) {
        check(book.readOnly() && book.get(a, note).diagram.chart.table.get(1, 1).equals("3.50"));
      }
    } finally {
      Files.deleteIfExists(path);
    }
  }

  private static void viewport() {
    Viewport v = new Viewport();
    v.pan(101, -94);
    check(v.worldX(0) == -101 && v.worldY(0) == 94);
    double x = v.worldX(-45), y = v.worldY(92);
    v.scale(3.5, -45, 92);
    check(v.worldX(-45) == x && v.worldY(92) == y);
    v.pan(-150, 235);
    check(Math.abs(v.screenX(x) + 195) < .0001 && Math.abs(v.screenY(y) - 327) < .0001);
    v.scale(1e6, 0, 0);
    check(v.zoom() == 32);
    v.scale(1e-6, 0, 0);
    check(v.zoom() == .05);
    v.fit(-500, 10, 500, 30, 250, 300);
    check(v.zoom() == .25 && v.worldX(0) == 0 && v.worldY(0) == 20);
    v.scale(Double.NaN, 0, 0);
    check(v.zoom() == .25);
  }
}
