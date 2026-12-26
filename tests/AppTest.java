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

    @Override
    protected Storage locate(Uri uri, boolean create) throws IOException {
      return storage;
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
    java.awt.image.BufferedImage pixels =
        new java.awt.image.BufferedImage(64, 32, java.awt.image.BufferedImage.TYPE_INT_RGB);
    for (int i = 0; i < 64; i++) pixels.setRGB(i, i % 32, 0xffbce3ff);
    java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
    javax.imageio.ImageIO.write(pixels, "jpg", out);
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
}
