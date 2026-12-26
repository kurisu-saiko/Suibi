package ink.suibi.ui.diagram;

import android.graphics.*;
import android.text.*;
import ink.suibi.domain.Diagram;
import ink.suibi.domain.Diagram.*;
import ink.suibi.ui.Ui;
import java.util.*;

/** Graph-space drawing, layout and hit testing shared by the editor and list previews. */
final class DiagramPainter implements CanvasContent {
  private final Ui ui;
  private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Path outline = new Path();
  private final List<Box> boxes = new ArrayList<>();
  private final Map<UUID, Box> byId = new HashMap<>();
  private final List<Wire> wires = new ArrayList<>();

  static int color(Ui u, Tone tone) {
    boolean night = u.palette.dark;
    switch (tone) {
      case BLUE:
        return night ? 0xff83cfff : 0xff23648e;
      case JADE:
        return night ? 0xff86ddbb : 0xff206852;
      case ROSE:
        return night ? 0xffffa5ba : 0xffaa3356;
      case VIOLET:
        return night ? 0xffc8a6ff : 0xff7445a3;
      default:
        return u.ACCENT;
    }
  }

  private StaticLayout layout(String text, int size, int width, int minimum, int color) {
    TextPaint ink = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    ink.setTextSize(size);
    ink.setColor(color);
    ink.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
    int desired = (int) Math.ceil(Layout.getDesiredWidth(text, ink)) + 2;
    return StaticLayout.Builder.obtain(
            text, 0, text.length(), ink, Math.max(minimum, Math.min(width, desired)))
        .setAlignment(Layout.Alignment.ALIGN_CENTER)
        .setIncludePad(false)
        .setLineSpacing(2, 1)
        .build();
  }

  private void text(Canvas c, StaticLayout label, RectF rect) {
    c.save();
    c.translate(rect.centerX() - label.getWidth() * .5f, rect.centerY() - label.getHeight() * .5f);
    label.draw(c);
    c.restore();
  }

  private final class Box {
    final Node node;
    final StaticLayout label;
    final RectF rect = new RectF();
    final int tint;

    Box(Node n) {
      node = n;
      tint = color(ui, n.tone);
      label = layout(n.text, 15, 150, 60, ui.INK);
      float w = (label.getWidth() + 32) * .5f, h = Math.max(25, (label.getHeight() + 24) * .5f);
      if (n.shape == Shape.DECISION) {
        w *= 1.55f;
        h *= 1.56f;
      }
      if (n.shape == Shape.TERMINAL) w += 10;
      rect.set(-w, -h, w, h);
      center((float) n.x, (float) n.y);
    }

    void center(float x, float y) {
      rect.offsetTo(x - rect.width() / 2, y - rect.height() / 2);
    }

    boolean contains(float x, float y) {
      if (!rect.contains(x, y)) return false;
      return node.shape != Shape.DECISION
          || 2 * Math.abs(x - rect.centerX()) / rect.width()
                  + 2 * Math.abs(y - rect.centerY()) / rect.height()
              <= 1;
    }

    // Intersect the outgoing ray with the visible outline, including diamond corners.
    PointF port(float dx, float dy) {
      float a = 2 * Math.abs(dx) / rect.width(), b = 2 * Math.abs(dy) / rect.height();
      float denominator = node.shape == Shape.DECISION ? a + b : Math.max(a, b);
      if (denominator < .0001f) return new PointF(rect.centerX(), rect.centerY());
      float k = 1 / denominator;
      if (node.shape != Shape.DECISION) {
        float r = radius();
        float qx = Math.abs(dx * k) - (rect.width() * .5f - r);
        float qy = Math.abs(dy * k) - (rect.height() * .5f - r);
        if (qx > 0 && qy > 0 && qx * qx + qy * qy > r * r) {
          float low = 0, high = k;
          for (int i = 0; i < 12; i++) {
            float m = (low + high) * .5f;
            float rx = Math.max(0, Math.abs(dx * m) - (rect.width() * .5f - r));
            float ry = Math.max(0, Math.abs(dy * m) - (rect.height() * .5f - r));
            if (rx * rx + ry * ry > r * r) high = m;
            else low = m;
          }
          k = low;
        }
      }
      return new PointF(rect.centerX() + dx * k, rect.centerY() + dy * k);
    }

    float radius() {
      return node.shape == Shape.TERMINAL
          ? Math.min(rect.height(), rect.width()) * .5f
          : node.shape == Shape.TOPIC ? 17 : 6;
    }

