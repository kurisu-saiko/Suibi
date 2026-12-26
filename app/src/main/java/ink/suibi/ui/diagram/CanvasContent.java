package ink.suibi.ui.diagram;

import android.graphics.Canvas;
import android.graphics.RectF;
import java.util.UUID;

/** Geometry and interaction in logical canvas units. Camera gestures are independent of type. */
interface CanvasContent {
  RectF extent();

  UUID hit(float x, float y, float tolerance);

  void draw(Canvas canvas, UUID selection);
}
