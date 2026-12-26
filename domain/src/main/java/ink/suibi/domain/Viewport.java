package ink.suibi.domain;

/** Transforms dp coordinates around a moving pinch focus. No dependency on Android. */
public final class Viewport {
  public static final double MIN = 0.05, MAX = 32;
  private double x, y, zoom = 1;

  public double zoom() {
    return zoom;
  }

  public double worldX(double offset) {
    return x + offset / zoom;
  }

  public double worldY(double offset) {
    return y + offset / zoom;
  }

  public double screenX(double world) {
    return (world - x) * zoom;
  }

  public double screenY(double world) {
    return (world - y) * zoom;
  }

  public void center(double x, double y) {
    this.x = x;
    this.y = y;
  }

  public void pan(double dx, double dy) {
    x -= dx / zoom;
    y -= dy / zoom;
  }

  public void scale(double factor, double focusX, double focusY) {
    if (!Double.isFinite(factor) || factor <= 0) return;
    double anchorX = worldX(focusX), anchorY = worldY(focusY);
    zoom = Math.min(MAX, Math.max(MIN, zoom * factor));
    center(anchorX - focusX / zoom, anchorY - focusY / zoom);
  }

  public void fit(double minX, double minY, double maxX, double maxY, double width, double height) {
    center((minX + maxX) / 2, (minY + maxY) / 2);
    zoom =
        Math.max(
            MIN,
            Math.min(
                1, Math.min(width / Math.max(1, maxX - minX), height / Math.max(1, maxY - minY))));
  }
}
