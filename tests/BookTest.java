package ink.suibi.tests;

import ink.suibi.domain.Book;
import ink.suibi.domain.Figure;
import ink.suibi.domain.Record;
import ink.suibi.domain.Store;
import ink.suibi.vault.EncryptedStore;
import ink.suibi.vault.Storage;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

public class BookTest {
  static final String TEST = "临时测试口令-八月的风!Fe3";
  static final String BODY = "第一行 试写\n第二行 📓\n\n  留白\n花開\u0000";
  static final UUID a = UUID.randomUUID(), b = UUID.randomUUID(), note = UUID.randomUUID();
  static int assertions = 0;

  static void check(boolean ok) {
    if (!ok) throw new AssertionError();
    assertions++;
  }

  interface Attempt {
    void run() throws Exception;
  }

  static void fails(Class<?> kind, Attempt attempt) throws Exception {
    try {
      attempt.run();
      throw new AssertionError("Expected " + kind);
    } catch (Exception e) {
      if (!kind.isInstance(e)) throw e;
      assertions++;
    }
  }

  static class FileStorage implements Storage {
    final Path file;
    boolean fail, deny;

    FileStorage(Path f) {
      file = f;
    }

    @Override
    public Access open(boolean write) throws IOException {
      if (deny) throw new IOException("No permission");
      return new Access() {
        final RandomAccessFile data = new RandomAccessFile(file.toFile(), write ? "rw" : "r");

        public long size() throws IOException {
          return data.length();
        }

        public void read(long start, byte[] b) throws IOException {
          data.seek(start);
          data.readFully(b);
        }

        public void write(long start, byte[] b) throws IOException {
          data.seek(start);
          if (fail) {
            data.write(b, 0, 11);
            throw new IOException("Interrupted");
          }
          data.write(b);
        }

        public void sync() throws IOException {
          data.getFD().sync();
        }

        public void close() throws IOException {
          data.close();
        }
      };
    }
  }

  static class InMemory implements Store {
    public void append(Record r) {}

    public void replay(Receiver receiver) {}

    public boolean readOnly() {
      return false;
    }

    public void close() {}
  }

  static void scenario(Book book) throws Exception {
    book.section(a, "生活界");
    book.section(b, "灵感界");
    book.save(a, note, "周五", BODY);
    UUID other = UUID.randomUUID();
    book.save(b, other, "周五", "另一分区");
    check(book.list(a, false).size() == 1 && book.list(b, false).size() == 1);
    fails(SecurityException.class, () -> book.get(b, note));
    fails(SecurityException.class, () -> book.save(b, note, "覆盖", "不该写"));
    fails(SecurityException.class, () -> book.trash(b, note, true));
    book.trash(a, note, true);
    check(
        book.list(a, false).isEmpty()
            && book.list(b, true).isEmpty()
            && book.list(a, true).size() == 1);
    check(book.get(b, other).body.equals("另一分区"));
    book.trash(a, note, false);
    book.section(a, "生活新名");
    check(book.name(a).equals("生活新名") && book.get(a, note).body.equals(BODY));
  }

  static Book reopen(Storage file) throws Exception {
    return new Book(EncryptedStore.unlock(file, TEST.toCharArray()));
  }

