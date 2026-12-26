package ink.suibi.ui.diagram;

import android.app.Activity;
import android.view.*;
import android.widget.*;
import ink.suibi.domain.Book;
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
    return type == Diagram.Model.MIND_MAP ? "思维导图" : "流程图";
  }

  private View preview(Diagram graph, int width, int height) {
    DiagramCanvas scene = new DiagramCanvas(this, graph, null);
    scene.setBackground(shape(PAPER, LINE, 14));
    scene.setClipToOutline(true);
    scene.setLayoutParams(lp(width, height, 0));
    return scene;
  }

  private Diagram example(Diagram.Model type) {
    boolean flow = type == Diagram.Model.FLOWCHART;
    Diagram graph = Diagram.start(type, flow ? "开始" : "主题");
    UUID root = graph.nodes.keySet().iterator().next(), other = UUID.randomUUID();
    graph =
        graph.add(
            new Diagram.Node(
                other,
                flow ? "判断" : "时间",
                flow ? 174 : 192,
                flow ? 0 : -64,
                flow ? Diagram.Shape.DECISION : Diagram.Shape.TOPIC,
                Diagram.Tone.BLUE),
            root);
    return graph.add(
        new Diagram.Node(
            UUID.randomUUID(),
            flow ? "结束" : "线索",
            flow ? 348 : 192,
            flow ? 0 : 64,
            flow ? Diagram.Shape.TERMINAL : Diagram.Shape.TOPIC,
            Diagram.Tone.JADE),
        flow ? other : root);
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
    header.addView(cut(headline(book.name(scope), 23), 1), lp(0, WRAP, 1));
    header.addView(small("共 " + items.size() + " 张图"));
    add(root, header);
    if (items.isEmpty()) {
      LinearLayout empty = column();
      empty.setGravity(Gravity.CENTER);
      pad(empty, gutter, 12);
      if (!trash) empty.addView(preview(example(Diagram.Model.MIND_MAP), 245, 138));
      add(empty, center(text(trash ? "没有已删除的图" : "新建第一张图", 19, INK, true)), WRAP, 18);
      if (!trash) add(empty, center(small("时间线、人物关系、故事线索，都可以分开画。")), WRAP, 12);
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
              add(body, cut(text(item.title, 17, INK, true), 2));
              add(
                  body,
                  text(
                      kind(graph.model) + "  ·  " + graph.nodes.size() + " 个节点", 13, ACCENT, false),
                  WRAP,
                  7);
              String date =
                  new SimpleDateFormat("yyyy.MM.dd   HH:mm", Locale.CHINA)
                      .format(new Date(item.modified));
              add(body, small(date), WRAP, 6);
              card.addView(body, lp(0, WRAP, 1));
              if (trash) {
                card.setBackground(shape(CARD, LINE, 18));
                if (!book.readOnly())
                  card.addView(link("恢复", () -> events.restoreDiagram(scope, item.id)));
              } else {
                card.setContentDescription("打开" + kind(graph.model) + "，" + item.title);
                action(card, CARD, LINE, 18, () -> events.openDiagram(scope, item.id));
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
    Runnable refresh =
        () -> {
          for (int i = 0; i < choices.getChildCount(); i++) {
            View frame = choices.getChildAt(i);
            boolean active = frame.getTag() == selected[0];
            frame.setSelected(active);
            frame.setBackground(shape(active ? SOFT : CARD, active ? ACCENT : LINE, 17));
          }
        };
    for (Diagram.Model type : Diagram.Model.values()) {
      LinearLayout frame = row();
      pad(frame, 12, 12);
      boolean flow = type == Diagram.Model.FLOWCHART;
      frame.setTag(type);
      frame.setContentDescription(kind(type));
      frame.addView(preview(example(type), 109, 78));
      LinearLayout info = column();
      info.setPadding(d(14), 0, 0, 0);
      add(info, text(kind(type), 17, INK, true));
      add(info, small(flow ? "用箭头表示先后顺序和判断分支" : "从一个主题出发，展开相关线索"), WRAP, 7);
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
    add(content, small("创建图谱后，请继续使用 1.2 或更高版本打开此库。"), WRAP, 16);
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
              Diagram.start(selected[0], selected[0] == Diagram.Model.MIND_MAP ? title : "开始");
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
