package ink.suibi.text;

import static ink.suibi.text.Reading.*;

import java.util.*;
import org.commonmark.ext.gfm.strikethrough.*;
import org.commonmark.ext.gfm.tables.*;
import org.commonmark.node.*;
import org.commonmark.parser.Parser;

/**
 * Build inert text plus ranges. External destinations are never included in rendering or counts.
 */
final class MarkdownReader {
  private static final Parser PARSER =
      Parser.builder()
          .extensions(Arrays.asList(TablesExtension.create(), StrikethroughExtension.create()))
          .build();
  private final StringBuilder text = new StringBuilder();
  private final List<Mark> marks = new ArrayList<>();
  private final List<Reading.Heading> outline = new ArrayList<>();
  private final Deque<Integer> open = new ArrayDeque<>();
  private final Deque<Integer> lists = new ArrayDeque<>();
  private final List<GridRow> rows = new ArrayList<>();
  private List<String> headers = Collections.emptyList();
  private int table, row;
  private int count;
  private static final char TICK = 96;

  static Reading read(String raw) {
    // A pathological number of block/inline delimiters could exhaust the Android heap.
    int tokens = 0;
    for (int i = 0; i < raw.length(); i++) {
      char c = raw.charAt(i);
      if ((c == '\n' || c == '|' || c == '*' || c == '_' || c == '>' || c == '[' || c == TICK)
          && ++tokens > 80000) return plain(raw);
    }
    if (tokens == 0
        && raw.indexOf('&') < 0
        && raw.indexOf('#') < 0
        && raw.indexOf('<') < 0
        && raw.indexOf('~') < 0
        && raw.indexOf('\\') < 0
        && raw.indexOf('-') < 0
        && raw.indexOf('.') < 0
        && raw.indexOf('+') < 0
        && !raw.startsWith("    ")
        && !raw.startsWith("\t")) {
      return new Reading(
          raw,
          new Summary(Words.count(raw), Collections.emptyList(), false),
          Collections.emptyList());
    }
    try {
      MarkdownReader out = new MarkdownReader();
      Node root = PARSER.parse(raw);
      out.visit(root, 0);
      out.finish(0);
      return new Reading(
          out.text.toString(), new Summary(out.count, out.outline, false), out.marks, out.rows);
    } catch (RuntimeException | StackOverflowError invalid) {
      return plain(raw);
    }
  }

  private static Reading plain(String raw) {
    return new Reading(
        raw, new Summary(Words.count(raw), Collections.emptyList(), true), Collections.emptyList());
  }

  private void finish(int nextLevel) {
    while (!open.isEmpty() && outline.get(open.peek()).level >= nextLevel) {
      int index = open.pop();
      Reading.Heading h = outline.get(index);
      outline.set(index, new Reading.Heading(h.level, h.offset, h.title, count - h.words));
    }
  }

  private void line(int spacing) {
    if (text.length() == 0) return;
    int end = text.length(), n = 0;
    while (end > 0 && text.charAt(--end) == '\n') n++;
    while (n++ < spacing) text.append('\n');
  }

  private void mark(Style style, int start) {
    if (text.length() > start) marks.add(new Mark(style, start, text.length()));
  }

  private void words(String value) {
    text.append(value);
    count += Words.count(value);
  }

  private void children(Node parent, int depth) {
    for (Node n = parent.getFirstChild(); n != null; n = n.getNext()) visit(n, depth + 1);
  }

  private void visit(Node n, int depth) {
    if (depth > 100) throw new IllegalArgumentException("Markdown nesting");
    if (n instanceof Text) {
      words(((Text) n).getLiteral());
      return;
    }
    if (n instanceof SoftLineBreak || n instanceof HardLineBreak) {
      text.append('\n');
      return;
    }
    if (n instanceof HtmlInline) {
      return;
    }
    if (n instanceof HtmlBlock) {
      line(2);
      words(((HtmlBlock) n).getLiteral());
      return;
    }
    if (n instanceof ThematicBreak) {
      line(2);
      int start = text.length();
      text.append("────────");
      mark(Style.RULE, start);
      return;
    }
    if (n instanceof org.commonmark.node.Heading) {
      int level = ((org.commonmark.node.Heading) n).getLevel();
      finish(level);
      line(2);
      int start = text.length(), before = count;
      children(n, depth);
      String label = text.substring(start).trim();
      mark(Style.values()[level - 1], start);
      open.push(outline.size());
      outline.add(new Reading.Heading(level, start, label.isEmpty() ? "无标题" : label, before));
      return;
    }
    if (n instanceof ListBlock) {
      line(lists.isEmpty() ? 2 : 1);
      lists.push(n instanceof OrderedList ? ((OrderedList) n).getMarkerStartNumber() : 0);
      children(n, depth);
      lists.pop();
      return;
    }
    if (n instanceof ListItem) {
      line(1);
      for (int i = 1; i < lists.size(); i++) text.append("　");
      if (n.getParent() instanceof OrderedList) {
        int index = lists.pop();
        text.append(index).append(".  ");
        lists.push(index + 1);
      } else text.append("•  ");
      children(n, depth);
      return;
    }
    if (n instanceof Paragraph && (!(n.getParent() instanceof ListItem) || n.getPrevious() != null))
      line(2);
    if (n instanceof TableBlock || n instanceof BlockQuote) line(2);
    if (n instanceof TableBlock) {
      table++;
      row = 0;
      headers = Collections.emptyList();
    }
    if (n instanceof TableRow) {
      line(1);
      int pos = text.length();
      List<String> values = new ArrayList<>();
      for (Node cell = n.getFirstChild(); cell != null; cell = cell.getNext()) {
        if (!values.isEmpty()) text.append("   │   ");
        int from = text.length();
        visit(cell, depth + 1);
        values.add(text.substring(from));
      }
      if (n.getParent() instanceof TableHead) headers = values;
      else if (!headers.isEmpty() && headers.size() == values.size())
        rows.add(new GridRow(table, ++row, pos, text.length(), headers, values));
      return;
    }
    if (n instanceof FencedCodeBlock || n instanceof IndentedCodeBlock) {
      line(2);
      int start = text.length();
      words(
          n instanceof FencedCodeBlock
              ? ((FencedCodeBlock) n).getLiteral()
              : ((IndentedCodeBlock) n).getLiteral());
      mark(Style.BLOCK, start);
      return;
    }
    int start = text.length();
    if (n instanceof Code) {
      words(((Code) n).getLiteral());
      mark(Style.CODE, start);
      return;
    }
    if (n instanceof Image) {
      text.append("〔图片");
      if (n.getFirstChild() != null) text.append(" · ");
    }
    int before = count;
    children(n, depth);
    if (n instanceof Image) {
      text.append("〕");
      count = before;
    }
    if (n instanceof StrongEmphasis) mark(Style.BOLD, start);
    if (n instanceof Emphasis) mark(Style.ITALIC, start);
    if (n instanceof Strikethrough) mark(Style.STRIKE, start);
    if (n instanceof Link) mark(Style.LINK, start);
    if (n instanceof BlockQuote) mark(Style.QUOTE, start);
    if (n instanceof TableHead) mark(Style.HEADER, start);
  }
}
