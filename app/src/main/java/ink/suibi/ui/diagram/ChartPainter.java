package ink.suibi.ui.diagram;

import android.graphics.*;
import android.text.*;
import ink.suibi.domain.Chart;
import ink.suibi.domain.Chart.Datum;
import ink.suibi.domain.Chart.Style;
import ink.suibi.domain.Diagram.Tone;
import ink.suibi.ui.Ui;
import java.util.*;

/** Scaled vectors for charts, their list thumbnails and their interactive targets. */
final class ChartPainter implements CanvasContent {
  private final Ui ui;
  private final Chart chart;
  private final Paint brush = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final TextPaint ink = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
  private final int count;
  private final float width, height, step;
  private final double min, max, total;
  private final float[] angles;
  private final Tone[] tones = Tone.values();
  private static final float LEFT = 56,
      TOP = 35,
      BOTTOM = 214,
      LEGEND = 246,
      CX = 150,
      CY = 119,
      RADIUS = 98;

  ChartPainter(Ui ui, Chart chart) {
    this.ui = ui;
    this.chart = chart;
    this.count = chart.data.size();
    double low = 0, high = 0, sum = 0;
    for (Datum d : chart.data) {
      double n = d.value.doubleValue();
      low = Math.min(low, n);
      high = Math.max(high, n);
      sum += n;
    }
    min = low;
    max = high == low ? 1 : high;
    total = sum;
    angles = new float[count + 1];
    if (chart.style == Style.PIE && total > 0) {
      double cumulative = 0;
      for (int i = 0; i < count; i++) {
        cumulative += value(i);
        angles[i + 1] = (float) (360 * cumulative / total);
      }
    }
    width = chart.style == Style.PIE ? 300 : Math.max(300, LEFT + 16 + count * 68f);
    height = chart.style == Style.PIE ? LEGEND + Math.max(1, count) * 35 + 12 : 286;
    step = (width - LEFT - 16) / Math.max(1, count);
    ink.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
    brush.setStrokeCap(Paint.Cap.ROUND);
  }

  private double value(int i) {
    return chart.data.get(i).value.doubleValue();
  }

  PointF target(int i) {
    return chart.style == Style.PIE
        ? new PointF(CX, LEGEND + i * 35 + 17)
        : new PointF(x(i), y(value(i)));
  }

  private float x(int i) {
    return LEFT + (i + .5f) * step;
  }

  private float y(double n) {
    return BOTTOM - (float) ((n - min) / (max - min)) * (BOTTOM - TOP);
  }

  private int color(int i) {
    return DiagramPainter.color(ui, tones[i % tones.length]);
  }

  private void text(
      Canvas c, String s, float x, float y, int size, int color, Paint.Align align, float room) {
    ink.setColor(color);
    ink.setTextSize(size);
    ink.setTextAlign(align);
    String label = TextUtils.ellipsize(s, ink, room, TextUtils.TruncateAt.END).toString();
    c.drawText(label, x, y - (ink.ascent() + ink.descent()) / 2, ink);
  }

  private void stroke(
      Canvas c, float x, float y, float right, float bottom, int color, float width) {
    brush.setColor(color);
    brush.setStyle(Paint.Style.STROKE);
    brush.setStrokeWidth(width);
    c.drawLine(x, y, right, bottom, brush);
  }

  private String format(double value) {
    if (value == 0) return "0";
    double a = Math.abs(value);
    if (a >= 1000000 || a < .001) return String.format(Locale.ROOT, "%.1e", value);
    return java.math.BigDecimal.valueOf(value)
        .round(new java.math.MathContext(5))
        .stripTrailingZeros()
        .toPlainString();
  }

