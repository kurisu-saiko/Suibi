package ink.suibi.ui.diagram;

import android.app.Activity;
import android.os.*;
import android.view.*;
import android.widget.*;
import ink.suibi.domain.Chart;
import ink.suibi.domain.Diagram;
import ink.suibi.domain.Diagram.*;
import ink.suibi.domain.IndexMark;
import ink.suibi.domain.IndexMark.Target;
import ink.suibi.domain.Record;
import ink.suibi.index.Entry;
import ink.suibi.ui.*;
import java.util.*;

/** One immutable document per edit. Camera and selection changes never write a vault record. */
public final class DiagramEditor extends Ui implements EditingPage, DiagramCanvas.Actions {
  public interface Actions {
    void save(Record record, boolean trash, Runnable ok, Runnable error);

    void diagrams(UUID scope, boolean trash);
  }

  private final Actions events;
  private final boolean readOnly;
  private final DiagramForms forms;
  private final IndexForm form;
  private final TextView markButton;
  private final LinearLayout root, menu;
  private final DiagramCanvas canvas;
  private final ChartControls chartControls;
  private final TextView title, status, percent, mode, tableHint;
  private final View undo, redo;
  private final Deque<Record> past = new ArrayDeque<>(), future = new ArrayDeque<>();
  private final Handler main = new Handler(Looper.getMainLooper());
  private final Runnable delayed = () -> persist(false, false);

  private Record current;
  private UUID selected, connecting;
  private boolean browsing, leaving, closed;
  private int revision, saved;

  public DiagramEditor(
      Activity a, Actions events, Record initial, boolean readOnly, boolean recovered) {
    super(a);
    this.events = events;
    this.current = initial;
    this.readOnly = readOnly;
    this.browsing = readOnly;
    forms = new DiagramForms(a);
    form = new IndexForm(a);
    root = column();
    root.setBackgroundColor(PAPER);
    LinearLayout top = row();
    pad(top, 7, 3);
    top.addView(icon("back", "返回", INK, this::back), lp(48, 48, 0));
    title = cut(text(initial.title, 17, INK, true), 1);
    pad(title, 6, 0);
    top.addView(title, lp(0, 48, 1));
    if (!readOnly) {
      right(top, "pen", "重命名图谱", this::rename);
      right(
          top,
          "trash",
          "删除图谱",
          () ->
              forms.confirm(
                  "移到图谱回收站？", "图谱中的全部内容会一起保留，之后可在本分区恢复。", "移入", () -> persist(true, true)));
    }
    add(root, top);
    LinearLayout info = row();
    pad(info, 16, 0);
    info.addView(text(DiagramLibrary.kind(initial.diagram.model), 13, ACCENT, true));
    status = cut(small(readOnly ? "只读" : "已保存"), 1);
    pad(status, 10, 0);
    info.addView(status, lp(0, 42, 1));
    mode =
        link(
            "浏览",
            () -> {
              browsing = !browsing;
              selected = connecting = null;
              render();
            });
    markButton = link("标记", this::mark);
    markButton.setContentDescription("标记索引");
    if (!readOnly) info.addView(markButton, lp(WRAP, 46, 0));
    if (!readOnly) info.addView(mode, lp(WRAP, 46, 0));
    add(root, info);
    chartControls =
        initial.diagram.chart == null
            ? null
            : new ChartControls(
                a,
                forms,
                (chart, id) -> change(Diagram.chart(chart), id),
                () -> {
                  selected = null;
                  render();
                });
    if (chartControls != null) {
      add(root, chartControls.styles);
      tableHint = center(small("点格子编辑  ·  点列名或行号管理行列"));
      add(root, tableHint, 32, 0);
    } else tableHint = null;
    rule(root);
    canvas = new DiagramCanvas(this, initial.diagram, this);
    root.addView(canvas, lp(ALL, 0, 1));
    LinearLayout controls = row();
    controls.setGravity(Gravity.CENTER);
    controls.setBackgroundColor(CARD);
    undo = icon("undo", "撤销", INK, () -> history(past, future));
    redo = icon("redo", "重做", INK, () -> history(future, past));
    if (!readOnly) {
      controls.addView(undo, lp(0, 48, 1));
      controls.addView(redo, lp(0, 48, 1));
    }
    controls.addView(icon("minus", "缩小", ACCENT, () -> canvas.magnify(1 / 1.5)), lp(0, 48, 1));
    percent = link("100%", canvas::reset);
    percent.setContentDescription("恢复原始比例");
    pad(percent, 2, 0);
    controls.addView(percent, lp(66, 48, 0));
    controls.addView(icon("plus", "放大", ACCENT, () -> canvas.magnify(1.5)), lp(0, 48, 1));
    controls.addView(icon("fit", "查看全图", ACCENT, canvas::fit), lp(0, 48, 1));
    rule(root);
    add(root, controls);
    menu = row();
    pad(menu, 9, 7);
    add(root, menu, WRAP, 0);
    render();
    if (recovered && !readOnly) {
      revision++;
      failed();
    }
  }

