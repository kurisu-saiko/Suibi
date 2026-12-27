package ink.suibi.ui.reading;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.net.Uri;
import android.view.*;
import android.widget.*;
import ink.suibi.domain.Book;
import ink.suibi.domain.Diagram;
import ink.suibi.domain.Record;
import ink.suibi.index.Entry;
import ink.suibi.index.IndexReader;
import ink.suibi.library.ChapterIndex;
import ink.suibi.library.ChapterIndex.Order;
import ink.suibi.storage.MarkdownImport;
import ink.suibi.text.Reading;
import ink.suibi.ui.Ui;
import java.util.*;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** Navigation state lives only as long as the open index, including visits to its contents. */
public final class IndexPage extends Ui {
  public final UUID scope;
  private final Book book;
  private final ChapterIndex index;
  private final Runnable back;
  private final BiConsumer<Record, Integer> open;
  private final ListView list;
  private final TextView orderButton, total;
  private final LinearLayout root;
  private final TextView entriesButton, sourcesButton;
  private final EntryBrowser entries;
  private boolean sources = true;
  private Order order = Order.CREATED;
  private final Set<UUID> expanded = new HashSet<>();
  private boolean choosing;
  private int position, top;

  public IndexPage(
      Activity a,
      Book book,
      ChapterIndex index,
      IndexReader content,
      Consumer<Entry.Ref> locate,
      UUID scope,
      Runnable back,
      BiConsumer<Record, Integer> open) {
    super(a);
    this.book = book;
    this.index = index;
    this.scope = scope;
    this.back = back;
    this.open = open;
    root = column();
    root.setBackgroundColor(PAPER);
    LinearLayout bar = bar("分区索引", this::back);
    if (!book.readOnly()) {
      TextView pick = link("导入 MD", this::pick);
      pick.setContentDescription("导入 Markdown");
      bar.addView(pick, lp(WRAP, 48, 0));
    }
    add(root, bar);
    LinearLayout head = row();
    pad(head, gutter, 5);
    head.addView(cut(headline(book.name(scope), inkStyle ? 26 : 23), 1), lp(0, WRAP, 1));
    orderButton = link("创建顺序", this::sort);
    glyph(orderButton, "down", ACCENT, 16);
    head.addView(orderButton, lp(WRAP, 48, 0));
    add(root, head);
    total = small("");
    total.setPadding(d(gutter), 0, d(gutter), d(14));
    add(root, total);
    LinearLayout switcher = row();
    pad(switcher, 15, 3);
    entriesButton = center(link("条目", () -> select(false)));
    sourcesButton = center(link("来源", () -> select(true)));
    switcher.addView(sourcesButton, lp(0, 46, 1));
    switcher.addView(entriesButton, lp(0, 46, 1));
    add(root, switcher);
    rule(root);
    entries = new EntryBrowser(a, scope, content, locate, () -> select(true), book.readOnly());
    root.addView(entries.root, lp(ALL, 0, 1));
    list = new ListView(a);
    list.setDivider(null);
    list.setClipToPadding(false);
    list.setPadding(d(15), d(10), d(15), d(18));
    root.addView(list, lp(ALL, 0, 1));
  }

  public void back() {
    if (sources || !entries.back()) back.run();
  }

  private void select(boolean source) {
    if (sources) remember();
    else entries.remember();
    sources = source;
    view();
  }

