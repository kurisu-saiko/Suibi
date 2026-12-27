package ink.suibi.ui;

import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.AssetManager;
import android.graphics.*;
import android.util.LruCache;
import android.view.View;
import java.io.*;
import java.lang.ref.WeakReference;
import java.util.concurrent.*;

/** Offline plates only. The cache never receives private user pictures. */
public final class InkScene extends View {
  public enum Layout {
    COVER,
    BANNER,
    TILE,
    FOOT
  }

  private static final String[] PLATES = {"01", "02", "03", "19", "10", "14", "16", "06", "05"};
  private static final String[] TITLES = {
    "远山与鲲", "水镇炊烟", "荷下双鱼", "鹤影", "芦苇松石", "水镇灯影", "梦蝶", "太极云海", "鲲鹏相映"
  };
  private static final int[] TOUR = {0, 1, 2, 7, 8};
  private static final ExecutorService DECODE = Executors.newSingleThreadExecutor();
  private static final LruCache<String, Bitmap> CACHE =
      new LruCache<String, Bitmap>(14 * 1024 * 1024) {
        protected int sizeOf(String key, Bitmap bitmap) {
          return bitmap.getAllocationByteCount();
        }
      };
  private final Layout layout;
  private final int paper;
  private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
  private final Paint wash = new Paint();
  private final RectF dest = new RectF();
  private final Paint ripple = new Paint(Paint.ANTI_ALIAS_FLAG);
  private Shader side, bottom;
  private int plate, tour = -1, request;
  private Bitmap current, prior;
  private ValueAnimator change;
  private float mix = 1;

  public InkScene(Context context, int plate, Layout layout, Palette palette) {
    super(context);
    this.layout = layout;
    this.plate = Math.floorMod(plate, PLATES.length);
    paper = palette.paper;
    setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    ripple.setStyle(Paint.Style.STROKE);
    ripple.setStrokeWidth(getResources().getDisplayMetrics().density * .8f);
  }

  private String description() {
    return TITLES[plate] + "，轻点换景";
  }

  public void enableTour() {
    setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    setContentDescription(description());
    for (int i = 0; i < TOUR.length; i++) if (TOUR[i] == plate) tour = i;
    setOnClickListener(
        v -> {
          tour = (tour + 1) % TOUR.length;
          plate = TOUR[tour];
          setContentDescription(description());
          load(true);
        });
  }

  private static Bitmap decode(AssetManager assets, String path, int sample) {
    String key = path + "/" + sample;
    Bitmap cached = CACHE.get(key);
    if (cached != null) return cached;
    try (InputStream input = assets.open("ink/" + path + ".webp")) {
      BitmapFactory.Options options = new BitmapFactory.Options();
      options.inSampleSize = sample;
      options.inScaled = false;
      Bitmap image = BitmapFactory.decodeStream(input, null, options);
      if (image != null) CACHE.put(key, image);
      return image;
    } catch (IOException missing) {
      return null;
    }
  }

  private void load(boolean animate) {
    int serial = ++request;
    int sample = layout == Layout.TILE || layout == Layout.FOOT ? 4 : 2;
    String name = PLATES[plate];
    AssetManager assets = getContext().getApplicationContext().getAssets();
    WeakReference<InkScene> ref = new WeakReference<>(this);
    DECODE.execute(
        () -> {
          Bitmap decoded = decode(assets, name, sample);
          InkScene scene = ref.get();
          if (scene != null && decoded != null)
            scene.post(() -> scene.present(serial, decoded, animate));
        });
  }

  private void present(int serial, Bitmap image, boolean animate) {
    if (serial != request || !isAttachedToWindow()) return;
    if (change != null) change.cancel();
    prior = animate && ValueAnimator.areAnimatorsEnabled() ? current : null;
    current = image;
    mix = prior == null ? 1 : 0;
    if (prior != null) {
      change = ValueAnimator.ofFloat(0, 1);
      change.setDuration(620);
      change.addUpdateListener(
          a -> {
            mix = (float) a.getAnimatedValue();
            if (mix >= 1) prior = null;
            invalidate();
          });
      change.start();
    }
    invalidate();
  }

  @Override
  protected void onAttachedToWindow() {
    super.onAttachedToWindow();
    load(false);
  }

  @Override
  protected void onDetachedFromWindow() {
    ++request;
    if (change != null) change.cancel();
    change = null;
    current = prior = null;
    super.onDetachedFromWindow();
  }

  @Override
  protected void onSizeChanged(int w, int h, int oldW, int oldH) {
    if (w <= 0 || h <= 0) return;
    int clear = Ui.alpha(paper, 0);
    if (layout == Layout.BANNER || layout == Layout.COVER) {
      side =
          new LinearGradient(
              0,
              0,
              w,
              0,
              new int[] {Ui.alpha(paper, 248), Ui.alpha(paper, 210), clear},
              new float[] {0, layout == Layout.BANNER ? .35f : .14f, .82f},
              Shader.TileMode.CLAMP);
    }
    if (layout != Layout.TILE)
      bottom =
          new LinearGradient(
              0,
              0,
              0,
              h,
              new int[] {Ui.alpha(paper, 182), clear, clear, paper},
              new float[] {0, .19f, .71f, 1},
              Shader.TileMode.CLAMP);
  }

  private void paint(Canvas canvas, Bitmap image, int opacity) {
    float w = getWidth(), h = getHeight();
    float scale = Math.max(w / image.getWidth(), h / image.getHeight());
    float dx = w - image.getWidth() * scale, dy = h - image.getHeight() * scale;
    float left = dx * (layout == Layout.TILE ? .74f : .61f);
    float top = dy * (image.getHeight() > image.getWidth() ? .57f : .63f);
    dest.set(left, top, left + w - dx, top + h - dy);
    ink.setAlpha(opacity);
    canvas.drawBitmap(image, null, dest, ink);
  }

  @Override
  protected void onDraw(Canvas c) {
    c.drawColor(paper);
    if (prior != null) paint(c, prior, 255);
    if (current != null) paint(c, current, Math.round(255 * mix));
    if (side != null) {
      wash.setShader(side);
      c.drawPaint(wash);
    }
    if (bottom != null) {
      wash.setShader(bottom);
      c.drawPaint(wash);
    }
    if (prior != null) {
      ripple.setColor(Ui.alpha(0xfffaf7ee, (int) (200 * (1 - mix))));
      float x = getWidth() * .71f, y = getHeight() * .73f;
      for (int n = 0; n < 3; n++) {
        float radius = (mix - n * .1f) * getWidth() * .31f;
        if (radius > 0)
          c.drawOval(x - radius, y - radius * .21f, x + radius, y + radius * .21f, ripple);
      }
    }
  }
}
