package ink.suibi.index;

import ink.suibi.domain.*;
import ink.suibi.domain.Record;
import ink.suibi.index.Entry.*;
import ink.suibi.index.Names.Label;
import ink.suibi.text.Reading;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.function.*;

/** Build descriptors on one immutable document. Only a selected row gets materialized as fields. */
final class Extractor {
  private final Record doc;
  private final String source;
  private final List<Hit> hits = new ArrayList<>();
  private final Map<UUID, IndexMark> labels = new HashMap<>();
  private final Map<UUID, Integer> occurrences = new HashMap<>();
  private IndexMark column;

  Extractor(Record doc) {
    this.doc = doc;
    source = doc.title.trim().isEmpty() ? "无标题" : doc.title.trim();
    for (IndexMark m : doc.marks)
      if (m.target == IndexMark.Target.COLUMN) column = m;
      else if (m.object != null) labels.put(m.object, m);
  }

  private Ref ref(Part part, UUID id) {
    return new Ref(doc.space, doc.id, part, id);
  }

  // Derived references are content-dependent. Only author marks and native objects have lasting
  // IDs.
  private UUID derived(Part part, String value) {
    UUID fingerprint =
        UUID.nameUUIDFromBytes(
            (doc.id + "/" + part + "/" + value).getBytes(StandardCharsets.UTF_8));
    int n = occurrences.getOrDefault(fingerprint, 0);
    occurrences.put(fingerprint, n + 1);
    return n == 0
        ? fingerprint
        : UUID.nameUUIDFromBytes((fingerprint + "/" + n).getBytes(StandardCharsets.UTF_8));
  }

  private Entry entry(Part part, UUID id, Label label, int n, int start, int end, IndexMark m) {
    return entry(part, id, label, n, start, end, m, "", "", 0);
  }

  private Entry entry(
      Part part,
      UUID id,
      Label label,
      int n,
      int start,
      int end,
      IndexMark m,
      String serial,
      String aliases,
      int table) {
    String name = label.name;
    List<String> extra = Names.aliases(aliases, m == null ? "" : m.aliases);
    if (m != null && !m.name.isEmpty() && !name.equals(m.name)) {
      if (!name.isEmpty() && !extra.contains(name)) extra.add(name);
      name = m.name;
    }
    return new Entry(
        ref(part, id),
        source,
        m == null ? label.kind : m.kind,
        name,
        serial,
        extra,
        n,
        start,
        end,
        m == null ? label.source : KindSource.MARK,
        table);
  }

  private void passage(Entry e, String text, int start, int end) {
    hits.add(
        new Hit(
            e,
            () ->
                new Extract(
                    e,
                    text.substring(start, end),
                    Collections.emptyList(),
                    Collections.emptyList())));
  }

  List<Hit> build(Function<Record, Reading> parse) {
    boolean note = doc.kind == Record.Kind.NOTE;
    Entry root =
        entry(
            Part.DOCUMENT,
            doc.id,
            new Label(note ? "章节" : "图谱", source, KindSource.STRUCTURE),
            0,
            0,
            doc.body.length(),
            null);
    passage(root, doc.body, 0, doc.body.length());
    if (note) note(parse.apply(doc));
    else if (doc.diagram.chart != null) chart(doc.diagram.chart);
    else graph(doc.diagram);
    return hits;
  }

  private void note(Reading reading) {
    for (IndexMark m : doc.marks) {
      Entry e =
          entry(
              Part.PASSAGE, m.id, new Label(m.kind, m.name, KindSource.MARK), 0, m.start, m.end, m);
      passage(e, doc.body, m.start, m.end);
    }
    List<Reading.Heading> headings = reading.summary.headings;
    String text = reading.text;
    int[] next = new int[7], ends = new int[headings.size()];
    Arrays.fill(next, text.length());
    for (int i = headings.size() - 1; i >= 0; i--) {
      Reading.Heading h = headings.get(i);
      ends[i] = next[h.level];
      for (int level = h.level; level <= 6; level++) next[level] = h.offset;
    }
    for (int i = 0; i < headings.size(); i++) {
      Reading.Heading h = headings.get(i);
      Entry e =
          entry(
              Part.SECTION,
              derived(Part.SECTION, text.substring(h.offset, ends[i]).trim()),
              Names.split(h.title, "小节"),
              i + 1,
              h.offset,
              ends[i],
              null);
      passage(e, text, e.start, e.end);
    }
    int table = 0;
    Names.Columns cols = null;
    for (Reading.GridRow row : reading.rows) {
      if (row.table != table) {
        table = row.table;
        cols = new Names.Columns(row.headers, source, -1);
      }
      StringBuilder identity = new StringBuilder();
      for (String v : row.headers) identity.append(v.length()).append(':').append(v);
      identity.append('/');
      for (String v : row.values) identity.append(v.length()).append(':').append(v);
      row(
          Part.MARKDOWN_ROW,
          derived(Part.MARKDOWN_ROW, identity.toString()),
          row.number,
          row.table,
          cols,
          row.headers,
          row.values::get,
          null,
          row.offset,
          row.end);
    }
  }

