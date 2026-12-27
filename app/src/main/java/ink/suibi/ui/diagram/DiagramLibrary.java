package ink.suibi.ui.diagram;

import android.app.Activity;
import android.view.*;
import android.widget.*;
import ink.suibi.domain.Book;
import ink.suibi.domain.Chart;
import ink.suibi.domain.Diagram;
import ink.suibi.domain.Record;
import ink.suibi.ui.Ui;
import java.text.SimpleDateFormat;
import java.util.*;

/** The library always belongs to a partition, including its bin and creation form. */
public final class DiagramLibrary extends Ui {
  public interface Actions {
    void list(UUID section, boolean trash);

    void diagrams(UUID section, boolean trash);

    void newDiagram(UUID section);

    void createDiagram(Record diagram, Runnable error);

    void openDiagram(UUID section, UUID id);

    void restoreDiagram(UUID section, UUID id);
  }

  private final Book book;
  private final Actions events;
  private final UUID scope;

  public DiagramLibrary(Activity a, Book book, Actions events, UUID scope) {
    super(a);
    this.book = book;
    this.events = events;
    this.scope = scope;
  }

  static String kind(Diagram.Model type) {
    return type == Diagram.Model.MIND_MAP ? "思维导图" : "图表";
  }

  private View preview(Diagram graph, int width, int height) {
    DiagramCanvas scene = new DiagramCanvas(this, graph, null);
    scene.setBackground(shape(PAPER, LINE, 14));
    scene.setClipToOutline(true);
    scene.setLayoutParams(lp(width, height, 0));
    return scene;
  }

  private Diagram example(Diagram.Model type) {
    if (type == Diagram.Model.CHART) {
      return Diagram.chart(
          new Chart(
              Chart.Style.BAR,
              Arrays.asList(
                  new Chart.Datum(UUID.randomUUID(), "一月", "2"),
                  new Chart.Datum(UUID.randomUUID(), "二月", "5"),
                  new Chart.Datum(UUID.randomUUID(), "三月", "3"),
                  new Chart.Datum(UUID.randomUUID(), "四月", "7"))));
    }
    Diagram graph = Diagram.start(type, "主题");
    UUID root = graph.nodes.keySet().iterator().next();
    graph =
        graph.add(
            new Diagram.Node(
                UUID.randomUUID(), "时间", 192, -64, Diagram.Shape.TOPIC, Diagram.Tone.BLUE),
            root);
    return graph.add(
        new Diagram.Node(UUID.randomUUID(), "线索", 192, 64, Diagram.Shape.TOPIC, Diagram.Tone.JADE),
        root);
  }

  private String summary(Diagram graph) {
    if (graph.chart != null && graph.chart.style == Chart.Style.TABLE)
      return "表格  ·  "
          + graph.chart.table.rows.size()
          + " 行 "
          + graph.chart.table.columns.size()
          + " 列";
    if (graph.model == Diagram.Model.CHART)
      return ChartControls.name(graph.chart.style) + "  ·  " + graph.chart.data.size() + " 项数据";
    return kind(graph.model) + "  ·  " + graph.nodes.size() + " 个节点";
  }

  public View page(boolean trash, int firstPosition) {
    LinearLayout root = column();
    LinearLayout top =
        bar(
            trash ? "图谱回收站" : "图谱",
            trash ? () -> events.diagrams(scope, false) : () -> events.list(scope, false));
    if (!trash) right(top, "trash", "图谱回收站", () -> events.diagrams(scope, true));
    add(root, top);
    if (book.wallpaper().art != null) protectHeader(root);
    List<Record> items = book.diagrams(scope, trash);
    LinearLayout header = row();
    pad(header, gutter, 9);
    header.addView(cut(headline(book.name(scope), inkStyle ? 26 : 23), 1), lp(0, WRAP, 1));
    header.addView(small("共 " + items.size() + " 张图"));
    add(root, header);
    if (items.isEmpty()) {
      LinearLayout empty = column();
      empty.setGravity(Gravity.CENTER);
      pad(empty, gutter, 12);
      if (!trash) empty.addView(preview(example(Diagram.Model.MIND_MAP), 245, 138));
      add(empty, center(text(trash ? "没有已删除的图" : "新建第一张图", 19, INK, true)), WRAP, 18);
      if (!trash) add(empty, center(small("用导图梳理思路，用表格和图表记录数据。")), WRAP, 12);
      root.addView(scroll(empty), lp(ALL, 0, 1));
    } else {
      ListView list = new ListView(a);
      list.setDivider(null);
      list.setVerticalScrollBarEnabled(false);
      list.setPadding(d(gutter), 0, d(gutter), d(12));
      list.setClipToPadding(false);
      list.setAdapter(
          new BaseAdapter() {
            @Override
            public int getCount() {
              return items.size();
            }

            @Override
            public Record getItem(int index) {
              return items.get(index);
            }

            @Override
            public long getItemId(int index) {
              return index;
            }

            @Override
            public View getView(int position, View old, ViewGroup parent) {
              Record item = getItem(position);
              Diagram graph = item.diagram;
              LinearLayout wrap = column(), card = row(), body = column();
              pad(card, 12, 13);
              card.addView(preview(graph, 90, 80));
              pad(body, 12, 0);
              add(
                  body,
                  cut(inkStyle ? headline(item.title, 20) : text(item.title, 17, INK, true), 2));
              add(body, text(summary(graph), 13, ACCENT, false), WRAP, 7);
              String date =
                  new SimpleDateFormat("yyyy.MM.dd   HH:mm", Locale.CHINA)
                      .format(new Date(item.modified));
              add(body, small(date), WRAP, 6);
              card.addView(body, lp(0, WRAP, 1));
              if (trash) {
                card.setBackground(shape(CARD, LINE, inkStyle ? 7 : 18));
                if (!book.readOnly())
                  card.addView(link("恢复", () -> events.restoreDiagram(scope, item.id)));
              } else {
                card.setContentDescription("打开" + kind(graph.model) + "，" + item.title);
                action(
                    card, CARD, LINE, inkStyle ? 7 : 18, () -> events.openDiagram(scope, item.id));
              }
              add(wrap, card, WRAP, 12);
              return wrap;
            }
          });
      list.setSelection(Math.min(firstPosition, items.size() - 1));
      list.setOnScrollListener(
          new AbsListView.OnScrollListener() {
            public void onScrollStateChanged(AbsListView view, int state) {}

            public void onScroll(AbsListView view, int first, int visible, int total) {
              if (!trash && visible > 0) position = first;
            }
          });
      root.addView(list, lp(ALL, 0, 1));
    }
    if (!trash && !book.readOnly()) {
      LinearLayout foot = column();
      pad(foot, gutter, 14);
      add(foot, button("新建图", "plus", true, () -> events.newDiagram(scope)));
      add(root, foot);
    } else if (book.readOnly()) add(root, center(small("随笔库只读，仍可缩放和浏览图谱。")), 52, 0);
    return root;
  }

