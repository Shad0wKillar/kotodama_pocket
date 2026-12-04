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
  private byte[] clip;
  private String pending;
  private volatile int session;
  private java.util.concurrent.Future<?> request;
  private boolean drawnDark;
  private boolean selectionMoved;
  private TextView message;
  private Button action, cancel;
  private String notice = "Ready to dictate";
  private boolean protectedField;

  @Override
  public View onCreateInputView() {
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
    message.setTextSize(18);
    message.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
    panel.addView(message);
    action = button(panel, "Record", this::act);
    LinearLayout row = new LinearLayout(themed);
    panel.addView(row);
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
    parent.addView(b);
    return b;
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
    if (message != null && drawnDark != Appearance.dark(this)) setInputView(onCreateInputView());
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
    clip = null;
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
    action.setText(
        state == State.RECORDING
            ? "Stop and transcribe"
            : state == State.RETRY
                ? "Retry transcription"
                : state == State.REVIEW ? "Insert text" : "🎙 Record");
    action.setEnabled(!protectedField && state != State.STOPPING && state != State.PROCESSING);
    cancel.setEnabled(state != State.READY);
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
    update(State.RECORDING, "Listening · two-minute maximum");
    capture.start(
        (bytes, error) ->
            ui.post(
                () -> {
                  if (ticket != session) return;
                  capture = null;
                  if (error != null) {
                    reset(error);
                    return;
                  }
                  transcribe(bytes);
                }));
  }

  void transcribe(byte[] audio) {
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
                    Dictation.run(
                        Dictation.groq(Models.load(this)),
                        key,
                        audio,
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
                      clip = null;
                      if (result.text.isEmpty()) {
                        reset("No speech detected.");
                        return;
                      }
                      pending = result.text;
                      if (selectionMoved || result.rawOnly)
                        update(
                            State.REVIEW,
                            result.rawOnly
                                ? "Cleanup unavailable. Insert the raw transcript?"
                                : "Cursor moved. Insert here?");
                      else insert();
                    });
              } catch (Exception e) {
                ui.post(
                    () -> {
                      if (session == ticket) update(State.RETRY, Groq.explain(e));
                    });
              }
            });
  }

  private void insert() {
    InputConnection connection = getCurrentInputConnection();
    if (!protectedField
        && pending != null
        && connection != null
        && connection.commitText(pending, 1)) back();
    else update(State.REVIEW, "Could not insert. Try again or cancel.");
  }
}
