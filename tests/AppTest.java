package ink.suibi.tests;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.*;
import android.graphics.Rect;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import ink.suibi.MainActivity;
import ink.suibi.storage.FolderStorage;
import ink.suibi.storage.MarkdownImport;
import ink.suibi.vault.Storage;
import java.io.IOException;
import java.nio.file.*;
import java.time.Duration;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.*;

@RunWith(RobolectricTestRunner.class)
@Config(
    sdk = {26, 34, 35},
    manifest = Config.NONE,
    qualifiers = "zh-rCN-w390dp-h820dp-normal-port-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.LEGACY)
@SQLiteMode(SQLiteMode.Mode.LEGACY)
@ConscryptMode(ConscryptMode.Mode.OFF)
public class AppTest {
  static final String TEST = "OnlyTEST新密钥111";

  public static class ActivityUnderTest extends MainActivity {
    BookTest.FileStorage storage;
    RotationTest.Fileset destination;

    @Override
    protected Storage locate(Uri uri, boolean create) throws IOException {
      if (destination != null && uri.getLastPathSegment().endsWith("/Copy"))
        return destination.file(ink.suibi.vault.VaultDirectory.Slot.CURRENT, create);
      return storage;
    }

    @Override
    protected ink.suibi.vault.VaultDirectory recoveryDestination(Uri tree) {
      return destination;
    }

    void copyFolder(String name) {
      Uri uri =
          Uri.parse(
              "content://com.android.externalstorage.documents/tree/primary%3ADocuments%2F" + name);
      onActivityResult(
          45,
          Activity.RESULT_OK,
          new Intent()
              .setData(uri)
              .addFlags(
                  Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION));
    }

    void markdown(Uri uri) {
      onActivityResult(
          MarkdownImport.REQUEST,
          uri == null ? Activity.RESULT_CANCELED : Activity.RESULT_OK,
          uri == null ? null : new Intent().setData(uri));
    }

    void photo(Uri uri) {
      onActivityResult(
          ink.suibi.ui.Photos.REQUEST,
          uri == null ? Activity.RESULT_CANCELED : Activity.RESULT_OK,
          uri == null ? null : new Intent().setData(uri));
    }

    void selected(boolean create) {
      Uri local =
          Uri.parse(
              "content://com.android.externalstorage.documents/tree/primary%3ADocuments%2FTest");
      onActivityResult(
          create ? 41 : 42,
          Activity.RESULT_OK,
          new Intent()
              .setData(local)
              .addFlags(
                  Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION));
    }
  }

  private ActivityUnderTest a;
  private Path file;
  private ActivityController<ActivityUnderTest> controller;

  private View tree() {
    return a.getWindow().getDecorView();
  }

  private View find(View v, String text) {
    if (v.getVisibility() != View.VISIBLE) return null;
    String shown = v instanceof TextView ? ((TextView) v).getText().toString().trim() : "";
    String hint = v instanceof TextView ? String.valueOf(((TextView) v).getHint()) : "";
    if (shown.equals(text) || hint.equals(text) || text.equals(v.getContentDescription())) return v;
    if (v instanceof ViewGroup) {
      ViewGroup p = (ViewGroup) v;
      for (int i = 0; i < p.getChildCount(); i++) {
        View item = find(p.getChildAt(i), text);
        if (item != null) return item;
      }
    }
    return null;
  }

  private View get(String s) {
    return find(tree(), s);
  }

  private void names(View v) {
    if (v instanceof TextView)
      System.err.println(((TextView) v).getText() + " - " + ((TextView) v).getHint());
    if (v instanceof ViewGroup) {
      ViewGroup p = (ViewGroup) v;
      for (int i = 0; i < p.getChildCount(); i++) names(p.getChildAt(i));
    }
  }

  private void idle() {
    shadowOf(Looper.getMainLooper()).idle();
  }

  private void waitFor(String s) throws Exception {
    for (int i = 0; i < 240; i++) {
      idle();
      if (get(s) != null) return;
      Thread.sleep(25);
    }
    names(tree());
    fail("Unavailable: " + s);
  }

  private void click(String label) throws Exception {
    waitFor(label);
    View v = get(label);
    while (!v.isClickable() && v.getParent() instanceof View) v = (View) v.getParent();
    assertTrue(label, v.performClick());
    idle();
  }

  private void type(String hint, String text) throws Exception {
    waitFor(hint);
    ((EditText) get(hint)).setText(text);
    idle();
  }

  @Before
  public void init() throws Exception {
    file = Files.createTempFile("gate-test", ".enc");
    controller = Robolectric.buildActivity(ActivityUnderTest.class);
    a = controller.get();
    a.storage = new BookTest.FileStorage(file);
    controller.setup();
    shadowOf(a.getSystemService(PowerManager.class)).setIsInteractive(true);
  }

  @After
  public void cleanup() throws Exception {
    if (controller != null) controller.pause().stop().destroy();
    Files.deleteIfExists(file);
  }

  // Verify that the item actually reaches the screen, then dispatch real touch events instead
  // of invoking an OnClickListener directly on a potentially clipped or covered view.
  private void tapVisible(String text) throws Exception {
    waitFor(text);
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(80));
    View item = get(text);
    Rect bounds = new Rect();
    int[] location = new int[2];
    item.getLocationInWindow(location);
    boolean visible = item.getGlobalVisibleRect(bounds);
    assertTrue(
        text
            + " at y="
            + location[1]
            + " not visible in "
            + tree().getHeight()
            + "px window, bounds "
            + bounds,
        visible && bounds.height() > 0 && bounds.width() > 0);
    long now = SystemClock.uptimeMillis();
    for (int action : new int[] {MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) {
      MotionEvent e =
          MotionEvent.obtain(
              now, now + action * 30, action, bounds.exactCenterX(), bounds.exactCenterY(), 0);
      e.setSource(InputDevice.SOURCE_TOUCHSCREEN);
      try {
        assertTrue("Touch missed " + text, a.dispatchTouchEvent(e));
      } finally {
        e.recycle();
      }
    }
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(150));
  }

  private void createEmptySection() throws Exception {
    a.selected(true);
    idle();
    type("输入新密钥，至少 8 个字符", TEST);
    type("再次输入主密钥", TEST);
    click("创建并进入");
    click("新建分区");
    type("例如，生活随记", "周末记事");
    click("创建分区");
    waitFor("这里还没有随笔");
  }

  @Test
  public void emptySectionRemainsVisibleAndTappableAfterUnlock() throws Exception {
    createEmptySection();
    a.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));
    idle();
    waitFor("解锁随笔库");
    type("输入主密钥", TEST);
    click("解锁");
    waitFor("共 1 个分区");
    tapVisible("周末记事");
    waitFor("这里还没有随笔");
    tapVisible("写随笔");
    type("写下此刻的想法…", "空分区的第一篇");
    click("返回");
    waitFor("1 篇随笔   ·   最近修改在前");
    tapVisible("空分区的第一篇");
    waitFor("标题（可选）");
  }

  @Test
  public void plainAppSwitchPreservesEmptySectionAndActiveEditor() throws Exception {
    createEmptySection();
    controller.pause().stop();
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4));
    controller.restart().start().resume().visible();
    idle();
    assertNull("Switching apps must not lock", get("解锁随笔库"));
    waitFor("这里还没有随笔");
    click("写随笔");
    type("写下此刻的想法…", "切屏时的内容");
    controller.pause().stop();
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(80));
    controller.restart().start().resume().visible();
    idle();
    assertNull(get("解锁随笔库"));
    waitFor("切屏时的内容");
    assertTrue(get("切屏时的内容") instanceof EditText);
    waitFor("已保存");
    controller.pause().stop();
    a.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));
    idle();
    controller.restart().start().resume().visible();
    waitFor("解锁随笔库");
    assertNull(get("切屏时的内容"));
  }

  @Test
  public void reopenAfterFreshInstall() throws Exception {
    java.util.UUID s = java.util.UUID.randomUUID();
    try (ink.suibi.domain.Book b =
        new ink.suibi.domain.Book(
            ink.suibi.vault.EncryptedStore.create(a.storage, TEST.toCharArray()))) {
      b.section(s, "重装后可见");
      b.save(s, java.util.UUID.randomUUID(), "原来的标题", "重新授权后再读");
    }
    byte[] stored = Files.readAllBytes(file);
    assertTrue(a.getSharedPreferences("local", 0).getAll().isEmpty());
    click("打开已有随笔库");
    a.selected(false);
    idle();
    type("输入主密钥", TEST);
    click("解锁");
    click("重装后可见，1 篇随笔");
    waitFor("重新授权后再读");
    assertArrayEquals(stored, Files.readAllBytes(file));
  }

  @Test
  public void lockWhenStorageUnavailable() throws Exception {
    a.selected(true);
    idle();
    type("输入新密钥，至少 8 个字符", TEST);
    type("再次输入主密钥", TEST);
    click("创建并进入");
    click("新建分区");
    type("例如，生活随记", "测试");
    click("创建分区");
    click("写随笔");
    type("标题（可选）", "测试标题");
    type("写下此刻的想法…", "断开前的原文");
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(900));
    waitFor("已保存");
    a.storage.deny = true;
    type("写下此刻的想法…", "暂时无权限");
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(900));
    waitFor("未保存");
    waitFor("暂时无权限");
    assertNull(get("立即锁定"));
    a.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));
    idle();
    waitFor("有改动未写入，请重新解锁并检查。");
    a.storage.deny = false;
    type("输入主密钥", TEST);
    click("解锁");
    waitFor("暂时无权限");
    click("尚未保存，请检查空间和文件夹权限。点此重试");
    waitFor("已保存");
    click("返回");
    waitFor("暂时无权限");
  }

  @Test
  public void inspectReleasePackage() throws Exception {
    String apk = System.getProperty("suibi.test.apk");
    Assume.assumeTrue(apk != null);
    Class<?> parser = Class.forName("org.robolectric.shadows.ShadowPackageParser");
    Object parsed = parser.getMethod("callParsePackage", Path.class).invoke(null, Paths.get(apk));
    assertEquals("ink.suibi", parsed.getClass().getField("packageName").get(parsed));
    android.content.pm.ApplicationInfo ai =
        (android.content.pm.ApplicationInfo)
            parsed.getClass().getField("applicationInfo").get(parsed);
    assertEquals(26, ai.minSdkVersion);
    assertEquals(35, ai.targetSdkVersion);
    assertEquals(0, ai.flags & android.content.pm.ApplicationInfo.FLAG_ALLOW_BACKUP);
    assertEquals(0, ai.flags & android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE);
    assertTrue(
        ((java.util.List<?>) parsed.getClass().getField("requestedPermissions").get(parsed))
            .isEmpty());
    int appEntries = 0;
    for (Object component :
        (java.util.List<?>) parsed.getClass().getField("activities").get(parsed)) {
      android.content.pm.ActivityInfo entry =
          (android.content.pm.ActivityInfo) component.getClass().getField("info").get(component);
      System.out.println(
          "API " + Build.VERSION.SDK_INT + " parsed " + entry.name + " exported=" + entry.exported);
      // Recent platform parsers inject the system app-details component.
      if ("android.app.AppDetailsActivity".equals(entry.name)) continue;
      assertEquals("ink.suibi.MainActivity", entry.name);
      assertTrue(entry.exported);
      appEntries++;
    }
    assertEquals(1, appEntries);
  }

  @Test
  public void safScope() {
    assertFalse(FolderStorage.local(Uri.parse("content://cloud/tree/primary%3ADocuments")));
    assertTrue(
        FolderStorage.local(
            Uri.parse(
                "content://com.android.externalstorage.documents/tree/primary%3ADocuments%2FSuibi")));
    assertFalse(
        FolderStorage.local(
            Uri.parse("content://com.android.externalstorage.documents/tree/primary%3A")));
  }

  @Test
  public void gateToEditorThenLock() throws Exception {
    waitFor("创建随笔库");
    assertTrue((a.getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_SECURE) != 0);
    click("创建随笔库");
    Intent folder = shadowOf(a).getNextStartedActivity();
    assertEquals(Intent.ACTION_OPEN_DOCUMENT_TREE, folder.getAction());
    assertTrue(folder.getBooleanExtra(Intent.EXTRA_LOCAL_ONLY, false));
    a.selected(true);
    idle();
    type("输入新密钥，至少 8 个字符", TEST);
    type("再次输入主密钥", TEST);
    click("创建并进入");
    click("新建分区");
    type("例如，生活随记", "生活");
    click("创建分区");
    click("写随笔");
    type("标题（可选）", "第一篇");
    type("写下此刻的想法…", "一行\n二行 🌙");
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(820));
    waitFor("已保存");
    type("写下此刻的想法…", "刚输入就锁屏");
    a.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));
    idle();
    waitFor("解锁随笔库");
    assertNull(get("生活"));
    assertNull(get("刚输入就锁屏"));
    type("输入主密钥", "wrong-pass");
    click("解锁");
    waitFor("密钥不正确或文件头损坏，请重试。");
    type("输入主密钥", TEST);
    click("解锁");
    click("生活，1 篇随笔");
    waitFor("刚输入就锁屏");
    click("第一篇");
    click("移到回收站");
    org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog().getButton(-1).performClick();
    waitFor("这里还没有随笔");
    click("本分区回收站");
    click("恢复");
    waitFor("回收站是空的");
    click("返回");
    waitFor("第一篇");
    controller.pause().stop().restart().start().resume().visible();
    idle();
    assertNull(get("解锁随笔库"));
    waitFor("第一篇");
    assertNull(get("立即锁定"));
    a.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));
    idle();
    waitFor("解锁随笔库");
    assertNull(get("第一篇"));
  }

  private void unlockExisting() throws Exception {
    waitFor("解锁随笔库");
    type("输入主密钥", TEST);
    click("解锁");
    waitFor("我的分区");
  }

  private void image(String action) throws Exception {
    click(action);
    Intent intent = shadowOf(a).getNextStartedActivity();
    assertEquals(Intent.ACTION_OPEN_DOCUMENT, intent.getAction());
    assertTrue(intent.getBooleanExtra(Intent.EXTRA_LOCAL_ONLY, false));
    assertEquals("image/*", intent.getType());
    Uri local = Uri.parse("content://com.android.providers.media.documents/document/image%3A125");
    android.graphics.Bitmap pixels =
        android.graphics.Bitmap.createBitmap(64, 32, android.graphics.Bitmap.Config.RGB_565);
    for (int i = 0; i < 64; i++) pixels.setPixel(i, i % 32, 0xffbce3ff);
    java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
    assertTrue(pixels.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, out));
    pixels.recycle();
    byte[] jpg = out.toByteArray();
    shadowOf(a.getContentResolver())
        .registerInputStreamSupplier(local, () -> new java.io.ByteArrayInputStream(jpg));
    a.photo(local);
    idle();
  }

  @Test
  public void themesWallpaperAndCover() throws Exception {
    createEmptySection();
    assertNull(get("立即锁定"));
    click("编辑分区");
    long original = Files.size(file);
    image("选择插画");
    waitFor("更换插画");
    click("返回");
    assertEquals(original, Files.size(file));
    click("编辑分区");
    image("选择插画");
    waitFor("更换插画");
    click("保存修改");
    waitFor("这里还没有随笔");
    click("返回");
    tapVisible("主题与壁纸");
    assertTrue(get("水墨笺").isSelected());
    tapVisible("暖杏笺");
    assertTrue(get("暖杏笺").isSelected());
    tapVisible("星河夜");
    assertTrue(get("星河夜").isSelected());
    image("选择壁纸");
    waitFor("更换壁纸");
    assertTrue(get("壁纸浓度") instanceof SeekBar);
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500));
    tapVisible("壁纸浓度");
    int strength = ((SeekBar) get("壁纸浓度")).getProgress() + 5;
    assertNotEquals(25, strength);
    waitFor("壁纸浓度  " + strength + "%");
    tapVisible("深海蓝");
    assertTrue(get("深海蓝").isSelected());
    waitFor("更换壁纸");
    a.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));
    idle();
    assertNull(get("更换壁纸"));
    unlockExisting();
    click("主题与壁纸");
    assertTrue(get("深海蓝").isSelected());
    waitFor("壁纸浓度  " + strength + "%");
    click("移除壁纸");
    waitFor("选择壁纸");
    assertTrue(get("深海蓝").isSelected());
    click("返回");
    click("周末记事，0 篇随笔");
    click("编辑分区");
    click("恢复默认插画");
    waitFor("选择插画");
    click("保存修改");
    waitFor("这里还没有随笔");
    assertFalse(a.getSharedPreferences("local", 0).getAll().toString().contains("image%3A125"));
  }

  private EditText body() {
    return (EditText) get("写下此刻的想法…");
  }

  private int images() {
    android.text.Editable text = body().getText();
    return text.getSpans(0, text.length(), android.text.style.ReplacementSpan.class).length;
  }

  private void waitImages(int n) throws Exception {
    for (int i = 0; i < 190; i++) {
      idle();
      if (images() == n) return;
      Thread.sleep(24);
    }
    fail("Expected " + n + " image(s), text is " + body().getText());
  }

  @Test
  public void inlinePicturesSurviveEditingLockAndTrash() throws Exception {
    createEmptySection();
    click("写随笔");
    type("标题（可选）", "画册");
    type("写下此刻的想法…", "山海");
    body().setSelection(1);
    image("插入图片");
    waitImages(1);
    assertEquals("山\n\ufffc\n海", body().getText().toString());
    body().setSelection(body().length());
    image("插入图片");
    waitImages(2);
    body().getText().insert(0, "🌕");
    String full = body().getText().toString();
    a.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));
    idle();
    unlockExisting();
    click("周末记事，1 篇随笔");
    click("画册");
    assertEquals(full, body().getText().toString());
    assertEquals(2, images());
    click("移到回收站");
    org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog().getButton(-1).performClick();
    waitFor("这里还没有随笔");
    click("本分区回收站");
    click("恢复");
    waitFor("回收站是空的");
    click("返回");
    click("画册");
    assertEquals(2, images());
    int first = body().getText().toString().indexOf('\ufffc');
    body().getText().delete(first, first + 1);
    click("完成");
    waitFor("1 篇随笔   ·   最近修改在前");
    click("画册");
    assertEquals(1, images());
    assertNull(get("立即锁定"));
  }

  @Test
  public void drawerSwitchAndCancelPicker() throws Exception {
    createEmptySection();
    click("返回");
    click("新建分区");
    type("例如，生活随记", "第二分区");
    click("创建分区");
    waitFor("这里还没有随笔");
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(150));
    long now = SystemClock.uptimeMillis();
    for (int i = 0; i <= 6; i++) {
      MotionEvent e =
          MotionEvent.obtain(
              now,
              now + 20 * i,
              i == 0
                  ? MotionEvent.ACTION_DOWN
                  : i == 6 ? MotionEvent.ACTION_UP : MotionEvent.ACTION_MOVE,
              tree().getWidth() * (.12f + i * .10f),
              tree().getHeight() * .47f,
              0);
      try {
        a.dispatchTouchEvent(e);
      } finally {
        e.recycle();
      }
    }
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(280));
    tapVisible("切换到周末记事");
    waitFor("周末记事");
    click("切换分区");
    waitFor("所有分区");
    a.onBackPressed();
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(280));
    assertNull(get("所有分区"));
    tapVisible("写随笔");
    type("写下此刻的想法…", "仍在原页");
    click("插入图片");
    controller.pause().stop();
    a.photo(null);
    controller.restart().start().resume().visible();
    waitFor("仍在原页");
    assertEquals(0, images());
    click("插入图片");
    a.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));
    idle();
    a.photo(Uri.parse("content://local/oldChoice"));
    waitFor("解锁随笔库");
    assertNull(get("仍在原页"));
  }

  @Test
  public void imageOnlyAndSecurePreview() throws Exception {
    createEmptySection();
    click("写随笔");
    image("插入图片");
    waitImages(1);
    waitFor("已保存");
    click("完成");
    waitFor("图片随笔");
    try (ink.suibi.vault.EncryptedStore store =
            ink.suibi.vault.EncryptedStore.unlock(a.storage, TEST.toCharArray());
        ink.suibi.domain.Book book = new ink.suibi.domain.Book(store)) {
      java.util.UUID section = book.sections().get(0).id;
      ink.suibi.domain.Record note = book.list(section, false).get(0);
      byte[] bytes = store.picture(section, note.figures.get(0).image);
      android.graphics.Bitmap image =
          android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
      assertNotNull(image);
      assertEquals(64, image.getWidth());
      assertEquals(32, image.getHeight());
    }
    tapVisible("图片随笔");
    waitImages(1);
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(150));
    android.text.Layout layout = body().getLayout();
    int line = layout.getLineForOffset(body().getText().toString().indexOf('\ufffc'));
    float y =
        body().getTotalPaddingTop()
            + (layout.getLineTop(line) + layout.getLineBottom(line)) * .5f
            - body().getScrollY();
    long now = SystemClock.uptimeMillis();
    for (int action : new int[] {MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP}) {
      MotionEvent event =
          MotionEvent.obtain(now, now + 30 * action, action, body().getWidth() / 2f, y, 0);
      try {
        body().dispatchTouchEvent(event);
      } finally {
        event.recycle();
      }
    }
    idle();
    android.app.AlertDialog dialog =
        org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
    assertNotNull(dialog);
    assertTrue(dialog.isShowing());
    assertTrue(
        (dialog.getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_SECURE) != 0);
    a.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));
    idle();
    waitFor("解锁随笔库");
    assertFalse(dialog.isShowing());
  }

  private void createGraph(String name, String type) throws Exception {
    tapVisible("新建图");
    type("图名，例如时间图、线索图", name);
    assertNull(get("流程图"));
    tapVisible(type);
    assertTrue(get(type).isSelected());
    tapVisible("创建并打开");
    waitFor("图谱画布");
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(140));
    // Exercise actual layout and drawing even in Robolectric's legacy graphics mode.
    View canvas = get("图谱画布");
    assertTrue(canvas.getWidth() > 0 && canvas.getHeight() > 0);
    canvas.draw(new android.graphics.Canvas());
  }

  private View modal(String label) {
    android.app.Dialog d = org.robolectric.shadows.ShadowDialog.getLatestDialog();
    assertTrue(d != null && d.isShowing());
    assertTrue((d.getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_SECURE) != 0);
    View v = find(d.getWindow().getDecorView(), label);
    assertNotNull(label, v);
    return v;
  }

  private void formButton(String label) {
    assertTrue(modal(label).performClick());
    idle();
  }

  private void graphGesture(float startX, float startY, float endX, float endY) {
    View canvas = get("图谱画布");
    long now = SystemClock.uptimeMillis();
    for (int i = 0; i < 3; i++) {
      int action =
          i == 0
              ? MotionEvent.ACTION_DOWN
              : i == 1 ? MotionEvent.ACTION_MOVE : MotionEvent.ACTION_UP;
      MotionEvent e =
          MotionEvent.obtain(
              now,
              now + 20 * i,
              action,
              (i == 0 ? startX : endX) * canvas.getWidth(),
              (i == 0 ? startY : endY) * canvas.getHeight(),
              0);
      try {
        assertTrue(canvas.dispatchTouchEvent(e));
      } finally {
        e.recycle();
      }
    }
    idle();
  }

  private void pinch() {
    View view = get("图谱画布");
    long now = SystemClock.uptimeMillis();
    int[] actions = {
      MotionEvent.ACTION_DOWN,
      MotionEvent.ACTION_POINTER_DOWN | 256,
      MotionEvent.ACTION_MOVE,
      MotionEvent.ACTION_POINTER_UP | 256,
      MotionEvent.ACTION_UP
    };
    for (int i = 0; i < actions.length; i++) {
      int count = i == 0 || i == 4 ? 1 : 2;
      MotionEvent.PointerProperties[] prop = new MotionEvent.PointerProperties[count];
      MotionEvent.PointerCoords[] coord = new MotionEvent.PointerCoords[count];
      for (int j = 0; j < count; j++) {
        prop[j] = new MotionEvent.PointerProperties();
        prop[j].id = j;
        prop[j].toolType = MotionEvent.TOOL_TYPE_FINGER;
        coord[j] = new MotionEvent.PointerCoords();
        coord[j].x = view.getWidth() * .5f + (j == 0 ? -1 : 1) * (i < 2 ? 120 : 240);
        coord[j].y = view.getHeight() * .5f;
        coord[j].pressure = 1;
      }
      MotionEvent event =
          MotionEvent.obtain(
              now,
              now + i * 30,
              actions[i],
              count,
              prop,
              coord,
              0,
              0,
              1,
              1,
              0,
              0,
              InputDevice.SOURCE_TOUCHSCREEN,
              0);
      try {
        assertTrue(view.dispatchTouchEvent(event));
      } finally {
        event.recycle();
      }
    }
    idle();
  }

  @Test
  public void graphLibraryIsolationAndRecovery() throws Exception {
    createEmptySection();
    tapVisible("分区图谱");
    waitFor("新建第一张图");
    createGraph("线索图", "思维导图");
    tapVisible("重命名图谱");
    ((EditText) modal("图名")).setText("感情脉络");
    formButton("保存");
    waitFor("感情脉络");
    click("返回");
    waitFor("共 1 张图");
    createGraph("时间图", "图表");
    click("返回");
    waitFor("共 2 张图");
    tapVisible("打开图表，时间图");
    click("删除图谱");
    formButton("移入");
    waitFor("共 1 张图");
    assertNull(get("时间图"));
    click("图谱回收站");
    click("恢复");
    waitFor("没有已删除的图");
    click("返回");
    waitFor("共 2 张图");
    click("返回");
    waitFor("0 篇随笔   ·   最近修改在前");
    waitFor("2 张");
    click("返回");
    click("新建分区");
    type("例如，生活随记", "分区二");
    click("创建分区");
    click("分区图谱");
    waitFor("共 0 张图");
    assertNull(get("时间图"));
    assertNull(get("感情脉络"));
    createGraph("时间图", "思维导图");
    click("返回");
    waitFor("共 1 张图");
    waitFor("打开思维导图，时间图");
    assertNull(get("打开图表，时间图"));
  }

  @Test
  public void graphEditingLockUndoAndDrag() throws Exception {
    createEmptySection();
    tapVisible("分区图谱");
    createGraph("时间图", "思维导图");
    graphGesture(.5f, .5f, .5f, .5f);
    tapVisible("加分支");
    ((EditText) modal("节点文字")).setText("是否出发");
    formButton("判断");
    formButton("青色");
    formButton("添加");
    click("撤销");
    click("重做");
    click("查看全图");
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(900));
    waitFor("已保存");
    try (ink.suibi.domain.Book book =
        new ink.suibi.domain.Book(
            ink.suibi.vault.EncryptedStore.unlock(a.storage, TEST.toCharArray()))) {
      ink.suibi.domain.Diagram diagram =
          book.diagrams(book.sections().get(0).id, false).get(0).diagram;
      assertEquals(2, diagram.nodes.size());
      assertEquals(1, diagram.edges.size());
      ink.suibi.domain.Diagram.Node second =
          diagram.nodes.get(diagram.edges.values().iterator().next().to);
      assertEquals("是否出发", second.text);
      assertEquals(ink.suibi.domain.Diagram.Tone.JADE, second.tone);
      assertEquals(ink.suibi.domain.Diagram.Shape.DECISION, second.shape);
    }
    tapVisible("添加节点");
    ((EditText) modal("节点文字")).setText("终点");
    formButton("起止");
    formButton("添加");
    a.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));
    idle();
    waitFor("解锁随笔库");
    assertNull(get("图谱画布"));
    unlockExisting();
    click("周末记事，0 篇随笔");
    click("分区图谱");
    waitFor("思维导图  ·  3 个节点");
    tapVisible("打开思维导图，时间图");
    click("浏览模式");
    waitFor("回到编辑");
    click("回到编辑");
    click("返回");
    createGraph("移动节点", "思维导图");
    graphGesture(.5f, .5f, .72f, .32f);
    waitFor("加分支");
    tapVisible("编辑");
    ((EditText) modal("节点文字")).setText("移动后");
    formButton("保存");
    click("返回");
    waitFor("共 2 张图");
    try (ink.suibi.domain.Book book =
        new ink.suibi.domain.Book(
            ink.suibi.vault.EncryptedStore.unlock(a.storage, TEST.toCharArray()))) {
      ink.suibi.domain.Diagram.Node node =
          book.diagrams(book.sections().get(0).id, false)
              .get(0)
              .diagram
              .nodes
              .values()
              .iterator()
              .next();
      assertTrue(node.x > 1 && node.y < 0);
      assertEquals("移动后", node.text);
    }
  }

  @Test
  public void graphPinchAndPanDoNotWrite() throws Exception {
    createEmptySection();
    click("分区图谱");
    createGraph("空间", "思维导图");
    long size = Files.size(file);
    pinch();
    waitFor("200%");
    for (int i = 0; i < 9; i++) click("放大");
    waitFor("3200%");
    for (int i = 0; i < 19; i++) click("缩小");
    waitFor("5%");
    click("恢复原始比例");
    waitFor("100%");
    click("浏览模式");
    graphGesture(.5f, .5f, .2f, .3f);
    graphGesture(.2f, .3f, .64f, .69f);
    click("回到编辑");
    graphGesture(.64f, .69f, .64f, .69f);
    waitFor("加分支");
    click("查看全图");
    graphGesture(.5f, .5f, .5f, .5f);
    assertNotNull(modal("编辑节点"));
    formButton("取消");
    controller.pause().stop().restart().start().resume().visible();
    waitFor("图谱画布");
    click("返回");
    waitFor("共 1 张图");
    assertEquals(size, Files.size(file));
  }

  @Test
  public void graphCrossLinkAndInterruptedDraft() throws Exception {
    createEmptySection();
    click("分区图谱");
    createGraph("线索", "思维导图");
    graphGesture(.5f, .5f, .16f, .5f);
    graphGesture(.8f, .7f, .8f, .7f);
    click("添加节点");
    ((EditText) modal("节点文字")).setText("另一条线");
    formButton("添加");
    click("连线");
    graphGesture(.16f, .5f, .16f, .5f);
    click("反向");
    click("去箭头");
    waitFor("加箭头");
    click("撤销");
    click("重做");
    click("撤销");
    graphGesture(.33f, .5f, .33f, .5f);
    click("编辑连线");
    ((EditText) modal("可选，例如 是、否")).setText("因果");
    formButton("保存");
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(850));
    waitFor("已保存");
    a.storage.deny = true;
    click("重命名图谱");
    ((EditText) modal("图名")).setText("重命名后");
    formButton("保存");
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(850));
    waitFor("未保存，点此重试");
    a.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));
    idle();
    waitFor("有改动未写入，请重新解锁并检查。");
    a.storage.deny = false;
    type("输入主密钥", TEST);
    click("解锁");
    waitFor("重命名后");
    click("未保存，点此重试");
    waitFor("已保存");
    click("返回");
    waitFor("打开思维导图，重命名后");
    try (ink.suibi.domain.Book book =
        new ink.suibi.domain.Book(
            ink.suibi.vault.EncryptedStore.unlock(a.storage, TEST.toCharArray()))) {
      ink.suibi.domain.Diagram diagram =
          book.diagrams(book.sections().get(0).id, false).get(0).diagram;
      assertEquals(2, diagram.nodes.size());
      ink.suibi.domain.Diagram.Edge link = diagram.edges.values().iterator().next();
      assertTrue(link.directed);
      assertEquals("因果", link.text);
      assertEquals("另一条线", diagram.nodes.get(link.to).text);
    }
  }

  private void enterDatum(String name, String number, boolean existing) {
    ((EditText) modal("名称，例如周一")).setText(name);
    ((EditText) modal("数值")).setText(number);
    formButton(existing ? "保存" : "添加");
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(95));
    get("图谱画布").draw(new android.graphics.Canvas());
  }

  @Test
  public void chartsEditChangeStyleAndRecover() throws Exception {
    createEmptySection();
    click("分区图谱");
    createGraph("起伏", "图表");
    assertTrue(get("柱状图").isSelected());
    tapVisible("添加数据");
    enterDatum("第一天", "-3.5", false);
    tapVisible("折线图");
    assertTrue(get("折线图").isSelected());
    tapVisible("饼图");
    assertTrue(get("折线图").isSelected());
    tapVisible("编辑");
    enterDatum("第一天", "2.5", true);
    tapVisible("添加");
    enterDatum("第二天", "7.5", false);
    tapVisible("前移");
    waitFor("后移");
    tapVisible("饼图");
    assertTrue(get("饼图").isSelected());
    get("图谱画布").draw(new android.graphics.Canvas());
    click("删除");
    formButton("移除");
    click("撤销");
    a.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));
    idle();
    waitFor("解锁随笔库");
    unlockExisting();
    click("周末记事，0 篇随笔");
    click("分区图谱");
    waitFor("饼图  ·  2 项数据");
    tapVisible("打开图表，起伏");
    assertTrue(get("饼图").isSelected());
    click("折线图");
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(150));
    get("图谱画布").draw(new android.graphics.Canvas());
    graphGesture(.4f, .5f, .4f, .5f);
    click("编辑");
    assertEquals("第二天", ((EditText) modal("名称，例如周一")).getText().toString());
    assertEquals("7.5", ((EditText) modal("数值")).getText().toString());
    formButton("取消");
    click("返回");
    waitFor("折线图  ·  2 项数据");
  }

  private void tapTable(int row, int column, int height, int width) throws Exception {
    waitFor("图谱画布");
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(100));
    View v = get("图谱画布");
    float density = v.getResources().getDisplayMetrics().density;
    v.draw(new android.graphics.Canvas());
    float zoom =
        Float.parseFloat(((TextView) get("恢复原始比例")).getText().toString().replace("%", "")) / 100;
    float x =
        .5f
            + ((column < 0 ? 18 : 36 + 112 * column + 56) - (36 + 112 * width) * .5f)
                * density
                * zoom
                / v.getWidth();
    float y =
        .5f
            + ((row < 0 ? 23 : 46 + 52 * row + 26) - (46 + 52 * height) * .5f)
                * density
                * zoom
                / v.getHeight();
    assertTrue(x >= 0 && x <= 1 && y >= 0 && y <= 1);
    graphGesture(x, y, x, y);
  }

  private void enterCell(String value) {
    ((EditText) modal("单元格内容")).setText(value);
    formButton("保存");
    idle();
  }

  @Test
  public void tableCellsRowsColumnsAndUnlock() throws Exception {
    createEmptySection();
    tapVisible("分区图谱");
    tapVisible("新建图");
    type("图名，例如时间图、线索图", "日常记录");
    tapVisible("图表");
    tapVisible("表格");
    assertTrue(get("表格").isSelected());
    tapVisible("创建并打开");
    waitFor("添加行");
    tapTable(0, 0, 3, 3);
    enterCell("001");
    tapTable(0, 1, 3, 3);
    enterCell("2.50");
    tapTable(0, 2, 3, 3);
    enterCell("早晨\n有雨 🌧");
    tapTable(-1, 2, 3, 3);
    tapVisible("改列名");
    ((EditText) modal("列名")).setText("天气");
    formButton("保存");
    click("完成");
    tapVisible("添加行");
    tapTable(0, -1, 4, 3);
    click("下移");
    click("完成");
    tapVisible("添加列");
    ((EditText) modal("列名")).setText("地点");
    formButton("保存");
    tapVisible("查看全图");
    tapTable(-1, 3, 4, 4);
    click("删除列");
    formButton("删除");
    click("撤销");
    a.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));
    idle();
    waitFor("解锁随笔库");
    unlockExisting();
    click("周末记事，0 篇随笔");
    click("分区图谱");
    waitFor("表格  ·  4 行 4 列");
    tapVisible("打开图表，日常记录");
    tapVisible("查看全图");
    tapTable(1, 2, 4, 4);
    assertEquals("早晨\n有雨 🌧", ((EditText) modal("单元格内容")).getText().toString());
    formButton("取消");
    click("折线图");
    assertTrue(get("折线图").isSelected());
    click("返回");
    waitFor("折线图  ·  1 项数据");
    try (ink.suibi.domain.Book book =
        new ink.suibi.domain.Book(
            ink.suibi.vault.EncryptedStore.unlock(a.storage, TEST.toCharArray()))) {
      ink.suibi.domain.Chart chart =
          book.diagrams(book.sections().get(0).id, false).get(0).diagram.chart;
      assertEquals("001", chart.data.get(0).label);
      assertEquals("2.50", chart.data.get(0).number());
      assertEquals("天气", chart.table.columns.get(2).name);
      assertEquals("地点", chart.table.columns.get(3).name);
      assertEquals(4, chart.table.rows.size());
    }
  }

  @Test
  public void tableFromChartKeepsTextAndSupportsPan() throws Exception {
    createEmptySection();
    click("分区图谱");
    createGraph("表格切换", "图表");
    click("添加数据");
    enterDatum("星期一", "7", false);
    tapVisible("表格");
    tapTable(0, 1, 1, 3);
    assertEquals("7", ((EditText) modal("单元格内容")).getText().toString());
    enterCell("暂时待定");
    click("柱状图");
    assertTrue(get("表格").isSelected());
    tapTable(0, 1, 1, 3);
    enterCell("-5");
    click("饼图");
    assertTrue(get("表格").isSelected());
    click("柱状图");
    assertTrue(get("柱状图").isSelected());
    click("表格");
    tapTable(0, -1, 1, 3);
    click("删除行");
    formButton("删除");
    click("撤销");
    click("浏览模式");
    graphGesture(.5f, .5f, .28f, .25f);
    click("放大");
    click("查看全图");
    tapTable(0, 1, 1, 3);
    assertFalse(modal("-5") instanceof EditText);
    formButton("完成");
    click("回到编辑");
    tapTable(0, 1, 1, 3);
    assertEquals("-5", ((EditText) modal("单元格内容")).getText().toString());
    a.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));
    idle();
    waitFor("解锁随笔库");
    assertFalse(org.robolectric.shadows.ShadowDialog.getLatestDialog().isShowing());
  }

  @Test
  public void countChaptersReadAndRestore() throws Exception {
    createEmptySection();
    String raw = "# 开篇\n\n**青山** 和 [海](https://example.com)\n\n## 次节\n\n夏夜";
    tapVisible("写随笔");
    type("标题（可选）", "雾中");
    type("写下此刻的想法…", raw);
    waitFor("10 字");
    tapVisible("Markdown 阅读");
    String visible = ink.suibi.text.Reading.parse(raw).text;
    waitFor(visible);
    assertFalse(get(visible) instanceof EditText);
    assertNull(get(raw));
    click("编辑");
    assertEquals(raw, body().getText().toString());
    click("完成");
    waitFor("共 10 字");
    click("写随笔");
    type("标题（可选）", "倒影");
    type("写下此刻的想法…", "三只鸟");
    click("完成");
    waitFor("共 13 字");
    tapVisible("分区索引");
    waitFor("2 章  ·  13 字  ·  0 张图谱");
    assertTrue(get("来源").isSelected());
    tapVisible("展开小节，雾中");
    waitFor("跳转到，次节");
    waitFor("4 字");
    tapVisible("跳转到，次节");
    waitFor(visible);
    click("返回");
    waitFor("分区索引");
    waitFor("跳转到，次节");
    click("创建顺序");
    click("按标题");
    waitFor("最近修改");
    click("倒影");
    click("编辑");
    click("移到回收站");
    org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog().getButton(-1).performClick();
    waitFor("1 章  ·  10 字  ·  0 张图谱");
    click("返回");
    click("本分区回收站");
    click("恢复");
    waitFor("回收站是空的");
    click("返回");
    waitFor("共 13 字");
    click("返回");
    waitFor("2 篇随笔  ·  13 字");
    a.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));
    idle();
    unlockExisting();
    waitFor("2 篇随笔  ·  13 字");
  }

  @Test
  @Config(qualifiers = "zh-rCN-w320dp-h640dp-normal-port-xhdpi")
  public void compactInkTourAndWritingActions() throws Exception {
    tapVisible("芦苇松石，轻点换景");
    waitFor("远山与鲲，轻点换景");
    tapVisible("远山与鲲，轻点换景");
    waitFor("水镇炊烟，轻点换景");
    tapVisible("打开已有随笔库");
    assertEquals(
        Intent.ACTION_OPEN_DOCUMENT_TREE, shadowOf(a).getNextStartedActivity().getAction());
    createEmptySection();
    tapVisible("分区索引");
    tapVisible("条目");
    tapVisible("查看来源");
    tapVisible("返回");
    tapVisible("写随笔");
    type("标题（可选）", "雨后");
    type("写下此刻的想法…", "水面又平静了。");
    tapVisible("完成");
    waitFor("1 篇随笔   ·   最近修改在前");
    tapVisible("雨后");
    tapVisible("Markdown 阅读");
    waitFor("水面又平静了。");
  }

  @Test
  public void readOnlyReasonAndVerifiedCopyLeaveOriginalUnchanged() throws Exception {
    try (ink.suibi.domain.Book fixture =
        new ink.suibi.domain.Book(
            ink.suibi.vault.EncryptedStore.create(a.storage, TEST.toCharArray()))) {
      fixture.section(BookTest.a, "走访");
      fixture.save(BookTest.a, BookTest.note, "旧日记", "保留原文");
    }
    Files.write(file, new byte[] {0, 0, 0}, StandardOpenOption.APPEND);
    byte[] original = Files.readAllBytes(file);
    a.destination = new RotationTest.Fileset(Files.createTempDirectory("suibi-recovery-ui"));
    try {
      a.selected(false);
      idle();
      unlockExisting();
      waitFor("只读  ·  第 3 条记录 · 记录未写完整");
      assertNull(get("新建分区"));
      tapVisible("查看原因");
      click("选择另一个文件夹");
      a.copyFolder("Test");
      waitFor("请选择原库以外的文件夹");
      click("选择另一个文件夹");
      a.copyFolder("Copy");
      waitFor("Documents/Copy/vault.enc");
      type("输入原主密钥", "错误的密钥000");
      click("创建加密副本");
      waitFor("原主密钥不正确，未创建副本");
      assertFalse(a.destination.exists(ink.suibi.vault.VaultDirectory.Slot.CURRENT));
      type("输入原主密钥", TEST);
      click("创建加密副本");
      waitFor("副本已校验，原库未改动。请用原主密钥打开副本并核对内容。");
      unlockExisting();
      assertNull(get("查看原因"));
      tapVisible("走访，1 篇随笔");
      tapVisible("旧日记");
      waitFor("保留原文");
      type("写下此刻的想法…", "在副本里继续");
      click("完成");
      waitFor("1 篇随笔   ·   最近修改在前");
      assertArrayEquals(original, Files.readAllBytes(file));
    } finally {
      a.destination.dispose();
    }
  }

  @Test
  public void plainWritingHasASourceWithoutMarksOrSections() throws Exception {
    createEmptySection();
    click("写随笔");
    type("标题（可选）", "周记");
    type("写下此刻的想法…", "下周再访，记得带上旧照片。");
    click("完成");
    // The title is already visible in the editor while the first write is still pending.
    waitFor("1 篇随笔   ·   最近修改在前");
    byte[] saved = Files.readAllBytes(file);
    tapVisible("分区索引");
    assertTrue(get("来源").isSelected());
    assertTrue(get("来源").getLeft() < get("条目").getLeft());
    tapVisible("周记");
    waitFor("下周再访，记得带上旧照片。");
    click("返回");
    tapVisible("条目");
    waitFor("还没有条目");
    assertNull(get("周记"));
    tapVisible("查看来源");
    tapVisible("周记");
    click("返回");
    assertTrue(get("来源").isSelected());
    assertArrayEquals(saved, Files.readAllBytes(file));
  }

  @Test
  public void inferredContactUsesNeutralLabelAndExplicitHeadingKeepsItsKind() throws Exception {
    createEmptySection();
    click("写随笔");
    type("标题（可选）", "采访通讯录");
    String raw =
        "## 【线索】旧照片\n\n待核对。\n\n|编号|姓名|负责|\n|---|---|---|\n" + "|0017|林夕|采访|\n|0081|林夕|摄影|\n";
    type("写下此刻的想法…", raw);
    click("完成");
    waitFor("采访通讯录");
    tapVisible("分区索引");
    tapVisible("条目");
    waitFor("表格行");
    waitFor("线索");
    assertNull(get("角色"));
    assertNull(get("筛选角色"));
    tapVisible("旧照片");
    waitFor("类型来自小节标题");
    tapVisible("返回条目");
    tapVisible("推断类型");
    tapVisible("筛选角色");
    assertNull(get("旧照片"));
    String location = "采访通讯录  ·  表 1 · 第 2 行  ·  编号 0081";
    tapVisible(location);
    waitFor("根据表头推断为「角色」");
    waitFor("摄影");
    assertNull(get("采访"));
    tapVisible("定位原文");
    waitFor(ink.suibi.text.Reading.parse(raw).text);
    click("返回");
    waitFor(location);
    assertTrue(get("条目").isSelected());
    assertTrue(get("筛选角色").isSelected());
    tapVisible("收起推断类型");
    waitFor("旧照片");
    assertNull(get("筛选角色"));
  }

  @Test
  public void markTypeStartsFoldedAndCanBeSavedWithoutOpening() throws Exception {
    createEmptySection();
    click("写随笔");
    type("标题（可选）", "读书笔记");
    type("写下此刻的想法…", "记下这一句");
    body().setSelection(0, 5);
    tapVisible("标记索引");
    android.app.Dialog d = org.robolectric.shadows.ShadowDialog.getLatestDialog();
    assertNull(find(d.getWindow().getDecorView(), "角色"));
    assertNotNull(modal("展开类型，其他"));
    ((EditText) modal("索引名称")).setText("摘录");
    formButton("保存索引");
    click("完成");
    click("分区索引");
    tapVisible("条目");
    tapVisible("摘录");
    waitFor("其他");
    waitFor("已手动标记");
    tapVisible("定位原文");
    tapVisible("标记索引");
    formButton("展开类型，其他");
    assertTrue(modal("其他").isSelected());
    formButton("伏笔");
    assertNotNull(modal("展开类型，伏笔"));
    formButton("保存索引");
    click("完成");
    waitFor("筛选伏笔");
    assertNull(get("筛选其他"));
    tapVisible("摘录");
    tapVisible("定位原文");
    tapVisible("标记索引");
    assertNotNull(modal("展开类型，伏笔"));
    formButton("移除标记");
    click("完成");
    waitFor("还没有条目");
    click("查看来源");
    click("读书笔记");
    waitFor("记下这一句");
  }

  @Test
  public void localMarkdownImportAndCancelOnLock() throws Exception {
    createEmptySection();
    tapVisible("分区索引");
    tapVisible("导入 Markdown");
    Intent intent = shadowOf(a).getNextStartedActivity();
    assertEquals(Intent.ACTION_OPEN_DOCUMENT, intent.getAction());
    assertTrue(intent.getBooleanExtra(Intent.EXTRA_LOCAL_ONLY, false));
    assertTrue((intent.getFlags() & Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION) == 0);
    assertEquals(
        "primary:Download",
        android.provider.DocumentsContract.getDocumentId(
            intent.getParcelableExtra(android.provider.DocumentsContract.EXTRA_INITIAL_URI)));
    assertFalse(
        ink.suibi.storage.MarkdownImport.local(Uri.parse("content://cloud/document/data.md")));
    Uri doc =
        Uri.parse(
            "content://com.android.externalstorage.documents/document/primary%3ADocuments%2Ffoo.md");
    assertTrue(MarkdownImport.local(doc));
    org.robolectric.fakes.RoboCursor c = new org.robolectric.fakes.RoboCursor();
    c.setColumnNames(
        java.util.Collections.singletonList(android.provider.OpenableColumns.DISPLAY_NAME));
    c.setResults(new Object[][] {{"原稿.md"}});
    shadowOf(a.getContentResolver()).setCursor(doc, c);
    String raw = "# 星海\n\n**沿岸**";
    shadowOf(a.getContentResolver())
        .registerInputStreamSupplier(
            doc,
            () ->
                new java.io.ByteArrayInputStream(
                    raw.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    a.markdown(doc);
    waitFor("原稿");
    waitFor("星海\n\n沿岸");
    click("编辑");
    assertEquals(raw, body().getText().toString());
    click("完成");
    waitFor("1 章  ·  4 字  ·  0 张图谱");
    click("导入 Markdown");
    a.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));
    idle();
    a.markdown(doc);
    idle();
    waitFor("解锁随笔库");
    assertNull(get("原稿"));
    unlockExisting();
    click("周末记事，1 篇随笔");
    click("原稿");
    assertEquals(raw, body().getText().toString());
    assertFalse(
        new String(Files.readAllBytes(file), java.nio.charset.StandardCharsets.UTF_8)
            .contains("沿岸"));
  }

  @Test
  public void localFileSourcesAndDeniedImportsPreserveExistingChapters() throws Exception {
    assertTrue(
        MarkdownImport.local(
            Uri.parse("content://com.android.providers.downloads.documents/document/msf%3A14")));
    assertTrue(
        MarkdownImport.local(
            Uri.parse("content://com.android.providers.media.documents/document/document%3A14")));
    assertTrue(MarkdownImport.local(Uri.parse("content://media/external/file/14")));
    for (String path :
        new String[] {
          "file:///sdcard/Download/x.md",
          "https://media/external/file/14",
          "content://com.android.externalstorage.documents/document/removable%3Afile.md",
          "content://com.android.providers.downloads.documents/root/downloads",
          "content://media/picker/0/cloud",
          "content://media/external/file",
          "content://media/external/file/name.md",
          "content://media.fake/external/file/14"
        }) assertFalse(path, MarkdownImport.local(Uri.parse(path)));
    createEmptySection();
    click("写随笔");
    type("标题（可选）", "周记");
    type("写下此刻的想法…", "已保存的原文");
    click("完成");
    waitFor("1 篇随笔   ·   最近修改在前");
    byte[] initial = Files.readAllBytes(file);
    click("分区索引");
    click("导入 Markdown");
    a.markdown(null);
    a.markdown(Uri.parse("content://cloud/document/test.md"));
    idle();
    assertArrayEquals(initial, Files.readAllBytes(file));
    click("导入 Markdown");
    a.markdown(Uri.parse("content://cloud/document/test.md"));
    awaitMessage("无法确认文件来自本机");
    Uri selected = Uri.parse("content://media/external_primary/downloads/128");
    org.robolectric.fakes.RoboCursor c = new org.robolectric.fakes.RoboCursor();
    c.setColumnNames(
        java.util.Collections.singletonList(android.provider.OpenableColumns.DISPLAY_NAME));
    c.setResults(new Object[][] {{"周记.md"}});
    shadowOf(a.getContentResolver()).setCursor(selected, c);
    shadowOf(a.getContentResolver())
        .registerInputStreamSupplier(
            selected,
            () -> {
              throw new SecurityException("provider information");
            });
    click("导入 Markdown");
    a.markdown(selected);
    awaitMessage("未获得读取权限");
    shadowOf(a.getContentResolver())
        .registerInputStreamSupplier(
            selected,
            () ->
                new java.io.InputStream() {
                  public int read() throws IOException {
                    throw new IOException("provider details must not appear in the message");
                  }
                });
    click("导入 Markdown");
    a.markdown(selected);
    awaitMessage("文件读取失败");
    assertFalse(
        String.valueOf(org.robolectric.shadows.ShadowToast.getTextOfLatestToast())
            .contains("provider"));
    shadowOf(a.getContentResolver())
        .registerInputStreamSupplier(
            selected, () -> new java.io.ByteArrayInputStream(new byte[] {(byte) 0xff}));
    click("导入 Markdown");
    a.markdown(selected);
    awaitMessage("UTF-8");
    assertArrayEquals(initial, Files.readAllBytes(file));
    String raw = "## 【线索】旧照片";
    shadowOf(a.getContentResolver())
        .registerInputStreamSupplier(
            selected,
            () ->
                new java.io.ByteArrayInputStream(
                    raw.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    click("导入 Markdown");
    a.markdown(selected);
    waitFor("【线索】旧照片");
    click("返回");
    waitFor("展开小节，周记");
    tapVisible("条目");
    waitFor("旧照片");
    tapVisible("来源");
    tapVisible("周记");
    waitFor("已保存的原文");
  }

  private void awaitMessage(String part) throws Exception {
    for (int i = 0; i < 150; i++) {
      idle();
      if (String.valueOf(org.robolectric.shadows.ShadowToast.getTextOfLatestToast()).contains(part))
        return;
      Thread.sleep(20);
    }
    fail(
        "Expected " + part + ", saw " + org.robolectric.shadows.ShadowToast.getTextOfLatestToast());
  }

  @Test
  public void sessionResolvesOnlyLiveTargetsAndImportsNewDocuments() throws Exception {
    java.util.UUID section = java.util.UUID.randomUUID(), doc = java.util.UUID.randomUUID();
    try (ink.suibi.library.LibrarySession session =
        new ink.suibi.library.LibrarySession(
            a.storage, TEST.toCharArray(), true, file.toString())) {
      session.book.section(section, "工作");
      ink.suibi.domain.Record chapter =
          new ink.suibi.domain.Record(section, doc, "名单", "|姓名|\n|---|\n|小吴|", 1, false);
      session.addChapter(chapter);
      ink.suibi.index.Entry.Ref ref = session.index().markdownRow(section, doc, 1, 1).ref;
      assertSame(session.book.get(section, doc), session.resolve(section, ref).document);
      assertNull(session.resolve(java.util.UUID.randomUUID(), ref));
      byte[] saved = Files.readAllBytes(file);
      assertThrows(IllegalArgumentException.class, () -> session.addChapter(chapter));
      assertArrayEquals(saved, Files.readAllBytes(file));
      session.commit(new ink.suibi.domain.Record(section, doc, "名单", "已修改", 2, false), false);
      assertNull(session.resolve(section, ref));
      session.commit(chapter, false);
      assertNotNull(session.resolve(section, ref));
      session.commit(chapter, true);
      assertNull(session.resolve(section, ref));
      session.book.trash(section, doc, false);
      assertNotNull(session.resolve(section, ref));
    }
  }

  @Test
  public void keyChangeRequiresOldAndPreservesDocuments() throws Exception {
    RotationTest.Fileset dir = new RotationTest.Fileset(Files.createTempDirectory("ui-key-test"));
    try {
      a.storage = dir.file(ink.suibi.vault.VaultDirectory.Slot.CURRENT, true);
      createEmptySection();
      click("写随笔");
      type("标题（可选）", "书签");
      type("写下此刻的想法…", "天光");
      click("完成");
      waitFor("共 2 字");
      click("返回");
      tapVisible("修改密钥");
      String replacement = RotationTest.NEW_KEY;
      type("当前主密钥", "wrong-key");
      type("新密钥，至少 8 个非空白字符", replacement);
      type("再次输入新密钥", replacement + "q");
      tapVisible("确认修改密钥");
      waitFor("两次输入的新密钥不一致");
      type("再次输入新密钥", replacement);
      click("确认修改密钥");
      waitFor("当前主密钥不正确，请重新输入");
      type("当前主密钥", TEST);
      type("新密钥，至少 8 个非空白字符", replacement);
      type("再次输入新密钥", replacement);
      click("确认修改密钥");
      waitFor("主密钥已修改，请用新密钥解锁");
      type("输入主密钥", TEST);
      click("解锁");
      waitFor("密钥不正确或文件头损坏，请重试。");
      type("输入主密钥", replacement);
      click("解锁");
      click("周末记事，1 篇随笔");
      click("书签");
      assertEquals("天光", body().getText().toString());
      click("完成");
      click("返回");
      click("修改密钥");
      type("当前主密钥", replacement);
      a.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));
      idle();
      waitFor("解锁随笔库");
      assertNull(get("当前主密钥"));
    } finally {
      dir.dispose();
    }
  }

  @Test
  public void indexOpensGraphAndMaintainsIsolation() throws Exception {
    createEmptySection();
    click("分区图谱");
    createGraph("人物图", "思维导图");
    click("返回");
    waitFor("人物图");
    click("返回");
    click("分区索引");
    waitFor("0 章  ·  0 字  ·  1 张图谱");
    assertTrue(get("来源").isSelected());
    click("人物图");
    waitFor("图谱画布");
    click("返回");
    waitFor("分区索引");
    click("返回");
    click("返回");
    click("新建分区");
    type("例如，生活随记", "另一分区");
    click("创建分区");
    click("分区索引");
    waitFor("0 章  ·  0 字  ·  0 张图谱");
    assertNull(get("人物图"));
  }

  @Test
  public void readingLongDraftIgnoresStaleContent() throws Exception {
    createEmptySection();
    click("写随笔");
    type("标题（可选）", "夏至");
    String raw =
        "# 一\n\n"
            + String.join("", java.util.Collections.nCopies(340, "沿江向东走。\n"))
            + "\n## 终章\n\n星河";
    type("写下此刻的想法…", raw);
    click("Markdown 阅读");
    waitFor(ink.suibi.text.Reading.parse(raw).text);
    click("编辑");
    assertEquals(raw, body().getText().toString());
    type("写下此刻的想法…", raw + "残月");
    click("Markdown 阅读");
    a.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));
    idle();
    waitFor("解锁随笔库");
    assertNull(get("夏至"));
    assertNull(get("编辑"));
    unlockExisting();
    click("周末记事，1 篇随笔");
    click("分区索引");
    assertTrue(get("来源").isSelected());
    click("展开小节，夏至");
    click("跳转到，终章");
    waitFor(ink.suibi.text.Reading.parse(raw + "残月").text);
    click("编辑");
    assertEquals(raw + "残月", body().getText().toString());
  }

  @Test
  public void readingDoesNotRewriteInlinePhotos() throws Exception {
    createEmptySection();
    click("写随笔");
    type("标题（可选）", "海岸");
    type("写下此刻的想法…", "**灯塔**");
    body().setSelection(body().length());
    image("插入图片");
    waitImages(1);
    String raw = body().getText().toString();
    click("Markdown 阅读");
    String rendered = ink.suibi.text.Reading.parse(raw).text;
    waitFor(rendered);
    android.text.Spanned spans = (android.text.Spanned) ((TextView) get(rendered)).getText();
    assertEquals(1, spans.getSpans(0, spans.length(), ink.suibi.ui.InlineImage.class).length);
    click("编辑");
    assertEquals(raw, body().getText().toString());
    assertEquals(1, images());
    click("完成");
    waitFor("共 2 字");
  }

  @Test
  public void passageIndexMovesWithEditsAndIsRemovedWithText() throws Exception {
    createEmptySection();
    click("写随笔");
    type("标题（可选）", "初遇");
    type("写下此刻的想法…", "甲铜铃又响了乙");
    body().setSelection(1, 6);
    tapVisible("标记索引");
    formButton("展开类型，其他");
    formButton("伏笔");
    ((EditText) modal("索引名称")).setText("旧钟楼");
    ((EditText) modal("别名，用逗号分隔")).setText("钟声，夜半");
    formButton("保存索引");
    body().getText().insert(0, "前言");
    click("完成");
    waitFor("初遇");
    a.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));
    idle();
    unlockExisting();
    click("周末记事，1 篇随笔");
    click("分区索引");
    tapVisible("条目");
    tapVisible("筛选伏笔");
    tapVisible("旧钟楼");
    waitFor("别名  钟声、夜半");
    waitFor("铜铃又响了");
    assertNull(get("前言甲铜铃又响了乙"));
    tapVisible("定位原文");
    assertEquals(3, body().getSelectionStart());
    assertEquals(8, body().getSelectionEnd());
    body().getText().delete(3, 8);
    click("完成");
    waitFor("还没有条目");
    assertNull(get("旧钟楼"));
    tapVisible("查看来源");
    waitFor("初遇");
  }

  @Test
  public void tableIndexFollowsSelectedRowAndColumn() throws Exception {
    createEmptySection();
    click("分区图谱");
    click("新建图");
    type("图名，例如时间图、线索图", "档案");
    click("图表");
    click("表格");
    click("创建并打开");
    waitFor("添加行");
    tapTable(0, 0, 3, 3);
    enterCell("R17");
    tapTable(0, 1, 3, 3);
    enterCell("林夕");
    tapTable(0, 2, 3, 3);
    enterCell("守桥人");
    tapTable(-1, 1, 3, 3);
    tapVisible("索引列");
    formButton("展开类型，其他");
    formButton("角色");
    formButton("保存索引");
    tapTable(0, -1, 3, 3);
    tapVisible("标记索引");
    formButton("展开类型，其他");
    formButton("角色");
    ((EditText) modal("别名，用逗号分隔")).setText("小林");
    formButton("保存索引");
    click("下移");
    click("删除行");
    formButton("删除");
    click("撤销");
    click("返回");
    waitFor("共 1 张图");
    click("返回");
    click("分区索引");
    tapVisible("条目");
    tapVisible("筛选角色");
    tapVisible("林夕");
    waitFor("档案  ·  第 2 行");
    waitFor("别名  小林");
    waitFor("守桥人");
    click("定位原文");
    waitFor("上移");
    get("图谱画布").draw(new android.graphics.Canvas());
    click("上移");
    click("返回");
    waitFor("档案  ·  第 1 行");
    assertNull(get("档案  ·  第 2 行"));
  }

  @Test
  public void indexMarkupOnMapAndDialogPrivacy() throws Exception {
    createEmptySection();
    click("分区图谱");
    createGraph("城门", "思维导图");
    graphGesture(.5f, .5f, .5f, .5f);
    click("标记索引");
    formButton("展开类型，其他");
    formButton("地点");
    ((EditText) modal("索引名称")).setText("北门");
    formButton("保存索引");
    click("返回");
    waitFor("共 1 张图");
    click("返回");
    click("分区索引");
    tapVisible("条目");
    click("北门");
    waitFor("城门");
    click("定位原文");
    waitFor("加分支");
    tapVisible("标记索引");
    assertNotNull(modal("展开类型，地点"));
    assertEquals("北门", ((EditText) modal("索引名称")).getText().toString());
    android.app.Dialog d = org.robolectric.shadows.ShadowDialog.getLatestDialog();
    a.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));
    idle();
    waitFor("解锁随笔库");
    assertFalse(d.isShowing());
    assertNull(get("北门"));
  }
}
