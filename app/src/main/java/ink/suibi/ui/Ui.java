package ink.suibi.ui;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.*;
import android.os.Build;
import android.text.InputType;
import android.text.TextUtils;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import java.util.Locale;

public class Ui {
  private static Typeface song;
  public final boolean inkStyle;
  public final Palette palette;
  public final int PAPER, INK, ACCENT, SOFT, MUTED, HINT, LINE, CARD, ON_ACCENT, RUST;
  public static final int TRANSPARENT = 0;
  public static final int ALL = -1, WRAP = -2;
  public final Activity a;
  public final int gutter = 23;

  public Ui(Activity activity) {
    a = activity;
    palette = Palette.current(a);
    inkStyle = palette == Palette.INK;
    PAPER = palette.paper;
    INK = palette.ink;
    ACCENT = palette.accent;
    SOFT = palette.soft;
    MUTED = palette.muted;
    HINT = palette.hint;
    LINE = palette.line;
    CARD = palette.card;
    ON_ACCENT = palette.onAccent;
    RUST = palette.danger;
  }

  public static int alpha(int color, int opacity) {
    return (color & 0x00ffffff) | (opacity << 24);
  }

  public int d(float dp) {
    return Math.round(dp * a.getResources().getDisplayMetrics().density);
  }

  public int height(int v) {
    return v < 0 ? v : d(v);
  }

  public LinearLayout row() {
    LinearLayout v = new LinearLayout(a);
    v.setGravity(Gravity.CENTER_VERTICAL);
    return v;
  }

  public LinearLayout column() {
    LinearLayout v = new LinearLayout(a);
    v.setOrientation(LinearLayout.VERTICAL);
    return v;
  }

  public LinearLayout.LayoutParams lp(int width, int height, float weight) {
    return new LinearLayout.LayoutParams(height(width), height(height), weight);
  }

  public void add(LinearLayout box, View v, int h, int top) {
    LinearLayout.LayoutParams lp = lp(ALL, h, 0);
    lp.topMargin = d(top);
    box.addView(v, lp);
  }

  public void add(LinearLayout box, View v) {
    add(box, v, WRAP, 0);
  }

  public void pad(View v, int x, int y) {
    v.setPadding(d(x), d(y), d(x), d(y));
  }

  public void gap(LinearLayout box, int dp) {
    // A plain WRAP_CONTENT View consumes the remaining viewport on ScrollView remeasure.
    add(box, new Space(a), dp, 0);
  }

  public void rule(LinearLayout layout) {
    View line = new View(a);
    line.setBackgroundColor(LINE);
    layout.addView(line, new LinearLayout.LayoutParams(ALL, Math.max(1, d(.7f))));
  }

  public ScrollView scroll(View child) {
    ScrollView sv = new ScrollView(a);
    sv.setFillViewport(true);
    sv.setVerticalScrollBarEnabled(false);
    sv.addView(child, new FrameLayout.LayoutParams(ALL, WRAP));
    return sv;
  }

