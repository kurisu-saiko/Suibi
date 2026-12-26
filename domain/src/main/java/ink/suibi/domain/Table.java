package ink.suibi.domain;

import java.util.*;

/**
 * Sparse immutable sheet. Each value belongs to a stable row ID and column ID, not a screen slot.
 */
public final class Table {
  public static final class Column {
    public final UUID id;
    public final String name;

    public Column(UUID id, String name) {
      if (id == null || name == null || name.trim().isEmpty())
        throw new IllegalArgumentException("Invalid column");
      this.id = id;
      this.name = name.trim();
    }
  }

  public static final class Row {
    public final UUID id;
    public final Map<UUID, String> cells;

    public Row(UUID id, Map<UUID, String> values) {
      if (id == null) throw new IllegalArgumentException("Invalid row");
      this.id = id;
      Map<UUID, String> cells = new LinkedHashMap<>();
      for (Map.Entry<UUID, String> e : values.entrySet()) {
        if (e.getKey() == null || e.getValue() == null)
          throw new IllegalArgumentException("Invalid cell");
        if (!e.getValue().isEmpty()) cells.put(e.getKey(), e.getValue());
      }
      this.cells = Collections.unmodifiableMap(cells);
    }

    Row set(UUID column, String value) {
      Map<UUID, String> copy = new LinkedHashMap<>(cells);
      if (value.isEmpty()) copy.remove(column);
      else copy.put(column, value);
      return new Row(id, copy);
    }
  }

  public final List<Column> columns;
  public final List<Row> rows;
  private final Map<UUID, Integer> positions = new HashMap<>();

  public Table(List<Column> columns, List<Row> rows) {
    if (columns.isEmpty()) throw new IllegalArgumentException("Missing columns");
    Set<UUID> fields = new HashSet<>();
    for (Column c : columns)
      if (!fields.add(c.id)) throw new IllegalArgumentException("Duplicate column");
    for (Row r : rows)
      if (positions.put(r.id, positions.size()) != null || !fields.containsAll(r.cells.keySet()))
        throw new IllegalArgumentException("Invalid row or cell reference");
    this.columns = Collections.unmodifiableList(new ArrayList<>(columns));
    this.rows = Collections.unmodifiableList(new ArrayList<>(rows));
  }

  static Table from(List<Chart.Datum> data) {
    Column category = new Column(UUID.randomUUID(), "名称"),
        value = new Column(UUID.randomUUID(), "数值");
    List<Row> rows = new ArrayList<>();
    for (Chart.Datum d : data) {
      Map<UUID, String> values = new LinkedHashMap<>();
      values.put(category.id, d.label);
      values.put(value.id, d.number());
      rows.add(new Row(d.id, values));
    }
    if (rows.isEmpty()) for (int i = 0; i < 3; i++) rows.add(blankRow());
    return new Table(Arrays.asList(category, value, new Column(UUID.randomUUID(), "备注")), rows);
  }

  private static Row blankRow() {
    return new Row(UUID.randomUUID(), Collections.emptyMap());
  }

  public String get(int row, int column) {
    return rows.get(row).cells.getOrDefault(columns.get(column).id, "");
  }

  public Table set(int row, int column, String text) {
    List<Row> copy = new ArrayList<>(rows);
    copy.set(row, copy.get(row).set(columns.get(column).id, text));
    return new Table(columns, copy);
  }

  public Table addRow() {
    List<Row> copy = new ArrayList<>(rows);
    copy.add(blankRow());
    return new Table(columns, copy);
  }

  public Table removeRow(int row) {
    List<Row> copy = new ArrayList<>(rows);
    copy.remove(row);
    return new Table(columns, copy);
  }

  public Table moveRow(int from, int to) {
    List<Row> copy = new ArrayList<>(rows);
    copy.add(to, copy.remove(from));
    return new Table(columns, copy);
  }

  public Table addColumn(String name) {
    List<Column> copy = new ArrayList<>(columns);
    copy.add(new Column(UUID.randomUUID(), name));
    return new Table(copy, rows);
  }

  public Table rename(int i, String name) {
    List<Column> copy = new ArrayList<>(columns);
    copy.set(i, new Column(copy.get(i).id, name));
    return new Table(copy, rows);
  }

  public Table removeColumn(int i) {
    List<Column> copy = new ArrayList<>(columns);
    UUID field = copy.remove(i).id;
    List<Row> clean = new ArrayList<>(rows.size());
    for (Row r : rows) clean.add(r.cells.containsKey(field) ? r.set(field, "") : r);
    return new Table(copy, clean);
  }

  /** Chart styles project the first two columns. Empty rows and extra cells stay in the sheet. */
  List<Chart.Datum> series() {
    if (columns.size() < 2) throw new IllegalArgumentException("请先添加第二列，用于填写数值");
    List<Chart.Datum> result = new ArrayList<>();
    for (int i = 0; i < rows.size(); i++) {
      String label = get(i, 0), value = get(i, 1);
      if (label.trim().isEmpty() && value.trim().isEmpty()) continue;
      try {
        result.add(new Chart.Datum(rows.get(i).id, label, value));
      } catch (IllegalArgumentException error) {
        throw new IllegalArgumentException("请检查第 " + (i + 1) + " 行，前两列需要名称和数值");
      }
    }
    return result;
  }

  int index(UUID id) {
    return positions.getOrDefault(id, -1);
  }

  Table put(Chart.Datum datum, Chart.Datum previous) {
    List<Row> copy = new ArrayList<>(rows);
    int i = index(datum.id);
    Row base = i < 0 ? new Row(datum.id, Collections.emptyMap()) : rows.get(i);
    // Preserve the original spelling of untouched cells, including spaces and leading zeros.
    Row updated = base;
    if (previous == null || !datum.label.equals(previous.label))
      updated = updated.set(columns.get(0).id, datum.label);
    if (previous == null || !datum.value.equals(previous.value))
      updated = updated.set(columns.get(1).id, datum.number());
    if (i < 0) copy.add(updated);
    else copy.set(i, updated);
    return new Table(columns, copy);
  }
}