  static void media() throws Exception {
    Path file=Files.createTempFile("suibi-media", ".enc");
    FileStorage storage=new FileStorage(file);
    byte[] photo=new byte[172003];
    new Random(43).nextBytes(photo);
    byte[] label="Secret photo marker 54321".getBytes(StandardCharsets.UTF_8);
    System.arraycopy(label,0,photo,0,label.length);
    String body="雨 🌕\n"+Figure.OBJECT+"\n两张\n"+Figure.OBJECT;
    UUID paper,cover,id,second;
    List<Figure> figures;
    try {
      EncryptedStore journal=EncryptedStore.create(storage,TEST.toCharArray());
      try(Book book=new Book(journal)){
        book.section(a,"图文");book.section(b,"其他");
        check(book.wallpaper().art==null);
        cover=journal.putPicture(a,photo);
        paper=journal.putPicture(Record.GLOBAL,photo);
        id=journal.putPicture(a,photo);
        second=journal.putPicture(a,photo);
        check(!journal.belongs(b,id)&&journal.belongs(a,id));
        fails(IOException.class,()->journal.picture(b,id));
        fails(IOException.class,()->book.section(b,"其他",cover));
        fails(IOException.class,()->book.wallpaper(cover,40));
        fails(IllegalArgumentException.class,()->book.wallpaper(paper,99));
        fails(IOException.class,()->journal.putPicture(b,new byte[0]));
        book.section(a,"图文",cover);
        book.section(a,"图文新名");
        check(cover.equals(book.art(a)));
        book.wallpaper(paper,37);
        figures=Arrays.asList(new Figure(body.indexOf(Figure.OBJECT),id),new Figure(body.length()-1,second));
        long start=Files.size(file);
        fails(IOException.class,()->book.save(b,note,"",body,figures));
        fails(IOException.class,()->book.save(a,note,"",body,Collections.singletonList(new Figure(0,id))));
        fails(IOException.class,()->book.save(a,note,"",body,Arrays.asList(figures.get(1),figures.get(0))));
        fails(IOException.class,()->book.save(a,note,"",body,Arrays.asList(figures.get(0),figures.get(0))));
        check(Files.size(file)==start);
        book.save(a,note,"图文试写",body,figures);
        long once=Files.size(file);
        book.save(a,note,"图文试写",body,figures);
        check(once==Files.size(file));
        book.save(a,note,"只改标题",body,figures);
        book.trash(a,note,true);
        check(Files.size(file)-start<2048);
        check(!book.get(a,note).excerpt().contains(String.valueOf(Figure.OBJECT)));
        check(journal.recoverDraft(journal.protectDraft(book.get(a,note))).figures.equals(figures));
      }
      check(!journal.belongs(a,id));
      check(!new String(Files.readAllBytes(file),StandardCharsets.ISO_8859_1).contains("Secret photo marker"));
      EncryptedStore reopened=EncryptedStore.unlock(storage,TEST.toCharArray());
      try(Book book=new Book(reopened)){
        check(book.art(a).equals(cover)&&book.art(b)==null&&book.wallpaper().art.equals(paper));
        check(book.wallpaper().strength==37);
        check(Arrays.equals(photo,reopened.picture(a,cover))&&Arrays.equals(photo,reopened.picture(Record.GLOBAL,paper)));
        check(Arrays.equals(photo,reopened.picture(a,id))&&Arrays.equals(photo,reopened.picture(a,second)));
        check(book.list(b,true).isEmpty()&&book.list(a,true).get(0).figures.equals(figures));
        book.trash(a,note,false);
        check(book.get(a,note).body.equals(body)&&book.get(a,note).figures.equals(figures));
        book.wallpaper(null,25);
        book.section(a,"图文新名",null);
        book.save(a,note,"纯文字","已移除图片",Collections.emptyList());
        storage.fail=true;
        fails(IOException.class,()->reopened.putPicture(a,photo));
        storage.fail=false;
      }
      try(Book book=reopen(storage)){
        check(book.readOnly()&&book.wallpaper().art==null&&book.art(a)==null);
        check(book.get(a,note).figures.isEmpty()&&book.get(a,note).body.equals("已移除图片"));
      }
    }finally{Files.deleteIfExists(file);}
  }

  public static void main(String[] args) throws Exception {
    media();
    try (Book book = new Book(new InMemory())) {
      scenario(book);
    }
    Path f = Files.createTempFile("suibi-test", ".enc");
    FileStorage file = new FileStorage(f);
    try {
      char[] pass = TEST.toCharArray();
      try (Book book = new Book(EncryptedStore.create(file, pass))) {
        check(Arrays.equals(pass, new char[pass.length]));
        scenario(book);
        file.deny = true;
        fails(IOException.class, () -> book.save(a, note, "权限撤销", "不应写入"));
        check(book.get(a, note).body.equals(BODY));
        file.deny = false;
      }
      byte[] before = Files.readAllBytes(f);
      String raw = new String(before, StandardCharsets.UTF_8);
      for (String s : Arrays.asList(TEST, "生活界", "生活新名", "周五", "试写", "另一分区"))
        check(!raw.contains(s));
      for (int i = 0; i < 3; i++)
        fails(
            EncryptedStore.Locked.class,
            () -> EncryptedStore.unlock(file, "incorrect".toCharArray()));
      fails(EncryptedStore.Conflict.class, () -> EncryptedStore.create(file, TEST.toCharArray()));
      check(Arrays.equals(before, Files.readAllBytes(f)));
      String longBody = String.join("", Collections.nCopies(9500, "汉字📝\n"));
      try (Book book = reopen(file);
          Book other = reopen(file)) {
        check(book.sections().size() == 2 && book.get(a, note).body.equals(BODY));
        book.save(a, note, "长文", longBody);
        fails(EncryptedStore.Conflict.class, () -> other.save(a, note, "冲突", ""));
      }
      try (Book book = reopen(file)) {
        check(book.get(a, note).body.equals(longBody));
        file.fail = true;
        fails(IOException.class, () -> book.save(a, note, "短文", "未完成"));
        check(book.get(a, note).body.equals(longBody));
      }
      file.fail = false;
      try (Book book = reopen(file)) {
        check(book.readOnly() && book.get(a, note).body.equals(longBody));
        fails(IOException.class, () -> book.section(a, "拒绝改名"));
      }
      byte[] damaged = before.clone();
      damaged[damaged.length - 1] ^= 1;
      Files.write(f, damaged);
      try (Book book = reopen(file)) {
        check(book.readOnly());
      }
      check(Arrays.equals(Files.readAllBytes(f), damaged));
      Files.write(f, new byte[6]);
      fails(EncryptedStore.Unsupported.class, () -> reopen(file));
      check(Files.size(f) == 6);
      System.out.println(
          "PASS : " + assertions + " assertions (memory + file + interruption + lock + integrity + media)");
    } finally {
      Files.deleteIfExists(f);
    }
  }
}
