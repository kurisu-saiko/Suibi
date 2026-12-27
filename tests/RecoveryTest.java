package ink.suibi.tests;

import static ink.suibi.tests.BookTest.*;
import static ink.suibi.vault.VaultDirectory.Slot.*;

import ink.suibi.domain.Book;
import ink.suibi.vault.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Disposable encrypted journals. All malformed test payloads go through the normal writer. */
public final class RecoveryTest {
  private static final UUID fileId = UUID.randomUUID(), groupId = UUID.randomUUID();
  private static final int BLOCK = 1024 * 1024;

  private interface Write {
    void accept(DataOutputStream out) throws IOException;
  }

  private static void uuid(DataOutputStream out, UUID value) throws IOException {
    out.writeLong(value.getMostSignificantBits());
    out.writeLong(value.getLeastSignificantBits());
  }

  private static byte[] encode(Write write) throws IOException {
    ByteArrayOutputStream bytes = new ByteArrayOutputStream();
    try (DataOutputStream out = new DataOutputStream(bytes)) {
      write.accept(out);
    }
    return bytes.toByteArray();
  }

  private static void frame(EncryptedStore store, int kind, int version, Write write)
      throws Exception {
    byte[] payload =
        encode(
            out -> {
              out.writeByte(kind);
              out.writeShort(version);
              if (kind != 22) uuid(out, a);
              write.accept(out);
            });
    // The compatibility reader deliberately has no public API for appending obsolete formats.
    java.lang.reflect.Method writer =
        EncryptedStore.class.getDeclaredMethod("appendBytes", byte[].class);
    writer.setAccessible(true);
    writer.invoke(store, (Object) payload);
  }

  private static void text(DataOutputStream out, String value) throws IOException {
    byte[] bytes = value.getBytes(java.nio.charset.StandardCharsets.UTF_8);
    out.writeInt(bytes.length);
    out.write(bytes);
  }

  private static void snapshot(DataOutputStream out, UUID scope, UUID id, String body)
      throws IOException {
    byte[] bytes =
        encode(
            data -> {
              data.writeByte(2);
              uuid(data, scope);
              uuid(data, id);
              data.writeLong(3);
              data.writeBoolean(false);
              text(data, "笔记");
              text(data, body);
            });
    out.writeInt(bytes.length);
    out.write(bytes);
  }

  private static void legacy(EncryptedStore store) throws Exception {
    frame(
        store,
        20,
        1,
        out -> {
          out.writeLong(1);
          out.writeInt(1);
          uuid(out, fileId);
          out.writeUTF("笔记.md");
          out.writeUTF("MD");
          out.writeInt(3);
          out.write(new byte[] {1, 2, 3});
        });
    frame(
        store,
        21,
        1,
        out -> {
          uuid(out, fileId);
          out.writeInt(1);
          out.writeInt(755);
        });
    frame(
        store,
        23,
        1,
        out -> {
          uuid(out, groupId);
          out.writeInt(0);
          out.write(new byte[BLOCK]);
        });
    frame(
        store,
        23,
        1,
        out -> {
          uuid(out, groupId);
          out.writeInt(BLOCK);
          out.writeByte(31);
        });
    frame(
        store,
        20,
        2,
        out -> {
          uuid(out, groupId);
          out.writeLong(2);
          out.writeInt(1);
          uuid(out, UUID.randomUUID());
          out.writeUTF("相册.pdf");
          out.writeUTF("PDF");
          out.writeInt(BLOCK + 1);
        });
    frame(
        store,
        22,
        1,
        out -> {
          out.writeInt(2);
          snapshot(out, a, note, "修改后");
          snapshot(out, a, fileId, "第二篇");
        });
  }

  private static void roundTrip() throws Exception {
    RotationTest.Fileset dir = new RotationTest.Fileset(Files.createTempDirectory("old-docs"));
    try {
      FileStorage f = dir.file(CURRENT, true);
      try (EncryptedStore s = EncryptedStore.create(f, TEST.toCharArray());
          Book book = new Book(s)) {
        book.section(a, "走访");
        book.save(a, note, "旧", "原文");
        legacy(s);
        book.save(a, groupId, "后续", "后来记录");
      }
      byte[] bytes = Files.readAllBytes(f.file);
      try (EncryptedStore s = EncryptedStore.unlock(f, TEST.toCharArray());
          Book book = new Book(s)) {
        check(
            !book.readOnly()
                && s.problem() == EncryptedStore.Problem.NONE
                && s.verifiedRecords() == 9);
        check(book.list(a, false).size() == 3 && book.get(a, note).body.equals("修改后"));
        check(book.get(a, fileId).body.equals("第二篇") && book.get(a, groupId).body.equals("后来记录"));
        check(Arrays.equals(bytes, Files.readAllBytes(f.file)));
        book.save(a, note, "新", "可继续");
        KeyChange.replace(s, TEST.toCharArray(), RotationTest.NEW_KEY.toCharArray());
      }
      try (EncryptedStore s = EncryptedStore.unlock(f, RotationTest.NEW_KEY.toCharArray());
          Book book = new Book(s)) {
        check(
            !book.readOnly() && s.verifiedRecords() == 10 && book.get(a, note).body.equals("可继续"));
      }
    } finally {
      dir.dispose();
    }
  }

