package app.kotodama.pocket;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.inputmethodservice.InputMethodService;
import android.os.Handler;
import android.text.InputType;
import android.view.View;
import android.view.inputmethod.*;
import android.widget.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public final class VoiceKeyboard extends InputMethodService {
  private enum State {
    READY,
    RECORDING,
    STOPPING,
    PROCESSING,
    RETRY,
    REVIEW
  }

  private final Handler ui = new Handler(android.os.Looper.getMainLooper());
  private final ExecutorService worker = Executors.newSingleThreadExecutor();
  private State state = State.READY;
  private Capture capture;
  private Recording clip;
  private Output destination = Output.INSERT;
  private boolean alreadyInserted;
  private int drawnAccent;
  private String pending;
  private volatile int session;
  private java.util.concurrent.Future<?> request;
  private boolean drawnDark;
  private boolean selectionMoved;
  private TextView message;
  private Chronometer timer;
  private long recordingStart;
  private Button action, cancel;
  private String notice = "Ready to dictate";
  private boolean protectedField;

  @Override
  public View onCreateInputView() {
    drawnAccent = Appearance.accent(this);
    drawnDark = Appearance.dark(this);
    android.content.Context themed =
        new android.view.ContextThemeWrapper(this, Appearance.style(this));
    LinearLayout panel = new LinearLayout(themed);
    panel.setOrientation(LinearLayout.VERTICAL);
    int pad = Math.round(12 * getResources().getDisplayMetrics().density);
    panel.setPadding(pad, pad, pad, pad);
    panel.setBackgroundColor(Appearance.paper(this));
    message = new TextView(themed);
    message.setTextColor(Appearance.ink(this));
    message.setTextSize(20);
    message.setTypeface(
        android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
    message.setPadding(dp(6), dp(2), dp(6), dp(10));
    message.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
    LinearLayout header = new LinearLayout(themed);
    header.setGravity(android.view.Gravity.CENTER_VERTICAL);
    header.addView(message, new LinearLayout.LayoutParams(0, -2, 1f));
    timer = new Chronometer(themed);
    timer.setTextSize(19);
    timer.setTypeface(android.graphics.Typeface.MONOSPACE, android.graphics.Typeface.BOLD);
    timer.setPadding(dp(8), 0, dp(8), dp(6));
    header.addView(timer);
    panel.addView(header);
    action = button(panel, "Record", this::act);
    LinearLayout row = new LinearLayout(themed);
    panel.addView(row);
    row.setPadding(0, dp(6), 0, 0);
    cancel = button(row, "Cancel", () -> reset("Canceled"));
    button(row, "Back to typing", this::back);
    button(
        row,
        "Setup",
        () -> startActivity(new Intent(this, Setup.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)));
    draw();
    return panel;
  }

  private Button button(LinearLayout parent, String text, Runnable run) {
    Button b = new Button(parent.getContext());
    b.setText(text);
    b.setAllCaps(false);
    b.setOnClickListener(v -> run.run());
    boolean primary = parent.getOrientation() == LinearLayout.VERTICAL;
    int accent = Appearance.accent(this);
    int fill =
        primary
            ? accent
            : android.graphics.Color.argb(
                28,
                android.graphics.Color.red(accent),
                android.graphics.Color.green(accent),
                android.graphics.Color.blue(accent));
    android.graphics.drawable.GradientDrawable shape =
        new android.graphics.drawable.GradientDrawable();
    shape.setColor(fill);
    shape.setCornerRadius(dp(primary ? 20 : 15));
    b.setBackground(
        new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x44888888), shape, null));
    b.setTextColor(
        primary ? (Appearance.dark(this) ? 0xff101713 : 0xffffffff) : Appearance.ink(this));
    b.setTypeface(
        android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL));
    b.setTextSize(primary ? 19 : 14);
    b.setPadding(dp(5), dp(3), dp(5), dp(3));
    b.setMinWidth(0);
    b.setMinimumWidth(0);
    b.setMinHeight(dp(primary ? 64 : 48));
    LinearLayout.LayoutParams params =
        new LinearLayout.LayoutParams(primary ? -1 : 0, -2, primary ? 0f : 1f);
    if (!primary && parent.getChildCount() > 0) params.setMarginStart(dp(6));
    parent.addView(b, params);
    return b;
  }

  private int dp(int n) {
    return Math.round(n * getResources().getDisplayMetrics().density);
  }

  private void back() {
    reset("Ready to dictate");
    if (!switchToPreviousInputMethod())
      getSystemService(InputMethodManager.class).showInputMethodPicker();
  }

  static boolean sensitive(int type) {
    int kind = type & InputType.TYPE_MASK_CLASS;
    int variation = type & InputType.TYPE_MASK_VARIATION;
    return type == InputType.TYPE_NULL
        || (kind == InputType.TYPE_CLASS_NUMBER
            && variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD)
        || (kind == InputType.TYPE_CLASS_TEXT
            && (variation == InputType.TYPE_TEXT_VARIATION_PASSWORD
                || variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
                || variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD));
  }

  @Override
  public void onStartInput(EditorInfo field, boolean restarting) {
    super.onStartInput(field, restarting);
    protectedField = field == null || sensitive(field.inputType);
    reset("Ready to dictate");
  }

  @Override
  public void onStartInputView(EditorInfo field, boolean restarting) {
    super.onStartInputView(field, restarting);
    if (message != null
        && (drawnDark != Appearance.dark(this) || drawnAccent != Appearance.accent(this)))
      setInputView(onCreateInputView());
  }

  @Override
  public void onFinishInputView(boolean finishing) {
    reset("Ready to dictate");
    super.onFinishInputView(finishing);
  }

  @Override
  public void onFinishInput() {
    reset("Ready to dictate");
    super.onFinishInput();
  }

  @Override
  public void onDestroy() {
    reset("Ready to dictate");
    worker.shutdownNow();
    super.onDestroy();
  }

  @Override
  public void onUpdateSelection(int oldStart, int oldEnd, int start, int end, int a, int b) {
    super.onUpdateSelection(oldStart, oldEnd, start, end, a, b);
    if (state != State.READY && (start != oldStart || end != oldEnd)) selectionMoved = true;
  }

  private void reset(String text) {
    session++;
    if (request != null) {
      request.cancel(true);
      request = null;
    }
    if (capture != null) capture.stop();
    capture = null;
    if (clip != null) clip.close();
    clip = null;
    alreadyInserted = false;
    pending = null;
    selectionMoved = false;
    update(State.READY, text);
  }

  private void update(State next, String text) {
    state = next;
    notice = text;
    draw();
  }

  private void draw() {
    if (message == null) return;
    message.setText(protectedField ? "Dictation unavailable in this field" : notice);
    boolean recording = state == State.RECORDING;
    int red = drawnDark ? 0xffffa9a4 : 0xffa72630;
    message.setTextColor(recording ? red : Appearance.ink(this));
    timer.setTextColor(red);
    timer.setVisibility(recording ? View.VISIBLE : View.GONE);
    if (recording) {
      timer.setBase(recordingStart);
      timer.start();
    } else timer.stop();
    action.setKeepScreenOn(recording);
    action.setBackgroundTintList(
        android.content.res.ColorStateList.valueOf(recording ? red : Appearance.accent(this)));
    action.setText(
        state == State.RECORDING
            ? "■  Stop and transcribe"
            : state == State.RETRY
                ? "Retry transcription"
                : state == State.REVIEW
                    ? (alreadyInserted ? "Copy text" : destination.action)
                    : state == State.PROCESSING
                        ? "Processing…"
                        : state == State.STOPPING ? "Stopping…" : "🎙 Record");
    action.setEnabled(!protectedField && state != State.STOPPING && state != State.PROCESSING);
    cancel.setEnabled(state != State.READY);
    cancel.setAlpha(cancel.isEnabled() ? 1f : 0.45f);
    action.setAlpha(action.isEnabled() ? 1f : 0.60f);
  }

  private void act() {
    if (protectedField) return;
    switch (state) {
      case REVIEW:
        insert();
        return;
      case RETRY:
        transcribe(clip);
        return;
      case RECORDING:
        update(State.STOPPING, "Finishing recording…");
        capture.stop();
        return;
      case READY:
        break;
      default:
        return;
    }
    if (!new Credentials(this).configured()) {
      reset("Open Setup to connect your Groq account.");
      return;
    }
    if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
        != PackageManager.PERMISSION_GRANTED) {
      reset("Open Setup to allow microphone access.");
      return;
    }
    int ticket = ++session;
    capture = new Capture();
    recordingStart = android.os.SystemClock.elapsedRealtime();
    update(State.RECORDING, "●  Recording");
    capture.start(
        getCacheDir(),
        (bytes, error) ->
            ui.post(
                () -> {
                  if (ticket != session) {
                    if (bytes != null) bytes.close();
                    return;
                  }
                  capture = null;
                  if (error != null) {
                    reset(error);
                    return;
                  }
                  transcribe(bytes);
                }));
  }

  void transcribe(Recording audio) {
    int ticket = session;
    clip = audio;
    update(State.PROCESSING, "Transcribing…");
    request =
        worker.submit(
            () -> {
              try {
                if (ticket != session) return;
                String key;
                try {
                  key = new Credentials(this).read();
                } catch (Exception e) {
                  throw new Groq.Failure("Open Setup and save your Groq key again.");
                }
                Dictation.Result result =
                    audio.process(
                        Dictation.groq(Models.load(this)),
                        key,
                        () -> {
                          if (ticket != session) return false;
                          ui.post(
                              () -> {
                                if (ticket == session) update(State.PROCESSING, "Cleaning up…");
                              });
                          return true;
                        });
                ui.post(
                    () -> {
                      if (session != ticket) return;
                      clip.close();
                      clip = null;
                      finishTranscript(result);
                    });
              } catch (Exception e) {
                ui.post(
                    () -> {
                      if (session == ticket) update(State.RETRY, Groq.explain(e));
                    });
              }
            });
  }

  void finishTranscript(Dictation.Result result) {
    destination = Output.load(this);
    if (result.text.isEmpty()) {
      reset("No speech detected.");
      return;
    }
    pending = result.text;
    if ((selectionMoved && destination != Output.COPY) || result.rawOnly)
      update(
          State.REVIEW,
          result.rawOnly
              ? "Cleanup unavailable. Use the raw transcript?"
              : "Cursor moved. Insert here?");
    else insert();
  }

  private void insert() {
    if (protectedField || pending == null) return;
    if (destination != Output.COPY && !alreadyInserted) {
      InputConnection connection = getCurrentInputConnection();
      if (connection == null || !connection.commitText(pending, 1)) {
        update(State.REVIEW, "Could not insert. Try again or cancel.");
        return;
      }
      alreadyInserted = true;
    }
    if (destination != Output.INSERT) {
      try {
        getSystemService(android.content.ClipboardManager.class)
            .setPrimaryClip(android.content.ClipData.newPlainText("Dictation", pending));
      } catch (RuntimeException unavailable) {
        update(State.REVIEW, "Clipboard unavailable. Try again or cancel.");
        return;
      }
    }
    back();
  }
}
