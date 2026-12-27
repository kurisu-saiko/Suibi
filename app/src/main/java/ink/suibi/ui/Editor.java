package ink.suibi.ui;

import android.app.Activity;
import android.os.Handler;
import android.os.Looper;
import android.text.*;
import android.text.style.CharacterStyle;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import ink.suibi.domain.Figure;
import ink.suibi.domain.IndexMark;
import ink.suibi.domain.Record;
import ink.suibi.ui.reading.ReadingLoader;
import ink.suibi.ui.reading.ReadingPage;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.function.Consumer;

/** Editing is bound to immutable space/note IDs, even during asynchronous saves. */
public final class Editor extends Ui implements EditingPage {
  public interface Actions {
    void save(Record record, boolean trash, Runnable ok, Runnable error);

    void closeEditor(UUID space);

    void attach(UUID space, Photos.Prepared photo, Consumer<UUID> done);

    void previewImage(UUID space, UUID image, Runnable remove);

    void confirmTrash(Runnable proceed);
  }

  private final Actions actions;
  private final Photos photos;
  private final UUID space, id;
  private final EditText title, body;
  private final TextView status, count, problem;
  private final Handler handler = new Handler(Looper.getMainLooper());
  private final Runnable delayed = () -> persist(false, false);
  private int revision, saved;
  private boolean leaving, discarded, existed, submitted;
  private final boolean readOnly;
  private final LinearLayout root;
  private final FrameLayout layers;
  private final ReadingLoader reader;
  private boolean preview, fromIndex;
  private final Runnable recount = this::refreshCount;
  private View trashButton;
  private final IndexForm form;

  // Android adjusts this range with edits and drops it on deletion. NoCopySpan keeps it off the
  // clipboard.
  private static final class Anchor extends CharacterStyle implements NoCopySpan {
    final IndexMark mark;

    Anchor(IndexMark mark) {
      this.mark = mark;
    }

    public void updateDrawState(TextPaint p) {
      p.setUnderlineText(true);
    }
  }

