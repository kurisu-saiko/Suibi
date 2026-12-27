package ink.suibi.text;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.charset.*;
import java.util.Locale;

/** Decode one local file without interpreting HTML, resolving links, or modifying the source. */
public final class MarkdownFile {
  public static final int LIMIT = 4 * 1024 * 1024;
  public final String title, source;

  /** User-facing validation errors, distinct from arbitrary source stream failures. */
  public static final class Invalid extends IOException {
    private Invalid(String reason) {
      super(reason);
    }
  }

  private MarkdownFile(String title, String source) {
    this.title = title;
    this.source = source;
  }

  public static MarkdownFile read(String name, InputStream stream) throws IOException {
    String lower = name == null ? "" : name.toLowerCase(Locale.ROOT);
    if (!(lower.endsWith(".md") || lower.endsWith(".markdown")))
      throw new Invalid("请选择 .md 或 .markdown 文件");
    if (stream == null) throw new Invalid("无法读取所选文件");
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    byte[] buf = new byte[8192];
    int n;
    while ((n = stream.read(buf)) != -1) {
      if (out.size() + n > LIMIT) throw new Invalid("文件超过 4 MiB，请按章节拆分");
      out.write(buf, 0, n);
    }
    byte[] data = out.toByteArray();
    int skip =
        data.length >= 3
                && data[0] == (byte) 0xef
                && data[1] == (byte) 0xbb
                && data[2] == (byte) 0xbf
            ? 3
            : 0;
    String raw;
    try {
      raw =
          StandardCharsets.UTF_8
              .newDecoder()
              .decode(ByteBuffer.wrap(data, skip, data.length - skip))
              .toString();
    } catch (CharacterCodingException e) {
      throw new Invalid("请使用 UTF-8 编码的 Markdown 文件");
    }
    if (raw.indexOf(0) >= 0) throw new Invalid("无法识别此文本文件");
    String title = name.substring(0, name.lastIndexOf('.')).trim();
    return new MarkdownFile(title.isEmpty() ? "未命名章节" : title, raw);
  }
}
