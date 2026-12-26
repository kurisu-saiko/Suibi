package ink.suibi.domain;

import java.math.BigDecimal;
import java.util.*;

/** Ordered categories. The value is a number, independent of any presentation or rounding. */
public final class Chart {
  public enum Style {
    BAR(1),
    LINE(2),
    PIE(3),
    TABLE(4);
    public final int code;

    Style(int code) {
      this.code = code;
    }
  }

  public static final class Datum {
    public final UUID id;
    public final String label;
    public final BigDecimal value;

    public Datum(UUID id, String label, String number) {
      if (id == null
          || label == null
          || label.trim().isEmpty()
          || number == null
          || number.length() > 64) throw new IllegalArgumentException("Invalid data point");
      this.id = id;
      this.label = label.trim();
      value = new BigDecimal(number.trim());
      if (value.precision() - Math.min(0, value.scale()) > 30
          || value.scale() > 24
          || value.scale() < -24) throw new IllegalArgumentException("Number out of range");
    }

    public String number() {
      return value.toPlainString();
    }
  }

  public final Style style;
  public final Table table;
  public final List<Datum> data;

  public Chart(Style style, Collection<Datum> data) {
    this(style, style == Style.TABLE ? Table.from(new ArrayList<>(data)) : null, data);
  }

  public static Chart backed(Style style, Table sheet) {
    return new Chart(style, sheet, style == Style.TABLE ? Collections.emptyList() : sheet.series());
  }

  private Chart(Style style, Table table, Collection<Datum> data) {
    this.table = table;
    this.style = Objects.requireNonNull(style);
    Set<UUID> ids = new HashSet<>();
    for (Datum d : data) {
      if (!ids.add(d.id)) throw new IllegalArgumentException("Duplicate point");
      if (style == Style.PIE && d.value.signum() < 0)
        throw new IllegalArgumentException("当前数据含负数，无法切换为饼图");
    }
    this.data =
        style == Style.TABLE
            ? Collections.emptyList()
            : Collections.unmodifiableList(new ArrayList<>(data));
  }

  public int indexOf(UUID id) {
    if (id != null) for (int i = 0; i < data.size(); i++) if (data.get(i).id.equals(id)) return i;
    return -1;
  }

  public Chart with(Style next) {
    if (table != null) return backed(next, table);
    return new Chart(next, data);
  }

  public Chart put(Datum datum) {
    if (table != null) {
      int i = indexOf(datum.id);
      return backed(style, table.put(datum, i < 0 ? null : data.get(i)));
    }
    List<Datum> next = new ArrayList<>(data);
    int i = indexOf(datum.id);
    if (i < 0) next.add(datum);
    else next.set(i, datum);
    return new Chart(style, next);
  }

  public Chart remove(UUID id) {
    if (table != null)
      return table.index(id) < 0 ? this : backed(style, table.removeRow(table.index(id)));
    List<Datum> next = new ArrayList<>(data);
    next.removeIf(d -> d.id.equals(id));
    return new Chart(style, next);
  }

  public Chart move(UUID id, int position) {
    int old = indexOf(id);
    if (old < 0 || position < 0 || position >= data.size())
      throw new IllegalArgumentException("Invalid position");
    if (table != null)
      return backed(style, table.moveRow(table.index(id), table.index(data.get(position).id)));
    List<Datum> next = new ArrayList<>(data);
    next.add(position, next.remove(old));
    return new Chart(style, next);
  }
}