  private void chart(Chart chart) {
    Table sheet = chart.table;
    if (sheet != null) {
      List<String> headers = new ArrayList<>();
      int explicit = -1;
      for (Table.Column c : sheet.columns) {
        if (column != null && column.object.equals(c.id)) explicit = headers.size();
        headers.add(c.name);
      }
      Names.Columns cols = new Names.Columns(headers, source, explicit);
      for (int i = 0; i < sheet.rows.size(); i++) {
        final int r = i;
        Table.Row line = sheet.rows.get(i);
        if (!line.cells.isEmpty() || labels.containsKey(line.id))
          row(Part.ROW, line.id, i + 1, 0, cols, headers, c -> sheet.get(r, c), sheet, 0, 0);
      }
    } else {
      List<String> headers = Arrays.asList("名称", "数值");
      Names.Columns cols = new Names.Columns(headers, source, -1);
      for (int i = 0; i < chart.data.size(); i++) {
        Chart.Datum d = chart.data.get(i);
        row(
            Part.ROW,
            d.id,
            i + 1,
            0,
            cols,
            headers,
            c -> c == 0 ? d.label : d.number(),
            null,
            0,
            0);
      }
    }
  }

  private static String cell(IntFunction<String> get, int i) {
    return i < 0 ? "" : get.apply(i).trim();
  }

  private void row(
      Part part,
      UUID id,
      int n,
      int table,
      Names.Columns cols,
      List<String> headers,
      IntFunction<String> get,
      Table sheet,
      int start,
      int end) {
    String nativeName = cell(get, cols.name);
    if (nativeName.isEmpty())
      for (int i = 0; i < headers.size(); i++) {
        nativeName = cell(get, i);
        if (!nativeName.isEmpty()) break;
      }
    IndexMark m = labels.get(id);
    if (nativeName.isEmpty() && (m == null || m.name.isEmpty())) return;
    Label label;
    if (column != null) label = new Label(column.kind, nativeName, KindSource.INDEX_COLUMN);
    else {
      String type = Names.category(cell(get, cols.kind));
      label =
          type == null
              ? new Label(cols.category, nativeName, cols.kindSource)
              : new Label(type, nativeName, KindSource.TYPE_COLUMN);
    }
    Entry e =
        entry(
            part,
            id,
            label,
            n,
            start,
            end,
            m,
            cell(get, cols.serial),
            cell(get, cols.aliases),
            table);
    hits.add(
        new Hit(
            e,
            () -> {
              List<Field> fields = new ArrayList<>(headers.size());
              for (int c = 0; c < headers.size(); c++)
                fields.add(
                    new Field(
                        sheet == null ? null : sheet.columns.get(c).id,
                        headers.get(c),
                        get.apply(c)));
              return new Extract(e, e.name, fields, Collections.emptyList());
            }));
  }

  private static String preview(String name) {
    return name.length() <= 48
        ? name
        : name.substring(0, Character.isHighSurrogate(name.charAt(47)) ? 47 : 48) + "…";
  }

  private void graph(Diagram g) {
    Map<UUID, List<Ref>> adjacent = new HashMap<>();
    for (Diagram.Edge edge : g.edges.values()) {
      Ref r = ref(Part.EDGE, edge.id);
      adjacent.computeIfAbsent(edge.from, k -> new ArrayList<>()).add(r);
      adjacent.computeIfAbsent(edge.to, k -> new ArrayList<>()).add(r);
    }
    int n = 0;
    for (Diagram.Node node : g.nodes.values()) {
      Entry e =
          entry(Part.NODE, node.id, Names.split(node.text, "节点"), ++n, 0, 0, labels.get(node.id));
      List<Ref> links = adjacent.getOrDefault(node.id, Collections.emptyList());
      hits.add(new Hit(e, () -> new Extract(e, node.text, Collections.emptyList(), links)));
    }
    n = 0;
    for (Diagram.Edge edge : g.edges.values()) {
      String from = g.nodes.get(edge.from).text,
          to = g.nodes.get(edge.to).text,
          join = edge.directed ? " → " : " — ";
      Label label =
          edge.text.trim().isEmpty()
              ? new Label("连线", preview(from) + join + preview(to), KindSource.STRUCTURE)
              : Names.split(edge.text, "连线");
      Entry e = entry(Part.EDGE, edge.id, label, ++n, 0, 0, labels.get(edge.id));
      List<Ref> endpoints = Arrays.asList(ref(Part.NODE, edge.from), ref(Part.NODE, edge.to));
      hits.add(
          new Hit(
              e,
              () ->
                  new Extract(
                      e,
                      from + join + to + (edge.text.isEmpty() ? "" : "\n" + edge.text),
                      Collections.singletonList(
                          new Field(null, "有向", Boolean.toString(edge.directed))),
                      endpoints)));
    }
  }
}
