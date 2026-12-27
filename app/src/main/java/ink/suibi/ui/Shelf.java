package ink.suibi.ui;

import android.app.Activity;
import android.graphics.*;
import android.text.*;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import ink.suibi.domain.Book;
import ink.suibi.domain.Record;
import ink.suibi.library.ChapterIndex;
import java.text.SimpleDateFormat;
import java.util.*;

public final class Shelf extends Ui {
  private static final int[] COVERS = {1, 2, 0, 6, 5, 4, 3};

  public interface Actions {
    void appearance();

    void changeKey();

    String readOnlyReason();

    void recoverCopy();

    void index(UUID section);

    void drawer();

    void dismissDrawer();

    void sections();

    void name(UUID section);

    void saveSection(
        UUID section, String name, UUID art, Photos.Prepared pending, Runnable onError);

    void list(UUID section, boolean trash);

    void diagrams(UUID section, boolean trash);

    void edit(UUID section, UUID note);

    void restore(UUID section, UUID note);
  }

  private final Book book;
  private final ChapterIndex chapters;
  private final Actions events;
  private final Photos photos;
  private final Map<UUID, Integer> offsets = new HashMap<>();

  public Shelf(Activity a, Book book, Photos photos, ChapterIndex chapters, Actions events) {
    super(a);
    this.book = book;
    this.chapters = chapters;
    this.photos = photos;
    this.events = events;
  }

  private LinearLayout page(LinearLayout bar) {
    LinearLayout page = column();
    if (book.wallpaper().art != null) protectHeader(page);
    add(page, bar);
    if (book.readOnly()) {
      LinearLayout warning = row();
      warning.addView(text("只读  ·  " + events.readOnlyReason(), 14, RUST, true), lp(0, WRAP, 1));
      warning.addView(link("查看原因", events::recoverCopy), lp(WRAP, 48, 0));
      pad(warning, 15, 4);
      action(warning, SOFT, 0, 0, events::recoverCopy);
      add(page, warning);
    }
    return page;
  }

  private LinearLayout body(LinearLayout page, UUID scrollKey) {
    LinearLayout content = column();
    content.setPadding(d(gutter), d(12), d(gutter), d(20));
    ScrollView scroller = scroll(content);
    if (scrollKey != null) {
      int saved = offsets.getOrDefault(scrollKey, 0);
      scroller.setOnScrollChangeListener((v, x, y, oldX, oldY) -> offsets.put(scrollKey, y));
      if (saved > 0)
        scroller.addOnLayoutChangeListener(
            new View.OnLayoutChangeListener() {
              public void onLayoutChange(
                  View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                v.removeOnLayoutChangeListener(this);
                v.scrollTo(0, saved);
              }
            });
    }
    page.addView(scroller, lp(ALL, 0, 1));
    return content;
  }

  private void footer(LinearLayout page, String label, String icon, Runnable run) {
    LinearLayout wrap = column();
    wrap.setPadding(d(gutter), d(10), d(gutter), d(18));
    add(wrap, button(label, icon, true, run));
    add(page, wrap);
  }

