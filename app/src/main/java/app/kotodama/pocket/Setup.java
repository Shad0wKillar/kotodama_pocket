package app.kotodama.pocket;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.*;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;

public final class Setup extends Activity {
  private Credentials credentials;
  private EditText key;
  private TextView status;
  private Button save;
  private int generation;
  private LinearLayout page;

  private int dp(int n) {
    return Math.round(n * getResources().getDisplayMetrics().density);
  }

  private GradientDrawable surface(int color, int radius) {
    GradientDrawable drawable = new GradientDrawable();
    drawable.setCornerRadius(dp(radius));
    drawable.setColor(color);
    return drawable;
  }

  private int tinted(float amount) {
    int paper = Appearance.paper(this), accent = Appearance.accent(this);
    return android.graphics.Color.rgb(
        Math.round(
            android.graphics.Color.red(paper) * (1 - amount)
                + android.graphics.Color.red(accent) * amount),
        Math.round(
            android.graphics.Color.green(paper) * (1 - amount)
                + android.graphics.Color.green(accent) * amount),
        Math.round(
            android.graphics.Color.blue(paper) * (1 - amount)
                + android.graphics.Color.blue(accent) * amount));
  }

  private void roundedField(EditText field) {
    StateListDrawable states = new StateListDrawable();
    GradientDrawable focused = surface(tinted(.06f), 16);
    focused.setStroke(dp(2), Appearance.accent(this));
    states.addState(new int[] {android.R.attr.state_focused}, focused);
    GradientDrawable idle = surface(tinted(.06f), 16);
    idle.setStroke(dp(1), tinted(.35f));
    states.addState(new int[] {}, idle);
    field.setBackground(states);
    field.setMinHeight(dp(52));
    field.setPadding(dp(16), dp(10), dp(16), dp(10));
  }

  private void showDialog(AlertDialog dialog) {
    dialog.show();
    dialog
        .getWindow()
        .setBackgroundDrawable(
            new android.graphics.drawable.InsetDrawable(
                surface(Appearance.paper(this), 24), dp(14)));
  }

  private TextView label(String text, int size) {
    TextView view = new TextView(this);
    view.setTextColor(Appearance.ink(this));
    view.setTextSize(size);
    view.setText(text);
    view.setPadding(0, dp(size == 22 ? 22 : 6), 0, dp(8));
    if (size == 22) view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
    page.addView(view);
    return view;
  }

  private Button button(String name, Runnable click) {
    Button view = new Button(this);
    view.setAllCaps(false);
    view.setText(name);
    view.setOnClickListener(v -> click.run());
    view.setTextColor(Appearance.ink(this));
    view.setMinHeight(dp(50));
    view.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
    view.setPadding(dp(18), dp(8), dp(18), dp(8));
    view.setStateListAnimator(null);
    view.setBackground(
        new RippleDrawable(ColorStateList.valueOf(tinted(.32f)), surface(tinted(.12f), 17), null));
    LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
    params.bottomMargin = dp(6);
    page.addView(view, params);
    return view;
  }

