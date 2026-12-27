package ink.suibi.ui;

import android.app.Activity;
import android.graphics.Typeface;
import android.text.InputType;
import android.text.method.PasswordTransformationMethod;
import android.widget.*;

abstract class SecretForm extends Ui {
  SecretForm(Activity a) {
    super(a);
  }

  final LinearLayout password(EditText input) {
    LinearLayout holder = row();
    holder.setBackground(shape(CARD, LINE, inkStyle ? 7 : 16));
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
}