    void draw(Canvas c, boolean active) {
      outline.rewind();
      if (node.shape == Shape.DECISION) {
        outline.moveTo(rect.centerX(), rect.top);
        outline.lineTo(rect.right, rect.centerY());
        outline.lineTo(rect.centerX(), rect.bottom);
        outline.lineTo(rect.left, rect.centerY());
        outline.close();
      } else outline.addRoundRect(rect, radius(), radius(), Path.Direction.CW);
      p.setStyle(Paint.Style.STROKE);
      p.setStrokeWidth(active ? 9 : 4);
      p.setColor(Ui.alpha(tint, active ? 49 : 16));
      c.drawPath(outline, p);
      p.setStyle(Paint.Style.FILL);
      p.setColor(ui.CARD);
      c.drawPath(outline, p);
      p.setColor(Ui.alpha(tint, active ? 36 : 13));
      c.drawPath(outline, p);
      p.setStyle(Paint.Style.STROKE);
      p.setStrokeWidth(active ? 2.5f : 1.35f);
      p.setColor(tint);
      c.drawPath(outline, p);
      text(c, label, rect);
    }
  }

  private final class Wire {
    final Edge edge;
    final Box a, b;
    final Path path = new Path(), arrow = new Path();
    // One cubic controls the visible line, the arrow tangent, label and tap targets.
    PointF start, end;
    float ax, ay, bx, by;

    private float at(float a, float b, float c, float d, float t) {
      float u = 1 - t;
      return a * u * u * u + 3 * b * u * u * t + 3 * c * u * t * t + d * t * t * t;
    }

    private float x(float t) {
      return at(start.x, ax, bx, end.x, t);
    }

    private float y(float t) {
      return at(start.y, ay, by, end.y, t);
    }

    final RectF caption = new RectF();
    final StaticLayout label;
    final boolean paired;

    Wire(Edge e, boolean paired) {
      this.paired = paired;
      edge = e;
      a = byId.get(e.from);
      b = byId.get(e.to);
      label = e.text.isEmpty() ? null : layout(e.text, 12, 108, 14, ui.INK);
      route();
    }

    void route() {
      float dx = b.rect.centerX() - a.rect.centerX(), dy = b.rect.centerY() - a.rect.centerY();
      boolean horizontal = Math.abs(dx) >= Math.abs(dy);
      float u = paired ? dx : horizontal ? dx : 0, v = paired ? dy : horizontal ? 0 : dy;
      float bow = paired ? Math.min(.6f, 68f / Math.max(1, (float) Math.hypot(dx, dy))) : 0;
      PointF s = a.port(u - v * bow, v + u * bow), t = b.port(-u - v * bow, -v + u * bow);
      start = s;
      end = t;
      if (paired) {
        float qx = (s.x + t.x - dy * bow) / 2, qy = (s.y + t.y + dx * bow) / 2;
        ax = (s.x + 2 * qx) / 3;
        ay = (s.y + 2 * qy) / 3;
        bx = (t.x + 2 * qx) / 3;
        by = (t.y + 2 * qy) / 3;
      } else if (horizontal) {
        ax = bx = (s.x + t.x) * .5f;
        ay = s.y;
        by = t.y;
      } else {
        ay = by = (s.y + t.y) * .5f;
        ax = s.x;
        bx = t.x;
      }
      path.rewind();
      path.moveTo(s.x, s.y);
      path.cubicTo(ax, ay, bx, by, t.x, t.y);
      arrow.rewind();
      float vx = t.x - bx, vy = t.y - by;
      if (vx == 0 && vy == 0) {
        vx = t.x - ax;
        vy = t.y - ay;
      }
      float norm = (float) Math.hypot(vx, vy);
      if (edge.directed && norm > .0001f) {
        vx /= norm;
        vy /= norm;
        float x = t.x - vx * 11, y = t.y - vy * 11;
        arrow.moveTo(t.x, t.y);
        arrow.lineTo(x - 5 * vy, y + 5 * vx);
        arrow.lineTo(x + 5 * vy, y - 5 * vx);
        arrow.close();
      }
      if (label != null) {
        float w = label.getWidth() / 2f + 6, h = label.getHeight() / 2f + 4;
        float cx = x(.5f), cy = y(.5f);
        if (horizontal && Math.abs(t.x - s.x) < 2 * w + 28) cy -= h + 12;
        if (!horizontal && Math.abs(t.y - s.y) < 2 * h + 28) cx += w + 12;
        caption.set(cx - w, cy - h, cx + w, cy + h);
      }
    }

