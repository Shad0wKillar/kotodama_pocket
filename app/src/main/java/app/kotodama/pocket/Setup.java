package app.kotodama.pocket;

import android.Manifest;
import android.app.Activity;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.Typeface;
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

  private TextView label(String text, int size) {
    TextView view = new TextView(this);
    view.setTextColor(Appearance.ink(this));
    view.setTextSize(size);
    view.setText(text);
    view.setPadding(0, dp(6), 0, dp(6));
    page.addView(view);
    return view;
  }

  private Button button(String name, Runnable click) {
    Button view = new Button(this);
    view.setAllCaps(false);
    view.setText(name);
    view.setOnClickListener(v -> click.run());
    page.addView(view);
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
    label("Kotodama Pocket", 32).setTypeface(Typeface.SERIF);
    button(
        "Theme · " + Appearance.OPTIONS[Appearance.mode(this)],
        () ->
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
                .show());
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
      page.addView(colors);
    }
    Button destination = button("Dictation output · " + Output.load(this).label, () -> {});
    destination.setOnClickListener(
        v -> {
          Output[] modes = Output.values();
          String[] labels = new String[modes.length];
          for (int i = 0; i < modes.length; i++) labels[i] = modes[i].label;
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
              .show();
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
    page.addView(key);
    status =
        label(
            credentials.configured() ? "Key saved on this device." : "Enter your own API key.", 15);
    status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
    save = button("Test and save key", this::connect);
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
    button(
        "Enable voice keyboard",
        () -> startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)));
    label("Try it here. Tap the field, switch keyboards, then choose Kotodama Pocket.", 16);
    EditText sample = new EditText(this);
    sample.setHint("Try dictation");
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
    dialog.show();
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
    form.addView(field);
    return field;
  }

  private void toast(String text) {
    Toast.makeText(this, text, Toast.LENGTH_LONG).show();
  }

  @Override
  public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
    super.onRequestPermissionsResult(request, permissions, results);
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
