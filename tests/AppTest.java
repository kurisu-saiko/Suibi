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
    click("立即锁定");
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
    click("立即锁定");
    waitFor("解锁随笔库");
    assertNull(get("第一篇"));
  }
}
