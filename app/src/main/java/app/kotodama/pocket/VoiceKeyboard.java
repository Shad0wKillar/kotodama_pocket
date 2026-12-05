package app.kotodama.pocket;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.inputmethodservice.InputMethodService;
import android.text.InputType;
import android.view.View;
import android.view.inputmethod.*;
import android.widget.*;
import app.kotodama.pocket.DictationService.State;


public final class VoiceKeyboard extends InputMethodService {
  static VoiceKeyboard current;
  private boolean drawnDark, protectedField = true;
  private int drawnAccent;
  private TextView message;
  private Chronometer timer;
  private Button action, cancel;
  private Object editor;

  @Override
  public void onCreate() {
    super.onCreate();
    current = this;
  }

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
    cancel = button(row, "Cancel", () -> DictationService.cancelSession());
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
    editor = new Object();
    draw();
  }

  @Override
  public void onStartInputView(EditorInfo field, boolean restarting) {
    super.onStartInputView(field, restarting);
    if (message != null
        && (drawnDark != Appearance.dark(this) || drawnAccent != Appearance.accent(this)))
      setInputView(onCreateInputView());
    if (editor == null) editor = new Object();
    draw();
  }

  @Override
  public void onFinishInputView(boolean finishing) {
    editor = null;
    super.onFinishInputView(finishing);
  }

  @Override
  public void onFinishInput() {
    editor = null;
    super.onFinishInput();
  }

  @Override
  public void onDestroy() {
    editor = null;
    if (current == this) current = null;
    super.onDestroy();
  }

  @Override
  public void onUpdateSelection(int oldStart, int oldEnd, int start, int end, int a, int b) {
    super.onUpdateSelection(oldStart, oldEnd, start, end, a, b);
    DictationService service = DictationService.active;
    if (service != null && (start != oldStart || end != oldEnd)) service.selectionMoved = true;
  }

  Object target() {
    return !protectedField && isInputViewShown() && getCurrentInputConnection() != null
        ? editor : null;
  }

  void draw() {
    if (message == null || action == null || cancel == null) return;
    DictationService service = DictationService.active;
    State state = service == null ? State.READY : service.state;
    String notice = service == null ? DictationService.notice : service.status;
    message.setText(protectedField && state == State.READY ? "Dictation unavailable in this field" : notice);
    boolean recording = state == State.RECORDING;
    int red = drawnDark ? 0xffffa9a4 : 0xffa72630;
    message.setTextColor(recording ? red : Appearance.ink(this));
    timer.setTextColor(red);
    timer.setVisibility(recording ? View.VISIBLE : View.GONE);
    if (recording) {
      timer.setBase(service.recordingStart);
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
                    ? service.reviewAction()
                    : state == State.PROCESSING
                        ? "Processing…"
                        : state == State.STOPPING ? "Stopping…" : "🎙 Record");
    action.setEnabled(
        !DictationService.starting
            && (!protectedField || state != State.READY)
            && state != State.STOPPING
            && state != State.PROCESSING);
    cancel.setEnabled(state != State.READY);
    cancel.setAlpha(cancel.isEnabled() ? 1f : 0.45f);
    action.setAlpha(action.isEnabled() ? 1f : 0.60f);
  }

  private void act() {
    DictationService service = DictationService.active;
    if (service != null) {
      service.act();
      return;
    }
    if (target() == null || DictationService.starting) return;
    if (!new Credentials(this).configured()) {
      DictationService.showNotice("Open Setup to connect your Groq account.");
      return;
    }
    if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
        != PackageManager.PERMISSION_GRANTED) {
      DictationService.showNotice("Open Setup to allow microphone access.");
      return;
    }
    DictationService.start(this, editor);
  }
}