  public View sections() {
    LinearLayout bar = bar("随笔", null);
    bar.addView(icon("menu", "切换分区", ACCENT, events::drawer), 0, lp(48, 48, 0));
    if (!book.readOnly()) bar.addView(link("修改密钥", events::changeKey), lp(WRAP, 48, 0));
    TextView look = link("外观", events::appearance);
    look.setContentDescription("主题与壁纸");
    glyph(look, "palette", ACCENT, 21);
    bar.addView(look, lp(WRAP, 48, 0));
    LinearLayout page = page(bar);
    LinearLayout area = body(page, Record.GLOBAL);
    List<Book.Section> sections = book.sections();
    if (inkStyle) {
      add(
          area,
          banner(3, "我的分区", sections.isEmpty() ? "" : "共 " + sections.size() + " 个分区", true),
          126,
          0);
      rule(area);
    } else add(area, headline("我的分区", 30), WRAP, 10);
    if (sections.isEmpty()) {
      if (!inkStyle) add(area, new Landscape(a, 0, false), 186, 30);
      else gap(area, 46);
      if (!book.readOnly()) {
        add(area, center(text("创建第一个分区", 19, INK, true)), WRAP, 12);
        add(area, center(small("把生活、日记和灵感分开收藏")), WRAP, 12);
      }
    } else {
      if (!inkStyle) add(area, small("共 " + sections.size() + " 个分区"), WRAP, 7);
      gap(area, inkStyle ? 5 : 12);
      int index = 0;
      for (Book.Section s : sections) {
        FrameLayout card = new FrameLayout(a);
        card.setContentDescription(s.name + "，" + s.count + " 篇随笔");
        action(card, CARD, inkStyle ? 0 : LINE, inkStyle ? 7 : 18, () -> events.list(s.id, false));
        card.setClipToOutline(true);
        FrameLayout.LayoutParams sc =
            new FrameLayout.LayoutParams(d(168), ALL, Gravity.END | Gravity.BOTTOM);
        card.addView(
            s.art == null
                ? art(inkStyle ? COVERS[index % COVERS.length] : index, InkScene.Layout.TILE)
                : photos.tile(s.id, s.art, 640, 0, true),
            sc);
        index++;
        View veil = new View(a);
        veil.setBackground(
            new android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
                new int[] {CARD, alpha(CARD, 190), alpha(CARD, 24), alpha(CARD, 0)}));
        card.addView(veil, sc);
        LinearLayout name = column();
        name.setGravity(Gravity.CENTER_VERTICAL);
        name.setPadding(d(18), d(9), d(110), d(9));
        if (inkStyle) {
          TextView number = text(String.format(Locale.ROOT, "%02d", index), 12, ACCENT, true);
          number.setLetterSpacing(.17f);
          add(name, number, WRAP, 0);
          gap(name, 4);
        }
        add(name, cut(headline(s.name, 21), 2));
        add(name, small(s.count + " 篇随笔  ·  " + chapters.total(s.id) + " 字"), WRAP, 8);
        card.addView(name, new FrameLayout.LayoutParams(ALL, ALL));
        name.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        ImageView arrow = new ImageView(a);
        arrow.setImageDrawable(new Glyph("arrow", ACCENT, d(20)));
        arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        arrow.setBackground(shape(CARD, 0, 16));
        pad(arrow, 5, 5);
        FrameLayout.LayoutParams at =
            new FrameLayout.LayoutParams(d(30), d(30), Gravity.END | Gravity.CENTER_VERTICAL);
        at.setMarginEnd(d(14));
        card.addView(arrow, at);
        add(area, card, inkStyle ? 134 : 114, inkStyle ? 12 : 13);
      }
    }
    if (!book.readOnly()) footer(page, "新建分区", "plus", () -> events.name(null));
    return new SectionDrawer(this, page, () -> panel(null));
  }

  private View panel(UUID current) {
    LinearLayout pane = column();
    pane.setBackgroundColor(PAPER);
    LinearLayout top = bar("切换分区", null);
    right(top, "close", "关闭侧栏", events::dismissDrawer);
    add(pane, top);
    rule(pane);
    LinearLayout links = column();
    pad(links, 13, 12);
    TextView all = text("所有分区", 16, ACCENT, true);
    glyph(all, "book", ACCENT, 20);
    action(
        all,
        current == null ? SOFT : 0,
        0,
        14,
        current == null ? events::dismissDrawer : events::sections);
    pad(all, 13, 10);
    add(links, all, 54, 0);
    gap(links, 9);
    List<Book.Section> sections = book.sections();
    if (sections.isEmpty()) add(links, center(small("创建分区后，可以在这里切换。")), WRAP, 22);
    for (Book.Section s : sections) {
      boolean active = s.id.equals(current);
      LinearLayout line = row();
      line.setContentDescription("切换到" + s.name);
      line.setSelected(active);
      action(
          line,
          active ? SOFT : 0,
          0,
          14,
          active ? events::dismissDrawer : () -> events.list(s.id, false));
      pad(line, 13, 10);
      if (s.art != null) line.addView(photos.tile(s.id, s.art, 180, 9, true), lp(33, 33, 0));
      TextView name = cut(text(s.name, 16, active ? ACCENT : INK, active), 1);
      if (s.art != null) pad(name, 9, 0);
      else glyph(name, "folder", active ? ACCENT : MUTED, 20);
      line.addView(name, lp(0, WRAP, 1));
      line.addView(small(String.valueOf(s.count)));
      add(links, line, 56, 2);
    }
    pane.addView(scroll(links), lp(ALL, 0, 1));
    return pane;
  }

  public View name(UUID section) {
    boolean first = section == null;
    Runnable back = first ? events::sections : () -> events.list(section, false);
    LinearLayout bar = bar(first ? "新建分区" : "编辑分区", back);
    LinearLayout page = page(bar), area = body(page, null);
    if (book.wallpaper().art != null) page.setBackgroundColor(alpha(PAPER, 182));
    add(area, headline(first ? "给分区起个名字" : "修改名称", 25), WRAP, 27);
    add(area, small("每篇随笔只会出现在所属分区。"), WRAP, 10);
    EditText field = field("例如，生活随记", false);
    field.setBackground(shape(CARD, LINE, 16));
    pad(field, 16, 12);
    field.setFilters(new InputFilter[] {new InputFilter.LengthFilter(48)});
    if (!first) {
      field.setText(book.name(section));
      field.selectAll();
    }
    add(area, field, 57, 24);
    TextView save = button(first ? "创建分区" : "保存修改", "check", true, () -> {});
    UUID id = first ? UUID.randomUUID() : section;
    class Artwork {
      UUID current = first ? null : book.art(section);
      Photos.Prepared pending;
      final FrameLayout preview = new FrameLayout(a);
      final LinearLayout tools = row();

      void refresh() {
        preview.removeAllViews();
        tools.removeAllViews();
        View art;
        if (pending != null) {
          ImageView local = new ImageView(a);
          local.setScaleType(ImageView.ScaleType.CENTER_CROP);
          local.setImageBitmap(pending.preview);
          art = local;
        } else
          art =
              current == null
                  ? art(1, InkScene.Layout.FOOT)
                  : photos.tile(id, current, 640, 15, true);
        preview.addView(art, new FrameLayout.LayoutParams(ALL, ALL));
        boolean custom = pending != null || current != null;
        TextView choose = link(custom ? "更换插画" : "选择插画", this::choose);
        glyph(choose, "image", ACCENT, 18);
        tools.addView(choose, lp(WRAP, 48, 0));
        tools.addView(new Space(a), lp(0, 1, 1));
        if (custom)
          tools.addView(
              link(
                  "恢复默认插画",
                  () -> {
                    current = null;
                    pending = null;
                    refresh();
                  }));
      }

      void choose() {
        photos.choose(
            page,
            1080,
            selection -> {
              pending = selection;
              refresh();
            });
      }
    }
    Artwork art = new Artwork();
    add(area, text("分区插画", 16, INK, true), WRAP, 23);
    art.preview.setContentDescription("预览和选择分区插画");
    art.preview.setClipToOutline(true);
    action(art.preview, CARD, LINE, 15, art::choose);
    art.refresh();
    add(area, art.preview, 140, 12);
    add(area, art.tools, WRAP, 3);
    save.setOnClickListener(
        v -> {
          String value = field.getText().toString().trim();
          if (value.isEmpty()) {
            toast("请填写分区名");
            return;
          }
          for (Book.Section existing : book.sections())
            if (!existing.id.equals(id) && existing.name.equals(value)) {
              toast("已有同名分区，请换个名称");
              return;
            }
          hideIme();
          save.setEnabled(false);
          field.setEnabled(false);
          events.saveSection(
              id,
              value,
              art.current,
              art.pending,
              () -> {
                save.setEnabled(true);
                field.setEnabled(true);
              });
        });
    field.setImeOptions(field.getImeOptions() | EditorInfo.IME_ACTION_DONE);
    field.setOnEditorActionListener(
        (t, act, e) -> {
          hideIme();
          field.clearFocus();
          return true;
        });
    LinearLayout bottom = column();
    pad(bottom, gutter, 13);
    add(bottom, save);
    add(page, bottom);
    if (first) keyboard(field);
    return page;
  }

  public View list(UUID section, boolean trash) {
    String name = book.name(section);
    LinearLayout bar =
        bar(trash ? name : "我的分区", trash ? () -> events.list(section, false) : events::sections);
    if (!trash) {
      right(bar, "menu", "切换分区", events::drawer);
      right(bar, "trash", "本分区回收站", () -> events.list(section, true));
    }
    LinearLayout page = page(bar), content = body(page, trash ? null : section);
    boolean custom = !trash && book.art(section) != null;
    boolean inkHead = inkStyle && !trash && !custom;
    LinearLayout heading = row();
    heading.addView(cut(headline(trash ? "回收站" : name, 29), 2), lp(0, WRAP, 1));
    if (!trash && !book.readOnly()) {
      TextView edit = link("编辑分区", () -> events.name(section));
      glyph(edit, "pen", ACCENT, 17);
      heading.addView(edit);
    }
    if (inkHead) {
      FrameLayout front = new FrameLayout(a);
      View painting = art(1, InkScene.Layout.BANNER);
      front.addView(painting, new FrameLayout.LayoutParams(ALL, ALL));
      if (heading.getChildCount() > 1) {
        View edit = heading.getChildAt(1);
        edit.setBackground(shape(alpha(CARD, 238), 0, 7));
      }
      front.addView(heading, new FrameLayout.LayoutParams(ALL, WRAP, Gravity.CENTER_VERTICAL));
      add(content, front, 106, 0);
    } else add(content, heading, WRAP, 8);
    List<Record> notes = book.list(section, trash);
    LinearLayout details = row();
    details.addView(
        small(trash ? "仅本分区可见，随笔不会自动清空" : notes.size() + " 篇随笔   ·   最近修改在前"), lp(0, WRAP, 1));
    if (!trash) details.addView(small("共 " + chapters.total(section) + " 字"));
    add(content, details, WRAP, 7);
    if (!trash) {
      LinearLayout nav = row();
      TextView index = center(text("索引", 16, ACCENT, true));
      glyph(index, "book", ACCENT, 21);
      index.setContentDescription("分区索引");
      action(
          index,
          inkStyle ? SOFT : CARD,
          inkStyle ? 0 : LINE,
          inkStyle ? 7 : 15,
          () -> events.index(section));
      pad(index, 14, 0);
      nav.addView(index, lp(0, 56, 1));
      nav.addView(new Space(a), lp(11, 1, 0));
      LinearLayout entry = row();
      entry.setContentDescription("分区图谱");
      action(
          entry,
          inkStyle ? SOFT : CARD,
          inkStyle ? 0 : LINE,
          inkStyle ? 7 : 15,
          () -> events.diagrams(section, false));
      pad(entry, 15, 0);
      TextView title = text("图谱", 16, ACCENT, true);
      glyph(title, "graph", ACCENT, 21);
      entry.addView(title, lp(0, WRAP, 1));
      entry.addView(small(book.diagrams(section, false).size() + " 张"));
      ImageView arrow = new ImageView(a);
      arrow.setImageDrawable(new Glyph("arrow", MUTED, d(18)));
      entry.addView(arrow, lp(27, 18, 0));
      nav.addView(entry, lp(0, 56, 1.3f));
      add(content, nav, WRAP, 16);
    }
    if (custom)
      add(
          content,
          photos.tile(section, book.art(section), 1080, 16, true),
          notes.isEmpty() ? 175 : 116,
          18);
    if (notes.isEmpty()) {
      if (!custom && !inkHead) add(content, art(trash ? 1 : 3, InkScene.Layout.FOOT), 174, 30);
      if (inkHead) gap(content, 48);
      add(content, center(text(trash ? "回收站是空的" : "这里还没有随笔", 18, INK, true)), WRAP, 14);
      if (!trash && !book.readOnly()) add(content, center(small("从今天的一句话开始")), WRAP, 9);
    } else {
      gap(content, 11);
      SimpleDateFormat month = new SimpleDateFormat("yyyy 年 M 月", Locale.CHINA);
      SimpleDateFormat date = new SimpleDateFormat("M 月 d 日   HH:mm", Locale.CHINA);
      String prior = "";
      for (Record n : notes) {
        Date time = new Date(n.modified);
        String group = month.format(time);
        if (!group.equals(prior)) {
          add(content, text(group, 13, ACCENT, true), WRAP, 18);
          prior = group;
        }
        String body = n.excerpt();
        String title = n.title.trim();
        if (title.isEmpty()) {
          int split = body.indexOf('\n');
          if (split < 0) split = body.length();
          split = Math.min(split, 34);
          title = body.substring(0, split);
          body = body.substring(split).trim();
        }
        LinearLayout card = column();
        boolean inkRow = inkStyle && book.wallpaper().art == null;
        pad(card, inkRow ? 4 : 17, 15);
        LinearLayout summary = column();
        String caption = title.isEmpty() ? "无标题" : title;
        add(summary, cut(inkStyle ? headline(caption, 21) : text(caption, 18, INK, true), 1));
        if (!body.isEmpty()) {
          TextView brief = cut(text(body.replace('\n', ' '), 14, MUTED, false), 2);
          brief.setLineSpacing(d(4), 1);
          add(summary, brief, WRAP, 7);
        }
        if (n.figures.isEmpty()) add(card, summary);
        else {
          LinearLayout row = row();
          row.addView(summary, lp(0, WRAP, 1));
          LinearLayout.LayoutParams thumb = lp(66, 66, 0);
          thumb.setMarginStart(d(10));
          row.addView(photos.tile(section, n.figures.get(0).image, 260, 11, true), thumb);
          add(card, row);
        }
        LinearLayout bottom = row();
        bottom.addView(text(date.format(time), 12, MUTED, false), lp(0, WRAP, 1));
        bottom.addView(small(chapters.summary(n).words + " 字"));
        if (trash && !book.readOnly())
          bottom.addView(link("恢复", () -> events.restore(section, n.id)));
        add(card, bottom, WRAP, 10);
        if (!trash)
          action(
              card,
              inkRow ? 0 : CARD,
              inkRow ? 0 : LINE,
              inkStyle ? 7 : 16,
              () -> events.edit(section, n.id));
        else if (!inkRow) card.setBackground(shape(CARD, LINE, 16));
        add(content, card, WRAP, inkRow ? 1 : 11);
        if (inkRow) rule(content);
      }
    }
    if (!book.readOnly() && !trash) footer(page, "写随笔", "pen", () -> events.edit(section, null));
    return trash ? page : new SectionDrawer(this, page, () -> panel(section));
  }
}
