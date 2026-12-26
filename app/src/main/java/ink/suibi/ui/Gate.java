package ink.suibi.ui;

import android.app.Activity;
import android.graphics.Typeface;
import android.text.*;
import android.text.method.PasswordTransformationMethod;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;

/** Setup and unlock. The caller owns the passed char[] and must wipe it. */
public final class Gate extends Ui {
  public interface Actions {
    void pick(boolean create);

    void home();

    void unlock(char[] key);
  }

  private final Actions actions;
  private EditText first, second;
  private TextView error, submit;
  private View other;
  private boolean working, create;

  public Gate(Activity a, Actions actions) {
    super(a);
    this.actions = actions;
  }

  private FrameLayout scene(boolean large) {
    FrameLayout frame = new FrameLayout(a);
    frame.addView(new Landscape(a, 0, false), new FrameLayout.LayoutParams(ALL, ALL));
    TextView title = headline("随笔", large ? 43 : 37);
    title.setLetterSpacing(.12f);
    FrameLayout.LayoutParams at = new FrameLayout.LayoutParams(WRAP, WRAP);
    at.leftMargin = d(28);
    at.topMargin = d(large ? 38 : 28);
    frame.addView(title, at);
    return frame;
  }

  public View welcome() {
    LinearLayout pane = column();
    pane.setGravity(Gravity.CENTER_VERTICAL);
    add(pane, scene(true), 233, 8);
    LinearLayout actionsBox = column();
    pad(actionsBox, 27, 12);
    add(actionsBox, headline("写给自己", 26));
    TextView info = text("在本机创建加密随笔库，用一把密钥打开。", 15, MUTED, false);
    info.setLineSpacing(d(4), 1);
    add(actionsBox, info, WRAP, 10);
    add(actionsBox, button("创建随笔库", "plus", true, () -> actions.pick(true)), WRAP, 29);
    add(actionsBox, button("打开已有随笔库", "folder", false, () -> actions.pick(false)), WRAP, 12);
    add(actionsBox, center(small("完全离线    ·    本地加密    ·    无需账号")), WRAP, 30);
    add(pane, actionsBox);
    add(pane, space(28));
    return scroll(pane);
  }

  public View pass(String folder, boolean isNew) {
    create = isNew;
    LinearLayout pane = column();
    pane.setGravity(Gravity.CENTER_VERTICAL);
    if (!create) add(pane, scene(false), 178, 0);
    LinearLayout box = column();
    pad(box, 26, 16);
    add(box, headline(create ? "设置主密钥" : "解锁随笔库", 25));
    if (create) {
      TextView info = small("请设置一条长口令。请务必记住它，忘记后无法找回随笔。");
      info.setLineSpacing(d(3), 1);
      add(box, info, WRAP, 10);
    }
    TextView path = cut(small(folder + "/vault.enc"), 1);
    path.setEllipsize(TextUtils.TruncateAt.MIDDLE);
    glyph(path, "folder", MUTED, 16);
    add(box, path, WRAP, 12);
    first = field(create ? "输入新密钥，至少 8 个字符" : "输入主密钥", false);
    add(box, password(first), 56, 25);
    if (create) {
      second = field("再次输入主密钥", false);
      add(box, password(second), 56, 12);
      first.setImeOptions(first.getImeOptions() | EditorInfo.IME_ACTION_NEXT);
      first.setOnEditorActionListener(
          (v, id, e) -> {
            second.requestFocus();
            return true;
          });
    }
    EditText last = create ? second : first;
    last.setImeOptions(last.getImeOptions() | EditorInfo.IME_ACTION_DONE);
    last.setOnEditorActionListener(
        (v, id, e) -> {
          submit();
          return true;
        });
    error = text("", 13, RUST, false);
    error.setVisibility(View.GONE);
    add(box, error, WRAP, 11);
    submit = button(create ? "创建并进入" : "解锁", "key", true, this::submit);
    add(box, submit, WRAP, 19);
    other = link(create ? "返回" : "选择其他随笔库", actions::home);
    add(box, other, WRAP, 8);
    if (create) {
      TextView note = small("此文件夹是唯一保存位置。请勿删除 vault.enc，也不要将它放进同步目录。");
      note.setLineSpacing(d(3), 1);
      add(box, note, WRAP, 12);
    }
    add(pane, box);
    return scroll(pane);
  }

  private LinearLayout password(EditText input) {
    LinearLayout holder = row();
    holder.setBackground(shape(WHITE, LINE, 16));
    input.setInputType(
        InputType.TYPE_CLASS_TEXT
            | InputType.TYPE_TEXT_VARIATION_PASSWORD
            | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
    input.setTransformationMethod(PasswordTransformationMethod.getInstance());
    input.setTypeface(Typeface.DEFAULT);
    input.setLongClickable(false);
    input.setPadding(d(15), 0, 0, 0);
    holder.addView(input, lp(0, ALL, 1));
    ImageView eye = icon("eye", "显示密钥", MUTED, () -> {});
    eye.setOnClickListener(
        v -> {
          int pos = input.getSelectionStart();
          boolean hidden = input.getTransformationMethod() != null;
          input.setTransformationMethod(hidden ? null : PasswordTransformationMethod.getInstance());
          eye.setImageDrawable(new Glyph(hidden ? "hidden" : "eye", MUTED, d(22)));
          eye.setContentDescription(hidden ? "隐藏密钥" : "显示密钥");
          input.setSelection(Math.max(0, pos));
        });
    holder.addView(eye, lp(48, 48, 0));
    return holder;
  }

  private void submit() {
    if (working) return;
    Editable phrase = first.getText();
    if (phrase.length() == 0) {
      failure("请输入主密钥");
      return;
    }
    if (create) {
      int n = 0;
      for (int i = 0; i < phrase.length(); i++)
        if (!Character.isWhitespace(phrase.charAt(i))
            && !Character.isLowSurrogate(phrase.charAt(i))) n++;
      if (n < 8) {
        failure("请使用至少 8 个非空白字符，建议使用更长的口令。");
        return;
      }
      if (!TextUtils.equals(phrase, second.getText())) {
        failure("两次输入不一致，请重新确认。");
        return;
      }
    }
    char[] key = new char[phrase.length()];
    phrase.getChars(0, phrase.length(), key, 0);
    working = true;
    hideIme();
    wipe();
    submit.setEnabled(false);
    submit.setText(create ? "正在创建…" : "正在解锁…");
    other.setEnabled(false);
    error.setVisibility(View.GONE);
    first.setEnabled(false);
    if (second != null) second.setEnabled(false);
    actions.unlock(key);
  }

  public void wipe() {
    if (first != null) first.getText().clear();
    if (second != null) second.getText().clear();
  }

  public void failure(String message) {
    working = false;
    if (error == null) {
      toast(message);
      return;
    }
    error.setText(message);
    error.setVisibility(View.VISIBLE);
    first.setEnabled(true);
    if (second != null) second.setEnabled(true);
    submit.setEnabled(true);
    submit.setText(create ? "创建并进入" : "解锁");
    other.setEnabled(true);
  }
}
