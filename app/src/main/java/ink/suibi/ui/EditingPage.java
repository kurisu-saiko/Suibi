package ink.suibi.ui;

import android.view.View;
import ink.suibi.domain.Record;

/** Shared lifecycle for private editors and the encrypted interrupted-write draft. */
public interface EditingPage {
  View view();

  void back();

  void flush();

  Record detach();
}
