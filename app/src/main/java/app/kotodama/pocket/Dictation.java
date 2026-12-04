package app.kotodama.pocket;

/** Runs the two provider stages and preserves the transcript when cleanup fails. */
final class Dictation {
  interface Provider {
    String transcribe(String key, byte[] clip) throws Exception;

    String clean(String key, String raw) throws Exception;
  }

  interface Progress {
    boolean beginCleanup();
  }

  static final class Result {
    final String text;
    final boolean rawOnly;

    Result(String text, boolean rawOnly) {
      this.text = text;
      this.rawOnly = rawOnly;
    }
  }

  static Provider groq(Models models) {
    return new Provider() {
      public String transcribe(String key, byte[] clip) throws Exception {
        return Groq.transcribe(key, clip, models.speech);
      }

      public String clean(String key, String raw) throws Exception {
        return Groq.clean(key, raw, models.cleanup);
      }
    };
  }

  static Result run(Provider provider, String key, byte[] audio, Progress progress)
      throws Exception {
    String raw = provider.transcribe(key, audio);
    if (raw.isEmpty() || !progress.beginCleanup()) return new Result("", false);
    try {
      String cleaned = provider.clean(key, raw);
      if (!cleaned.isEmpty()) return new Result(cleaned, false);
    } catch (Exception unavailable) {
      // Speech recognition succeeded. The editor can still use the raw text.
    }
    return new Result(raw, true);
  }
}
