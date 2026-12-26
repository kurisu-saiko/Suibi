package ink.suibi.ui.diagram;

import android.graphics.*;
import android.view.*;
import ink.suibi.domain.Chart;
import ink.suibi.domain.Diagram;
import ink.suibi.domain.Diagram.Node;
import ink.suibi.domain.Table;
import ink.suibi.domain.Viewport;
import ink.suibi.ui.Ui;
import java.util.UUID;

/** One finger drags blank space or a node. Two fingers always control only the camera. */
final class DiagramCanvas extends View {
  interface Actions {
    void tap(UUID id);

    void moved(Node node);

    void zoom(int percent);
  }

  private final Ui ui;
  private final Actions events;
  private final Viewport camera = new Viewport();
  private final Paint grid = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final float density;
  private final int slop;
  private Diagram graph;
  private CanvasContent painter;
  private UUID selected;
  private boolean canMove, fitPending = true, locatePending;

  void locate() {
    locatePending = true;
    invalidate();
  }

  private void centerSelection() {
    if (painter() instanceof TablePainter) {
      int r = TablePainter.row(selected);
      camera.center(
          Math.min(painter().extent().width() / 2, getWidth() / (2 * density) - 8),
          TablePainter.HEADER + (r + .5) * TablePainter.HEIGHT);
    } else if (painter() instanceof ChartPainter) {
      int i = graph.chart.indexOf(selected);
      if (i < 0) return;
      android.graphics.PointF point = ((ChartPainter) painter()).target(i);
      camera.center(point.x, point.y);
    } else if (graph.nodes.containsKey(selected)) {
      Node node = graph.nodes.get(selected);
      camera.center(node.x, node.y);
    } else if (graph.edges.containsKey(selected)) {
      Diagram.Edge link = graph.edges.get(selected);
      Node from = graph.nodes.get(link.from), to = graph.nodes.get(link.to);
      camera.center((from.x + to.x) / 2, (from.y + to.y) / 2);
    }
    reset();
  }

  private Node held;
  private boolean dragged, pinched;
  private float downX, downY, previousX, previousY, span;
  private double moveX, moveY;

  DiagramCanvas(Ui ui, Diagram graph, Actions events) {
    super(ui.a);
    this.ui = ui;
    this.graph = graph;
    this.events = events;
    density = getResources().getDisplayMetrics().density;
    slop = ViewConfiguration.get(ui.a).getScaledTouchSlop();
    setBackgroundColor(ui.PAPER);
    grid.setColor(Ui.alpha(ui.MUTED, ui.palette.dark ? 58 : 48));
    if (events != null) {
      setFocusable(true);
      setClickable(true);
      setContentDescription("图谱画布");
    } else setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
  }

  void display(Diagram graph, UUID id, boolean canMove) {
    if (this.graph != graph) {
      if (graph.chart != null
          && (graph.chart.style != this.graph.chart.style
              || graph.chart.data.size() != this.graph.chart.data.size())) fitPending = true;
      if (graph.chart != null
          && graph.chart.style == Chart.Style.TABLE
          && this.graph.chart.style == Chart.Style.TABLE) {
        Table before = this.graph.chart.table, after = graph.chart.table;
        if (before.rows.size() != after.rows.size()
            || before.columns.size() != after.columns.size()) {
          float right = TablePainter.INDEX + after.columns.size() * TablePainter.WIDTH;
          float bottom = TablePainter.HEADER + after.rows.size() * TablePainter.HEIGHT;
          double halfW = getWidth() / (2 * density * camera.zoom()),
              halfH = getHeight() / (2 * density * camera.zoom());
          double x = camera.worldX(0), y = camera.worldY(0);
          if (right <= 2 * halfW) x = right / 2;
          else if (after.columns.size() > before.columns.size()) x = right - halfW + 8;
          else x = Math.min(x, right - halfW + 8);
          if (bottom <= 2 * halfH) y = bottom / 2;
          else if (after.rows.size() > before.rows.size()) y = bottom - halfH + 8;
          else y = Math.min(y, bottom - halfH + 8);
          camera.center(x, y);
        }
      }
      this.graph = graph;
      painter = null;
    }
    selected = id;
    this.canMove = canMove;
    invalidate();
  }

  private CanvasContent painter() {
    if (painter == null)
      painter =
          graph.chart == null
              ? new DiagramPainter(ui, graph)
              : graph.chart.style == Chart.Style.TABLE
                  ? new TablePainter(ui, graph.chart.table)
                  : new ChartPainter(ui, graph.chart);
    return painter;
  }

  private void changed() {
    if (events != null) events.zoom((int) Math.round(camera.zoom() * 100));
    invalidate();
  }

  void fit() {
    if (getWidth() < 1 || getHeight() < 1) {
      fitPending = true;
      return;
    }
    RectF r = painter().extent();
    float inset = events == null ? 12 : 56;
    camera.fit(
        r.left,
        r.top,
        r.right,
        r.bottom,
        Math.max(1, getWidth() / density - inset),
        Math.max(1, getHeight() / density - inset));
    fitPending = false;
    changed();
  }

  void magnify(double factor) {
    camera.scale(factor, 0, 0);
    changed();
  }

  void reset() {
    magnify(1 / camera.zoom());
  }

  Node place(UUID parent, String label, Diagram.Shape shape, Diagram.Tone tone) {
    Node source = graph.nodes.get(parent);
    double x = source == null ? camera.worldX(0) : source.x,
        y = source == null ? camera.worldY(0) : source.y;
    return ((DiagramPainter) painter())
        .place(new Node(UUID.randomUUID(), label, x, y, shape, tone), parent);
  }

