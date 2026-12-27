package ink.suibi.ui;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.drawable.ColorDrawable;
import android.view.*;
import android.widget.*;
import ink.suibi.domain.IndexMark;
import ink.suibi.domain.IndexMark.Target;
import ink.suibi.index.Names;
import java.util.*;
import java.util.function.Consumer;

/** Shared authoring surface for a passage, an object or a table's name column. */
public final class IndexForm extends Ui {
  private Dialog dialog;

  public IndexForm(Activity activity) {
    super(activity);
  }

  public void dismiss() {
    if (dialog != null) dialog.dismiss();
    dialog = null;
  }

  private EditText input(LinearLayout box, String hint, String value) {
    EditText field = field(hint, false);
    field.setBackground(shape(PAPER, LINE, 12));
    pad(field, 12, 10);
    field.setText(value);
    field.setMinHeight(d(50));
    add(box, field, WRAP, 10);
    return field;
  }

  /** Keep the stored type even if a future or imported mark isn't one of the suggested types. */
  private final class KindPicker {
    final LinearLayout choices = column();
    final TextView toggle;
    final List<TextView> chips = new ArrayList<>();
    String value;

    KindPicker(LinearLayout box, String initial) {
      value = initial;
      toggle = link("", () -> show(choices.getVisibility() != View.VISIBLE));
      toggle.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
      add(box, toggle, 48, 8);
      add(box, choices);
      show(false);
    }

    private void show(boolean expanded) {
      if (expanded && chips.isEmpty()) buildChoices();
      choices.setVisibility(expanded ? View.VISIBLE : View.GONE);
      toggle.setText("类型  ·  " + value);
      toggle.setContentDescription((expanded ? "收起类型，" : "展开类型，") + value);
      glyph(toggle, expanded ? "down" : "arrow", ACCENT, 16);
      if (expanded)
        for (TextView chip : chips) {
          boolean active = value.contentEquals(chip.getText());
          chip.setSelected(active);
          chip.setTextColor(active ? ON_ACCENT : ACCENT);
          chip.setBackground(shape(active ? ACCENT : 0, 0, 12));
        }
    }

    private void buildChoices() {
      for (int i = 0; i < Names.KINDS.size(); i += 3) {
        LinearLayout line = row();
        for (int j = i; j < Math.min(i + 3, Names.KINDS.size()); j++) {
          String name = Names.KINDS.get(j);
          TextView chip =
              link(
                  name,
                  () -> {
                    value = name;
                    show(false);
                  });
          chips.add(chip);
          line.addView(chip, lp(0, 48, 1));
        }
        add(choices, line, WRAP, 2);
      }
    }
  }

  public void edit(
      IndexMark previous,
      Target type,
      UUID target,
      int start,
      int end,
      String context,
      Consumer<IndexMark> commit) {
    dismiss();
    dialog = new Dialog(a, android.R.style.Theme_Material_Dialog_NoActionBar);
    Window window = dialog.getWindow();
    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    window.setBackgroundDrawable(new ColorDrawable(0));
    window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    dialog.setCanceledOnTouchOutside(false);
    LinearLayout box = column();
    box.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
    pad(box, 18, 17);
    box.setBackground(shape(CARD, LINE, 21));
    boolean column = type == Target.COLUMN;
    add(box, headline(column ? "设置索引列" : previous == null ? "添加索引" : "编辑索引", 20));
    add(box, cut(small(context), 3), WRAP, 10);
    if (column) add(box, small("用本列作为每行的名称，替换之前的索引列。单行标记优先。"), WRAP, 6);
    KindPicker kind = new KindPicker(box, previous == null ? "其他" : previous.kind);
    EditText name = column ? null : input(box, "索引名称", previous == null ? "" : previous.name);
    if (!column && type != Target.TEXT) add(box, small("名称留空时，跟随原内容更新。"), WRAP, 5);
    EditText aliases =
        column ? null : input(box, "别名，用逗号分隔", previous == null ? "" : previous.aliases);
    if (previous != null)
      add(
          box,
          link(
              "移除标记",
              () -> {
                dismiss();
                commit.accept(null);
              }),
          48,
          4);
    LinearLayout options = row();
    options.addView(link("取消", this::dismiss), lp(0, 50, 1));
    options.addView(
        button(
            "保存索引",
            null,
            true,
            () -> {
              String title = column ? "" : name.getText().toString().trim();
              if (type == Target.TEXT && title.isEmpty()) {
                toast("请为这段文字命名");
                return;
              }
              IndexMark mark =
                  new IndexMark(
                      previous == null ? UUID.randomUUID() : previous.id,
                      type,
                      target,
                      start,
                      end,
                      kind.value,
                      title,
                      column ? "" : aliases.getText().toString());
              dismiss();
              commit.accept(mark);
            }),
        lp(0, 50, 1.5f));
    add(box, options, WRAP, 12);
    ScrollView panel = scroll(box);
    panel.setFillViewport(false);
    dialog.setContentView(panel);
    dialog.show();
    int width = Math.min(d(420), a.getWindow().getDecorView().getWidth() - d(34));
    window.setLayout(width > 0 ? width : ALL, WRAP);
  }
}
