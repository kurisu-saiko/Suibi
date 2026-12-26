package ink.suibi.ui.diagram;

import android.app.*;
import android.graphics.drawable.ColorDrawable;
import android.view.*;
import android.widget.*;
import ink.suibi.domain.Chart;
import ink.suibi.domain.Diagram.*;
import ink.suibi.ui.Ui;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Private, themed forms. No transient text is saved to an Activity or Dialog bundle. */
final class DiagramForms extends Ui {
  private Dialog dialog;
  private EditText input;
  private LinearLayout box;

  DiagramForms(Activity activity) {
    super(activity);
  }

  void dismiss() {
    if (dialog != null) dialog.dismiss();
    dialog = null;
    input = null;
    box = null;
  }

  private void begin(String title) {
    dismiss();
    dialog = new Dialog(a, android.R.style.Theme_Material_Dialog_NoActionBar);
    dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    dialog.getWindow().setBackgroundDrawable(new ColorDrawable(0));
    dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
    dialog.setCanceledOnTouchOutside(false);
    box = column();
    box.setBackground(shape(CARD, LINE, 21));
    pad(box, 18, 17);
    box.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
    add(box, headline(title, 20));
  }

  private EditText entry(String hint, String current, boolean multiple) {
    input = field(hint, multiple);
    input.setText(current);
    input.setBackground(shape(PAPER, LINE, 13));
    pad(input, 13, 12);
    input.setMinHeight(d(54));
    if (multiple) {
      input.setMinLines(2);
      input.setMaxLines(5);
    }
    input.setSelection(input.length());
    add(box, input, WRAP, 15);
    return input;
  }

  private void show(String label, boolean allowEmpty, Runnable submit) {
    show(label, allowEmpty, () -> true, submit);
  }

  private void show(String label, boolean allowEmpty, BooleanSupplier valid, Runnable submit) {
    LinearLayout row = row();
    row.addView(link("取消", this::dismiss), lp(0, 52, 1));
    TextView done =
        button(
            label,
            null,
            true,
            () -> {
              if (!allowEmpty && input != null && input.getText().toString().trim().isEmpty()) {
                toast("请先填写内容");
                return;
              }
              if (!valid.getAsBoolean()) return;
              dismiss();
              submit.run();
            });
    row.addView(done, lp(0, 52, 1.6f));
    add(box, row, WRAP, 16);
    ScrollView panel = scroll(box);
    panel.setFillViewport(false);
    dialog.setContentView(panel);
    dialog.show();
    int width = Math.min(d(420), a.getWindow().getDecorView().getWidth() - d(34));
    dialog.getWindow().setLayout(width > 0 ? width : ALL, WRAP);
    if (input != null) keyboard(input);
  }

  void cell(String title, String current, Consumer<String> done) {
    begin(title);
    EditText field = entry("单元格内容", current, true);
    show("保存", true, () -> done.accept(field.getText().toString()));
  }

  void read(String title, String value) {
    begin(title);
    TextView full = text(value.isEmpty() ? "空单元格" : value, 16, INK, false);
    add(box, full, WRAP, 16);
    show("完成", true, () -> {});
  }

  void label(
      String heading, String hint, String initial, boolean allowEmpty, Consumer<String> done) {
    begin(heading);
    EditText field = entry(hint, initial, false);
    show("保存", allowEmpty, () -> done.accept(field.getText().toString().trim()));
  }

  void confirm(String title, String prompt, String accept, Runnable done) {
    begin(title);
    add(box, small(prompt), WRAP, 14);
    show(accept, true, done);
  }

  void datum(Chart.Style style, Chart.Datum initial, Consumer<Chart.Datum> done) {
    begin(initial == null ? "添加数据" : "编辑数据");
    EditText label = entry("名称，例如周一", initial == null ? "" : initial.label, false);
    EditText number = entry("数值", initial == null ? "" : initial.number(), false);
    number.setInputType(
        android.text.InputType.TYPE_CLASS_NUMBER
            | android.text.InputType.TYPE_NUMBER_FLAG_SIGNED
            | android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL);
    input = label;
    if (style == Chart.Style.PIE) add(box, small("饼图支持零和正数。"), WRAP, 8);
    Chart.Datum[] next = {null};
    show(
        initial == null ? "添加" : "保存",
        false,
        () -> {
          try {
            next[0] =
                new Chart.Datum(
                    initial == null ? UUID.randomUUID() : initial.id,
                    label.getText().toString(),
                    number.getText().toString());
          } catch (IllegalArgumentException invalid) {
            toast("请填写有效数值");
            number.requestFocus();
            return false;
          }
          if (style == Chart.Style.PIE && next[0].value.signum() < 0) {
            toast("饼图不支持负数");
            return false;
          }
          return true;
        },
        () -> done.accept(next[0]));
  }

  interface NodeResult {
    void apply(String label, Shape shape, Tone tone);
  }

  private String shapeName(Shape shape) {
    switch (shape) {
      case TOPIC:
        return "主题";
      case STEP:
        return "步骤";
      case DECISION:
        return "判断";
      default:
        return "起止";
    }
  }

  void node(Node initial, Shape preferred, Tone color, NodeResult done) {
    begin(initial == null ? "添加节点" : "编辑节点");
    EditText field = entry("节点文字", initial == null ? "" : initial.text, true);
    Shape[] style = {initial == null ? preferred : initial.shape};
    Tone[] tone = {initial == null ? color : initial.tone};
    LinearLayout shapes = row(), tones = row();
    add(box, small("形状"), WRAP, 16);
    add(box, shapes, WRAP, 6);
    add(box, small("颜色"), WRAP, 13);
    add(box, tones, WRAP, 2);
    Runnable render =
        () -> {
          for (int i = 0; i < shapes.getChildCount(); i++) {
            TextView option = (TextView) shapes.getChildAt(i);
            boolean active = option.getTag() == style[0];
            option.setSelected(active);
            option.setBackground(shape(active ? SOFT : 0, active ? ACCENT : 0, 11));
            option.setTextColor(active ? ACCENT : MUTED);
          }
          for (int i = 0; i < tones.getChildCount(); i++) {
            FrameLayout slot = (FrameLayout) tones.getChildAt(i);
            boolean active = slot.getTag() == tone[0];
            slot.setSelected(active);
            View dot = slot.getChildAt(0);
            dot.setBackground(shape(DiagramPainter.color(this, (Tone) slot.getTag()), 0, 18));
            ((TextView) dot).setText(active ? "✓" : "");
          }
        };
    for (Shape s : Shape.values()) {
      TextView chip = center(text(shapeName(s), 14, INK, true));
      chip.setTag(s);
      chip.setOnClickListener(
          v -> {
            style[0] = s;
            render.run();
          });
      chip.setFocusable(true);
      shapes.addView(chip, lp(0, 46, 1));
    }
    String[] names = {"主题色", "蓝色", "青色", "玫瑰色", "紫色"};
    int i = 0;
    for (Tone t : Tone.values()) {
      FrameLayout slot = new FrameLayout(a);
      slot.setTag(t);
      slot.setContentDescription(names[i++]);
      slot.addView(
          center(text("", 18, ON_ACCENT, true)),
          new FrameLayout.LayoutParams(d(32), d(32), Gravity.CENTER));
      slot.setOnClickListener(
          v -> {
            tone[0] = t;
            render.run();
          });
      slot.setFocusable(true);
      tones.addView(slot, lp(0, 48, 1));
    }
    render.run();
    show(
        initial == null ? "添加" : "保存",
        false,
        () -> done.apply(field.getText().toString().trim(), style[0], tone[0]));
  }
}
