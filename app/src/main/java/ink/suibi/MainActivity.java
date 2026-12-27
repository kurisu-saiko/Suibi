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
import ink.suibi.index.Entry;
import ink.suibi.library.LibrarySession;
import ink.suibi.storage.ChangeKeyTask;
import ink.suibi.storage.FolderStorage;
import ink.suibi.storage.MarkdownImport;
import ink.suibi.ui.*;
import ink.suibi.ui.diagram.*;
import ink.suibi.ui.reading.IndexPage;
import ink.suibi.vault.EncryptedStore;
import ink.suibi.vault.Storage;
import ink.suibi.vault.VaultDirectory;
import ink.suibi.vault.VerifiedCopy;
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
  private static final int NEW = 41, EXISTING = 42, RECOVERY = 45;
  private static final String DIRECTORY = "directory";
  private static final ExecutorService WORK = Executors.newSingleThreadExecutor();
  private final Handler ui = new Handler(Looper.getMainLooper());
  private FrameLayout host, shell, backdrop, progress;
  private Photos photos;
  private Ui kit;
  private Uri folder;
  private boolean creating, busy;
  private LibrarySession session;
  private Shelf shelf;
  private EditingPage editor;
  private DiagramLibrary gallery;
  private IndexPage directory;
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
      shelf = new Shelf(this, session.book, photos, session.chapters, this);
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
    } else if (kit.inkStyle) {
      backdrop.addView(
          kit.art(0, InkScene.Layout.FOOT),
          new FrameLayout.LayoutParams(Ui.ALL, kit.d(214), Gravity.BOTTOM));
      backdrop.setAlpha(.13f);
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
    LibrarySession current = session;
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
    if (LibrarySession.hasDraft(tree.toString())) gate.failure("有改动未写入，请解锁后重试保存。");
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
    if (code == RECOVERY) {
      if (session == null || !(editor instanceof RecoveryPage)) return;
      if (lockedDevice()) {
        lock();
        return;
      }
      RecoveryPage page = (RecoveryPage) editor;
      if (!page.selectionPending()) return;
      Uri tree = result == RESULT_OK && data != null ? data.getData() : null;
      if (tree == null) page.selected(null, null);
      else if (!FolderStorage.local(tree)) page.selected(null, "请选择本机内部存储中的文件夹");
      else if (tree.toString().equals(session.path)) page.selected(null, "请选择原库以外的文件夹");
      else {
        try {
          getContentResolver()
              .takePersistableUriPermission(
                  tree,
                  Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
          page.selected(tree, null);
        } catch (SecurityException e) {
          page.selected(null, "请授予副本文件夹读写权限");
        }
      }
      return;
    }
    if (code == MarkdownImport.REQUEST) {
      if (session != null && lockedDevice()) {
        lock();
        return;
      }
      Uri uri = result == RESULT_OK && data != null ? data.getData() : null;
      if (session != null && directory != null && directory.consumeSelection(uri))
        importMarkdown(uri, directory.scope);
      return;
    }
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
            boolean rekeyPending =
                storage instanceof FolderStorage && ((FolderStorage) storage).hasTemporaryFiles();
            LibrarySession active = new LibrarySession(storage, key, fresh, selected.toString());
            preferences().edit().putString(DIRECTORY, active.path).apply();
            Record recovered = active.recover();
            ui.post(
                () -> {
                  if (epoch != token || isFinishing() || isDestroyed() || lockedDevice()) {
                    WORK.execute(active::close);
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
                  if (rekeyPending) kit.toast("检测到换密临时文件，请先核对随笔库和密钥。");
                  if (recovered != null) writePage(recovered.space, recovered, true);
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
  public String readOnlyReason() {
    return RecoveryPage.reason(session.store);
  }

  protected VaultDirectory recoveryDestination(Uri tree) {
    return FolderStorage.destination(getContentResolver(), tree);
  }

  @Override
  public void recoverCopy() {
    if (session == null || !session.book.readOnly()) return;
    if (session.store.verifiedRecords() == 0) {
      kit.toast("没有可另存的完整记录，请保留原库并核对备份或版本");
      return;
    }
    editor =
        new RecoveryPage(
            this,
            session.store,
            this::sections,
            () -> {
              try {
                startActivityForResult(FolderStorage.picker(), RECOVERY);
              } catch (ActivityNotFoundException | SecurityException e) {
                ((RecoveryPage) editor).selected(null, "系统文件选择器不可用");
              }
            },
            this::createCopy);
    show(editor.view(), editor::back);
  }

  private void createCopy(Uri tree, char[] secret) {
    LibrarySession source = session;
    RecoveryPage page = (RecoveryPage) editor;
    WORK.execute(
        () -> {
          String error = null;
          try {
            VerifiedCopy.create(source.store, recoveryDestination(tree), secret);
          } catch (VerifiedCopy.Occupied | FolderStorage.AlreadyExists e) {
            error = "目标已有随笔库或临时文件，请换一个空文件夹";
          } catch (EncryptedStore.Locked e) {
            error = "原主密钥不正确，未创建副本";
          } catch (Exception e) {
            error = "未能完成副本校验，请保留原库，检查权限和空间后另选空文件夹";
          } finally {
            Arrays.fill(secret, '\0');
          }
          String result = error;
          ui.post(
              () -> {
                if (session != source || editor != page || isDestroyed()) return;
                if (result != null) {
                  page.failure(result);
                  return;
                }
                lock();
                pass(tree, false);
                gate.notice("副本已校验，原库未改动。请用原主密钥打开副本并核对内容。");
              });
        });
  }

  @Override
  public void changeKey() {
    if (session.book.readOnly()) return;
    if (LibrarySession.hasDraft(session.path)) {
      kit.toast("请先处理尚未保存的草稿");
      return;
    }
    LibrarySession active = session;
    editor =
        new KeyChangePage(
            this,
            this::sections,
            (current, next) -> {
              KeyChangePage page = (KeyChangePage) editor;
              WORK.execute(
                  () -> {
                    ChangeKeyTask result = ChangeKeyTask.run(active.store, current, next);
                    ui.post(
                        () -> {
                          if (session != active || page != editor) return;
                          if (!result.relock) {
                            page.failure(result.message);
                            return;
                          }
                          lock();
                          if (result.success) gate.notice(result.message);
                          else gate.failure(result.message);
                        });
                  });
            });
    show(editor.view(), editor::back);
  }

  @Override
  public void index(UUID scope) {
    directory =
        new IndexPage(
            this,
            session.book,
            session.chapters,
            session.index(),
            this::locate,
            scope,
            () -> list(scope, false),
            this::readFromIndex);
    showIndex();
  }

  private void showIndex() {
    show(directory.view(), directory::back);
  }

  private void locate(Entry.Ref ref) {
    if (session == null || directory == null) return;
    LibrarySession.Target target = session.resolve(directory.scope, ref);
    if (target == null) {
      showIndex();
      kit.toast("内容已变化，请重新选择条目");
      return;
    }
    Entry entry = target.entry;
    writePage(directory.scope, target.document, false);
    if (editor instanceof DiagramEditor) ((DiagramEditor) editor).locate(entry);
    else if (entry.ref.part == Entry.Part.PASSAGE) ((Editor) editor).locate(entry.start, entry.end);
    else ((Editor) editor).readAt(entry.start, true);
  }

  private void readFromIndex(Record note, int offset) {
    if (directory == null || !directory.scope.equals(note.space)) return;
    Record live = session.book.get(note.space, note.id);
    if (live == null || live.deleted || live != note) {
      showIndex();
      kit.toast("内容已变化，请重新选择来源");
      return;
    }
    writePage(note.space, live, false);
    if (editor instanceof Editor) ((Editor) editor).readAt(offset, true);
  }

  private void importMarkdown(Uri uri, UUID scope) {
    if (session.book.readOnly()) return;
    LibrarySession current = session;
    progress.setVisibility(View.VISIBLE);
    Record[] imported = {null};
    String[] reason = {"未能保存文件，请检查权限和存储空间"};
    runWrite(
        book -> {
          try {
            imported[0] = MarkdownImport.read(getContentResolver(), uri, scope);
          } catch (IOException e) {
            reason[0] = e.getMessage();
            throw e;
          }
          imported[0] = current.addChapter(imported[0]);
        },
        () -> {
          progress.setVisibility(View.GONE);
          readFromIndex(imported[0], 0);
        },
        () -> {
          progress.setVisibility(View.GONE);
          kit.toast(reason[0]);
        },
        false);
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
    directory = null;
    show(shelf.list(s, trash), trash ? () -> list(s, false) : this::sections);
  }

  @Override
  public void diagrams(UUID section, boolean trash) {
    if (directory != null && directory.scope.equals(section) && !trash) {
      showIndex();
      return;
    }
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
              recovery,
              WORK);
    show(editor.view(), editor::back);
  }

  @Override
  public void closeEditor(UUID space) {
    if (directory != null && directory.scope.equals(space)) showIndex();
    else list(space, false);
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
    LibrarySession current = session;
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
    LibrarySession active = session;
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
    LibrarySession current = session;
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

  @Override
  public void save(Record record, boolean trash, Runnable ok, Runnable error) {
    LibrarySession current = session;
    runWrite(book -> current.commit(record, trash), ok, error, false);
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
    LibrarySession old = session;
    session = null;
    photos.clear();
    photos = null;
    backdrop.removeAllViews();
    shelf = null;
    gallery = null;
    directory = null;
    progress.setVisibility(View.GONE);
    graphPositions.clear();
    Record unsaved = editor == null ? null : editor.detach();
    editor = null;
    pass(Uri.parse(old.path), false);
    WORK.execute(
        () -> {
          if (!old.finish(unsaved))
            ui.post(
                () -> {
                  if (gate != null && !isDestroyed()) gate.failure("有改动未写入，请重新解锁并检查。");
                });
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
