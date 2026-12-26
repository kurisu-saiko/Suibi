package ink.suibi.ui.diagram;

import static ink.suibi.ui.diagram.TablePainter.*;

import android.app.Activity;
import android.widget.*;
import ink.suibi.domain.Chart;
import ink.suibi.domain.Table;
import ink.suibi.ui.Ui;
import java.util.UUID;
import java.util.function.BiConsumer;

/** The row number and column heading select structural operations, cells open a text field. */
final class TableControls extends Ui {
  private final DiagramForms forms;
  private final BiConsumer<Chart, UUID> changed;
  private final Runnable clearSelection;

  TableControls(
      Activity a, DiagramForms forms, BiConsumer<Chart, UUID> changed, Runnable clearSelection) {
    super(a);
    this.forms = forms;
    this.changed = changed;
    this.clearSelection = clearSelection;
  }

  private void apply(Table t, UUID selection) {
    changed.accept(Chart.backed(Chart.Style.TABLE, t), selection);
  }

  private void button(LinearLayout bar, String text, boolean primary, Runnable click) {
    TextView item = center(text(text, 14, primary ? ON_ACCENT : ACCENT, true));
    action(item, primary ? ACCENT : 0, 0, 12, click);
    bar.addView(item, lp(0, 48, 1));
  }

  void cell(Table sheet, UUID hit, boolean readOnly) {
    int r = TablePainter.row(hit), col = TablePainter.column(hit);
    if (r < 0 || col < 0) return;
    String title = "第 " + (r + 1) + " 行 · " + sheet.columns.get(col).name;
    String current = sheet.get(r, col);
    if (readOnly) {
      forms.read(title, current);
      return;
    }
    forms.cell(
        title,
        current,
        text -> {
          if (!text.equals(current)) apply(sheet.set(r, col, text), hit);
        });
  }

  void bind(Table t, UUID selected, LinearLayout bar) {
    int r = TablePainter.row(selected), c = TablePainter.column(selected);
    if (r == -1 && c >= 0) {
      String name = t.columns.get(c).name;
      button(
          bar,
          "改列名",
          true,
          () ->
              forms.label(
                  "修改列名",
                  "列名",
                  name,
                  false,
                  next -> {
                    if (!next.equals(name)) apply(t.rename(c, next), selected);
                  }));
      if (t.columns.size() > 1)
        button(
            bar,
            "删除列",
            false,
            () ->
                forms.confirm(
                    "删除整列？",
                    "「" + name + "」下的所有内容也会删除，可用撤销恢复。",
                    "删除",
                    () -> apply(t.removeColumn(c), null)));
      button(bar, "完成", false, clearSelection);
    } else if (c == -1 && r >= 0) {
      if (r > 0) button(bar, "上移", false, () -> apply(t.moveRow(r, r - 1), address(r - 1, -1)));
      if (r < t.rows.size() - 1)
        button(bar, "下移", false, () -> apply(t.moveRow(r, r + 1), address(r + 1, -1)));
      button(
          bar,
          "删除行",
          false,
          () ->
              forms.confirm(
                  "删除整行？",
                  "将移除第 " + (r + 1) + " 行，可用撤销恢复。",
                  "删除",
                  () -> apply(t.removeRow(r), null)));
      button(bar, "完成", false, clearSelection);
    } else {
      button(bar, "添加行", true, () -> apply(t.addRow(), null));
      button(
          bar,
          "添加列",
          false,
          () -> forms.label("添加列", "列名", "", false, name -> apply(t.addColumn(name), null)));
      if (r >= 0 && c >= 0) button(bar, "编辑", false, () -> cell(t, selected, false));
    }
  }
}
