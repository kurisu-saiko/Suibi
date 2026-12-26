package ink.suibi.ui.diagram;

import android.app.Activity;
import android.widget.*;
import ink.suibi.domain.Chart;
import ink.suibi.domain.Chart.Datum;
import ink.suibi.domain.Chart.Style;
import ink.suibi.ui.Ui;
import java.util.UUID;
import java.util.function.BiConsumer;

/** Chart-specific commands reuse the editor's history, autosave and session lifecycle. */
final class ChartControls extends Ui {
  final LinearLayout styles;
  private final DiagramForms forms;
  private final BiConsumer<Chart, UUID> changed;
  private Chart chart;
  private UUID selected;

  static String name(Style style) {
    switch (style) {
      case BAR:
        return "柱状图";
      case LINE:
        return "折线图";
      case PIE:
        return "饼图";
      default:
        throw new IllegalArgumentException();
    }
  }

  ChartControls(Activity a, DiagramForms forms, BiConsumer<Chart, UUID> changed) {
    super(a);
    this.forms = forms;
    this.changed = changed;
    styles = row();
    pad(styles, 13, 3);
    for (Style style : Style.values()) {
      TextView chip =
          link(
              name(style),
              () -> {
                if (style == chart.style) return;
                try {
                  changed.accept(chart.with(style), selected);
                } catch (IllegalArgumentException invalid) {
                  toast("当前数据含负数，无法切换为饼图");
                }
              });
      chip.setTag(style);
      styles.addView(chip, lp(0, 46, 1));
    }
  }

  private void button(LinearLayout bar, String text, boolean primary, Runnable click) {
    TextView item = center(text(text, 14, primary ? ON_ACCENT : ACCENT, true));
    action(item, primary ? ACCENT : 0, 0, 12, click);
    bar.addView(item, lp(0, 48, 1));
  }

  void edit(Datum original) {
    forms.datum(chart.style, original, d -> changed.accept(chart.put(d), d.id));
  }

  void bind(Chart chart, UUID selected, LinearLayout bar, boolean browsing) {
    this.chart = chart;
    this.selected = selected;
    styles.setVisibility(browsing ? android.view.View.GONE : android.view.View.VISIBLE);
    for (int i = 0; i < styles.getChildCount(); i++) {
      TextView chip = (TextView) styles.getChildAt(i);
      boolean active = chip.getTag() == chart.style;
      chip.setSelected(active);
      chip.setBackground(shape(active ? SOFT : 0, active ? ACCENT : 0, 12));
      chip.setTextColor(active ? ACCENT : MUTED);
    }
    if (browsing) return;
    int index = chart.indexOf(selected);
    if (index < 0) {
      bar.addView(
          center(cut(small(chart.data.isEmpty() ? "可随时切换图表样式" : "点数据项编辑，拖动画布平移"), 2)),
          lp(0, 48, 1.65f));
    } else {
      Datum datum = chart.data.get(index);
      button(bar, "编辑", false, () -> edit(datum));
      if (index > 0)
        button(bar, "前移", false, () -> changed.accept(chart.move(selected, index - 1), selected));
      if (index < chart.data.size() - 1)
        button(bar, "后移", false, () -> changed.accept(chart.move(selected, index + 1), selected));
      button(
          bar,
          "删除",
          false,
          () ->
              forms.confirm(
                  "移除这项数据？",
                  datum.label + "  ·  " + datum.number(),
                  "移除",
                  () -> changed.accept(chart.remove(selected), null)));
    }
    button(bar, index < 0 ? "添加数据" : "添加", true, () -> edit(null));
  }
}
