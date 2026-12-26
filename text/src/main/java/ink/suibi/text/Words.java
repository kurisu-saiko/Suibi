package ink.suibi.text;

/** CJK syllables/ideographs count singly. A run of other letters or digits counts as a word. */
public final class Words {
  private Words() {}

  public static int count(CharSequence text) {
    return count(text, 0, text.length());
  }

  static int count(CharSequence text, int start, int end) {
    int total = 0;
    boolean inWord = false;
    for (int i = start; i < end; ) {
      int ch = Character.codePointAt(text, i);
      i += Character.charCount(ch);
      if (Character.isLetterOrDigit(ch)) {
        Character.UnicodeScript script = Character.UnicodeScript.of(ch);
        boolean single =
            script == Character.UnicodeScript.HAN
                || script == Character.UnicodeScript.HANGUL
                || script == Character.UnicodeScript.HIRAGANA
                || script == Character.UnicodeScript.KATAKANA;
        if (single || !inWord) total++;
        inWord = !single;
      } else if (Character.getType(ch) != Character.NON_SPACING_MARK) inWord = false;
    }
    return total;
  }
}