  private int position;

  public int position() {
    return position;
  }

  public View form() {
    LinearLayout root = column(), content = column();
    root.setBackgroundColor(alpha(PAPER, 224));
    add(root, bar("新建图", () -> events.diagrams(scope, false)));
    pad(content, gutter, 14);
    root.addView(scroll(content), lp(ALL, 0, 1));
    add(content, cut(headline(book.name(scope), 23), 1));
    add(content, small("每张图都有独立的画布，可以随时重命名。"), WRAP, 8);
    EditText name = field("图名，例如时间图、线索图", false);
    name.setBackground(shape(CARD, LINE, 15));
    pad(name, 14, 10);
    add(content, name, 58, 18);
    add(content, text("选择图的类型", 16, INK, true), WRAP, 24);
    Diagram.Model[] selected = {Diagram.Model.MIND_MAP};
    LinearLayout choices = column();
    add(content, choices);
    Chart.Style[] style = {Chart.Style.BAR};
    LinearLayout styles = row();
    for (Chart.Style mode : Chart.Style.values()) {
      TextView choice = link(ChartControls.name(mode), () -> {});
      pad(choice, 1, 0);
      choice.setTag(mode);
      styles.addView(choice, lp(0, 46, 1));
    }
    add(content, styles, WRAP, 10);
    Runnable refresh =
        () -> {
          styles.setVisibility(selected[0] == Diagram.Model.CHART ? View.VISIBLE : View.GONE);
          for (int i = 0; i < styles.getChildCount(); i++) {
            View v = styles.getChildAt(i);
            boolean active = v.getTag() == style[0];
            v.setSelected(active);
            v.setBackground(shape(active ? SOFT : 0, active ? ACCENT : 0, 12));
          }
          for (int i = 0; i < choices.getChildCount(); i++) {
            View frame = choices.getChildAt(i);
            boolean active = frame.getTag() == selected[0];
            frame.setSelected(active);
            frame.setBackground(shape(active ? SOFT : CARD, active ? ACCENT : LINE, 17));
          }
        };
    for (int i = 0; i < styles.getChildCount(); i++) {
      styles
          .getChildAt(i)
          .setOnClickListener(
              v -> {
                style[0] = (Chart.Style) v.getTag();
                refresh.run();
              });
    }
    for (Diagram.Model type : Diagram.Model.values()) {
      LinearLayout frame = row();
      pad(frame, 12, 12);
      boolean chart = type == Diagram.Model.CHART;
      frame.setTag(type);
      frame.setContentDescription(kind(type));
      frame.addView(preview(example(type), 109, 78));
      LinearLayout info = column();
      info.setPadding(d(14), 0, 0, 0);
      add(info, text(kind(type), 17, INK, true));
      add(info, small(chart ? "创建表格、柱状图、折线图或饼图" : "展开分支，用箭头标明先后顺序"), WRAP, 7);
      frame.addView(info, lp(0, WRAP, 1));
      frame.setOnClickListener(
          v -> {
            selected[0] = type;
            refresh.run();
            hideIme();
          });
      frame.setFocusable(true);
      add(choices, frame, WRAP, 12);
    }
    refresh.run();
    add(content, small("保存后请继续使用本版或更新版本打开此库。"), WRAP, 16);
    LinearLayout foot = column();
    pad(foot, gutter, 14);
    TextView create = button("创建并打开", "check", true, () -> {});
    create.setOnClickListener(
        v -> {
          String title = name.getText().toString().trim();
          if (title.isEmpty()) {
            toast("请填写图名");
            keyboard(name);
            return;
          }
          create.setEnabled(false);
          hideIme();
          Diagram graph =
              selected[0] == Diagram.Model.CHART
                  ? Diagram.chart(new Chart(style[0], Collections.emptyList()))
                  : Diagram.start(selected[0], title);
          events.createDiagram(
              Record.diagram(
                  scope, UUID.randomUUID(), title, graph, System.currentTimeMillis(), false),
              () -> create.setEnabled(true));
        });
    add(foot, create);
    add(root, foot);
    return root;
  }
}
