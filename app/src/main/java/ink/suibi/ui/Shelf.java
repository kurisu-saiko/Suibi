package ink.suibi.ui;

import android.app.Activity;
import android.graphics.*;
import android.text.*;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import ink.suibi.domain.Book;
import ink.suibi.domain.Record;
import java.text.SimpleDateFormat;
import java.util.*;

public final class Shelf extends Ui {
  public interface Actions {
    void lock();

    void sections();

    void name(UUID section);

    void saveSection(UUID section, String name, Runnable onError);

    void list(UUID section, boolean trash);

    void edit(UUID section, UUID note);

    void restore(UUID section, UUID note);
  }

  private final Book book;
  private final Actions events;

  public Shelf(Activity a, Book book, Actions events) {
    super(a);
    this.book = book;
    this.events = events;
  }

  private LinearLayout page(LinearLayout bar) {
    LinearLayout page = column();
    add(page, bar);
    if (book.readOnly()) {
      TextView warning = text("文件末尾不完整或校验失败。仅显示已验证内容，当前为只读。", 14, RUST, false);
      warning.setBackgroundColor(0xfff7e8dc);
      pad(warning, gutter, 10);
      add(page, warning);
    }
    return page;
  }

  private LinearLayout body(LinearLayout page) {
    LinearLayout content = column();
    content.setPadding(d(gutter), d(12), d(gutter), d(20));
    page.addView(scroll(content), lp(ALL, 0, 1));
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
    right(bar, "lock", "立即锁定", events::lock);
    LinearLayout page = page(bar);
    LinearLayout area = body(page);
    List<Book.Section> sections = book.sections();
    add(area, headline("我的分区", 30), WRAP, 10);
    if (sections.isEmpty()) {
      add(area, new Landscape(a, 0, false), 186, 30);
      if (!book.readOnly()) {
        add(area, center(text("创建第一个分区", 19, INK, true)), WRAP, 12);
        add(area, center(small("把生活、日记和灵感分开收藏")), WRAP, 12);
      }
    } else {
      add(area, small("共 " + sections.size() + " 个分区"), WRAP, 7);
      gap(area, 12);
      int index = 0;
      for (Book.Section s : sections) {
        FrameLayout card = new FrameLayout(a);
        card.setContentDescription(s.name + "，" + s.count + " 篇随笔");
        action(card, PAPER, LINE, 18, () -> events.list(s.id, false));
        card.setClipToOutline(true);
        FrameLayout.LayoutParams sc =
            new FrameLayout.LayoutParams(d(177), d(110), Gravity.END | Gravity.BOTTOM);
        card.addView(new Landscape(a, index++, true), sc);
        LinearLayout name = column();
        name.setGravity(Gravity.CENTER_VERTICAL);
        name.setPadding(d(20), d(18), d(116), d(18));
        add(name, cut(headline(s.name, 21), 2));
        add(name, small(s.count + " 篇随笔"), WRAP, 8);
        card.addView(name, new FrameLayout.LayoutParams(ALL, ALL));
        name.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        ImageView arrow = new ImageView(a);
        arrow.setImageDrawable(new Glyph("arrow", GREEN, d(20)));
        arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        arrow.setBackground(shape(WHITE, 0, 16));
        pad(arrow, 5, 5);
        FrameLayout.LayoutParams at =
            new FrameLayout.LayoutParams(d(30), d(30), Gravity.END | Gravity.CENTER_VERTICAL);
        at.setMarginEnd(d(14));
        card.addView(arrow, at);
        add(area, card, 114, 13);
      }
    }
    if (!book.readOnly()) footer(page, "新建分区", "plus", () -> events.name(null));
    return page;
  }

  public View name(UUID section) {
    boolean first = section == null;
    Runnable back = first ? events::sections : () -> events.list(section, false);
    LinearLayout bar = bar(first ? "新建分区" : "分区名称", back);
    right(bar, "lock", "立即锁定", events::lock);
    LinearLayout page = page(bar), area = body(page);
    add(area, headline(first ? "给分区起个名字" : "修改名称", 25), WRAP, 27);
    add(area, small("每篇随笔只会出现在所属分区。"), WRAP, 10);
    EditText field = field("例如，生活随记", false);
    field.setBackground(shape(WHITE, LINE, 16));
    pad(field, 16, 12);
    field.setFilters(new InputFilter[] {new InputFilter.LengthFilter(48)});
    if (!first) {
      field.setText(book.name(section));
      field.selectAll();
    }
    add(area, field, 57, 24);
    TextView save = button(first ? "创建分区" : "保存名称", "check", true, () -> {});
    UUID id = first ? UUID.randomUUID() : section;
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
              () -> {
                save.setEnabled(true);
                field.setEnabled(true);
              });
        });
    field.setImeOptions(field.getImeOptions() | EditorInfo.IME_ACTION_DONE);
    field.setOnEditorActionListener(
        (t, act, e) -> {
          if (save.isEnabled()) save.performClick();
          return true;
        });
    add(area, save, WRAP, 18);
    keyboard(field);
    return page;
  }

  public View list(UUID section, boolean trash) {
    String name = book.name(section);
    LinearLayout bar =
        bar(trash ? name : "我的分区", trash ? () -> events.list(section, false) : events::sections);
    if (!trash) right(bar, "trash", "本分区回收站", () -> events.list(section, true));
    right(bar, "lock", "立即锁定", events::lock);
    LinearLayout page = page(bar), content = body(page);
    LinearLayout heading = row();
    heading.addView(cut(headline(trash ? "回收站" : name, 29), 2), lp(0, WRAP, 1));
    if (!trash && !book.readOnly()) right(heading, "pen", "修改分区名称", () -> events.name(section));
    add(content, heading, WRAP, 8);
    List<Record> notes = book.list(section, trash);
    add(content, small(trash ? "仅本分区可见，随笔不会自动清空" : notes.size() + " 篇随笔   ·   最近修改在前"), WRAP, 7);
    if (notes.isEmpty()) {
      add(content, new Landscape(a, trash ? 1 : 3, false), 174, 30);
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
          add(content, text(group, 13, GREEN, true), WRAP, 18);
          prior = group;
        }
        String body = n.body.substring(0, Math.min(200, n.body.length())).trim();
        String title = n.title.trim();
        if (title.isEmpty()) {
          int split = body.indexOf('\n');
          if (split < 0) split = body.length();
          split = Math.min(split, 34);
          title = body.substring(0, split);
          body = body.substring(split).trim();
        }
        LinearLayout card = column();
        pad(card, 17, 15);
        add(card, cut(text(title.isEmpty() ? "无标题" : title, 18, INK, true), 1));
        if (!body.isEmpty()) {
          TextView brief = cut(text(body.replace('\n', ' '), 14, MUTED, false), 2);
          brief.setLineSpacing(d(4), 1);
          add(card, brief, WRAP, 7);
        }
        LinearLayout bottom = row();
        bottom.addView(text(date.format(time), 12, MUTED, false), lp(0, WRAP, 1));
        if (trash && !book.readOnly())
          bottom.addView(link("恢复", () -> events.restore(section, n.id)));
        add(card, bottom, WRAP, 10);
        if (!trash) action(card, WHITE, LINE, 16, () -> events.edit(section, n.id));
        else card.setBackground(shape(WHITE, LINE, 16));
        add(content, card, WRAP, 11);
      }
    }
    if (!book.readOnly() && !trash) footer(page, "写随笔", "pen", () -> events.edit(section, null));
    return page;
  }
}
