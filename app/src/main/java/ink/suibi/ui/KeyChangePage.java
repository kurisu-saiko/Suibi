package ink.suibi.ui;

import android.app.Activity;
import android.text.TextUtils;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import ink.suibi.domain.Record;
import ink.suibi.vault.Passphrases;
import java.util.function.BiConsumer;

/** The credentials leave the view only on explicit confirmation. */
public final class KeyChangePage extends SecretForm implements EditingPage {
  private final Runnable exit;
  private final BiConsumer<char[], char[]> submit;
  private final EditText old, first, second;
  private final TextView error, button;
  private final LinearLayout root;
  private boolean working, closed;

  public KeyChangePage(Activity a, Runnable exit, BiConsumer<char[], char[]> submit) {
    super(a);
    this.exit = exit;
    this.submit = submit;
    root = column();
    root.setBackgroundColor(PAPER);
    add(root, bar("修改主密钥", this::back));
    LinearLayout box = column();
    pad(box, gutter, 20);
    add(box, headline("为随笔库更换密钥", 22));
    add(box, small("更换会重新加密本机整个随笔库。请预留与随笔库大小相当的空间，并妥善记住新密钥。"), WRAP, 12);
    old = field("当前主密钥", false);
    first = field("新密钥，至少 8 个非空白字符", false);
    second = field("再次输入新密钥", false);
    add(box, password(old), 56, 25);
    add(box, password(first), 56, 12);
    add(box, password(second), 56, 12);
    second.setImeOptions(second.getImeOptions() | EditorInfo.IME_ACTION_DONE);
    second.setOnEditorActionListener(
        (v, id, e) -> {
          confirm();
          return true;
        });
    error = text("", 14, RUST, false);
    error.setVisibility(View.GONE);
    add(box, error, WRAP, 12);
    button = button("确认修改密钥", "key", true, this::confirm);
    add(box, button, WRAP, 23);
    add(box, small("完成后请用新密钥解锁。修改期间请勿移动文件或强制结束应用。"), WRAP, 13);
    root.addView(scroll(box), lp(ALL, 0, 1));
  }

  private static char[] chars(EditText input) {
    char[] result = new char[input.length()];
    input.getText().getChars(0, result.length, result, 0);
    return result;
  }

  private void confirm() {
    if (working || closed) return;
    if (old.length() == 0) {
      failure("请输入当前主密钥");
      return;
    }
    if (!Passphrases.valid(first.getText())) {
      failure("新密钥至少需要 8 个非空白字符");
      return;
    }
    if (!TextUtils.equals(first.getText(), second.getText())) {
      failure("两次输入的新密钥不一致");
      return;
    }
    if (TextUtils.equals(first.getText(), old.getText())) {
      failure("新密钥与当前主密钥相同");
      return;
    }
    char[] current = chars(old), next = chars(first);
    hideIme();
    wipe();
    toggle(true);
    error.setVisibility(View.GONE);
    submit.accept(current, next);
  }

  private void wipe() {
    old.getText().clear();
    first.getText().clear();
    second.getText().clear();
  }

  private void toggle(boolean busy) {
    working = busy;
    button.setText(busy ? "正在重新加密和校验…" : "确认修改密钥");
    for (View v : new View[] {old, first, second, button}) v.setEnabled(!busy);
  }

  public void failure(String message) {
    if (closed) return;
    toggle(false);
    error.setText(message);
    error.setVisibility(View.VISIBLE);
  }

  public View view() {
    return root;
  }

  public void back() {
    if (!working && !closed) exit.run();
  }

  public void flush() {}

  public Record detach() {
    closed = true;
    wipe();
    return null;
  }
}
