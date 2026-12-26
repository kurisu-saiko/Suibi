package ink.suibi.tests;

import static ink.suibi.tests.BookTest.*;
import static ink.suibi.vault.VaultDirectory.Slot.*;

import ink.suibi.domain.*;
import ink.suibi.domain.Record;
import ink.suibi.vault.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Faults are injected only into a disposable directory, never an installed app's folder. */
public final class RotationTest {
  static final String NEW_KEY = "新的本地密钥0382";

  public static final class Fileset implements VaultDirectory {
    final Path root;
    boolean interrupt, cleanupFailure, corrupt, midway;
    int moves, failMove;

    Fileset(Path root) {
      this.root = root;
    }

    Path path(Slot slot) {
      return root.resolve(slot.name);
    }

    public boolean exists(Slot slot) {
      return Files.exists(path(slot));
    }

    public FileStorage file(Slot slot, boolean create) throws IOException {
      if (create) Files.createFile(path(slot));
      if (!exists(slot)) throw new IOException("Missing");
      FileStorage storage =
          new FileStorage(path(slot)) {
            @Override
            public VaultDirectory directory() {
              return Fileset.this;
            }

            @Override
            public Storage.Access open(boolean write) throws IOException {
              if (midway && slot == STAGING && write && Files.size(file) > 130) fail = true;
              return super.open(write);
            }
          };
      storage.fail = interrupt && slot == STAGING;
      return storage;
    }

    public void move(Slot from, Slot to) throws IOException {
      if (++moves == failMove) throw new IOException("Rename failed");
      Files.move(path(from), path(to));
      if (corrupt && from == STAGING && to == CURRENT) {
        try (RandomAccessFile io = new RandomAccessFile(path(to).toFile(), "rw")) {
          io.seek(80);
          int b = io.read();
          io.seek(80);
          io.write(b ^ 1);
        }
      }
    }

    public void remove(Slot slot) throws IOException {
      if (cleanupFailure && slot == ORIGINAL) throw new IOException("Cleanup denied");
      Files.delete(path(slot));
    }

    public void dispose() throws IOException {
      for (Slot s : Slot.values()) Files.deleteIfExists(path(s));
      Files.delete(root);
    }
  }

  private static void change(EncryptedStore active, String from, String to) throws IOException {
    char[] x = from.toCharArray(), y = to.toCharArray();
    try {
      KeyChange.replace(active, x, y);
    } finally {
      check(Arrays.equals(x, new char[x.length]) && Arrays.equals(y, new char[y.length]));
    }
  }

  public static void main(String[] args) throws Exception {
    Fileset dir = new Fileset(Files.createTempDirectory("suibi-change"));
    UUID section = UUID.randomUUID(), note = UUID.randomUUID(), graph = UUID.randomUUID(), image;
    byte[] content = "密文里的测试图片".getBytes(StandardCharsets.UTF_8);
    try {
      FileStorage live = dir.file(CURRENT, true);
      EncryptedStore active = EncryptedStore.create(live, TEST.toCharArray());
      try (Book book = new Book(active)) {
        book.section(section, "分区");
        image = active.putPicture(section, content);
        book.save(section, note, "图文", "\ufffc江水", Collections.singletonList(new Figure(0, image)));
        book.trash(section, note, true);
        Table t = new Chart(Chart.Style.TABLE, Collections.emptyList()).table.set(1, 2, "002");
        book.put(
            Record.diagram(
                section, graph, "记录", Diagram.chart(Chart.backed(Chart.Style.TABLE, t)), 1, false));
        byte[] original = Files.readAllBytes(live.file);
        fails(EncryptedStore.Locked.class, () -> change(active, "错误的测试密钥", NEW_KEY));
        fails(IllegalArgumentException.class, () -> change(active, TEST, "  短   "));
        fails(IllegalArgumentException.class, () -> change(active, TEST, TEST));
        dir.interrupt = true;
        fails(IOException.class, () -> change(active, TEST, NEW_KEY));
        dir.interrupt = false;
        dir.midway = true;
        fails(IOException.class, () -> change(active, TEST, NEW_KEY));
        check(Arrays.equals(original, Files.readAllBytes(live.file)) && !dir.exists(STAGING));
        dir.midway = false;
        for (int fail : new int[] {1, 2, 0}) {
          dir.moves = 0;
          dir.failMove = fail;
          dir.corrupt = fail == 0;
          fails(IOException.class, () -> change(active, TEST, NEW_KEY));
          check(
              Arrays.equals(original, Files.readAllBytes(live.file))
                  && !dir.exists(ORIGINAL)
                  && !dir.exists(STAGING));
        }
        dir.corrupt = false;
        dir.move(CURRENT, ORIGINAL);
        dir.recover();
        check(Arrays.equals(original, Files.readAllBytes(live.file)));
        Files.write(dir.path(STAGING), new byte[] {5});
        fails(KeyChange.StaleFiles.class, () -> change(active, TEST, NEW_KEY));
        check(Files.readAllBytes(dir.path(STAGING))[0] == 5);
        dir.remove(STAGING);
        change(active, TEST, NEW_KEY);
        check(!dir.exists(ORIGINAL) && !dir.exists(STAGING));
        byte[] next = Files.readAllBytes(live.file);
        check(next.length == original.length && !Arrays.equals(next, original));
        check(!new String(next, StandardCharsets.UTF_8).contains("江水"));
        fails(EncryptedStore.Conflict.class, () -> book.section(section, "旧会话禁止写入"));
      }
      fails(EncryptedStore.Locked.class, () -> EncryptedStore.unlock(live, TEST.toCharArray()));
      EncryptedStore now = EncryptedStore.unlock(live, NEW_KEY.toCharArray());
      try (Book book = new Book(now)) {
        check(book.get(section, note).deleted);
        check(book.get(section, note).body.equals("\ufffc江水"));
        check(Arrays.equals(content, now.picture(section, image)));
        check(book.get(section, graph).diagram.chart.table.get(1, 2).equals("002"));
        book.trash(section, note, false);
        dir.cleanupFailure = true;
        fails(KeyChange.CleanupNeeded.class, () -> change(now, NEW_KEY, TEST));
      }
      try (Book book = new Book(EncryptedStore.unlock(live, TEST.toCharArray()))) {
        check(!book.get(section, note).deleted && dir.exists(ORIGINAL));
      }
      System.out.println("PASS key change: " + assertions + " assertions");
    } finally {
      dir.dispose();
    }
  }
}