  private void rename() {
    forms.label(
        "重命名图谱",
        "图名",
        current.title,
        false,
        name -> {
          if (!name.equals(current.title)) change(name, current.diagram, selected);
        });
  }

  private void option(String name, boolean primary, Runnable run) {
    TextView chip = center(text(name, 14, primary ? ON_ACCENT : ACCENT, true));
    action(chip, primary ? ACCENT : 0, 0, 13, run);
    menu.addView(chip, lp(0, 48, 1));
  }

  private void hint(String message) {
    menu.addView(center(cut(small(message), 2)), lp(0, 48, 2));
  }

  private void render() {
    Diagram g = current.diagram;
    Node node = g.nodes.get(selected);
    Edge edge = g.edges.get(selected);
    if (node == null
        && edge == null
        && (g.chart == null || g.chart.style != Chart.Style.TABLE && g.chart.indexOf(selected) < 0))
      selected = null;
    markButton.setVisibility(
        selected == null || browsing || connecting != null ? View.GONE : View.VISIBLE);
    markButton.setText(
        g.chart != null && g.chart.style == Chart.Style.TABLE && TablePainter.row(selected) == -1
            ? "索引列"
            : "标记");
    canvas.display(g, selected, !browsing && connecting == null);
    title.setText(current.title);
    mode.setText(browsing ? "回到编辑" : "浏览模式");
    mode.setBackground(shape(browsing ? SOFT : 0, 0, 13));
    undo.setEnabled(!past.isEmpty() && !browsing);
    redo.setEnabled(!future.isEmpty() && !browsing);
    undo.setAlpha(undo.isEnabled() ? 1 : .33f);
    redo.setAlpha(redo.isEnabled() ? 1 : .33f);
    menu.removeAllViews();
    if (chartControls != null) {
      tableHint.setVisibility(
          g.chart.style == Chart.Style.TABLE && !browsing ? View.VISIBLE : View.GONE);
      chartControls.bind(g.chart, selected, menu, browsing);
      if (!browsing) return;
    }
    if (browsing) {
      hint(
          g.chart != null && g.chart.style == Chart.Style.TABLE
              ? "点格子查看全文  ·  拖动平移  ·  双指缩放"
              : "拖动画面  ·  双指缩放  ·  点比例回到 100%");
    } else if (connecting != null) {
      hint("点目标节点，箭头指向它");
      option(
          "取消连线",
          false,
          () -> {
            connecting = null;
            render();
          });
    } else if (node != null) {
      option("加分支", true, () -> addNode(node));
      option("编辑", false, () -> editNode(node));
      option(
          "连线",
          false,
          () -> {
            connecting = node.id;
            render();
          });
      option(
          "删除",
          false,
          () ->
              forms.confirm(
                  "删除节点？", "与该节点相连的线也会移除，其他节点会保留。", "删除", () -> change(g.remove(node.id), null)));
    } else if (edge != null) {
      option(
          "编辑连线",
          true,
          () ->
              forms.label(
                  "连线说明",
                  "可选，例如 是、否",
                  edge.text,
                  true,
                  description -> change(g.link(edge.label(description)), edge.id)));
      if (edge.directed) option("反向", false, () -> redirect(edge.reverse()));
      option(edge.directed ? "去箭头" : "加箭头", false, () -> redirect(edge.toggle()));
      option("移除连线", false, () -> change(g.remove(edge.id), null));
    } else {
      hint(g.nodes.isEmpty() ? "先添加第一个节点" : "点选节点或线  ·  拖动空白处平移");
      option("添加节点", true, () -> addNode(null));
    }
  }

