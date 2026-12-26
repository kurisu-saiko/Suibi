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

    void photo(Uri uri){
      onActivityResult(ink.suibi.ui.Photos.REQUEST,uri==null?Activity.RESULT_CANCELED:Activity.RESULT_OK,
        uri==null?null:new Intent().setData(uri));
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
    type("输入主密钥",TEST);
    click("解锁");
    waitFor("我的分区");
  }

  private void image(String action) throws Exception {
    click(action);
    Intent intent=shadowOf(a).getNextStartedActivity();
    assertEquals(Intent.ACTION_OPEN_DOCUMENT,intent.getAction());
    assertTrue(intent.getBooleanExtra(Intent.EXTRA_LOCAL_ONLY,false));
    assertEquals("image/*",intent.getType());
    Uri local=Uri.parse("content://com.android.providers.media.documents/document/image%3A125");
    java.awt.image.BufferedImage pixels=new java.awt.image.BufferedImage(64,32,java.awt.image.BufferedImage.TYPE_INT_RGB);
    for(int i=0;i<64;i++)pixels.setRGB(i,i%32,0xffbce3ff);
    java.io.ByteArrayOutputStream out=new java.io.ByteArrayOutputStream();
    javax.imageio.ImageIO.write(pixels,"jpg",out);
    byte[] jpg=out.toByteArray();
    shadowOf(a.getContentResolver()).registerInputStreamSupplier(local,()->new java.io.ByteArrayInputStream(jpg));
    a.photo(local);
    idle();
  }

  @Test public void themesWallpaperAndCover() throws Exception {
    createEmptySection();
    assertNull(get("立即锁定"));
    click("编辑分区");
    long original=Files.size(file);
    image("选择插画");
    waitFor("更换插画");
    click("返回");
    assertEquals(original,Files.size(file));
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
    int strength=((SeekBar)get("壁纸浓度")).getProgress()+5;
    assertNotEquals(25,strength);
    waitFor("壁纸浓度  "+strength+"%");
    tapVisible("深海蓝");
    assertTrue(get("深海蓝").isSelected());
    waitFor("更换壁纸");
    a.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));
    idle();
    assertNull(get("更换壁纸"));
    unlockExisting();
    click("主题与壁纸");
    assertTrue(get("深海蓝").isSelected());
    waitFor("壁纸浓度  "+strength+"%");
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
    assertFalse(a.getSharedPreferences("local",0).getAll().toString().contains("image%3A125"));
  }

  private EditText body(){
    return (EditText)get("写下此刻的想法…");
  }

  private int images(){
    android.text.Editable text=body().getText();
    return text.getSpans(0,text.length(),android.text.style.ReplacementSpan.class).length;
  }

  private void waitImages(int n)throws Exception{
    for(int i=0;i<190;i++){
      idle();
      if(images()==n)return;
      Thread.sleep(24);
    }
    fail("Expected "+n+" image(s), text is "+body().getText());
  }

  @Test public void inlinePicturesSurviveEditingLockAndTrash() throws Exception {
    createEmptySection();
    click("写随笔");
    type("标题（可选）","画册");
    type("写下此刻的想法…","山海");
    body().setSelection(1);
    image("插入图片");
    waitImages(1);
    assertEquals("山\n\ufffc\n海",body().getText().toString());
    body().setSelection(body().length());
    image("插入图片");
    waitImages(2);
    body().getText().insert(0,"🌕");
    String full=body().getText().toString();
    a.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));
    idle();
    unlockExisting();
    click("周末记事，1 篇随笔");
    click("画册");
    assertEquals(full,body().getText().toString());
    assertEquals(2,images());
    click("移到回收站");
    org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog().getButton(-1).performClick();
    waitFor("这里还没有随笔");
    click("本分区回收站");
    click("恢复");
    waitFor("回收站是空的");
    click("返回");
    click("画册");
    assertEquals(2,images());
    int first=body().getText().toString().indexOf('\ufffc');
    body().getText().delete(first,first+1);
    click("完成");
    waitFor("1 篇随笔   ·   最近修改在前");
    click("画册");
    assertEquals(1,images());
    assertNull(get("立即锁定"));
  }

  @Test public void drawerSwitchAndCancelPicker() throws Exception {
    createEmptySection();
    click("返回");
    click("新建分区");
    type("例如，生活随记","第二分区");
    click("创建分区");
    waitFor("这里还没有随笔");
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(150));
    long now=SystemClock.uptimeMillis();
    for(int i=0;i<=6;i++){
      MotionEvent e=MotionEvent.obtain(now,now+20*i,i==0?MotionEvent.ACTION_DOWN:
        i==6?MotionEvent.ACTION_UP:MotionEvent.ACTION_MOVE,tree().getWidth()*(.12f+i*.10f),tree().getHeight()*.47f,0);
      try{a.dispatchTouchEvent(e);}finally{e.recycle();}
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
    type("写下此刻的想法…","仍在原页");
    click("插入图片");
    controller.pause().stop();
    a.photo(null);
    controller.restart().start().resume().visible();
    waitFor("仍在原页");
    assertEquals(0,images());
    click("插入图片");
    a.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));
    idle();
    a.photo(Uri.parse("content://local/oldChoice"));
    waitFor("解锁随笔库");
    assertNull(get("仍在原页"));
  }

  @Test public void imageOnlyAndSecurePreview() throws Exception {
    createEmptySection();
    click("写随笔");
    image("插入图片");
    waitImages(1);
    waitFor("已保存");
    click("完成");
    waitFor("图片随笔");
    try(ink.suibi.vault.EncryptedStore store=ink.suibi.vault.EncryptedStore.unlock(a.storage,TEST.toCharArray());
        ink.suibi.domain.Book book=new ink.suibi.domain.Book(store)){
      java.util.UUID section=book.sections().get(0).id;
      ink.suibi.domain.Record note=book.list(section,false).get(0);
      byte[] bytes=store.picture(section,note.figures.get(0).image);
      android.graphics.Bitmap image=android.graphics.BitmapFactory.decodeByteArray(bytes,0,bytes.length);
      assertNotNull(image);
      assertEquals(64,image.getWidth());
      assertEquals(32,image.getHeight());
    }
    tapVisible("图片随笔");
    waitImages(1);
    shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(150));
    android.text.Layout layout=body().getLayout();
    int line=layout.getLineForOffset(body().getText().toString().indexOf('\ufffc'));
    float y=body().getTotalPaddingTop()+(layout.getLineTop(line)+layout.getLineBottom(line))*.5f-body().getScrollY();
    long now=SystemClock.uptimeMillis();
    for(int action:new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP}){
      MotionEvent event=MotionEvent.obtain(now,now+30*action,action,body().getWidth()/2f,y,0);
      try{body().dispatchTouchEvent(event);}finally{event.recycle();}
    }
    idle();
    android.app.AlertDialog dialog=org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
    assertNotNull(dialog);
    assertTrue(dialog.isShowing());
    assertTrue((dialog.getWindow().getAttributes().flags&WindowManager.LayoutParams.FLAG_SECURE)!=0);
    a.sendBroadcast(new Intent(Intent.ACTION_SCREEN_OFF));
    idle();
    waitFor("解锁随笔库");
    assertFalse(dialog.isShowing());
  }
}
