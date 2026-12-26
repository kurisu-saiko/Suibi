package ink.suibi.vault;

/**
 * One policy for creation and replacement. Existing credentials are always accepted for unlocking.
 */
public final class Passphrases {
  private Passphrases() {}

  public static boolean valid(CharSequence text) {
    int n = 0;
    for (int i = 0; i < text.length(); ) {
      int c = Character.codePointAt(text, i);
      i += Character.charCount(c);
      if (c >= 0xd800 && c <= 0xdfff) return false;
      if (!Character.isWhitespace(c) && !Character.isSpaceChar(c)) n++;
    }
    return n >= 8;
  }
}