  private void redirect(Edge edge) {
    try {
      change(current.diagram.link(edge), edge.id);
    } catch (IllegalArgumentException duplicate) {
      toast("已存在反向连线，请先移除其中一条");
    }
  }

  private void editNode(Node node) {
    forms.node(
        node,
        node.shape,
        node.tone,
        (text, shape, tone) ->
            change(current.diagram.update(node.edit(text, shape, tone)), node.id));
  }

  private void addNode(Node parent) {
    Tone[] tones = Tone.values();
    Tone color =
        parent != null && parent.tone != Tone.THEME
            ? parent.tone
            : tones[current.diagram.nodes.size() % tones.length];
    forms.node(
        null,
        Shape.TOPIC,
        color,
        (text, shape, tone) -> {
          UUID source = parent == null ? null : parent.id;
          Node added = canvas.place(source, text, shape, tone);
          change(current.diagram.add(added, source), added.id);
          canvas.reveal(added, parent);
        });
  }

  @Override
  public void zoom(int amount) {
    String label = amount + "%";
    if (!label.contentEquals(percent.getText())) percent.setText(label);
  }

  @Override
  public void moved(Node node) {
    change(current.diagram.update(node), node.id);
  }

  @Override
  public void tap(UUID hit) {
    if (leaving) return;
    if (current.diagram.chart != null && current.diagram.chart.style == Chart.Style.TABLE) {
      if (!browsing) {
        selected = hit;
        render();
      }
      chartControls.table.cell(current.diagram.chart.table, hit, browsing);
      return;
    }
    if (browsing) return;
    if (chartControls != null) {
      if (hit != null && hit.equals(selected))
        chartControls.edit(current.diagram.chart.data.get(current.diagram.chart.indexOf(hit)));
      else {
        selected = hit;
        render();
      }
      return;
    }
    if (connecting != null) {
      if (!current.diagram.nodes.containsKey(hit) || connecting.equals(hit)) {
        toast("请点另一个节点");
        return;
      }
      Edge edge = new Edge(UUID.randomUUID(), connecting, hit, "");
      try {
        Diagram result = current.diagram.link(edge);
        change(result, edge.id);
      } catch (IllegalArgumentException duplicate) {
        toast("这两个节点已连接");
      }
      return;
    }
    if (hit != null && hit.equals(selected) && current.diagram.nodes.containsKey(hit)) {
      editNode(current.diagram.nodes.get(hit));
      return;
    }
    selected = hit;
    render();
  }

  private void mark() {
    if (readOnly || leaving || closed || browsing || selected == null) return;
    Diagram g = current.diagram;
    if (g.chart != null && g.chart.style == Chart.Style.TABLE) {
      int r = TablePainter.row(selected), c = TablePainter.column(selected);
      if (r >= 0) editMark(Target.ROW, g.chart.table.rows.get(r).id, "第 " + (r + 1) + " 行");
      else if (c >= 0)
        editMark(
            Target.COLUMN,
            g.chart.table.columns.get(c).id,
            "列名 · " + g.chart.table.columns.get(c).name);
    } else if (g.chart != null)
      editMark(Target.ROW, selected, g.chart.data.get(g.chart.indexOf(selected)).label);
    else if (g.nodes.containsKey(selected))
      editMark(Target.NODE, selected, g.nodes.get(selected).text);
    else editMark(Target.EDGE, selected, "连线 · " + g.edges.get(selected).text);
  }

