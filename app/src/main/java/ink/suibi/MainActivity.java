package ink.suibi;

import android.app.*;
import android.content.*;
import android.graphics.Insets;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import ink.suibi.domain.Book;
import ink.suibi.domain.Record;
import ink.suibi.storage.FolderStorage;
import ink.suibi.ui.*;
import ink.suibi.ui.diagram.*;
import ink.suibi.vault.EncryptedStore;
import ink.suibi.vault.Storage;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

/** Navigation and lifecycle only. A single worker owns key derivation and all disk writes. */
public class MainActivity extends Activity
    implements Gate.Actions,
        Shelf.Actions,
        Editor.Actions,
        Appearance.Actions,
        DiagramEditor.Actions,
        DiagramLibrary.Actions {
  private static final int NEW = 41, EXISTING = 42;
  private static final String DIRECTORY = "directory";
  private static final ExecutorService WORK = Executors.newSingleThreadExecutor();
  // Only sealed bytes may remain here after automatic locking, never raw text or keys.
  private static final Map<String, byte[]> INTERRUPTED = new ConcurrentHashMap<>();

  private static final class Session {
    final EncryptedStore store;
    final Book book;
    final String path;

    Session(EncryptedStore store, String path) throws IOException {
      this.store = store;
      this.book = new Book(store);
      this.path = path;
    }
  }

  private final Handler ui = new Handler(Looper.getMainLooper());
  private FrameLayout host, shell, backdrop, progress;
  private Photos photos;
  private Ui kit;
  private Uri folder;
  private boolean creating, busy;
  private Session session;
  private Shelf shelf;
  private EditingPage editor;
  private DiagramLibrary gallery;
  private final Map<UUID, Integer> graphPositions = new HashMap<>();
  private Gate gate;
  private Runnable back;
  private AlertDialog dialog;
  private int epoch;
  private final BroadcastReceiver screen =
      new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
          if (Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) lock();
        }
      };

  @Override
  protected void onCreate(Bundle state) {
    super.onCreate(null);
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    kit = new Ui(this);
    shell = new FrameLayout(this);
    backdrop = new FrameLayout(this);
    backdrop.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
    shell.addView(backdrop, new FrameLayout.LayoutParams(Ui.ALL, Ui.ALL));
    shell.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
    host = new FrameLayout(this);
    shell.addView(host, new FrameLayout.LayoutParams(Ui.ALL, Ui.ALL, Gravity.CENTER_HORIZONTAL));
    progress = new FrameLayout(this);
    progress.setBackgroundColor(0x50000000);
    progress.setClickable(true);
    progress.setVisibility(View.GONE);
    ProgressBar spinner = new ProgressBar(this);
    spinner.setContentDescription("正在处理图片");
    progress.addView(spinner, new FrameLayout.LayoutParams(kit.d(44), kit.d(44), Gravity.CENTER));
    shell.addView(progress, new FrameLayout.LayoutParams(Ui.ALL, Ui.ALL));
    if (Build.VERSION.SDK_INT >= 30) modernInsets(shell);
    if (Build.VERSION.SDK_INT >= 29) shell.setForceDarkAllowed(false);
    setContentView(shell);
    applyPalette();
    shell.addOnLayoutChangeListener(
        (v, l, t, r, b, ol, ot, or, ob) -> {
          int target = Math.min(r - l - v.getPaddingLeft() - v.getPaddingRight(), kit.d(600));
          if (target > 0 && host.getLayoutParams().width != target) {
            ViewGroup.LayoutParams params = host.getLayoutParams();
            params.width = target;
            host.setLayoutParams(params);
          }
        });
    if (Build.VERSION.SDK_INT >= 33)
      registerReceiver(screen, new IntentFilter(Intent.ACTION_SCREEN_OFF), RECEIVER_NOT_EXPORTED);
    else registerReceiver(screen, new IntentFilter(Intent.ACTION_SCREEN_OFF));
    lockedStart();
  }

  private void modernInsets(View root) {
    getWindow().setDecorFitsSystemWindows(false);
    root.setOnApplyWindowInsetsListener(
        (v, w) -> {
          Insets in =
              w.getInsets(
                  WindowInsets.Type.systemBars()
                      | WindowInsets.Type.ime()
                      | WindowInsets.Type.displayCutout());
          v.setPadding(in.left, in.top, in.right, in.bottom);
          return w;
        });
  }

  private void applyPalette() {
    kit = new Ui(this);
    shell.setBackgroundColor(kit.PAPER);
    getWindow().setStatusBarColor(kit.PAPER);
    getWindow().setNavigationBarColor(kit.PAPER);
    if (Build.VERSION.SDK_INT >= 30) {
      WindowInsetsController c = getWindow().getInsetsController();
      int both =
          WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
              | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
      if (c != null) c.setSystemBarsAppearance(kit.palette.dark ? 0 : both, both);
    } else {
      int both = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
      getWindow().getDecorView().setSystemUiVisibility(kit.palette.dark ? 0 : both);
    }
    if (session != null) {
      shelf = new Shelf(this, session.book, photos, this);
      refreshBackground();
    }
  }

  private void refreshBackground() {
    backdrop.removeAllViews();
    if (session == null) return;
    Record paper = session.book.wallpaper();
    if (paper.art != null) {
      backdrop.addView(
          photos.tile(Record.GLOBAL, paper.art, 1920, 0, true),
          new FrameLayout.LayoutParams(Ui.ALL, Ui.ALL));
      preview(paper.strength);
    } else {
      backdrop.addView(
          new Landscape(this, 1, false),
          new FrameLayout.LayoutParams(Ui.ALL, kit.d(255), Gravity.BOTTOM));
      backdrop.setAlpha(kit.palette.dark ? .42f : .23f);
    }
  }

  @Override
  public void preview(int amount) {
    backdrop.setAlpha(amount / 100f);
  }

  @Override
  public void palette(Palette choice) {
    choice.select(this);
    applyPalette();
    appearance();
  }

  @Override
  public void appearance() {
    appearance(false);
  }

  private void appearance(boolean revealWallpaper) {
    show(
        new Appearance(this, photos, this)
            .page(session.book.wallpaper(), session.book.readOnly(), revealWallpaper),
        this::sections);
  }

  @Override
  public void wallpaper(Photos.Prepared image, boolean reset, int strength) {
    Session current = session;
    boolean replace = image != null || reset;
    if (replace) progress.setVisibility(View.VISIBLE);
    Runnable reload =
        () -> {
          progress.setVisibility(View.GONE);
          refreshBackground();
          appearance(true);
        };
    runWrite(
        book -> {
          UUID id =
              reset
                  ? null
                  : image == null ? book.wallpaper().art : image.save(current.store, Record.GLOBAL);
          book.wallpaper(id, strength);
        },
        () -> {
          if (replace) reload.run();
        },
        reload,
        true);
  }

  @Override
  public void drawer() {
    View page = host.getChildAt(0);
    if (page instanceof SectionDrawer) ((SectionDrawer) page).open();
  }

  @Override
  public void dismissDrawer() {
    View page = host.getChildAt(0);
    if (page instanceof SectionDrawer) ((SectionDrawer) page).close();
  }

  private void show(View view, Runnable goBack) {
    kit.hideIme();
    if (editor != null && editor.view() != view) {
      editor.detach();
      editor = null;
    }
    back = goBack;
    host.removeAllViews();
    host.addView(view, new FrameLayout.LayoutParams(Ui.ALL, Ui.ALL));
  }

  private SharedPreferences preferences() {
    return getSharedPreferences("local", MODE_PRIVATE);
  }

  private void lockedStart() {
    String last = preferences().getString(DIRECTORY, null);
    if (last != null && FolderStorage.local(Uri.parse(last))) pass(Uri.parse(last), false);
    else home();
  }

  @Override
  public void home() {
    if (busy) return;
    if (gate != null) gate.wipe();
    folder = null;
    creating = false;
    gate = new Gate(this, this);
    show(gate.welcome(), this::finish);
  }

  private void pass(Uri tree, boolean create) {
    folder = tree;
    creating = create;
    gate = new Gate(this, this);
    show(gate.pass(FolderStorage.label(tree), create), create ? this::home : this::finish);
    if (INTERRUPTED.containsKey(tree.toString())) gate.failure("有改动未写入，请解锁后重试保存。");
  }

  @Override
  public void pick(boolean create) {
    try {
      startActivityForResult(FolderStorage.picker(), create ? NEW : EXISTING);
    } catch (ActivityNotFoundException e) {
      kit.toast("系统文件选择器不可用");
    }
  }

  @Override
  protected void onActivityResult(int code, int result, Intent data) {
    super.onActivityResult(code, result, data);
    if (code == Photos.REQUEST) {
      if (session != null && lockedDevice()) {
        lock();
        return;
      }
      if (photos != null)
        photos.result(result == RESULT_OK && data != null ? data.getData() : null);
      return;
    }
    if ((code != NEW && code != EXISTING) || result != RESULT_OK || data == null) return;
    Uri selected = data.getData();
    if (!FolderStorage.local(selected)) {
      kit.toast("请选择手机内部存储中的本机文件夹");
      return;
    }
    int access = Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
    try {
      getContentResolver().takePersistableUriPermission(selected, access);
    } catch (SecurityException e) {
      kit.toast("请为此文件夹授予读写权限");
      return;
    }
    pass(selected, code == NEW);
  }

  protected Storage locate(Uri location, boolean create) throws IOException {
    return FolderStorage.choose(getContentResolver(), location, create);
  }

  @Override
  public void unlock(char[] key) {
    if (busy || folder == null) {
      Arrays.fill(key, '\0');
      return;
    }
    final int token = epoch;
    final Uri selected = folder;
    final boolean fresh = creating;
    busy = true;
    WORK.execute(
        () -> {
          try {
            Storage storage = locate(selected, fresh);
            EncryptedStore store =
                fresh ? EncryptedStore.create(storage, key) : EncryptedStore.unlock(storage, key);
            Session active = new Session(store, selected.toString());
            preferences().edit().putString(DIRECTORY, active.path).apply();
            Record draft = null;
            byte[] held = INTERRUPTED.get(active.path);
            if (held != null) {
              try {
                draft = store.recoverDraft(held);
              } catch (IOException ignored) {
                /* A different file at the same location. */
              }
            }
            Record recovered = draft;
            ui.post(
                () -> {
                  if (epoch != token || isFinishing() || isDestroyed() || lockedDevice()) {
                    WORK.execute(active.book::close);
                    if (epoch == token && !isDestroyed() && session == null) {
                      busy = false;
                      lockedStart();
                    }
                    return;
                  }
                  busy = false;
                  session = active;
                  gate = null;
                  photos = new Photos(this, WORK, active.store, progress);
                  applyPalette();
                  if (recovered != null
                      && active.book.sections().stream()
                          .anyMatch(s -> s.id.equals(recovered.space)))
                    writePage(recovered.space, recovered, true);
                  else sections();
                });
          } catch (Exception e) {
            ui.post(
                () -> {
                  if (epoch != token || isDestroyed()) return;
                  busy = false;
                  if (e instanceof FolderStorage.AlreadyExists) {
                    pass(selected, false);
                    gate.failure("已有随笔库，原文件已保留。请输入原密钥。");
                  } else gate.failure(message(e));
                });
          } finally {
            Arrays.fill(key, '\0');
          }
        });
  }

  private static String message(Exception e) {
    if (e instanceof EncryptedStore.Locked) return "密钥不正确或文件头损坏，请重试。";
    if (e instanceof EncryptedStore.Unsupported) return "文件不完整或版本不支持，原文件已保留。";
    if (e instanceof FolderStorage.Missing) return "未找到 vault.enc，请重新选择原文件夹。";
    if (e instanceof EncryptedStore.Conflict) return "文件已发生变化，请重新打开原随笔库。";
    if (e instanceof SecurityException) return "文件夹授权失效，请重新选择原文件夹。";
    return "无法读写随笔库，请检查文件位置、可用空间和文件夹权限。";
  }

  @Override
  public void sections() {
    show(shelf.sections(), () -> moveTaskToBack(true));
  }

  @Override
  public void name(UUID section) {
    show(shelf.name(section), section == null ? this::sections : () -> list(section, false));
  }

  @Override
  public void list(UUID s, boolean trash) {
    show(shelf.list(s, trash), trash ? () -> list(s, false) : this::sections);
  }

  @Override
  public void diagrams(UUID section, boolean trash) {
    gallery = new DiagramLibrary(this, session.book, this, section);
    show(
        gallery.page(trash, trash ? 0 : graphPositions.getOrDefault(section, 0)),
        trash ? () -> diagrams(section, false) : () -> list(section, false));
  }

  @Override
  public void newDiagram(UUID section) {
    show(gallery.form(), () -> diagrams(section, false));
  }

  @Override
  public void createDiagram(Record diagram, Runnable error) {
    progress.setVisibility(View.VISIBLE);
    runWrite(
        book -> book.put(diagram),
        () -> {
          progress.setVisibility(View.GONE);
          graphPositions.put(diagram.space, 0);
          writePage(diagram.space, diagram, false);
        },
        () -> {
          progress.setVisibility(View.GONE);
          error.run();
        },
        true);
  }

  @Override
  public void openDiagram(UUID section, UUID id) {
    if (gallery != null) graphPositions.put(section, gallery.position());
    writePage(section, session.book.get(section, id), false);
  }

  @Override
  public void restoreDiagram(UUID section, UUID id) {
    runWrite(
        book -> book.trash(section, id, false),
        () -> {
          diagrams(section, true);
          kit.toast("图谱已恢复到原分区");
        },
        () -> {},
        true);
  }

  @Override
  public void edit(UUID section, UUID note) {
    writePage(section, note == null ? null : session.book.get(section, note), false);
  }

  private void writePage(UUID section, Record note, boolean recovery) {
    if (note != null && note.kind == Record.Kind.DIAGRAM)
      editor = new DiagramEditor(this, this, note, session.book.readOnly(), recovery);
    else
      editor =
          new Editor(
              this,
              this,
              photos,
              section,
              session.book.name(section),
              note,
              session.book.readOnly(),
              recovery);
    show(editor.view(), editor::back);
  }

  @Override
  public void closeEditor(UUID space) {
    list(space, false);
  }

  @Override
  public void confirmTrash(Runnable proceed) {
    if (dialog != null && dialog.isShowing()) return;
    dialog =
        dialogBuilder()
            .setTitle("移到回收站？")
            .setMessage("你随时可以在本分区的回收站恢复这篇随笔。")
            .setNegativeButton("取消", null)
            .setPositiveButton("移入", (d, w) -> proceed.run())
            .create();
    dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    dialog.show();
  }

  private AlertDialog.Builder dialogBuilder() {
    return new AlertDialog.Builder(
        this,
        kit.palette.dark
            ? android.R.style.Theme_Material_Dialog_Alert
            : android.R.style.Theme_Material_Light_Dialog_Alert);
  }

  @Override
  public void attach(UUID space, Photos.Prepared photo, Consumer<UUID> then) {
    Session current = session;
    UUID[] saved = {null};
    progress.setVisibility(View.VISIBLE);
    runWrite(
        book -> saved[0] = photo.save(current.store, space),
        () -> {
          progress.setVisibility(View.GONE);
          then.accept(saved[0]);
        },
        () -> progress.setVisibility(View.GONE),
        true);
  }

  @Override
  public void previewImage(UUID space, UUID image, Runnable remove) {
    if (dialog != null && dialog.isShowing()) return;
    FrameLayout frame = new FrameLayout(this);
    int h =
        Math.min(kit.d(500), Math.round(getResources().getDisplayMetrics().heightPixels * .62f));
    frame.addView(
        photos.tile(space, image, 1920, 0, false), new FrameLayout.LayoutParams(Ui.ALL, h));
    AlertDialog.Builder builder = dialogBuilder().setView(frame).setPositiveButton("完成", null);
    if (remove != null) builder.setNeutralButton("移除图片", (d, w) -> remove.run());
    dialog = builder.create();
    dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    dialog.show();
    if (remove != null) dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setTextColor(kit.RUST);
    dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(kit.ACCENT);
    dialog.setOnDismissListener(d -> frame.removeAllViews());
  }

  private interface Operation {
    void write(Book book) throws IOException;
  }

  private void runWrite(Operation change, Runnable onSuccess, Runnable onError, boolean notify) {
    Session active = session;
    if (active == null) return;
    View origin = host.getChildAt(0);
    WORK.execute(
        () -> {
          try {
            change.write(active.book);
            ui.post(
                () -> {
                  if (session == active && host.getChildAt(0) == origin) onSuccess.run();
                });
          } catch (Exception e) {
            ui.post(
                () -> {
                  if (session == active && host.getChildAt(0) == origin) {
                    if (notify) kit.toast(message(e));
                    onError.run();
                  }
                });
          }
        });
  }

  @Override
  public void saveSection(UUID id, String name, UUID art, Photos.Prepared pending, Runnable error) {
    Session current = session;
    progress.setVisibility(View.VISIBLE);
    runWrite(
        book -> book.section(id, name, pending == null ? art : pending.save(current.store, id)),
        () -> {
          progress.setVisibility(View.GONE);
          list(id, false);
        },
        () -> {
          progress.setVisibility(View.GONE);
          error.run();
        },
        true);
  }

  @Override
  public void restore(UUID space, UUID id) {
    runWrite(
        book -> book.trash(space, id, false),
        () -> {
          list(space, true);
          kit.toast("已恢复到原分区");
        },
        () -> {},
        true);
  }

  private static void commit(Session s, Record record, boolean trash) throws IOException {
    Record previous = s.book.get(record.space, record.id);
    if (previous != null && previous.deleted) return;
    s.book.put(record);
    INTERRUPTED.remove(s.path);
    if (trash) s.book.trash(record.space, record.id, true);
  }

  @Override
  public void save(Record record, boolean trash, Runnable ok, Runnable error) {
    Session current = session;
    runWrite(book -> commit(current, record, trash), ok, error, false);
  }

  private boolean lockedDevice() {
    KeyguardManager kg = getSystemService(KeyguardManager.class);
    return (kg != null && kg.isKeyguardLocked())
        || !getSystemService(PowerManager.class).isInteractive();
  }

  private void lock() {
    epoch++;
    busy = false;
    if (dialog != null) {
      dialog.dismiss();
      dialog = null;
    }
    if (gate != null) gate.wipe();
    if (session == null) {
      if (gate != null && folder != null) pass(folder, creating);
      return;
    }
    Session old = session;
    session = null;
    photos.clear();
    photos = null;
    backdrop.removeAllViews();
    shelf = null;
    gallery = null;
    graphPositions.clear();
    Record unsaved = editor == null ? null : editor.detach();
    editor = null;
    pass(Uri.parse(old.path), false);
    WORK.execute(
        () -> {
          try {
            if (unsaved != null) commit(old, unsaved, false);
          } catch (Exception e) {
            try {
              INTERRUPTED.put(old.path, old.store.protectDraft(unsaved));
            } catch (Exception ignored) {
              /* A failed write must never alter the last valid file. */
            }
            ui.post(
                () -> {
                  if (gate != null && !isDestroyed()) gate.failure("有改动未写入，请重新解锁并检查。");
                });
          } finally {
            old.book.close();
          }
        });
  }

  @Override
  public void onBackPressed() {
    if (busy || progress.getVisibility() == View.VISIBLE) return;
    View page = host.getChildAt(0);
    if (page instanceof SectionDrawer && ((SectionDrawer) page).close()) return;
    if (back != null) back.run();
  }

  @Override
  protected void onResume() {
    super.onResume();
    if ((session != null || busy) && lockedDevice()) lock();
  }

  @Override
  protected void onPause() {
    if (lockedDevice()) lock();
    else if (editor != null) editor.flush();
    super.onPause();
  }

  @Override
  protected void onStop() {
    // Stopping also happens when the user switches apps. Keep the live session in RAM.
    // The screen-off receiver stays registered until onDestroy, including while stopped.
    if (lockedDevice()) lock();
    super.onStop();
  }

  @Override
  protected void onDestroy() {
    if (session != null) lock();
    unregisterReceiver(screen);
    epoch++;
    super.onDestroy();
  }

  // No automatic view-state serialization of secret fields or draft contents.
  @Override
  protected void onSaveInstanceState(Bundle state) {}
}
