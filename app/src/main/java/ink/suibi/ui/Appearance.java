package ink.suibi.ui;

import android.app.Activity;
import android.content.res.ColorStateList;
import android.view.*;
import android.widget.*;
import ink.suibi.domain.Record;

public final class Appearance extends Ui {
  public interface Actions {
    void sections();

    void palette(Palette choice);

    void wallpaper(Photos.Prepared image, boolean reset, int strength);

    void preview(int strength);
  }

  private final Actions actions;
  private final Photos photos;

  public Appearance(Activity a, Photos photos, Actions actions) {
    super(a);
    this.actions = actions;
    this.photos = photos;
  }

  private View swatch(Palette option) {
    boolean selected = option == palette;
    FrameLayout frame = new FrameLayout(a);
    action(
        frame,
        option.paper,
        selected ? ACCENT : LINE,
        17,
        () -> {
          if (!selected) actions.palette(option);
        });
    frame.setSelected(selected);
    frame.setContentDescription(option.title);
    frame.setClipToOutline(true);
    FrameLayout.LayoutParams scene =
        new FrameLayout.LayoutParams(d(154), d(86), Gravity.RIGHT | Gravity.CENTER_VERTICAL);
    scene.rightMargin = d(2);
    View art =
        option == Palette.INK
            ? new InkScene(a, 3, InkScene.Layout.TILE, option)
            : new Landscape(a, 0, true, option);
    art.setBackground(shape(option.paper, 0, 16));
    art.setClipToOutline(true);
    frame.addView(art, scene);
    LinearLayout row = row();
    pad(row, 15, 0);
    ImageView mark = new ImageView(a);
    mark.setBackground(
        shape(selected ? option.accent : option.card, selected ? 0 : option.muted, 16));
    if (selected) {
      mark.setImageDrawable(new Glyph("check", option.onAccent, d(16)));
      pad(mark, 3, 3);
    }
    row.addView(mark, lp(22, 22, 0));
    LinearLayout label = column();
    pad(label, 12, 0);
    add(label, text(option.title, 17, option.ink, true));
    LinearLayout colors = row();
    for (int tint : new int[] {option.accent, option.soft, option.muted}) {
      View patch = new View(a);
      patch.setBackground(shape(tint, 0, 6));
      LinearLayout.LayoutParams dot = lp(18, 8, 0);
      dot.setMarginEnd(d(5));
      colors.addView(patch, dot);
    }
    add(label, colors, WRAP, 9);
    row.addView(label, lp(WRAP, WRAP, 0));
    row.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
    frame.addView(row, new FrameLayout.LayoutParams(ALL, ALL));
    return frame;
  }

  public View page(Record wallpaper, boolean readOnly, boolean revealWallpaper) {
    LinearLayout root = column(), area = column();
    if (wallpaper.art != null) protectHeader(root);
    add(root, bar("主题与壁纸", actions::sections));
    pad(area, gutter, 16);
    ScrollView scroller = scroll(area);
    root.addView(scroller, lp(ALL, 0, 1));
    add(area, headline("界面主题", 22));
    for (Palette option : Palette.values()) add(area, swatch(option), 76, 8);
    gap(area, 24);
    LinearLayout card = column();
    card.setBackground(shape(CARD, LINE, 18));
    pad(card, 16, 16);
    add(card, headline("背景壁纸", 19));
    add(card, small("壁纸仅在解锁后显示，切换主题时会保留。"), WRAP, 7);
    boolean custom = wallpaper.art != null;
    int[] value = {wallpaper.strength};
    if (custom) {
      add(card, photos.tile(Record.GLOBAL, wallpaper.art, 640, 13, true), 96, 14);
      if (!readOnly) {
        TextView amount = small("壁纸浓度  " + value[0] + "%");
        add(card, amount, WRAP, 14);
        SeekBar opacity = new SeekBar(a);
        opacity.setContentDescription("壁纸浓度");
        opacity.setMax(55);
        opacity.setProgress(value[0] - 5);
        opacity.setProgressTintList(ColorStateList.valueOf(ACCENT));
        opacity.setProgressBackgroundTintList(ColorStateList.valueOf(LINE));
        opacity.setThumbTintList(ColorStateList.valueOf(ACCENT));
        opacity.setOnSeekBarChangeListener(
            new SeekBar.OnSeekBarChangeListener() {
              boolean touching;

              public void onProgressChanged(SeekBar v, int n, boolean fromUser) {
                if (!fromUser) return;
                value[0] = 5 + n;
                amount.setText("壁纸浓度  " + value[0] + "%");
                actions.preview(value[0]);
                if (!touching) actions.wallpaper(null, false, value[0]);
              }

              public void onStartTrackingTouch(SeekBar v) {
                touching = true;
              }

              public void onStopTrackingTouch(SeekBar v) {
                touching = false;
                actions.wallpaper(null, false, value[0]);
              }
            });
        add(card, opacity, 48, 0);
      }
    }
    if (!readOnly) {
      add(
          card,
          button(
              custom ? "更换壁纸" : "选择壁纸",
              "image",
              true,
              () -> photos.choose(root, 1920, image -> actions.wallpaper(image, false, value[0]))),
          WRAP,
          custom ? 3 : 17);
      if (custom) add(card, link("移除壁纸", () -> actions.wallpaper(null, true, 25)), WRAP, 4);
    } else add(card, small("随笔库当前只读，暂时无法更改壁纸。"), WRAP, 12);
    add(area, card);
    gap(area, 12);
    if (revealWallpaper) scroller.post(() -> scroller.smoothScrollTo(0, area.getHeight()));
    return root;
  }
}
