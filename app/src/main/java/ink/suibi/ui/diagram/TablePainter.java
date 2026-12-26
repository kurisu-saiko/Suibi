package ink.suibi.ui.diagram;

import android.graphics.*;
import android.text.TextPaint;
import android.text.TextUtils;
import ink.suibi.domain.Table;
import ink.suibi.ui.Ui;
import java.util.UUID;

/** Draw only visible cells. Selection addresses are local to the view, never serialized. */
final class TablePainter implements CanvasContent {
  static final int INDEX = 36, HEADER = 46, WIDTH = 112, HEIGHT = 52;
  private final Table sheet;
  private final Ui ui;
  private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final TextPaint ink = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
  private final RectF bounds;

  TablePainter(Ui ui, Table sheet) {
    this.ui = ui;
    this.sheet = sheet;
    bounds =
        new RectF(
            0,
            0,
            INDEX + WIDTH * (float) sheet.columns.size(),
            HEADER + HEIGHT * (float) sheet.rows.size());
  }

  static int row(UUID id) {
    return id == null ? -2 : (int) id.getMostSignificantBits() - 1;
  }

  static int column(UUID id) {
    return id == null ? -2 : (int) id.getLeastSignificantBits() - 1;
  }

  static UUID address(int row, int column) {
    return new UUID(row + 1, column + 1);
  }

  @Override
  public RectF extent() {
    return bounds;
  }

  @Override
  public UUID hit(float x, float y, float tolerance) {
    if (!bounds.contains(x, y) || x < INDEX && y < HEADER) return null;
    return address(
        y < HEADER ? -1 : (int) ((y - HEADER) / HEIGHT),
        x < INDEX ? -1 : (int) ((x - INDEX) / WIDTH));
  }

  private void fill(Canvas c, float x, float y, float w, float h, int color) {
    paint.setColor(color);
    // Keep a one-unit border on the right and bottom.
    paint.setStyle(Paint.Style.FILL);
    c.drawRect(x, y, x + w - 1, y + h - 1, paint);
  }

  private void label(
      Canvas c,
      String value,
      float x,
      float y,
      float width,
      int color,
      boolean center,
      boolean bold) {
    ink.setTextSize(bold ? 14 : 13.5f);
    ink.setFakeBoldText(bold);
    ink.setColor(color);
    ink.setTextAlign(center ? Paint.Align.CENTER : Paint.Align.LEFT);
    CharSequence shortText =
        TextUtils.ellipsize(value.replace('\n', ' '), ink, width - 14, TextUtils.TruncateAt.END);
    c.drawText(
        shortText.toString(),
        center ? x + width / 2 : x + 9,
        y - (ink.descent() + ink.ascent()) * .5f,
        ink);
  }

  @Override
  public void draw(Canvas c, UUID selection) {
    Rect clip = c.getClipBounds();
    int left = Math.max(0, (clip.left - INDEX) / WIDTH),
        top = Math.max(0, (clip.top - HEADER) / HEIGHT);
    int right = Math.min(sheet.columns.size(), 1 + (clip.right - INDEX) / WIDTH);
    int bottom = Math.min(sheet.rows.size(), 1 + (clip.bottom - HEADER) / HEIGHT);
    int sr = row(selection), sc = column(selection);
    c.save();
    Path shape = new Path();
    shape.addRoundRect(bounds, 12, 12, Path.Direction.CW);
    c.clipPath(shape);
    paint.setColor(ui.LINE);
    paint.setStyle(Paint.Style.FILL);
    c.drawRect(bounds, paint);
    fill(c, 0, 0, INDEX, HEADER, ui.SOFT);
    label(c, "#", 0, HEADER / 2, INDEX, ui.MUTED, true, false);
    for (int col = left; col < right; col++) {
      int x = INDEX + col * WIDTH;
      fill(c, x, 0, WIDTH, HEADER, col == sc ? ui.ACCENT : ui.SOFT);
      label(
          c,
          sheet.columns.get(col).name,
          x,
          HEADER / 2,
          WIDTH,
          col == sc ? ui.ON_ACCENT : ui.ACCENT,
          false,
          true);
    }
    for (int row = top; row < bottom; row++) {
      int y = HEADER + row * HEIGHT;
      fill(c, 0, y, INDEX, HEIGHT, row == sr ? ui.ACCENT : ui.SOFT);
      label(
          c,
          String.valueOf(row + 1),
          0,
          y + HEIGHT / 2,
          INDEX,
          row == sr ? ui.ON_ACCENT : ui.MUTED,
          true,
          false);
      for (int col = left; col < right; col++) {
        int x = INDEX + col * WIDTH;
        boolean active = col == sc && row == sr;
        boolean band = sr == -1 && sc == col || sc == -1 && sr == row;
        fill(c, x, y, WIDTH, HEIGHT, active || band ? ui.SOFT : row % 2 == 0 ? ui.CARD : ui.PAPER);
        if (active) {
          paint.setStyle(Paint.Style.STROKE);
          paint.setStrokeWidth(2);
          paint.setColor(ui.ACCENT);
          c.drawRect(x + 1, y + 1, x + WIDTH - 2, y + HEIGHT - 2, paint);
        }
        String text = sheet.get(row, col);
        if (!text.isEmpty()) label(c, text, x, y + HEIGHT / 2, WIDTH, ui.INK, false, false);
      }
    }
    c.restore();
    paint.setStyle(Paint.Style.STROKE);
    paint.setStrokeWidth(1);
    paint.setColor(ui.LINE);
    c.drawPath(shape, paint);
  }
}
