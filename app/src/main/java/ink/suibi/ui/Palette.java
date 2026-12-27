package ink.suibi.ui;

import android.content.Context;

/** Only the built-in palette identifier is a device preference. Pictures live in the vault. */
public enum Palette {
  INK(
      "水墨笺",
      false,
      0xfff5f3ed,
      0xff141b19,
      0xff2f6256,
      0xffe2ebe3,
      0xff53615b,
      0xff68716a,
      0xffd9dcd2,
      0xfffcfbf6,
      0xffffffff,
      0xffa53f2e),
  APRICOT(
      "暖杏笺",
      false,
      0xfffcf5e6,
      0xff392c22,
      0xffa34322,
      0xffffead2,
      0xff755e50,
      0xff856e5f,
      0xffead9c2,
      0xfffffbf3,
      0xffffffff,
      0xffa62f27),
  GALAXY(
      "星河夜",
      true,
      0xff101124,
      0xfff1efff,
      0xffc4b8ff,
      0xff302b55,
      0xffb4b4d2,
      0xffa3a2c4,
      0xff373756,
      0xff1c1d38,
      0xff1e163c,
      0xffffb2ac),
  OCEAN(
      "深海蓝",
      true,
      0xff062139,
      0xffebf7ff,
      0xff82ddff,
      0xff124565,
      0xffaacde1,
      0xff94b8d0,
      0xff22506d,
      0xff0d314e,
      0xff032b42,
      0xffffb8a6);

  public final String title;
  public final boolean dark;
  final int paper, ink, accent, soft, muted, hint, line, card, onAccent, danger;

  Palette(
      String title,
      boolean dark,
      int paper,
      int ink,
      int accent,
      int soft,
      int muted,
      int hint,
      int line,
      int card,
      int onAccent,
      int danger) {
    this.title = title;
    this.dark = dark;
    this.paper = paper;
    this.ink = ink;
    this.accent = accent;
    this.soft = soft;
    this.muted = muted;
    this.hint = hint;
    this.line = line;
    this.card = card;
    this.onAccent = onAccent;
    this.danger = danger;
  }

  public static Palette current(Context context) {
    String choice = context.getSharedPreferences("local", 0).getString("palette", null);
    for (Palette p : values()) if (p.name().equals(choice)) return p;
    return INK;
  }

  public void select(Context context) {
    context.getSharedPreferences("local", 0).edit().putString("palette", name()).apply();
  }
}
