package app.kotodama.pocket;

import android.content.Context;
import android.content.SharedPreferences;

final class Models {
  static final String WHISPER = "whisper-large-v3-turbo";
  static final String CLEANUP = "openai/gpt-oss-120b";
  final String speech;
  final String cleanup;

  Models(String speech, String cleanup) {
    this.speech = speech.trim().isEmpty() ? WHISPER : speech.trim();
    this.cleanup = cleanup.trim().isEmpty() ? CLEANUP : cleanup.trim();
  }

  static Models load(Context context) {
    SharedPreferences p = context.getSharedPreferences("models", 0);
    return new Models(p.getString("speech", WHISPER), p.getString("cleanup", CLEANUP));
  }

  void save(Context context) {
    context
        .getSharedPreferences("models", 0)
        .edit()
        .putString("speech", speech)
        .putString("cleanup", cleanup)
        .apply();
  }
}