  void reveal(Node node, Node source) {
    if (Math.abs(camera.screenX(node.x)) > getWidth() * .5 / density - 80
        || Math.abs(camera.screenY(node.y)) > getHeight() * .5 / density - 56) {
      boolean both =
          source != null
              && Math.abs(source.x - node.x) * camera.zoom() < getWidth() / density - 154
              && Math.abs(source.y - node.y) * camera.zoom() < getHeight() / density - 124;
      if (both) camera.center((node.x + source.x) / 2, (node.y + source.y) / 2);
      else camera.center(node.x, node.y);
    }
    invalidate();
  }

  @Override
  protected void onSizeChanged(int w, int h, int oldW, int oldH) {
    if (events == null || oldW == 0 || oldH == 0) fitPending = true;
  }

  @Override
  protected void onDraw(Canvas canvas) {
    if (fitPending) {
      fit();
      if (events != null && painter() instanceof TablePainter && camera.zoom() < .78) {
        camera.scale(.78 / camera.zoom(), 0, 0);
        camera.center(
            Math.min(
                painter().extent().width() / 2, getWidth() / (2 * density * camera.zoom()) - 10),
            Math.min(
                painter().extent().height() / 2, getHeight() / (2 * density * camera.zoom()) - 10));
        changed();
      }
    }
    if (locatePending) {
      locatePending = false;
      if (selected != null) centerSelection();
    }
    float zoom = (float) camera.zoom();
    float cx = getWidth() / 2f, cy = getHeight() / 2f;
    if (events != null && graph.chart == null) {
      float step = 24 * zoom;
      while (step < 17) step *= 2;
      while (step > 38) step /= 2;
      step *= density;
      float x0 = (float) ((cx + camera.screenX(0) * density) % step);
      float y0 = (float) ((cy + camera.screenY(0) * density) % step);
      for (float x = x0; x < getWidth(); x += step)
        for (float y = y0; y < getHeight(); y += step) canvas.drawCircle(x, y, density, grid);
    }
    canvas.save();
    canvas.translate(cx, cy);
    canvas.scale(density * zoom, density * zoom);
    canvas.translate((float) -camera.worldX(0), (float) -camera.worldY(0));
    painter().draw(canvas, selected);
    canvas.restore();
  }

  private float dx(float x) {
    return (x - getWidth() * .5f) / density;
  }

  private float dy(float y) {
    return (y - getHeight() * .5f) / density;
  }

  private UUID hit(float x, float y) {
    return painter()
        .hit(
            (float) camera.worldX(dx(x)),
            (float) camera.worldY(dy(y)),
            (float) (11 / camera.zoom()));
  }

  private void cancelDrag() {
    if (held != null && dragged) {
      ((DiagramPainter) painter()).move(held.id, (float) held.x, (float) held.y);
      invalidate();
    }
    held = null;
  }

  // Compute the focus of the two remaining fingers even after a pointer-index change.
  private void focus(MotionEvent e, int skip, boolean apply) {
    int i = skip == 0 ? 1 : 0;
    int j = skip == 0 || skip == 1 ? 2 : 1;
    float x = e.getX(i), y = e.getY(i), distance = 0;
    if (j < e.getPointerCount()) {
      distance = (float) Math.hypot(x - e.getX(j), y - e.getY(j));
      x = (x + e.getX(j)) * .5f;
      y = (y + e.getY(j)) * .5f;
    }
    if (apply && span > 0 && distance > 0) {
      camera.scale(distance / span, dx(previousX), dy(previousY));
      camera.pan((x - previousX) / density, (y - previousY) / density);
      changed();
    }
    previousX = x;
    previousY = y;
    span = distance;
  }

  @Override
  public boolean onTouchEvent(MotionEvent e) {
    if (events == null || !isEnabled()) return false;
    float x = e.getX(), y = e.getY();
    switch (e.getActionMasked()) {
      case MotionEvent.ACTION_DOWN:
        getParent().requestDisallowInterceptTouchEvent(true);
        dragged = pinched = false;
        downX = previousX = x;
        downY = previousY = y;
        held = canMove ? graph.nodes.get(hit(x, y)) : null;
        break;
      case MotionEvent.ACTION_POINTER_DOWN:
        cancelDrag();
        pinched = true;
        focus(e, -1, false);
        break;
      case MotionEvent.ACTION_POINTER_UP:
        focus(e, e.getActionIndex(), false);
        break;
      case MotionEvent.ACTION_MOVE:
        if (e.getPointerCount() > 1) {
          focus(e, -1, true);
          break;
        }
        if (!dragged && !pinched && Math.hypot(x - downX, y - downY) < slop) break;
        dragged = true;
        if (held != null) {
          moveX = held.x + (x - downX) / density / camera.zoom();
          moveY = held.y + (y - downY) / density / camera.zoom();
          ((DiagramPainter) painter()).move(held.id, (float) moveX, (float) moveY);
        } else camera.pan((x - previousX) / density, (y - previousY) / density);
        previousX = x;
        previousY = y;
        invalidate();
        break;
      case MotionEvent.ACTION_UP:
        if (held != null && dragged) events.moved(held.move(moveX, moveY));
        else if (!dragged && !pinched) {
          performClick();
          events.tap(hit(x, y));
        }
        held = null;
        getParent().requestDisallowInterceptTouchEvent(false);
        break;
      case MotionEvent.ACTION_CANCEL:
        cancelDrag();
        getParent().requestDisallowInterceptTouchEvent(false);
        break;
    }
    return true;
  }

  @Override
  public boolean performClick() {
    super.performClick();
    return true;
  }
}
