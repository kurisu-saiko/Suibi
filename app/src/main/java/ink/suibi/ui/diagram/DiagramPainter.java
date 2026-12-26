package ink.suibi.ui.diagram;

import android.graphics.*;
import android.text.*;
import ink.suibi.domain.Diagram;
import ink.suibi.domain.Diagram.*;
import ink.suibi.ui.Ui;
import java.util.*;

/** Graph-space drawing, layout and hit testing shared by the editor and list previews. */
final class DiagramPainter {
  private final Ui ui;
  private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final Path outline = new Path();
  private final List<Box> boxes = new ArrayList<>();
  private final Map<UUID, Box> byId = new HashMap<>();
  private final List<Wire> wires = new ArrayList<>();
  private final boolean flow;
  private final float[] point = new float[2], tangent = new float[2];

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
    final PathMeasure measure = new PathMeasure();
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
      float u = flow ? dx : horizontal ? dx : 0, v = flow ? dy : horizontal ? 0 : dy;
      float bow = paired ? Math.min(.6f, 68f / Math.max(1, (float) Math.hypot(dx, dy))) : 0;
      PointF s = a.port(u - v * bow, v + u * bow), t = b.port(-u - v * bow, -v + u * bow);
      path.rewind();
      path.moveTo(s.x, s.y);
      if (flow) {
        if (paired) path.quadTo((s.x + t.x - dy * bow) / 2, (s.y + t.y + dx * bow) / 2, t.x, t.y);
        else path.lineTo(t.x, t.y);
      } else if (horizontal) {
        float mid = (s.x + t.x) * .5f;
        path.cubicTo(mid, s.y, mid, t.y, t.x, t.y);
      } else {
        float mid = (s.y + t.y) * .5f;
        path.cubicTo(s.x, mid, t.x, mid, t.x, t.y);
      }
      measure.setPath(path, false);
      float len = measure.getLength();
      arrow.rewind();
      if (flow && len > 1 && measure.getPosTan(len, point, tangent)) {
        float x = t.x - tangent[0] * 10, y = t.y - tangent[1] * 10;
        arrow.moveTo(t.x, t.y);
        arrow.lineTo(x - 4.6f * tangent[1], y + 4.6f * tangent[0]);
        arrow.lineTo(x + 4.6f * tangent[1], y - 4.6f * tangent[0]);
        arrow.close();
      }
      if (label != null) {
        if (!measure.getPosTan(len * .5f, point, null)) {
          point[0] = (s.x + t.x) / 2;
          point[1] = (s.y + t.y) / 2;
        }
        float w = label.getWidth() / 2f + 6, h = label.getHeight() / 2f + 4;
        caption.set(point[0] - w, point[1] - h, point[0] + w, point[1] + h);
      }
    }

    boolean hit(float x, float y, float tolerance) {
      if (caption.contains(x, y)) return true;
      float len = measure.getLength(), px = 0, py = 0;
      for (int i = 0; i <= 24; i++) {
        if (!measure.getPosTan(len * i / 24, point, null)) break;
        float dx = point[0] - px, dy = point[1] - py;
        if (i > 0) {
          float t =
              Math.max(
                  0,
                  Math.min(
                      1, ((x - px) * dx + (y - py) * dy) / Math.max(.00001f, dx * dx + dy * dy)));
          if (Math.hypot(x - px - t * dx, y - py - t * dy) < tolerance) return true;
        }
        px = point[0];
        py = point[1];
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
    flow = diagram.model == Model.FLOWCHART;
    p.setStrokeCap(Paint.Cap.ROUND);
    for (Node n : diagram.nodes.values()) {
      Box box = new Box(n);
      boxes.add(box);
      byId.put(n.id, box);
    }
    Set<List<UUID>> pairs = new HashSet<>();
    for (Edge e : diagram.edges.values()) pairs.add(Arrays.asList(e.from, e.to));
    for (Edge e : diagram.edges.values())
      wires.add(new Wire(e, flow && pairs.contains(Arrays.asList(e.to, e.from))));
  }

  void move(UUID id, float x, float y) {
    Box box = byId.get(id);
    box.center(x, y);
    for (Wire w : wires) if (w.a == box || w.b == box) w.route();
  }

  UUID hit(float x, float y, float tolerance) {
    for (int i = boxes.size() - 1; i >= 0; i--)
      if (boxes.get(i).contains(x, y)) return boxes.get(i).node.id;
    for (Wire w : wires) if (w.hit(x, y, tolerance)) return w.edge.id;
    return null;
  }

  RectF extent() {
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
      if (flow) y = source.rect.bottom + 88 + r.height() / 2;
      else x = source.rect.right + 84 + r.width() / 2;
    }
    for (int i = 0; i <= boxes.size() * 2; i++) {
      int step = ((i + 1) / 2) * (i % 2 == 1 ? 1 : -1);
      created.center(
          x + (flow ? step * (r.width() + 42) : 0), y + (flow ? 0 : step * (r.height() + 40)));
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
    return flow
        ? node.move(area.right + r.width() / 2 + 48, y)
        : node.move(x, area.bottom + r.height() / 2 + 48);
  }

  void draw(Canvas c, UUID selection) {
    for (Wire w : wires) w.draw(c, w.edge.id.equals(selection));
    for (Box b : boxes)
      if (!c.quickReject(b.rect, Canvas.EdgeType.AA)) b.draw(c, b.node.id.equals(selection));
  }
}
