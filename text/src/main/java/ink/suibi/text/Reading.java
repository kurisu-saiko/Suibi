package ink.suibi.text;

import java.util.*;

/** Presentation-independent reading view. Offsets are UTF-16 indices in text. */
public final class Reading {
  public enum Style {
    H1,
    H2,
    H3,
    H4,
    H5,
    H6,
    BOLD,
    ITALIC,
    STRIKE,
    QUOTE,
    CODE,
    BLOCK,
    LINK,
    RULE,
    HEADER
  }

  public static final class Mark {
    public final Style style;
    public final int start, end;

    Mark(Style style, int start, int end) {
      this.style = style;
      this.start = start;
      this.end = end;
    }
  }

  public static final class Heading {
    public final int level, offset, words;
    public final String title;

    Heading(int level, int offset, String title, int words) {
      this.level = level;
      this.offset = offset;
      this.title = title;
      this.words = words;
    }
  }

  public static final class Summary {
    public final int words;
    public final List<Heading> headings;
    public final boolean plain;

    Summary(int words, List<Heading> headings, boolean plain) {
      this.words = words;
      this.headings = Collections.unmodifiableList(headings);
      this.plain = plain;
    }
  }

  public static final class GridRow {
    public final int table, number, offset, end;
    public final List<String> headers, values;

    GridRow(int table, int number, int start, int end, List<String> headers, List<String> values) {
      this.table = table;
      this.number = number;
      offset = start;
      this.end = end;
      this.headers = Collections.unmodifiableList(headers);
      this.values = Collections.unmodifiableList(values);
    }
  }

  public final List<GridRow> rows;
  public final String text;
  public final Summary summary;
  public final List<Mark> marks;

  Reading(String text, Summary summary, List<Mark> marks) {
    this(text, summary, marks, Collections.emptyList());
  }

  Reading(String text, Summary summary, List<Mark> marks, List<GridRow> rows) {
    this.rows = Collections.unmodifiableList(rows);
    this.text = text;
    this.summary = summary;
    this.marks = Collections.unmodifiableList(marks);
  }

  public static Reading parse(String source) {
    return MarkdownReader.read(source);
  }
}
