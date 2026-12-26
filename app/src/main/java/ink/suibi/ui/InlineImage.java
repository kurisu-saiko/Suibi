package ink.suibi.ui;

import android.graphics.*;
import android.text.*;
import android.text.style.ReplacementSpan;
import android.widget.TextView;
import ink.suibi.domain.Figure;
import java.util.*;

/** Android moves these spans with the surrounding text. Only their IDs and offsets are saved. */
public final class InlineImage extends ReplacementSpan {
  final UUID id;
  private final UUID space;
  private final Photos photos;
  private final TextView body;
  private final int height, corner;
  private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
  private final RectF frame = new RectF();

  public InlineImage(TextView body, Photos photos, UUID space, UUID id) {
    this.id = id;
    this.space = space;
    this.body = body;
    this.photos = photos;
    height = photos.d(206);
    corner = photos.d(12);
  }

  @Override
  public int getSize(Paint paint, CharSequence text, int start, int end, Paint.FontMetricsInt fm) {
    if (fm != null) {
      fm.top = fm.ascent = -height;
      fm.descent = fm.bottom = 0;
    }
    return Math.max(
        1, body.getMeasuredWidth() - body.getTotalPaddingLeft() - body.getTotalPaddingRight() - 1);
  }

  @Override
  public void draw(
      Canvas canvas,
      CharSequence text,
      int start,
      int end,
      float x,
      int top,
      int y,
      int bottom,
      Paint paint) {
    frame.set(x, y - height, x + getSize(paint, text, start, end, null), y);
    if (canvas.quickReject(frame, Canvas.EdgeType.AA)) return;
    ink.setColor(photos.SOFT);
    canvas.drawRoundRect(frame, corner, corner, ink);
    Bitmap bitmap = photos.load(body, space, id, 960);
    if (bitmap != null) {
      Path clip = new Path();
      clip.addRoundRect(frame, corner, corner, Path.Direction.CW);
      canvas.save();
      canvas.clipPath(clip);
      Photos.drawBitmap(canvas, ink, bitmap, frame, false);
      canvas.restore();
    } else {
      ink.setColor(photos.MUTED);
      ink.setTextSize(photos.d(14));
      ink.setTextAlign(Paint.Align.CENTER);
      canvas.drawText("图片", frame.centerX(), frame.centerY(), ink);
    }
  }

  static List<Figure> collect(Editable text) {
    List<Figure> found = new ArrayList<>();
    for (InlineImage image : text.getSpans(0, text.length(), InlineImage.class)) {
      int offset = text.getSpanStart(image);
      if (offset >= 0 && offset < text.length() && text.charAt(offset) == Figure.OBJECT)
        found.add(new Figure(offset, image.id));
    }
    found.sort(Comparator.comparingInt(f -> f.offset));
    return found;
  }
}