  private void series(Canvas c, UUID selected) {
    float baseline = y(0);
    for (int k = 0; k < 5; k++) {
      double v = min + (max - min) * k / 4;
      float level = y(v);
      stroke(c, LEFT, level, width - 16, level, ui.LINE, 1);
      text(c, format(v), LEFT - 6, level, 10, ui.MUTED, Paint.Align.RIGHT, LEFT - 10);
    }
    stroke(c, LEFT, baseline, width - 16, baseline, ui.MUTED, 1.2f);
    if (chart.style == Style.LINE) {
      for (int i = 1; i < count; i++)
        stroke(c, x(i - 1), y(value(i - 1)), x(i), y(value(i)), ui.ACCENT, 2.6f);
    }
    for (int i = 0; i < count; i++) {
      float x = x(i), y = y(value(i));
      Datum item = chart.data.get(i);
      boolean active = item.id.equals(selected);
      int tint = chart.style == Style.LINE ? ui.ACCENT : color(i);
      brush.setStyle(Paint.Style.FILL);
      if (active) {
        brush.setColor(Ui.alpha(tint, 25));
        c.drawRoundRect(x - step * .46f, 10, x + step * .46f, height - 7, 12, 12, brush);
      }
      if (chart.style == Style.BAR) {
        float extent = Math.min(27, step * .29f);
        brush.setColor(tint);
        c.drawRoundRect(
            x - extent,
            Math.min(y, baseline),
            x + extent,
            Math.max(y, baseline) + .8f,
            5,
            5,
            brush);
      } else {
        brush.setColor(tint);
        c.drawCircle(x, y, active ? 8 : 6, brush);
        brush.setColor(ui.CARD);
        c.drawCircle(x, y, 3, brush);
      }
      text(
          c,
          format(value(i)),
          x,
          y + (value(i) < 0 ? 15 : -15),
          12,
          tint,
          Paint.Align.CENTER,
          step - 4);
      text(c, item.label, x, 258, 13, active ? tint : ui.INK, Paint.Align.CENTER, step - 6);
    }
  }

  private void pie(Canvas c, UUID selected) {
    brush.setStyle(Paint.Style.FILL);
    brush.setColor(ui.SOFT);
    c.drawCircle(CX, CY, RADIUS, brush);
    for (int i = 0; i < count; i++) {
      Datum item = chart.data.get(i);
      boolean active = item.id.equals(selected);
      float r = RADIUS + (active ? 5 : 0), y = LEGEND + 17 + i * 35f;
      int tint = color(i);
      brush.setColor(tint);
      if (total > 0 && angles[i + 1] > angles[i])
        c.drawArc(
            CX - r, CY - r, CX + r, CY + r, angles[i] - 90, angles[i + 1] - angles[i], true, brush);
      brush.setColor(active ? ui.SOFT : ui.PAPER);
      c.drawRoundRect(7, y - 16, width - 7, y + 16, 8, 8, brush);
      brush.setColor(tint);
      c.drawCircle(21, y, 5, brush);
      text(c, item.label, 34, y, 13, ui.INK, Paint.Align.LEFT, 115);
      text(c, format(value(i)), 217, y, 12, ui.MUTED, Paint.Align.RIGHT, 65);
      String fraction =
          total > 0 ? String.format(Locale.ROOT, "%.1f%%", 100 * value(i) / total) : "—";
      text(c, fraction, 284, y, 12, tint, Paint.Align.RIGHT, 63);
    }
    brush.setColor(ui.CARD);
    c.drawCircle(CX, CY, 59, brush);
    text(c, "合计", CX, CY - 13, 12, ui.MUTED, Paint.Align.CENTER, 94);
    text(c, format(total), CX, CY + 12, 19, ui.INK, Paint.Align.CENTER, 100);
    if (total == 0) text(c, "至少添加一个正数以显示占比", CX, 230, 12, ui.MUTED, Paint.Align.CENTER, 274);
  }

  @Override
  public RectF extent() {
    return new RectF(0, 0, width, height);
  }

  @Override
  public UUID hit(float x, float y, float tolerance) {
    if (count == 0 || !extent().contains(x, y)) return null;
    int index;
    if (chart.style != Style.PIE) index = (int) Math.floor((x - LEFT) / step);
    else if (y >= LEGEND) index = (int) ((y - LEGEND) / 35);
    else {
      double r = Math.hypot(x - CX, y - CY);
      if (total == 0 || r < 59 || r > RADIUS + 5) return null;
      double angle = (Math.toDegrees(Math.atan2(y - CY, x - CX)) + 450) % 360;
      index = 0;
      while (index < count && angles[index + 1] <= angle) index++;
    }
    return index < 0 || index >= count ? null : chart.data.get(index).id;
  }

  @Override
  public void draw(Canvas c, UUID selection) {
    brush.setStyle(Paint.Style.FILL);
    brush.setColor(ui.CARD);
    c.drawRoundRect(extent(), 15, 15, brush);
    if (count == 0) {
      brush.setColor(ui.SOFT);
      for (int i = 0; i < 3; i++)
        c.drawRoundRect(109 + i * 31, 103 - i * 17, 130 + i * 31, 135, 5, 5, brush);
      text(c, "从第一项数据开始", 150, 166, 16, ui.INK, Paint.Align.CENTER, 278);
      text(c, "添加名称和数值后，这里会显示图表", 150, 193, 12, ui.MUTED, Paint.Align.CENTER, 280);
    } else if (chart.style == Style.PIE) pie(c, selection);
    else series(c, selection);
  }
}