  private static void error(int mode, EncryptedStore.Problem expected) throws Exception {
    RotationTest.Fileset src = new RotationTest.Fileset(Files.createTempDirectory("old-readonly"));
    RotationTest.Fileset dst = new RotationTest.Fileset(Files.createTempDirectory("new-copy"));
    try {
      FileStorage f = src.file(CURRENT, true);
      try (EncryptedStore s = EncryptedStore.create(f, TEST.toCharArray());
          Book book = new Book(s)) {
        book.section(a, "甲");
        book.section(b, "乙");
        book.save(a, note, "笔记", "完整记录");
        if (mode == 0)
          frame(
              s,
              22,
              1,
              out -> {
                out.writeInt(2);
                snapshot(out, a, note, "不能半写");
                snapshot(out, b, fileId, "越区");
              });
        if (mode == 1) frame(s, 20, 87, out -> {});
        if (mode == 2)
          frame(
              s,
              21,
              1,
              out -> {
                uuid(out, fileId);
                out.writeInt(0);
                out.writeInt(0);
              });
        if (mode == 3)
          frame(
              s,
              23,
              1,
              out -> {
                uuid(out, groupId);
                out.writeInt(3);
                out.writeByte(42);
              });
        if (mode == 4) frame(s, 127, 1, out -> {});
        if (mode <= 5) book.save(a, fileId, "后续", "不应出现");
      }
      if (mode == 5) {
        byte[] bytes = Files.readAllBytes(f.file);
        bytes[bytes.length - 1] ^= 1;
        Files.write(f.file, bytes);
      }
      if (mode == 6) Files.write(f.file, new byte[] {0, 0, 0}, StandardOpenOption.APPEND);
      if (mode == 7) Files.write(f.file, new byte[] {0, 0, 0, 1}, StandardOpenOption.APPEND);
      byte[] original = Files.readAllBytes(f.file);
      try (EncryptedStore s = EncryptedStore.unlock(f, TEST.toCharArray());
          Book book = new Book(s)) {
        check(book.readOnly() && s.problem() == expected && s.verifiedRecords() == 3);
        check(
            book.get(a, note).body.equals("完整记录")
                && book.list(a, false).size() == 1
                && book.list(b, false).isEmpty());
        fails(IOException.class, () -> book.save(a, note, "原文", "不应修改"));
        if (mode == 0 || mode == 5 || mode == 6) {
          fails(VerifiedCopy.Occupied.class, () -> VerifiedCopy.create(s, src, TEST.toCharArray()));
          char[] incorrect = "incorrect".toCharArray();
          fails(EncryptedStore.Locked.class, () -> VerifiedCopy.create(s, dst, incorrect));
          check(Arrays.equals(incorrect, new char[incorrect.length]) && !dst.exists(RECOVERING));
          char[] correct = TEST.toCharArray();
          VerifiedCopy.create(s, dst, correct);
          check(
              Arrays.equals(correct, new char[correct.length])
                  && dst.exists(CURRENT)
                  && !dst.exists(RECOVERING));
          try (Book fresh =
              new Book(EncryptedStore.unlock(dst.file(CURRENT, false), TEST.toCharArray()))) {
            check(
                !fresh.readOnly()
                    && fresh.list(a, false).size() == 1
                    && fresh.get(a, note).body.equals("完整记录"));
            fresh.save(a, note, "新", "继续写");
          }
          fails(VerifiedCopy.Occupied.class, () -> VerifiedCopy.create(s, dst, TEST.toCharArray()));
        }
        check(Arrays.equals(original, Files.readAllBytes(f.file)));
      }
    } finally {
      src.dispose();
      dst.dispose();
    }
  }

  public static void main(String[] args) throws Exception {
    roundTrip();
    error(0, EncryptedStore.Problem.INVALID);
    error(1, EncryptedStore.Problem.UNSUPPORTED);
    error(2, EncryptedStore.Problem.INVALID);
    error(3, EncryptedStore.Problem.INVALID);
    error(4, EncryptedStore.Problem.UNSUPPORTED);
    error(5, EncryptedStore.Problem.AUTHENTICATION);
    error(6, EncryptedStore.Problem.INCOMPLETE);
    error(7, EncryptedStore.Problem.LENGTH);
    System.out.println("Compatibility and recovery OK (" + assertions + " assertions)");
  }
}