  public TextView text(String label, float sp, int color, boolean bold) {
    TextView v = new TextView(a);
    v.setText(label);
    v.setTextSize(sp);
    v.setTextColor(color);
    v.setIncludeFontPadding(false);
    v.setLineSpacing(d(1), 1.08f);
    if (bold) v.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL), Typeface.BOLD);
    v.setGravity(Gravity.CENTER_VERTICAL);
    v.setTextLocale(Locale.SIMPLIFIED_CHINESE);
    return v;
  }

  public TextView small(String s) {
    return text(s, 13, MUTED, false);
  }

  public TextView headline(String title, int size) {
    TextView t = text(title, size, INK, !inkStyle);
    t.setTypeface(displayFace());
    if (inkStyle) t.setLetterSpacing(.045f);
    return t;
  }

  public Typeface displayFace() {
    if (!inkStyle) return Typeface.create("serif", Typeface.BOLD);
    if (song == null) {
      try {
        song = Typeface.createFromAsset(a.getAssets(), "ink/song.ttf");
      } catch (RuntimeException unavailable) {
        song = Typeface.SERIF;
      }
    }
    return song;
  }

  public TextView seal(String character) {
    TextView mark = center(text(character, 12, 0xfffff9ea, false));
    mark.setTypeface(displayFace());
    mark.setBackground(shape(0xffa53f2e, 0, 3));
    mark.setRotation(-4);
    mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
    return mark;
  }

  public View art(int index, InkScene.Layout layout) {
    if (inkStyle) return new InkScene(a, index, layout, palette);
    return new Landscape(a, index, layout == InkScene.Layout.TILE);
  }

  public FrameLayout banner(int plate, String title, String note, boolean interactive) {
    FrameLayout frame = new FrameLayout(a);
    View painting = art(plate, InkScene.Layout.BANNER);
    if (interactive && painting instanceof InkScene) ((InkScene) painting).enableTour();
    frame.addView(painting, new FrameLayout.LayoutParams(ALL, ALL));
    LinearLayout copy = column(), line = row();
    TextView heading = cut(headline(title, 28), 2);
    line.addView(heading, lp(WRAP, WRAP, 0));
    if (inkStyle && title.length() <= 5) {
      LinearLayout.LayoutParams at = lp(19, 19, 0);
      at.setMarginStart(d(9));
      line.addView(seal("记"), at);
    }
    add(copy, line);
    if (!note.isEmpty()) add(copy, small(note), WRAP, 8);
    copy.setPadding(d(4), d(10), d(16), d(14));
    FrameLayout.LayoutParams data =
        new FrameLayout.LayoutParams(ALL, WRAP, Gravity.CENTER_VERTICAL);
    data.rightMargin = d(55);
    frame.addView(copy, data);
    frame.setMinimumHeight(d(126));
    return frame;
  }

  public TextView cut(TextView t, int max) {
    t.setMaxLines(max);
    t.setEllipsize(TextUtils.TruncateAt.END);
    return t;
  }

  public TextView center(TextView v) {
    v.setGravity(Gravity.CENTER);
    return v;
  }

  public GradientDrawable shape(int fill, int border, int corner) {
    GradientDrawable g = new GradientDrawable();
    g.setColor(fill);
    g.setCornerRadius(d(corner));
    if (border != 0) g.setStroke(Math.max(1, d(1)), border);
    return g;
  }

  public void action(View v, int fill, int border, int radius, Runnable run) {
    int splash = fill == ACCENT ? 0x33000000 : alpha(ACCENT, 35);
    v.setBackground(
        new RippleDrawable(
            ColorStateList.valueOf(splash),
            shape(fill, border, radius),
            shape(0xffffffff, 0, radius)));
    v.setClickable(true);
    v.setFocusable(true);
    v.setOnClickListener(x -> run.run());
  }

  public void glyph(TextView v, String icon, int color, int size) {
    v.setCompoundDrawables(icon == null ? null : new Glyph(icon, color, d(size)), null, null, null);
    v.setCompoundDrawablePadding(d(8));
  }

  public TextView button(String s, String ico, boolean primary, Runnable run) {
    TextView v = center(text(s, 16, primary ? ON_ACCENT : ACCENT, true));
    v.setMinHeight(d(54));
    pad(v, 16, 12);
    int color = primary ? ON_ACCENT : ACCENT;
    // Put the label and icon in one centered group.
    if (ico != null) {
      android.text.SpannableString line = new android.text.SpannableString("  " + s);
      line.setSpan(
          new android.text.style.ImageSpan(
              new Glyph(ico, color, d(19)), android.text.style.ImageSpan.ALIGN_BASELINE),
          0,
          1,
          0);
      v.setText(line);
      v.setContentDescription(s);
    }
    action(v, primary ? ACCENT : CARD, primary ? 0 : LINE, inkStyle ? 8 : 17, run);
    if (inkStyle) v.setLetterSpacing(.08f);
    return v;
  }

  public ImageView icon(String icon, String desc, int tint, Runnable run) {
    ImageView v = new ImageView(a);
    v.setImageDrawable(new Glyph(icon, tint, d(24)));
    v.setContentDescription(desc);
    v.setScaleType(ImageView.ScaleType.FIT_CENTER);
    pad(v, 12, 12);
    action(v, 0, 0, 24, run);
    return v;
  }

  public TextView link(String s, Runnable run) {
    TextView v = center(text(s, 14, ACCENT, true));
    v.setMinHeight(d(46));
    pad(v, 8, 7);
    action(v, 0, 0, 12, run);
    return v;
  }

  public LinearLayout bar(String label, Runnable back) {
    LinearLayout bar = row();
    pad(bar, 9, 5);
    bar.setBackgroundColor(alpha(PAPER, 236));
    if (back != null) bar.addView(icon("back", "返回", INK, back), lp(48, 48, 0));
    TextView head = cut(inkStyle ? headline(label, 18) : text(label, 17, INK, true), 1);
    if (back == null) head.setPadding(d(13), 0, 0, 0);
    bar.addView(head, lp(0, WRAP, 1));
    return bar;
  }

  public void right(LinearLayout bar, String icon, String desc, Runnable click) {
    bar.addView(icon(icon, desc, ACCENT, click), lp(48, 48, 0));
  }

  public EditText field(String hint, boolean multi) {
    EditText edit = new EditText(a);
    edit.setBackground(null);
    edit.setTextColor(INK);
    edit.setHighlightColor(alpha(ACCENT, 75));
    if (Build.VERSION.SDK_INT >= 29 && edit.getTextCursorDrawable() != null)
      edit.getTextCursorDrawable().mutate().setTint(ACCENT);
    edit.setHintTextColor(HINT);
    edit.setTextSize(16);
    edit.setIncludeFontPadding(false);
    edit.setHint(hint);
    edit.setSingleLine(!multi);
    edit.setPadding(0, 0, 0, 0);
    edit.setImeOptions(
        EditorInfo.IME_FLAG_NO_EXTRACT_UI | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
    edit.setInputType(
        InputType.TYPE_CLASS_TEXT
            | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            | (multi ? InputType.TYPE_TEXT_FLAG_MULTI_LINE : 0));
    edit.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
    edit.setSaveEnabled(false);
    edit.setFreezesText(false);
    if (Build.VERSION.SDK_INT >= 29)
      edit.setImportantForContentCapture(View.IMPORTANT_FOR_CONTENT_CAPTURE_NO);
    return edit;
  }

  /** Protect text over a bright or dark user photo without tinting the controls. */
  public void protectHeader(LinearLayout page) {
    GradientDrawable wash =
        new GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            new int[] {alpha(PAPER, 224), alpha(PAPER, 172), alpha(PAPER, 0), alpha(PAPER, 0)});
    page.setBackground(wash);
  }

  public void keyboard(EditText e) {
    e.requestFocus();
    e.postDelayed(
        () -> {
          if (e.isAttachedToWindow() && e.hasFocus())
            a.getSystemService(InputMethodManager.class)
                .showSoftInput(e, InputMethodManager.SHOW_IMPLICIT);
        },
        180);
  }

  public void hideIme() {
    View focus = a.getCurrentFocus();
    if (focus != null)
      a.getSystemService(InputMethodManager.class)
          .hideSoftInputFromWindow(focus.getWindowToken(), 0);
  }

  public void toast(String m) {
    Toast.makeText(a, m, Toast.LENGTH_SHORT).show();
  }
}
