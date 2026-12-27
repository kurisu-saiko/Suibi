package ink.suibi.ui.reading;

import android.app.Activity;
import android.graphics.Typeface;
import android.text.*;
import android.text.style.*;
import android.view.*;
import android.widget.*;
import ink.suibi.domain.Figure;
import ink.suibi.domain.Record;
import ink.suibi.text.Reading;
import ink.suibi.ui.*;
import java.util.*;

/** A separate inert view. No span, parsed markup or link is ever written to the editable source. */
public final class ReadingPage extends Ui {
  public ReadingPage(Activity a) {
    super(a);
  }

  private void style(SpannableStringBuilder body, Reading.Mark m) {
    List<Object> styles = new ArrayList<>(3);
    switch (m.style) {
      case H1:
      case H2:
      case H3:
      case H4:
      case H5:
      case H6:
        styles.add(
            new RelativeSizeSpan(
                new float[] {1.52f, 1.35f, 1.22f, 1.13f, 1.07f, 1.03f}[m.style.ordinal()]));
        styles.add(new StyleSpan(Typeface.BOLD));
        styles.add(new ForegroundColorSpan(INK));
        break;
      case HEADER:
        styles.add(new ForegroundColorSpan(ACCENT));
        styles.add(new StyleSpan(Typeface.BOLD));
        break;
      case BOLD:
        styles.add(new StyleSpan(Typeface.BOLD));
        break;
      case ITALIC:
        styles.add(new StyleSpan(Typeface.ITALIC));
        break;
      case STRIKE:
        styles.add(new StrikethroughSpan());
        break;
      case QUOTE:
        styles.add(new QuoteSpan(ACCENT));
        styles.add(new ForegroundColorSpan(MUTED));
        break;
      case CODE:
      case BLOCK:
        styles.add(new BackgroundColorSpan(SOFT));
        styles.add(new TypefaceSpan("monospace"));
        styles.add(new RelativeSizeSpan(.92f));
        break;
      case LINK:
        styles.add(new ForegroundColorSpan(ACCENT));
        styles.add(new UnderlineSpan());
        break;
      case RULE:
        styles.add(new ForegroundColorSpan(MUTED));
        break;
    }
    for (Object style : styles)
      body.setSpan(style, m.start, m.end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
  }

  public View view(
      Record note,
      Reading reading,
      Photos photos,
      int offset,
      boolean readOnly,
      Runnable exit,
      Runnable source) {
    LinearLayout page = column();
    page.setBackgroundColor(PAPER);
    LinearLayout top = bar("阅读", exit);
    top.addView(small(reading.summary.words + " 字"));
    top.addView(link(readOnly ? "源码" : "编辑", source));
    add(page, top);
    rule(page);
    LinearLayout paper = column();
    paper.setPadding(d(gutter), d(20), d(gutter), d(80));
    if (!note.title.trim().isEmpty())
      add(paper, headline(note.title.trim(), inkStyle ? 29 : 26), WRAP, 6);
    if (inkStyle) {
      TextView dateline =
          small(
              new java.text.SimpleDateFormat("yyyy 年 M 月 d 日", Locale.CHINA)
                  .format(new Date(note.modified)));
      dateline.setLetterSpacing(.05f);
      add(paper, dateline, WRAP, 12);
      gap(paper, 17);
      rule(paper);
    }
    if (reading.summary.plain) add(paper, small("当前按原文阅读"), WRAP, 10);
    TextView content = text("", 18, INK, false);
    if (inkStyle) {
      content.setTypeface(displayFace());
      content.setLetterSpacing(.025f);
    }
    content.setLineSpacing(d(7), 1.11f);
    content.setSaveEnabled(false);
    content.setContentDescription(null);
    SpannableStringBuilder body = new SpannableStringBuilder(reading.text);
    for (Reading.Mark m : reading.marks) style(body, m);
    if (!note.figures.isEmpty()) {
      // Only bind object placeholders already present as encrypted attachments.
      int from = 0;
      for (Figure f : note.figures) {
        int at = reading.text.indexOf(Figure.OBJECT, from);
        if (at < 0) break;
        body.setSpan(
            new InlineImage(content, photos, note.space, f.image),
            at,
            at + 1,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        from = at + 1;
      }
    }
    content.setText(body);
    add(paper, content, WRAP, 19);
    if (inkStyle) add(paper, art(2, InkScene.Layout.FOOT), 118, 30);
    ScrollView scroll = scroll(paper);
    page.addView(scroll, lp(ALL, 0, 1));
    if (offset > 0 && offset < reading.text.length()) {
      scroll.addOnLayoutChangeListener(
          new View.OnLayoutChangeListener() {
            public void onLayoutChange(
                View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
              Layout layout = content.getLayout();
              if (layout == null) return;
              scroll.removeOnLayoutChangeListener(this);
              int line = layout.getLineForOffset(offset);
              scroll.scrollTo(0, Math.max(0, content.getTop() + layout.getLineTop(line) - d(12)));
            }
          });
    }
    return page;
  }
}
