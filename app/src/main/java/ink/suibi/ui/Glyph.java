package ink.suibi.ui;

import android.graphics.*;
import android.graphics.drawable.Drawable;

/** Small original outline icons sharing the same 24-unit grid. */
public final class Glyph extends Drawable {
  private final String name;
  private final int side;
  private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG);

  public Glyph(String name, int color, int size) {
    this.name = name;
    this.side = size;
    ink.setStyle(Paint.Style.STROKE);
    ink.setStrokeWidth(1.8f);
    ink.setStrokeJoin(Paint.Join.ROUND);
    ink.setStrokeCap(Paint.Cap.ROUND);
    ink.setColor(color);
    setBounds(0, 0, size, size);
  }

  private void stroke(Canvas c, float... p) {
    Path path = new Path();
    path.moveTo(p[0], p[1]);
    for (int i = 2; i < p.length; i += 2) path.lineTo(p[i], p[i + 1]);
    c.drawPath(path, ink);
  }

  @Override
  public int getIntrinsicWidth() {
    return side;
  }

  @Override
  public int getIntrinsicHeight() {
    return side;
  }

  @Override
  public void draw(Canvas c) {
    c.save();
    c.translate(getBounds().left, getBounds().top);
    c.scale(getBounds().width() / 24f, getBounds().height() / 24f);
    switch (name) {
      case "graph":
        c.drawRoundRect(8, 2, 16, 8, 1.4f, 1.4f, ink);
        stroke(c, 12, 8, 12, 12, 5, 12, 5, 16);
        stroke(c, 12, 12, 19, 12, 19, 16);
        c.drawRoundRect(1.5f, 16, 8.5f, 22, 1.4f, 1.4f, ink);
        c.drawRoundRect(15.5f, 16, 22.5f, 22, 1.4f, 1.4f, ink);
        break;
      case "fit":
        stroke(c, 3, 9, 3, 3, 9, 3);
        stroke(c, 15, 3, 21, 3, 21, 9);
        stroke(c, 21, 15, 21, 21, 15, 21);
        stroke(c, 3, 15, 3, 21, 9, 21);
        c.drawRoundRect(8, 8, 16, 16, 2, 2, ink);
        break;
      case "minus":
        stroke(c, 5, 12, 19, 12);
        break;
      case "undo":
      case "redo":
        if (name.equals("redo")) c.scale(-1, 1, 12, 12);
        stroke(c, 9, 4, 3, 10, 9, 16);
        Path bend = new Path();
        bend.moveTo(3, 10);
        bend.lineTo(13, 10);
        bend.quadTo(21, 10, 21, 19);
        c.drawPath(bend, ink);
        break;
      case "plus":
        stroke(c, 5, 12, 19, 12);
        stroke(c, 12, 5, 12, 19);
        break;
      case "back":
        stroke(c, 10, 5, 3, 12, 10, 19);
        stroke(c, 3, 12, 21, 12);
        break;
      case "arrow":
        stroke(c, 9, 5, 16, 12, 9, 19);
        break;
      case "down":
        stroke(c, 5, 9, 12, 16, 19, 9);
        break;
      case "check":
        stroke(c, 4, 12, 9, 17, 20, 6);
        break;
      case "close":
        stroke(c, 6, 6, 18, 18);
        stroke(c, 6, 18, 18, 6);
        break;
      case "folder":
        stroke(c, 3, 6, 3, 19, 21, 19, 21, 7, 12, 7, 10, 4.5f, 3, 4.5f, 3, 6);
        stroke(c, 3, 10, 21, 10);
        break;
      case "key":
        c.drawCircle(7.5f, 12, 4.5f, ink);
        stroke(c, 12, 12, 22, 12);
        stroke(c, 20, 12, 20, 16);
        stroke(c, 16, 12, 16, 15);
        break;
      case "eye":
      case "hidden":
        Path path = new Path();
        path.moveTo(2, 12);
        path.quadTo(12, -2, 22, 12);
        path.quadTo(12, 26, 2, 12);
        c.drawPath(path, ink);
        c.drawCircle(12, 12, 3, ink);
        if (name.equals("hidden")) stroke(c, 3, 3, 21, 21);
        break;
      case "menu":
        stroke(c, 3, 5, 21, 5);
        stroke(c, 3, 12, 16, 12);
        stroke(c, 3, 19, 21, 19);
        break;
      case "image":
        c.drawRoundRect(2.5f, 3.5f, 21.5f, 20.5f, 3, 3, ink);
        c.drawCircle(8, 9, 1.6f, ink);
        stroke(c, 3, 17, 8, 13, 11, 16, 16, 10, 21, 16);
        break;
      case "palette":
        Path rim = new Path();
        rim.moveTo(12, 21.5f);
        rim.cubicTo(-1, 21.5f, -1, 2.5f, 12, 2.5f);
        rim.cubicTo(23, 2.5f, 25, 16, 16, 15);
        rim.cubicTo(10, 14, 19, 21.5f, 12, 21.5f);
        c.drawPath(rim, ink);
        for (float[] dot : new float[][] {{6.5f, 12}, {9, 7.6f}, {14, 6.9f}, {17.8f, 10.5f}})
          c.drawCircle(dot[0], dot[1], .65f, ink);
        break;
      case "trash":
        stroke(c, 3, 6, 21, 6);
        stroke(c, 9, 6, 9, 3, 15, 3, 15, 6);
        stroke(c, 5, 6, 6, 21, 18, 21, 19, 6);
        stroke(c, 10, 10, 10, 17);
        stroke(c, 14, 10, 14, 17);
        break;
      case "restore":
        stroke(c, 3, 5, 3, 11, 9, 11);
        c.drawArc(4, 4, 20, 20, 195, 290, false, ink);
        stroke(c, 12, 8, 12, 12, 15, 14);
        break;
      case "pen":
        stroke(c, 4, 20, 5, 15, 17, 3, 21, 7, 9, 19, 4, 20);
        stroke(c, 14, 6, 18, 10);
        stroke(c, 14, 20, 21, 20);
        break;
      case "book":
        c.drawRoundRect(5, 3, 20, 21, 2, 2, ink);
        stroke(c, 9, 3, 9, 21);
        stroke(c, 12, 8, 16, 8);
        break;
      case "info":
        c.drawCircle(12, 12, 9, ink);
        stroke(c, 12, 11, 12, 16);
        stroke(c, 12, 7.5f, 12, 8);
        break;
    }
    c.restore();
  }

  @Override
  public void setAlpha(int a) {
    ink.setAlpha(a);
  }

  @Override
  public void setColorFilter(ColorFilter filter) {
    ink.setColorFilter(filter);
  }

  @Override
  public int getOpacity() {
    return PixelFormat.TRANSLUCENT;
  }
}
