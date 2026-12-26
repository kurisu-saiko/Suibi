package ink.suibi.ui;

import android.app.Activity;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.text.*;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import ink.suibi.domain.Record;
import ink.suibi.domain.Figure;
import java.util.function.Consumer;
import java.text.SimpleDateFormat;
import java.util.*;

/** Editing is bound to immutable space/note IDs, even during asynchronous saves. */
public final class Editor extends Ui implements EditingPage {
  public interface Actions {
    void save(Record record, boolean trash, Runnable ok, Runnable error);

    void closeEditor(UUID space);

    void attach(UUID space,Photos.Prepared photo,Consumer<UUID> done);
    void previewImage(UUID space,UUID image,Runnable remove);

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
  private View trashButton;

  public Editor(
      Activity activity,
      Actions actions,
      Photos photos,
      UUID space,
      String section,
      Record initial,
      boolean readOnly,
      boolean recovery) {
    super(activity);
    this.actions = actions;
    this.photos=photos;
    this.space = space;
    this.readOnly = readOnly;
    existed = initial != null;
    id = existed ? initial.id : UUID.randomUUID();
    root = column();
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
    if(!readOnly)bar.addView(link("完成",this::back),lp(WRAP,48,0));
    add(root, bar);
    problem = text("", 14, RUST, true);
    pad(problem, gutter, 12);
    action(problem, SOFT, 0, 0, () -> persist(false, false));
    problem.setVisibility(View.GONE);
    add(root, problem);
    LinearLayout page = column();
    pad(page, gutter, 10);
    page.setBackgroundColor(alpha(PAPER,124));
    LinearLayout meta = row();
    String stamp =
        new SimpleDateFormat("yyyy 年 M 月 d 日   HH:mm", Locale.CHINA)
            .format(new Date(existed ? initial.modified : System.currentTimeMillis()));
    meta.addView(small(stamp), lp(0, WRAP, 1));
    count = small("0 字");
    meta.addView(count);
    add(page, meta, WRAP, 9);
    title = field("标题（可选）", false);
    title.setTextSize(25);
    title.setTypeface(Typeface.create("serif", Typeface.BOLD));
    title.setImeOptions(title.getImeOptions() | EditorInfo.IME_ACTION_NEXT);
    body = field("写下此刻的想法…", true);
    body.setTextSize(18);
    body.setGravity(Gravity.TOP | Gravity.START);
    body.setLineSpacing(d(8), 1.08f);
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
    if(!readOnly){
      rule(root);
      LinearLayout tools=row();
      tools.setBackgroundColor(alpha(PAPER,242));
      pad(tools,14,1);
      TextView insert=link("插入图片",this::insert);
      glyph(insert,"image",ACCENT,20);
      tools.addView(insert,lp(WRAP,48,0));
      tools.addView(new Space(a),lp(0,1,1));
      tools.addView(icon("down","收起键盘",MUTED,this::hideIme),lp(48,48,0));
      add(root,tools);
    }
    if (existed) {
      title.setText(initial.title);
      SpannableStringBuilder restored=new SpannableStringBuilder(initial.body);
      for(Figure fig:initial.figures)
        restored.setSpan(new InlineImage(body,photos,space,fig.image),fig.offset,fig.offset+1,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
      body.setText(restored);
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
    body.setOnTouchListener(new View.OnTouchListener(){
      float downX,downY;
      @Override public boolean onTouch(View v,MotionEvent event){
        if(event.getActionMasked()==MotionEvent.ACTION_DOWN){downX=event.getX();downY=event.getY();}
        if(event.getActionMasked()==MotionEvent.ACTION_UP
            && Math.hypot(downX-event.getX(),downY-event.getY())<ViewConfiguration.get(a).getScaledTouchSlop()
            && body.getLayout()!=null){
          Layout layout=body.getLayout();
          int y=(int)(event.getY()+body.getScrollY()-body.getTotalPaddingTop());
          if(y<0||y>=layout.getHeight())return false;
          int line=layout.getLineForVertical(y);
          InlineImage[] images=body.getText().getSpans(layout.getLineStart(line),layout.getLineEnd(line),InlineImage.class);
          if(images.length>0){
            hideIme();
            InlineImage image=images[0];
            actions.previewImage(space,image.id,readOnly?null:()->remove(image));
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
    return root;
  }

  private void insert(){
    if(discarded||leaving||readOnly)return;
    int cursor=body.getSelectionEnd();
    photos.choose(root,1920,photo->actions.attach(space,photo,image->{
      if(discarded||leaving)return;
      Editable text=body.getText();
      int start=cursor<0?text.length():Math.min(cursor,text.length());
      SpannableStringBuilder block=new SpannableStringBuilder();
      if(start>0&&text.charAt(start-1)!='\n')block.append('\n');
      int at=block.length();
      block.append(Figure.OBJECT);
      block.setSpan(new InlineImage(body,photos,space,image),at,at+1,Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
      if(start==text.length()||text.charAt(start)!='\n')block.append('\n');
      text.insert(start,block);
      body.requestFocus();
      body.setSelection(Math.min(text.length(),start+at+2));
      body.post(()->{if(!discarded)body.bringPointIntoView(body.getSelectionEnd());});
      flush();
    }));
  }

  private void remove(InlineImage image){
    Editable text=body.getText();
    int start=text.getSpanStart(image);
    if(start<0||discarded||leaving||readOnly)return;
    int end=start+1;
    if(end<text.length()&&text.charAt(end)=='\n')end++;
    text.delete(start,end);
    flush();
  }

  private void updateCount() {
    Editable t = body.getText();
    int pictures=t.getSpans(0,t.length(),InlineImage.class).length;
    count.setText((Character.codePointCount(t,0,t.length())-pictures)+" 字"+(pictures==0?"":" · "+pictures+" 图"));
    if (trashButton != null)
      trashButton.setVisibility(
          existed || t.length() > 0 || title.length() > 0 ? View.VISIBLE : View.GONE);
  }

  private void change() {
    if (discarded || leaving) return;
    revision++;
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
        false,InlineImage.collect(body.getText()),null,0);
  }

  private void failed() {
    leaving = false;
    title.setEnabled(true);
    body.setEnabled(true);
    problem.setText("尚未保存，请检查空间和文件夹权限。点此重试");
    problem.setVisibility(View.VISIBLE);
    status.setText("未保存");
  }

  public void back() {
    if (leaving || discarded) return;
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
    discarded = true;
    Record unsaved = (!readOnly && pending()) ? draft() : null;
    title.setText("");
    body.setText("");
    return unsaved;
  }
}