  public Editor(
      Activity activity,
      Actions actions,
      Photos photos,
      UUID space,
      String section,
      Record initial,
      boolean readOnly,
      boolean recovery,
      java.util.concurrent.Executor worker) {
    super(activity);
    form = new IndexForm(activity);
    reader = new ReadingLoader(worker);
    this.actions = actions;
    this.photos = photos;
    this.space = space;
    this.readOnly = readOnly;
    existed = initial != null;
    id = existed ? initial.id : UUID.randomUUID();
    layers = new FrameLayout(a);
    root = column();
    layers.addView(root, new FrameLayout.LayoutParams(ALL, ALL));
    LinearLayout bar = bar(section, this::back);
    status = text(readOnly ? "只读" : existed ? "已保存" : "新随笔", 12, MUTED, false);
    pad(status, 5, 5);
    bar.addView(status, lp(WRAP, WRAP, 0));
    if (!readOnly) {
      trashButton =
          icon(
              "trash",
              "移到回收站",
              MUTED,
              () -> {
                if (!leaving) actions.confirmTrash(() -> persist(true, true));
              });
      bar.addView(trashButton, lp(48, 48, 0));
    }
    if (!readOnly) bar.addView(link("完成", this::back), lp(WRAP, 48, 0));
    add(root, bar);
    problem = text("", 14, RUST, true);
    pad(problem, gutter, 12);
    action(problem, SOFT, 0, 0, () -> persist(false, false));
    problem.setVisibility(View.GONE);
    add(root, problem);
    LinearLayout page = column();
    pad(page, gutter, 10);
    page.setBackgroundColor(inkStyle ? PAPER : alpha(PAPER, 124));
    LinearLayout meta = row();
    String stamp =
        new SimpleDateFormat("yyyy 年 M 月 d 日   HH:mm", Locale.CHINA)
            .format(new Date(existed ? initial.modified : System.currentTimeMillis()));
    meta.addView(small(stamp), lp(0, WRAP, 1));
    count = small("0 字");
    meta.addView(count);
    add(page, meta, WRAP, 9);
    title = field("标题（可选）", false);
    title.setTextSize(inkStyle ? 27 : 25);
    title.setTypeface(displayFace());
    if (inkStyle) title.setLetterSpacing(.035f);
    title.setImeOptions(title.getImeOptions() | EditorInfo.IME_ACTION_NEXT);
    body = field("写下此刻的想法…", true);
    body.setTextSize(18);
    body.setGravity(Gravity.TOP | Gravity.START);
    body.setLineSpacing(d(inkStyle ? 9 : 8), 1.08f);
    body.setMinHeight(d(300));
    body.setPadding(0, d(19), 0, d(60));
    body.setHorizontallyScrolling(false);
    title.setOnEditorActionListener(
        (v, act, e) -> {
          body.requestFocus();
          return true;
        });
    add(page, title, 65, 9);
    rule(page);
    page.addView(body, lp(ALL, WRAP, 1));
    root.addView(scroll(page), lp(ALL, 0, 1));
    {
      rule(root);
      LinearLayout tools = row();
      tools.setBackgroundColor(inkStyle ? CARD : alpha(PAPER, 242));
      pad(tools, 10, inkStyle ? 4 : 1);
      TextView insert = link("插入图片", this::insert);
      glyph(insert, "image", ACCENT, 20);
      if (!readOnly) tools.addView(insert, inkStyle ? lp(0, 48, 1.38f) : lp(WRAP, 48, 0));
      if (!readOnly) {
        TextView mark = link("标记", this::mark);
        mark.setContentDescription("标记索引");
        if (inkStyle) glyph(mark, "pen", ACCENT, 18);
        tools.addView(mark, inkStyle ? lp(0, 48, 1) : lp(WRAP, 48, 0));
      }
      TextView read = link("阅读", () -> readAt(0, false));
      glyph(read, "book", ACCENT, 19);
      if (inkStyle) {
        pad(read, 2, 0);
        pad(insert, 2, 0);
      }
      read.setContentDescription("Markdown 阅读");
      tools.addView(read, inkStyle ? lp(0, 48, 1) : lp(WRAP, 48, 0));
      if (!inkStyle) tools.addView(new Space(a), lp(0, 1, 1));
      if (!readOnly) tools.addView(icon("down", "收起键盘", MUTED, this::hideIme), lp(48, 48, 0));
      add(root, tools);
    }
    if (existed) {
      title.setText(initial.title);
      SpannableStringBuilder restored = new SpannableStringBuilder(initial.body);
      for (Figure fig : initial.figures)
        restored.setSpan(
            new InlineImage(body, photos, space, fig.image),
            fig.offset,
            fig.offset + 1,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
      body.setText(restored);
      for (IndexMark m : initial.marks)
        body.getText().setSpan(new Anchor(m), m.start, m.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    }
    if (readOnly) {
      title.setKeyListener(null);
      body.setKeyListener(null);
      problem.setText("文件校验未通过，当前只能阅读已验证的内容。");
      problem.setVisibility(View.VISIBLE);
      problem.setClickable(false);
    } else {
      TextWatcher changes =
          new TextWatcher() {
            public void beforeTextChanged(CharSequence c, int start, int n, int after) {}

            public void onTextChanged(CharSequence c, int start, int before, int n) {}

            public void afterTextChanged(Editable c) {
              change();
            }
          };
      title.addTextChangedListener(changes);
      body.addTextChangedListener(changes);
      if (!existed) keyboard(body);
    }
    body.setOnTouchListener(
        new View.OnTouchListener() {
          float downX, downY;

          @Override
          public boolean onTouch(View v, MotionEvent event) {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
              downX = event.getX();
              downY = event.getY();
            }
            if (event.getActionMasked() == MotionEvent.ACTION_UP
                && Math.hypot(downX - event.getX(), downY - event.getY())
                    < ViewConfiguration.get(a).getScaledTouchSlop()
                && body.getLayout() != null) {
              Layout layout = body.getLayout();
              int y = (int) (event.getY() + body.getScrollY() - body.getTotalPaddingTop());
              if (y < 0 || y >= layout.getHeight()) return false;
              int line = layout.getLineForVertical(y);
              InlineImage[] images =
                  body.getText()
                      .getSpans(
                          layout.getLineStart(line), layout.getLineEnd(line), InlineImage.class);
              if (images.length > 0) {
                hideIme();
                InlineImage image = images[0];
                actions.previewImage(space, image.id, readOnly ? null : () -> remove(image));
                body.cancelLongPress();
                body.setPressed(false);
                return true;
              }
            }
            return false;
          }
        });
    updateCount();
    if (recovery) {
      revision++;
      if (!readOnly) failed();
      else problem.setText("下方是尚未写入的草稿。文件异常，当前只读。");
    }
  }

  public View view() {
    return layers;
  }

  public void readAt(int offset, boolean fromIndex) {
    if (leaving || discarded || preview) return;
    this.fromIndex = fromIndex;
    hideIme();
    flush();
    Record note = draft();
    handler.removeCallbacks(recount);
    root.setVisibility(View.GONE);
    preview = true;
    TextView preparing = center(small("正在排版…"));
    preparing.setBackgroundColor(PAPER);
    layers.addView(preparing, new FrameLayout.LayoutParams(ALL, ALL));
    reader.load(
        revision,
        note.body,
        reading -> {
          if (!preview || discarded) return;
          View view =
              new ReadingPage(a)
                  .view(note, reading, photos, offset, readOnly, this::back, this::source);
          layers.removeView(preparing);
          layers.addView(view, new FrameLayout.LayoutParams(ALL, ALL));
        });
  }

  private void source() {
    if (!preview) return;
    preview = false;
    layers.removeViewAt(1);
    root.setVisibility(View.VISIBLE);
    if (!discarded) updateCount();
  }

  public void locate(int start, int end) {
    if (start < 0 || end > body.length() || end <= start) return;
    body.requestFocus();
    body.setSelection(start, end);
    body.post(
        () -> {
          if (discarded || start > body.length()) return;
          body.bringPointIntoView(start);
          if (body.getLayout() != null) {
            int y =
                body.getLayout().getLineTop(body.getLayout().getLineForOffset(start))
                    + body.getTotalPaddingTop();
            body.requestRectangleOnScreen(
                new android.graphics.Rect(0, Math.max(0, y - d(32)), body.getWidth(), y + d(70)),
                true);
          }
          hideIme();
        });
  }

  private void mark() {
    if (discarded || leaving || readOnly) return;
    Editable text = body.getText();
    int left = Math.min(body.getSelectionStart(), body.getSelectionEnd()),
        right = Math.max(body.getSelectionStart(), body.getSelectionEnd());
    if (left < 0) return;
    Anchor found = null;
    for (Anchor span : text.getSpans(left, right, Anchor.class)) {
      if (left == right || (text.getSpanStart(span) == left && text.getSpanEnd(span) == right)) {
        found = span;
        break;
      }
    }
    final Anchor old = found;
    int from = old == null ? left : text.getSpanStart(old);
    int to = old == null ? right : text.getSpanEnd(old);
    if (from == to) {
      toast("请先选中文字，再点标记");
      return;
    }
    hideIme();
    form.edit(
        old == null ? null : old.mark,
        IndexMark.Target.TEXT,
        null,
        from,
        to,
        text.subSequence(from, Math.min(from + 120, to)).toString(),
        next -> {
          if (discarded || leaving || text != body.getText() || to > text.length()) return;
          if (old != null) text.removeSpan(old);
          if (next != null)
            text.setSpan(new Anchor(next), from, to, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
          change();
          flush();
        });
  }

  private List<IndexMark> marks() {
    Editable t = body.getText();
    List<IndexMark> marks = new ArrayList<>();
    for (Anchor a : t.getSpans(0, t.length(), Anchor.class)) {
      int start = t.getSpanStart(a), end = t.getSpanEnd(a);
      if (start >= 0 && end > start) marks.add(a.mark.range(start, end));
    }
    marks.sort(Comparator.comparing(m -> m.id));
    return marks;
  }

  private void insert() {
    if (discarded || leaving || readOnly) return;
    int cursor = body.getSelectionEnd();
    photos.choose(
        root,
        1920,
        photo ->
            actions.attach(
                space,
                photo,
                image -> {
                  if (discarded || leaving) return;
                  Editable text = body.getText();
                  int start = cursor < 0 ? text.length() : Math.min(cursor, text.length());
                  SpannableStringBuilder block = new SpannableStringBuilder();
                  if (start > 0 && text.charAt(start - 1) != '\n') block.append('\n');
                  int at = block.length();
                  block.append(Figure.OBJECT);
                  block.setSpan(
                      new InlineImage(body, photos, space, image),
                      at,
                      at + 1,
                      Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                  if (start == text.length() || text.charAt(start) != '\n') block.append('\n');
                  text.insert(start, block);
                  body.requestFocus();
                  body.setSelection(Math.min(text.length(), start + at + 2));
                  body.post(
                      () -> {
                        if (!discarded) body.bringPointIntoView(body.getSelectionEnd());
                      });
                  flush();
                }));
  }

  private void remove(InlineImage image) {
    Editable text = body.getText();
    int start = text.getSpanStart(image);
    if (start < 0 || discarded || leaving || readOnly) return;
    int end = start + 1;
    if (end < text.length() && text.charAt(end) == '\n') end++;
    text.delete(start, end);
    flush();
  }

  private void updateCount() {
    Editable t = body.getText();
    handler.removeCallbacks(recount);
    if (t.length() < 1800) refreshCount();
    else handler.postDelayed(recount, 250);
    if (trashButton != null)
      trashButton.setVisibility(
          existed || t.length() > 0 || title.length() > 0 ? View.VISIBLE : View.GONE);
  }

  private void refreshCount() {
    if (discarded) return;
    Editable t = body.getText();
    int pictures = t.getSpans(0, t.length(), InlineImage.class).length;
    reader.load(
        revision,
        t.toString(),
        reading -> {
          if (!discarded)
            count.setText(
                reading.summary.words + " 字" + (pictures == 0 ? "" : " · " + pictures + " 图"));
        });
  }

  private void change() {
    if (discarded || leaving) return;
    revision++;
    reader.invalidate();
    updateCount();
    status.setText("编辑中");
    handler.removeCallbacks(delayed);
    handler.postDelayed(delayed, 620);
  }

  private boolean pending() {
    return revision != saved && (submitted || existed || title.length() > 0 || body.length() > 0);
  }

  private Record draft() {
    return new Record(
            space,
            id,
            title.getText().toString(),
            body.getText().toString(),
            System.currentTimeMillis(),
            false,
            InlineImage.collect(body.getText()),
            null,
            0)
        .withMarks(marks());
  }

  private void failed() {
    source();
    leaving = false;
    title.setEnabled(true);
    body.setEnabled(true);
    problem.setText("尚未保存，请检查空间和文件夹权限。点此重试");
    problem.setVisibility(View.VISIBLE);
    status.setText("未保存");
  }

  public void back() {
    if (leaving || discarded) return;
    if (preview) {
      source();
      if (!fromIndex) return;
    }
    if (readOnly || !pending()) {
      actions.closeEditor(space);
      return;
    }
    persist(true, false);
  }

  public void flush() {
    if (!readOnly && !discarded && !leaving && pending()) persist(false, false);
  }

  private void persist(boolean exit, boolean trash) {
    if (leaving || discarded || readOnly) return;
    handler.removeCallbacks(delayed);
    if (!pending() && !trash) {
      status.setText(existed ? "已保存" : "新随笔");
      if (exit) actions.closeEditor(space);
      return;
    }
    Record current = draft();
    submitted = true;
    int attempt = revision;
    status.setText("保存中");
    if (exit) {
      leaving = true;
      hideIme();
      title.setEnabled(false);
      body.setEnabled(false);
    }
    actions.save(
        current,
        trash,
        () -> {
          if (discarded) return;
          existed = true;
          saved = attempt;
          if (revision == attempt) {
            status.setText("已保存");
            problem.setVisibility(View.GONE);
          }
          if (exit) actions.closeEditor(space);
        },
        () -> {
          if (!discarded && revision == attempt) failed();
        });
  }

  public Record detach() {
    handler.removeCallbacks(delayed);
    handler.removeCallbacks(recount);
    discarded = true;
    form.dismiss();
    reader.invalidate();
    source();
    Record unsaved = (!readOnly && pending()) ? draft() : null;
    title.setText("");
    body.setText("");
    return unsaved;
  }
}
