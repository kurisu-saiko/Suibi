package ink.suibi.ui.reading;

import android.app.Activity;
import android.view.*;
import android.widget.*;
import ink.suibi.index.Entry;
import ink.suibi.index.Entry.*;
import ink.suibi.index.IndexReader;
import ink.suibi.ui.Ui;
import java.util.*;
import java.util.function.Consumer;

/** Metadata only until a reader asks to inspect a particular target. */
final class EntryBrowser extends Ui {
  private final UUID scope;
  private final IndexReader index;
  private final Consumer<Entry> locate;
  private final ListView list;
  private final HorizontalScrollView filters;
  private final FrameLayout body;
  private final Deque<Ref> trail = new ArrayDeque<>();
  private String kind;
  private int position, top;
  final LinearLayout root;

  EntryBrowser(Activity activity, UUID scope, IndexReader index, Consumer<Entry> locate) {
    super(activity);
    this.scope = scope;
    this.index = index;
    this.locate = locate;
    root = column();
    filters = new HorizontalScrollView(a);
    filters.setHorizontalScrollBarEnabled(false);
    add(root, filters, 52, 0);
    list = new ListView(a);
    list.setDivider(null);
    list.setClipToPadding(false);
    list.setPadding(d(15), 0, d(15), d(18));
    body = new FrameLayout(a);
    root.addView(body, lp(ALL, 0, 1));
    body.addView(list);
  }

  private void remember() {
    position = list.getFirstVisiblePosition();
    top = list.getChildCount() == 0 ? 0 : list.getChildAt(0).getTop();
  }

  private void category(LinearLayout row, String name, int count) {
    boolean active = Objects.equals(kind, name);
    String title = name == null ? "全部" : name;
    TextView chip = center(text(title + "  " + count, 14, active ? ACCENT : MUTED, active));
    chip.setSelected(active);
    chip.setContentDescription("筛选" + title);
    pad(chip, 13, 0);
    action(
        chip,
        active ? SOFT : 0,
        0,
        12,
        () -> {
          kind = name;
          position = top = 0;
          refresh();
        });
    row.addView(chip, lp(WRAP, 44, 0));
  }

  void refresh() {
    trail.clear();
    List<Entry> all = new ArrayList<>();
    Map<String, Integer> counts = new LinkedHashMap<>();
    for (Entry e : index.entries(scope, null))
      if (e.ref.part != Part.DOCUMENT) {
        all.add(e);
        counts.put(e.kind, counts.getOrDefault(e.kind, 0) + 1);
      }
    if (!counts.containsKey(kind)) kind = null;
    LinearLayout row = row();
    pad(row, 14, 4);
    category(row, null, all.size());
    for (Map.Entry<String, Integer> group : counts.entrySet())
      category(row, group.getKey(), group.getValue());
    filters.removeAllViews();
    filters.addView(row);
    if (kind != null) all.removeIf(e -> !e.kind.equals(kind));
    if (body.getChildCount() > 1) body.removeViewAt(1);
    list.setVisibility(View.VISIBLE);
    filters.setVisibility(all.isEmpty() ? View.GONE : View.VISIBLE);
    if (all.isEmpty()) {
      LinearLayout empty = column();
      pad(empty, gutter, 24);
      add(empty, headline("从一行或一句开始", 20));
      add(empty, small("在表格中填上姓名、编号、别名，或选中列名设置索引列。导图节点、连线和 Markdown 小节也会自动收录。"), WRAP, 13);
      add(empty, small("在随笔中选中文字，点「标记」，就能把一段内容记作角色、道具、时间点、线索、主线或伏笔。"), WRAP, 13);
      list.setVisibility(View.GONE);
      body.addView(scroll(empty));
      return;
    }
    list.setAdapter(
        new BaseAdapter() {
          public int getCount() {
            return all.size();
          }

          public Entry getItem(int i) {
            return all.get(i);
          }

          public long getItemId(int i) {
            return i;
          }

          public View getView(int i, View recycled, ViewGroup parent) {
            Entry e = getItem(i);
            LinearLayout box = column(), card = column(), line = row();
            pad(card, 14, 12);
            TextView title = cut(text(e.name, 17, INK, true), 1);
            line.addView(title, lp(0, WRAP, 1));
            TextView category = text(e.kind, 13, ACCENT, true);
            pad(category, 6, 0);
            line.addView(category, lp(WRAP, WRAP, 0));
            add(card, line);
            add(card, cut(small(location(e)), 2), WRAP, 6);
            card.setContentDescription("查看索引，" + e.name + "，" + location(e));
            action(
                card,
                CARD,
                LINE,
                14,
                () -> {
                  remember();
                  inspect(e.ref);
                });
            add(box, card, WRAP, 7);
            return box;
          }
        });
    list.setSelectionFromTop(Math.min(position, all.size() - 1), top);
  }

  private String location(Entry e) {
    return e.source + "  ·  " + e.position() + (e.serial.isEmpty() ? "" : "  ·  编号 " + e.serial);
  }

  boolean back() {
    if (trail.isEmpty()) return false;
    trail.removeLast();
    if (trail.isEmpty()) {
      body.removeViewAt(1);
      list.setVisibility(View.VISIBLE);
      filters.setVisibility(View.VISIBLE);
      list.setSelectionFromTop(position, top);
    } else inspect(trail.removeLast());
    return true;
  }

  private void inspect(Ref ref) {
    Extract result = index.read(scope, ref);
    if (result == null) {
      refresh();
      return;
    }
    if (trail.size() >= 32) trail.removeFirst();
    trail.addLast(ref);
    Entry e = result.entry;
    filters.setVisibility(View.GONE);
    list.setVisibility(View.GONE);
    if (body.getChildCount() > 1) body.removeViewAt(1);
    LinearLayout page = column();
    pad(page, gutter, 14);
    LinearLayout controls = row();
    controls.addView(text(e.kind + (e.manual ? "  ·  已标记" : ""), 14, ACCENT, true), lp(0, WRAP, 1));
    controls.addView(link("定位原文", () -> locate.accept(e)), lp(WRAP, 48, 0));
    add(page, controls);
    add(page, headline(e.name, 23));
    add(page, small(location(e)), WRAP, 7);
    if (!e.aliases.isEmpty()) add(page, small("别名  " + String.join("、", e.aliases)), WRAP, 7);
    gap(page, 15);
    rule(page);
    if (e.ref.part != Part.ROW && e.ref.part != Part.MARKDOWN_ROW) {
      TextView text = text(result.text.trim(), 17, INK, false);
      text.setLineSpacing(d(6), 1.05f);
      add(page, text, WRAP, 15);
    }
    for (Field field : result.fields) {
      if (e.ref.part == Part.EDGE) continue;
      add(page, text(field.name, 14, ACCENT, true), WRAP, 17);
      add(page, text(field.value.isEmpty() ? "—" : field.value, 16, INK, false), WRAP, 4);
    }
    if (!result.related.isEmpty()) {
      add(page, small(e.ref.part == Part.NODE ? "相关连线" : "关联节点"), WRAP, 20);
      for (Ref related : result.related) {
        Entry link = index.describe(scope, related);
        if (link != null) add(page, cut(link(link.name, () -> inspect(related)), 2), WRAP, 4);
      }
    }
    add(
        page,
        link(
            "返回条目",
            () -> {
              trail.clear();
              refresh();
            }),
        48,
        18);
    body.addView(scroll(page));
  }
}