  @Override
  public void onCreate(Bundle state) {
    setTheme(Appearance.style(this));
    super.onCreate(state);
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    credentials = new Credentials(this);
    ScrollView scroll = new ScrollView(this);
    scroll.setBackgroundColor(Appearance.paper(this));
    scroll.setOnApplyWindowInsetsListener(
        (v, i) -> {
          v.setPadding(
              i.getSystemWindowInsetLeft(),
              i.getSystemWindowInsetTop(),
              i.getSystemWindowInsetRight(),
              i.getSystemWindowInsetBottom());
          return i.consumeSystemWindowInsets();
        });
    page = new LinearLayout(this);
    page.setOrientation(LinearLayout.VERTICAL);
    page.setPadding(dp(22), dp(16), dp(22), dp(24));
    page.setFocusableInTouchMode(true);
    scroll.addView(page);
    setContentView(scroll);
    TextView title = label("Kotodama Pocket", 32);
    title.setTypeface(Typeface.SERIF);
    title.setPadding(0, dp(8), 0, dp(18));
    android.graphics.drawable.Drawable wave = getDrawable(R.drawable.soundmark);
    wave.setTint(Appearance.accent(this));
    title.setCompoundDrawablesRelativeWithIntrinsicBounds(wave, null, null, null);
    title.setCompoundDrawablePadding(dp(10));
    button(
        "Theme · " + Appearance.OPTIONS[Appearance.mode(this)],
        () ->
            showDialog(
                new android.app.AlertDialog.Builder(this)
                    .setTitle("Appearance")
                    .setSingleChoiceItems(
                        Appearance.OPTIONS,
                        Appearance.mode(this),
                        (dialog, which) -> {
                          Appearance.select(this, which);
                          dialog.dismiss();
                          recreate();
                        })
                    .setNegativeButton("Cancel", null)
                    .create()));
    if (android.os.Build.VERSION.SDK_INT >= 31) {
      Switch colors = new Switch(this);
      colors.setText("Use device colors");
      colors.setMinHeight(dp(48));
      colors.setChecked(Appearance.dynamic(this));
      colors.setOnCheckedChangeListener(
          (v, checked) -> {
            getSharedPreferences("display", 0).edit().putBoolean("dynamic", checked).apply();
            recreate();
          });
      colors.setBackground(surface(tinted(.08f), 17));
      colors.setPadding(dp(18), 0, dp(16), 0);
      LinearLayout.LayoutParams switchParams = new LinearLayout.LayoutParams(-1, -2);
      switchParams.bottomMargin = dp(6);
      page.addView(colors, switchParams);
    }
    Button destination = button("Dictation output · " + Output.load(this).label, () -> {});
    destination.setOnClickListener(
        v -> {
          Output[] modes = Output.values();
          String[] labels = new String[modes.length];
          for (int i = 0; i < modes.length; i++) labels[i] = modes[i].label;
          showDialog(
              new android.app.AlertDialog.Builder(this)
                  .setTitle("Dictation output")
                  .setSingleChoiceItems(
                      labels,
                      Output.load(this).ordinal(),
                      (dialog, index) -> {
                        modes[index].save(this);
                        destination.setText("Dictation output · " + modes[index].label);
                        dialog.dismiss();
                      })
                  .create());
        });
    label("Connect Groq", 22);
    label(
        "Your recording goes to Groq for transcription. Groq also cleans up the wording. Usage"
            + " counts against your account.",
        16);
    key = new EditText(this);
    key.setSingleLine();
    key.setInputType(129);
    key.setSaveEnabled(false);
    key.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
    key.setHint("Groq API key");
    roundedField(key);
    page.addView(key);
    status =
        label(
            credentials.configured() ? "Key saved on this device." : "Enter your own API key.", 15);
    status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
    save = button("Test and save key", this::connect);
    save.setGravity(Gravity.CENTER);
    save.setTextColor(Appearance.dark(this) ? 0xff101713 : 0xffffffff);
    save.setBackground(
        new RippleDrawable(
            ColorStateList.valueOf(tinted(.5f)), surface(Appearance.accent(this), 25), null));
    button(
        "Get a Groq key",
        () -> {
          try {
            startActivity(
                new Intent(Intent.ACTION_VIEW, Uri.parse("https://console.groq.com/keys")));
          } catch (ActivityNotFoundException e) {
            status.setText(R.string.get_key_browser);
          }
        });
    button(
        "Forget saved key",
        () -> {
          generation++;
          boolean removed = credentials.clear();
          key.setText("");
          save.setEnabled(true);
          status.setText(removed ? R.string.key_removed : R.string.remove_failed);
        });
    button("Choose models", this::chooseModels);
    label("Set up dictation", 22);
    button(
        "Allow microphone",
        () -> {
          if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
              == PackageManager.PERMISSION_GRANTED) toast("Microphone access is enabled.");
          else requestPermissions(new String[] {Manifest.permission.RECORD_AUDIO}, 1);
        });
    if (android.os.Build.VERSION.SDK_INT >= 33 &&
        checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
      button("Allow recording notifications",
          () -> requestPermissions(new String[] {Manifest.permission.POST_NOTIFICATIONS}, 2));
    button(
        "Enable voice keyboard",
        () -> startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)));
    label("Try it here. Tap the field, switch keyboards, then choose Kotodama Pocket.", 16);
    EditText sample = new EditText(this);
    sample.setHint("Try dictation");
    roundedField(sample);
    page.addView(sample);
    button(
        "Choose keyboard",
        () -> getSystemService(InputMethodManager.class).showInputMethodPicker());
  }

  private void chooseModels() {
    Models active = Models.load(this);
    LinearLayout form = new LinearLayout(this);
    form.setPadding(dp(18), 0, dp(18), 0);
    form.setOrientation(LinearLayout.VERTICAL);
    EditText speech = modelField(form, "Speech-to-text model", active.speech);
    EditText cleanup = modelField(form, "Cleanup model", active.cleanup);
    android.app.AlertDialog dialog =
        new android.app.AlertDialog.Builder(this)
            .setTitle("Groq models")
            .setView(form)
            .setPositiveButton("Save", null)
            .setNeutralButton("Use defaults", (d, w) -> new Models("", "").save(this))
            .setNegativeButton("Cancel", null)
            .create();
    showDialog(dialog);
    dialog
        .getButton(-1)
        .setOnClickListener(
            v -> {
              Models chosen = new Models(speech.getText().toString(), cleanup.getText().toString());
              if (!chosen.speech.matches("[a-zA-Z0-9._:/-]{1,160}")
                  || !chosen.cleanup.matches("[a-zA-Z0-9._:/-]{1,160}")) {
                toast("Enter a valid Groq model ID.");
                return;
              }
              chosen.save(this);
              dialog.dismiss();
            });
  }

  private EditText modelField(LinearLayout form, String title, String value) {
    TextView name = new TextView(this);
    name.setText(title);
    form.addView(name);
    EditText field = new EditText(this);
    field.setSingleLine();
    field.setText(value);
    field.setContentDescription(title);
    roundedField(field);
    form.addView(field);
    return field;
  }

  private void toast(String text) {
    Toast.makeText(this, text, Toast.LENGTH_LONG).show();
  }

  @Override
  public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
    super.onRequestPermissionsResult(request, permissions, results);
    if (request != 1) return;
    toast(
        results.length > 0 && results[0] == PackageManager.PERMISSION_GRANTED
            ? "Microphone enabled."
            : "Enable Microphone in Android Settings → Apps → Kotodama Pocket → Permissions.");
  }

  private void connect() {
    String token = key.getText().toString().trim();
    if (token.isEmpty()) {
      status.setText(R.string.enter_key);
      return;
    }
    int attempt = ++generation;
    save.setEnabled(false);
    status.setText(R.string.checking_key);
    new Thread(
            () -> {
              try {
                Groq.check(token);
                runOnUiThread(
                    () -> {
                      if (attempt != generation || isDestroyed()) return;
                      try {
                        credentials.save(token);
                        key.setText("");
                        status.setText(R.string.connected);
                      } catch (Exception e) {
                        status.setText(R.string.storage_failed);
                      }
                      save.setEnabled(true);
                    });
              } catch (Exception e) {
                runOnUiThread(
                    () -> {
                      if (attempt == generation && !isDestroyed()) {
                        status.setText(Groq.explain(e));
                        save.setEnabled(true);
                      }
                    });
              }
            },
            "Pocket connection test")
        .start();
  }
}
