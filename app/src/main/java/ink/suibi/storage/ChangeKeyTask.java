package ink.suibi.storage;

import ink.suibi.vault.*;
import java.util.Arrays;

/**
 * Run on the vault's serialized writer. An installed replacement always invalidates the session.
 */
public final class ChangeKeyTask {
  public final boolean relock, success;
  public final String message;

  private ChangeKeyTask(boolean relock, boolean success, String message) {
    this.relock = relock;
    this.success = success;
    this.message = message;
  }

  public static ChangeKeyTask run(EncryptedStore store, char[] current, char[] next) {
    try {
      KeyChange.replace(store, current, next);
      return new ChangeKeyTask(true, true, "主密钥已修改，请用新密钥解锁");
    } catch (EncryptedStore.Locked e) {
      return new ChangeKeyTask(false, false, "当前主密钥不正确，请重新输入");
    } catch (KeyChange.CleanupNeeded e) {
      return new ChangeKeyTask(true, false, "新密钥已生效。旧密文 vault.rekey.old.enc 未能移除，请解锁确认数据后检查该文件。");
    } catch (KeyChange.InterruptedSwap e) {
      return new ChangeKeyTask(true, false, "文件替换中断，请保留目录内全部文件，重新打开原库并核对内容。");
    } catch (KeyChange.StaleFiles e) {
      return new ChangeKeyTask(false, false, "发现上次换密留下的 vault.rekey 文件。已停止修改，请先核对原库和临时文件。");
    } catch (Exception e) {
      return new ChangeKeyTask(false, false, "未能完成修改。请检查文件夹授权、可用空间和随笔库状态。");
    } finally {
      Arrays.fill(current, '\0');
      Arrays.fill(next, '\0');
    }
  }
}
