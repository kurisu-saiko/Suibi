package ink.suibi.tests;

import static ink.suibi.tests.BookTest.*;

import ink.suibi.domain.Book;
import ink.suibi.domain.Diagram;
import ink.suibi.domain.Diagram.*;
import ink.suibi.domain.Record;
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
        () -> tree.link(new Edge(UUID.randomUUID(), branch.id, start, "")));
    fails(IllegalArgumentException.class, () -> new Edge(UUID.randomUUID(), start, start, ""));
    fails(
        IllegalArgumentException.class,
        () -> tree.link(new Edge(UUID.randomUUID(), start, UUID.randomUUID(), "")));
    fails(IllegalArgumentException.class, () -> branch.move(Double.NaN, 0));
    fails(IllegalArgumentException.class, () -> branch.move(0, Double.NEGATIVE_INFINITY));
    fails(IllegalArgumentException.class, () -> graph(a, note, "  ", root));
    Diagram flow =
        new Diagram(Model.FLOWCHART, named.nodes.values(), named.edges.values())
            .link(new Edge(UUID.randomUUID(), branch.id, start, "返回"));
    check(flow.edges.size() == 2);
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
                && book.get(a, second).diagram.model == Model.FLOWCHART);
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
