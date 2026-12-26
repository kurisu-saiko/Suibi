package ink.suibi.ui.reading;

import android.os.Handler;
import android.os.Looper;
import ink.suibi.text.Reading;
import java.util.concurrent.Executor;
import java.util.function.Consumer;

/** Per editor. Only the most recent request can reach the view, including after a lock. */
public final class ReadingLoader {
  private final Executor worker;
  private final Handler main = new Handler(Looper.getMainLooper());
  private volatile int generation;
  private int cachedRevision = -1;
  private Reading cached;

  public ReadingLoader(Executor worker) {
    this.worker = worker;
  }

  public void invalidate() {
    generation++;
    cached = null;
    main.removeCallbacksAndMessages(null);
  }

  public void load(int revision, String source, Consumer<Reading> deliver) {
    if (cached != null && cachedRevision == revision) {
      deliver.accept(cached);
      return;
    }
    int ticket = ++generation;
    if (source.length() < 1800) {
      accept(revision, Reading.parse(source), deliver);
    } else
      worker.execute(
          () -> {
            if (generation != ticket) return;
            Reading reading = Reading.parse(source);
            if (generation == ticket)
              main.post(
                  () -> {
                    if (generation == ticket) accept(revision, reading, deliver);
                  });
          });
  }

  private void accept(int revision, Reading reading, Consumer<Reading> deliver) {
    cached = reading;
    cachedRevision = revision;
    deliver.accept(reading);
  }
}
