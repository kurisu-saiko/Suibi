package ink.suibi.tests;

import static ink.suibi.tests.BookTest.*;

import ink.suibi.text.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public final class ReadingTest {
  private static InputStream data(String s) {
    return new ByteArrayInputStream(s.getBytes(StandardCharsets.UTF_8));
  }

  public static void main(String[] args) throws Exception {
    check(Words.count("你好，world 2026! 🌙\n\ufffc") == 4);
    check(Words.count("𠀀风と星") == 4);
    check(Words.count("") == 0 && Words.count("  * \n 。 …") == 0);
    String md =
        "# 开端\n\n"
            + "**山川** 与 [海](https://example.com)\n\n"
            + "## 雨\n"
            + "- 春天\n"
            + "- 夏夜\n\n"
            + "# 归来\n\n"
            + "1. blue sky\n"
            + "2. 秋";
    Reading r = Reading.parse(md);
    check(!r.summary.plain && !r.text.contains("https") && !r.text.contains("**"));
    check(r.text.contains("山川") && r.text.contains("2.  秋"));
    check(r.summary.words == 16);
    check(r.summary.headings.size() == 3);
    check(r.summary.headings.get(0).words == 11);
    check(r.summary.headings.get(1).words == 5);
    check(r.summary.headings.get(2).words == 5);
    for (Reading.Heading h : r.summary.headings) check(r.text.startsWith(h.title, h.offset));
    for (Reading.Mark m : r.marks) check(m.start < m.end && m.end <= r.text.length());
    Reading detail =
        Reading.parse(
            "清单\n"
                + "===\n\n"
                + "> 阴天 &amp; ~~阳光~~\n\n"
                + "|周一|周二|\n"
                + "|---|---|\n"
                + "|小雨|晴|\n\n"
                + "~~~\n"
                + "say hello\n"
                + "~~~\n\n"
                + "![说明](file:///secret)\n");
    check(
        detail.text.contains("阴天 & 阳光")
            && detail.text.contains("小雨")
            && !detail.text.contains("secret"));
    Set<Reading.Style> marks = new HashSet<>();
    for (Reading.Mark m : detail.marks) marks.add(m.style);
    check(
        marks.containsAll(
            Arrays.asList(
                Reading.Style.H1,
                Reading.Style.BLOCK,
                Reading.Style.HEADER,
                Reading.Style.STRIKE,
                Reading.Style.QUOTE)));
    check(Reading.parse("# A\r\n\r\n![描述](https://host)\n\ufffc").summary.words == 1);
    MarkdownFile doc = MarkdownFile.read("山林.MD", data("\ufeff" + md));
    check(doc.source.equals(md) && doc.title.equals("山林"));
    check(MarkdownFile.read("Notes.markdown", data("hello")).source.equals("hello"));
    fails(IOException.class, () -> MarkdownFile.read("a.mp4", data("1")));
    fails(IOException.class, () -> MarkdownFile.read("a.md", data("x\0y")));
    fails(
        IOException.class,
        () -> MarkdownFile.read("a.md", new ByteArrayInputStream(new byte[] {(byte) 0xff})));
    fails(
        IOException.class,
        () ->
            MarkdownFile.read("a.md", new ByteArrayInputStream(new byte[MarkdownFile.LIMIT + 1])));
    System.out.println("PASS reading: " + assertions + " assertions");
  }
}