  private void editMark(Target type, UUID target, String context) {
    IndexMark previous = null;
    for (IndexMark m : current.marks) if (m.target == type && target.equals(m.object)) previous = m;
    form.edit(
        previous,
        type,
        target,
        0,
        0,
        context,
        next -> {
          if (closed || leaving) return;
          List<IndexMark> marks = new ArrayList<>(current.marks);
          marks.removeIf(
              m -> m.target == type && (type == Target.COLUMN || target.equals(m.object)));
          if (next != null) marks.add(next);
          change(current.title, current.diagram, selected, marks);
        });
  }

  public void locate(Entry entry) {
    Diagram g = current.diagram;
    selected = entry.ref.target;
    if (g.chart != null && g.chart.style == Chart.Style.TABLE)
      selected = TablePainter.address(entry.number - 1, -1);
    render();
    if (selected != null) canvas.locate();
  }

  private void change(Diagram diagram, UUID id) {
    change(current.title, diagram, id);
  }

  private void change(String name, Diagram diagram, UUID id) {
    change(name, diagram, id, current.marks);
  }

  private void change(String name, Diagram diagram, UUID id, List<IndexMark> marks) {
    if (readOnly || leaving || closed) return;
    past.addLast(current);
    if (past.size() > 50) past.removeFirst();
    future.clear();
    Record updated =
        Record.diagram(current.space, current.id, name, diagram, System.currentTimeMillis(), false);
    List<IndexMark> live = new ArrayList<>();
    for (IndexMark mark : marks) if (mark.applies(updated)) live.add(mark);
    current = updated.withMarks(live);
    selected = id;
    changed();
  }

  private void history(Deque<Record> from, Deque<Record> to) {
    if (from.isEmpty() || leaving || closed || browsing) return;
    to.addLast(current);
    current = from.removeLast();
    selected = null;
    changed();
  }

  private void changed() {
    connecting = null;
    revision++;
    status.setTextColor(MUTED);
    status.setText("编辑中");
    status.setOnClickListener(null);
    render();
    main.removeCallbacks(delayed);
    main.postDelayed(delayed, 550);
  }

  @Override
  public View view() {
    return root;
  }

  @Override
  public void back() {
    if (closed || leaving) return;
    if (connecting != null) {
      connecting = null;
      render();
      return;
    }
    persist(true, false);
  }

  @Override
  public void flush() {
    if (!readOnly && !leaving && revision != saved) persist(false, false);
  }

  @Override
  public Record detach() {
    closed = true;
    main.removeCallbacks(delayed);
    forms.dismiss();
    form.dismiss();
    past.clear();
    future.clear();
    return revision == saved || readOnly ? null : current;
  }

  private void enable(View v, boolean enabled) {
    v.setEnabled(enabled);
    if (v instanceof ViewGroup) {
      ViewGroup group = (ViewGroup) v;
      for (int i = 0; i < group.getChildCount(); i++) enable(group.getChildAt(i), enabled);
    }
  }

  private void failed() {
    leaving = false;
    enable(root, true);
    render();
    status.setTextColor(RUST);
    status.setText("未保存，点此重试");
    status.setOnClickListener(v -> flush());
  }

  private void persist(boolean exit, boolean trash) {
    if (closed || leaving) return;
    main.removeCallbacks(delayed);
    if (readOnly || (!trash && revision == saved)) {
      if (exit) events.diagrams(current.space, false);
      return;
    }
    if (exit) {
      leaving = true;
      enable(root, false);
    }
    int attempt = revision;
    status.setText("保存中");
    events.save(
        current,
        trash,
        () -> {
          if (closed) return;
          saved = attempt;
          if (attempt == revision) {
            status.setTextColor(MUTED);
            status.setText("已保存");
            status.setOnClickListener(null);
          }
          if (exit) events.diagrams(current.space, false);
        },
        () -> {
          if (closed || attempt != revision) return;
          failed();
          if (trash) {
            status.setText("移入失败，请重试");
            status.setOnClickListener(
                v -> forms.confirm("重试移到回收站？", "图谱会保留在本分区的回收站。", "移入", () -> persist(true, true)));
          }
        });
  }
}