  private void tab(TextView button, boolean active) {
    button.setSelected(active);
    if (inkStyle) {
      android.graphics.drawable.GradientDrawable line = shape(active ? ACCENT : 0, 0, 0);
      android.graphics.drawable.LayerDrawable tab =
          new android.graphics.drawable.LayerDrawable(
              new android.graphics.drawable.Drawable[] {line});
      tab.setLayerGravity(0, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
      tab.setLayerSize(0, d(42), d(2));
      button.setBackground(tab);
      button.setTextSize(17);
      button.setTypeface(displayFace());
      button.setLetterSpacing(.12f);
    } else button.setBackground(shape(active ? SOFT : 0, 0, 13));
    button.setTextColor(active ? ACCENT : MUTED);
  }

  private void pick() {
    if (choosing) return;
    try {
      choosing = true;
      a.startActivityForResult(MarkdownImport.picker(), MarkdownImport.REQUEST);
    } catch (ActivityNotFoundException | SecurityException e) {
      choosing = false;
      toast("系统文件选择器不可用");
    }
  }

  public boolean consumeSelection(Uri uri) {
    boolean active = choosing;
    choosing = false;
    return active && uri != null && root.isAttachedToWindow();
  }

  private void remember() {
    position = list.getFirstVisiblePosition();
    top = list.getChildCount() == 0 ? 0 : list.getChildAt(0).getTop() - list.getPaddingTop();
  }

  private void sort() {
    order =
        order == Order.CREATED
            ? Order.TITLE
            : order == Order.TITLE ? Order.MODIFIED : Order.CREATED;
    orderButton.setText(order == Order.CREATED ? "创建顺序" : order == Order.TITLE ? "按标题" : "最近修改");
    position = top = 0;
    view();
  }

  private void jump(Record record, int offset) {
    remember();
    open.accept(record, offset);
  }

  private TextView label(String text) {
    TextView v = text(text, 13, MUTED, true);
    pad(v, 10, 14);
    return v;
  }

  private View chapter(Record n, int number) {
    Reading.Summary info = index.summary(n);
    LinearLayout line = row();
    pad(line, 10, 0);
    TextView numberText = text(String.format(Locale.ROOT, "%02d", number), 13, ACCENT, true);
    line.addView(numberText, lp(39, WRAP, 0));
    TextView title =
        cut(
            inkStyle
                ? headline(ChapterIndex.title(n), 18)
                : text(ChapterIndex.title(n), 16, INK, true),
            2);
    line.addView(title, lp(0, WRAP, 1));
    TextView words = small(info.words + " 字");
    pad(words, 5, 0);
    line.addView(words);
    if (!info.headings.isEmpty()) {
      boolean visible = expanded.contains(n.id);
      ImageView arrow =
          icon(
              visible ? "down" : "arrow",
              (visible ? "收起小节，" : "展开小节，") + ChapterIndex.title(n),
              ACCENT,
              () -> {
                remember();
                if (!expanded.add(n.id)) expanded.remove(n.id);
                view();
              });
      line.addView(arrow, lp(48, 48, 0));
    }
    line.setMinimumHeight(d(60));
    action(line, inkStyle ? 0 : CARD, inkStyle ? 0 : LINE, inkStyle ? 5 : 14, () -> jump(n, 0));
    return line;
  }

  private View heading(Record n, Reading.Heading h) {
    LinearLayout row = row();
    row.setPadding(d(20 + 10 * h.level), d(8), d(19), d(8));
    row.setMinimumHeight(d(48));
    TextView caption = cut(text(h.title, 15, ACCENT, false), 2);
    row.addView(caption, lp(0, WRAP, 1));
    row.addView(small(h.words + " 字"));
    row.setContentDescription("跳转到，" + h.title);
    action(row, 0, 0, 12, () -> jump(n, h.offset));
    return row;
  }

  private View graph(Record n) {
    LinearLayout line = row();
    pad(line, 12, 14);
    TextView title = cut(text(n.title, 16, INK, true), 2);
    glyph(title, "graph", ACCENT, 19);
    line.addView(title, lp(0, WRAP, 1));
    String format = "思维导图";
    if (n.diagram.model == Diagram.Model.CHART) {
      switch (n.diagram.chart.style) {
        case TABLE:
          format = "表格";
          break;
        case LINE:
          format = "折线图";
          break;
        case PIE:
          format = "饼图";
          break;
        case BAR:
          format = "柱状图";
          break;
      }
    }
    line.addView(small(format));
    action(line, CARD, LINE, 14, () -> jump(n, 0));
    return line;
  }

  private interface Row {
    View create();
  }

  public View view() {
    tab(entriesButton, !sources);
    tab(sourcesButton, sources);
    entries.root.setVisibility(sources ? View.GONE : View.VISIBLE);
    orderButton.setVisibility(sources ? View.VISIBLE : View.GONE);
    list.setVisibility(sources ? View.VISIBLE : View.GONE);
    Order useOrder = sources ? order : Order.CREATED;
    List<Record> notes = index.entries(scope, Record.Kind.NOTE, useOrder);
    List<Record> diagrams = index.entries(scope, Record.Kind.DIAGRAM, useOrder);
    total.setText(
        notes.size() + " 章  ·  " + index.total(scope) + " 字  ·  " + diagrams.size() + " 张图谱");
    if (!sources) {
      entries.refresh();
      return root;
    }
    List<Row> rows = new ArrayList<>();
    if (notes.isEmpty())
      rows.add(() -> label(book.readOnly() ? "这里还没有章节" : "写一篇随笔或导入 Markdown 后，章节会自动出现。"));
    for (int i = 0; i < notes.size(); i++) {
      int number = i + 1;
      Record n = notes.get(i);
      rows.add(() -> chapter(n, number));
      if (expanded.contains(n.id))
        for (Reading.Heading h : index.summary(n).headings) rows.add(() -> heading(n, h));
    }
    if (!diagrams.isEmpty()) {
      rows.add(() -> label("图谱"));
      for (Record n : diagrams) rows.add(() -> graph(n));
    }
    list.setAdapter(
        new BaseAdapter() {
          public int getCount() {
            return rows.size();
          }

          public Object getItem(int i) {
            return rows.get(i);
          }

          public long getItemId(int i) {
            return i;
          }

          public View getView(int i, View ignored, ViewGroup parent) {
            LinearLayout box = column();
            add(box, rows.get(i).create(), WRAP, inkStyle ? 0 : 5);
            if (inkStyle) rule(box);
            return box;
          }
        });
    list.setSelectionFromTop(Math.min(position, rows.size() - 1), top);
    return root;
  }
}