    boolean hit(float x, float y, float tolerance) {
      if (caption.contains(x, y)) return true;
      tolerance = Math.max(tolerance, 1.8f);
      float px = start.x, py = start.y;
      double span = Math.hypot(end.x - start.x, end.y - start.y);
      int samples = Math.max(24, Math.min(384, (int) Math.ceil(2 * Math.sqrt(span / tolerance))));
      for (int i = 1; i <= samples; i++) {
        float t = i / (float) samples;
        float nx = x(t), ny = y(t), dx = nx - px, dy = ny - py;
        float f =
            Math.max(
                0,
                Math.min(
                    1, ((x - px) * dx + (y - py) * dy) / Math.max(.00001f, dx * dx + dy * dy)));
        if (Math.hypot(x - px - f * dx, y - py - f * dy) < tolerance) return true;
        px = nx;
        py = ny;
      }
      return false;
    }

    void draw(Canvas c, boolean selected) {
      int tint = selected ? ui.ACCENT : Ui.alpha(b.tint, 193);
      p.setColor(tint);
      p.setStrokeWidth(selected ? 3.4f : 1.9f);
      p.setStyle(Paint.Style.STROKE);
      c.drawPath(path, p);
      p.setStyle(Paint.Style.FILL);
      c.drawPath(arrow, p);
      if (label != null) {
        p.setColor(selected ? ui.SOFT : ui.CARD);
        c.drawRoundRect(caption, 8, 8, p);
        p.setColor(selected ? tint : ui.LINE);
        p.setStrokeWidth(1);
        p.setStyle(Paint.Style.STROKE);
        c.drawRoundRect(caption, 8, 8, p);
        text(c, label, caption);
      }
    }
  }

  DiagramPainter(Ui ui, Diagram diagram) {
    this.ui = ui;

    p.setStrokeCap(Paint.Cap.ROUND);
    for (Node n : diagram.nodes.values()) {
      Box box = new Box(n);
      boxes.add(box);
      byId.put(n.id, box);
    }
    Set<List<UUID>> pairs = new HashSet<>();
    for (Edge e : diagram.edges.values()) pairs.add(Arrays.asList(e.from, e.to));
    for (Edge e : diagram.edges.values())
      wires.add(new Wire(e, pairs.contains(Arrays.asList(e.to, e.from))));
  }

  void move(UUID id, float x, float y) {
    Box box = byId.get(id);
    box.center(x, y);
    for (Wire w : wires) if (w.a == box || w.b == box) w.route();
  }

  @Override
  public UUID hit(float x, float y, float tolerance) {
    for (int i = boxes.size() - 1; i >= 0; i--)
      if (boxes.get(i).contains(x, y)) return boxes.get(i).node.id;
    for (Wire w : wires) if (w.hit(x, y, tolerance)) return w.edge.id;
    return null;
  }

  @Override
  public RectF extent() {
    RectF bounds = new RectF();
    for (Box b : boxes) bounds.union(b.rect);
    for (Wire w : wires) if (w.label != null) bounds.union(w.caption);
    return bounds;
  }

  Node place(Node node, UUID parent) {
    Box created = new Box(node);
    RectF r = created.rect;
    Box source = byId.get(parent);
    float x = r.centerX(), y = r.centerY();
    if (source != null) {
      x = source.rect.right + 84 + r.width() / 2;
    }
    for (int i = 0; i <= boxes.size() * 2; i++) {
      int step = ((i + 1) / 2) * (i % 2 == 1 ? 1 : -1);
      created.center(x, y + step * (r.height() + 40));
      boolean clear = true;
      for (Box b : boxes)
        if (b.rect.intersects(r.left - 20, r.top - 20, r.right + 20, r.bottom + 20)) {
          clear = false;
          break;
        }
      if (clear) return node.move(r.centerX(), r.centerY());
    }
    // A very tall multiline box may span more slots than the number of nodes.
    RectF area = extent();
    return node.move(x, area.bottom + r.height() / 2 + 48);
  }

  @Override
  public void draw(Canvas c, UUID selection) {
    for (Wire w : wires) w.draw(c, w.edge.id.equals(selection));
    for (Box b : boxes)
      if (!c.quickReject(b.rect, Canvas.EdgeType.AA)) b.draw(c, b.node.id.equals(selection));
  }
}
