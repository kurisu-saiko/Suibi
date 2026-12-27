package ink.suibi.ui;

import android.app.Activity;
import android.net.Uri;
import android.view.View;
import android.widget.*;
import ink.suibi.domain.Record;
import ink.suibi.storage.FolderStorage;
import ink.suibi.vault.EncryptedStore;
import java.util.function.BiConsumer;

/** Recovery is an explicit copy into a separate directory. The read-only vault stays open. */
public final class RecoveryPage extends SecretForm implements EditingPage {
  private final Runnable exit;
  private final BiConsumer<Uri, char[]> save;
  private final LinearLayout root;
  private final EditText key;
  private final TextView pick, location, submit, error;
  private Uri destination;
  private boolean working, closed, selecting;

  public static String reason(EncryptedStore store) {
    String reason;
    switch (store.problem()) {
      case INCOMPLETE:
        reason = "记录未写完整";
        break;
      case LENGTH:
        reason = "记录长度异常";
        break;
      case AUTHENTICATION:
        reason = "完整性校验失败";
        break;
      case UNSUPPORTED:
        reason = "当前版本不支持此格式";
        break;
      case INVALID:
        reason = "记录内容或引用异常";
        break;
      default:
        return "随笔库暂时只读";
    }
    return "第 " + (store.verifiedRecords() + 1) + " 条记录 · " + reason;
  }

  public RecoveryPage(
      Activity activity,
      EncryptedStore source,
      Runnable exit,
      Runnable choose,
      BiConsumer<Uri, char[]> save) {
    super(activity);
    this.exit = exit;
    this.save = save;
    root = column();
    root.setBackgroundColor(PAPER);
    add(root, bar("只读详情", this::back));
    LinearLayout box = column();
    pad(box, gutter, 19);
    add(box, headline("原库已保留", 27));
    add(box, text(reason(source), 15, RUST, true), WRAP, 12);
    long count = source.verifiedRecords();
    add(box, small("已验证前 " + count + " 条记录。记录包括分区、图片和历次保存，数量与文章篇数不同。"), WRAP, 10);
    add(box, small("若有更新的兼容版本或完整备份，请优先使用。保留原文件，不要卸载或清除数据。"), WRAP, 10);
    gap(box, 18);
    rule(box);
    add(box, headline("另存可编辑副本", 21), WRAP, 20);
    add(
        box,
        text("副本只包含前 " + count + " 条已验证记录。出错记录和之后的内容不会写进副本。原库保持只读。", 15, INK, false),
        WRAP,
        10);
    pick =
        button(
            "选择另一个文件夹",
            "folder",
            false,
            () -> {
              if (working || closed || selecting) return;
              keyClear();
              selecting = true;
              choose.run();
            });
    add(box, pick, WRAP, 18);
    location = small("请选择本机新文件夹，已有随笔库不会被覆盖。");
    add(box, location, WRAP, 9);
    key = field("输入原主密钥", false);
    add(box, password(key), 56, 16);
    error = text("", 14, RUST, false);
    error.setVisibility(View.GONE);
    add(box, error, WRAP, 12);
    submit = button("创建加密副本", "key", true, this::confirm);
    add(box, submit, WRAP, 18);
    add(box, small("副本仍使用原主密钥。完成后请核对内容，再继续写作。"), WRAP, 10);
    root.addView(scroll(box), lp(ALL, 0, 1));
  }

  public boolean selectionPending() {
    return selecting && !closed;
  }

  public void selected(Uri tree, String message) {
    selecting = false;
    if (closed) return;
    destination = tree;
    location.setText(tree == null ? "请选择本机新文件夹" : FolderStorage.label(tree) + "/vault.enc");
    error.setVisibility(message == null ? View.GONE : View.VISIBLE);
    error.setText(message);
  }

  private void confirm() {
    if (closed || working || selecting) return;
    if (destination == null) {
      failure("请先选择另一个文件夹");
      return;
    }
    if (key.length() == 0) {
      failure("请输入原主密钥");
      return;
    }
    char[] secret = new char[key.length()];
    key.getText().getChars(0, secret.length, secret, 0);
    keyClear();
    error.setVisibility(View.GONE);
    toggle(true);
    save.accept(destination, secret);
  }

  private void keyClear() {
    hideIme();
    key.getText().clear();
  }

  private void toggle(boolean busy) {
    working = busy;
    for (View v : new View[] {pick, key, submit}) v.setEnabled(!busy);
    submit.setText(busy ? "正在复制并校验…" : "创建加密副本");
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
    keyClear();
    return null;
  }
}
