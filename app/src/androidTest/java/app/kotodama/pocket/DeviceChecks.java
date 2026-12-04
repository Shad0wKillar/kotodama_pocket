package app.kotodama.pocket;

import android.app.*;
import android.content.*;
import android.net.*;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.view.inputmethod.InputMethodManager;
import android.view.inspector.WindowInspector;
import android.widget.*;
import java.io.*;
import java.lang.reflect.Field;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;

/** Optional live checks require a test phone, USB fixture feed and an unused installation. */
public final class DeviceChecks extends Instrumentation {
  private Bundle args;
  private String stage;

  @Override
  public void onCreate(Bundle arguments) {
    args = arguments;
    start();
  }

  private static void verify(boolean value, String message) {
    if (!value) throw new AssertionError(message);
  }

  private <T> T main(Callable<T> body) throws Exception {
    FutureTask<T> task = new FutureTask<>(body);
    runOnMainSync(task);
    return task.get();
  }

  private static View find(View v, String text) {
    if (v instanceof TextView) {
      TextView t = (TextView) v;
      if (text.contentEquals(t.getText()) || text.equals(String.valueOf(t.getHint()))) return t;
    }
    if (v instanceof ViewGroup) {
      ViewGroup g = (ViewGroup) v;
      for (int i = 0; i < g.getChildCount(); i++) {
        View hit = find(g.getChildAt(i), text);
        if (hit != null) return hit;
      }
    }
    return null;
  }

  private View waitFor(String text) throws Exception {
    stage = "Finding " + text;
    for (int i = 0; i < 120; i++) {
      View hit =
          main(
              () -> {
                for (View root : WindowInspector.getGlobalWindowViews()) {
                  View found = find(root, text);
                  if (found != null && found.isShown()) return found;
                }
                return null;
              });
      if (hit != null) return hit;
      Thread.sleep(100);
    }
    throw new AssertionError(stage);
  }

  private void click(String name) throws Exception {
    View v = waitFor(name);
    main(() -> v.performClick());
  }

  private void shell(String command) throws Exception {
    try (InputStream in =
        new ParcelFileDescriptor.AutoCloseInputStream(
            getUiAutomation().executeShellCommand(command))) {
      while (in.read() != -1) {}
    }
  }

  @Override
  public void onStart() {
    Bundle report = new Bundle();
    try {
      stage = "Local checks";
      checkPipeline();
      checkLongRecording();
      for (int type : new int[] {0, 129, 145, 225, 18})
        verify(VoiceKeyboard.sensitive(type), "Sensitive field accepted");
      verify(!VoiceKeyboard.sensitive(InputType.TYPE_CLASS_TEXT), "Normal field blocked");
      byte[] wav = Capture.wave(new byte[32000]);
      verify(wav.length == 32044 && wav[0] == 'R' && wav[8] == 'W' && wav[36] == 'd', "WAV header");
      verify(Groq.status(429).getMessage().contains("limit"), "Rate limit");
      verify(Groq.status(401).getMessage().contains("key"), "Unauthorized");
      if (args != null && args.containsKey("socket")) live(args.getString("socket"));
      report.putString("result", "PASS");
      finish(Activity.RESULT_OK, report);
    } catch (Throwable e) {
      report.putString("failed", stage + " (" + e.getClass().getSimpleName() + ")");
      finish(Activity.RESULT_CANCELED, report);
    }
  }

  private static void checkPipeline() throws Exception {
    class Fake implements Dictation.Provider {
      int cleans;
      String raw = "raw";
      boolean fail;

      public String transcribe(String key, byte[] clip) {
        return raw;
      }

      public String clean(String key, String transcript) throws IOException {
        cleans++;
        if (fail) throw new IOException("offline");
        return "cleaned";
      }
    }
    Fake backend = new Fake();
    byte[] clip = new byte[0];
    verify("cleaned".equals(Dictation.run(backend, "", clip, () -> true).text), "Cleanup result");
    backend.fail = true;
    Dictation.Result fallback = Dictation.run(backend, "", clip, () -> true);
    verify(fallback.rawOnly && "raw".equals(fallback.text), "Cleanup fallback");
    verify(Dictation.run(backend, "", clip, () -> false).text.isEmpty(), "Cancellation");
    backend.raw = "";
    verify(
        Dictation.run(backend, "", clip, () -> true).text.isEmpty() && backend.cleans == 2,
        "Empty speech");
  }

  private void checkLongRecording() throws Exception {
    try (Recording recording = new Recording(getTargetContext().getCacheDir())) {
      byte[] part = new byte[Recording.PART_BYTES];
      recording.append(part, 0, part.length);
      recording.append(part, 0, 64000);
      int[] calls = {0};
      Dictation.Provider provider =
          new Dictation.Provider() {
            public String transcribe(String key, byte[] wav) throws IOException {
              calls[0]++;
              if (calls[0] == 2) throw new IOException("retry");
              verify(wav.length == (calls[0] == 1 ? part.length : 64000) + 44, "Part size");
              return calls[0] == 1 ? "first" : "second";
            }

            public String clean(String key, String raw) {
              return raw;
            }
          };
      try {
        recording.process(provider, "", () -> true);
        throw new AssertionError("Expected failure");
      } catch (IOException expected) {
      }
      verify(
          recording.process(provider, "", () -> true).text.equals("first second") && calls[0] == 3,
          "Resume from failed part");
    }
  }

  private static boolean awaitMic(Activity activity) throws InterruptedException {
    for (int i = 0; i < 30; i++) {
      Thread.sleep(100);
      if (activity.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
          == android.content.pm.PackageManager.PERMISSION_GRANTED) return true;
    }
    return false;
  }

  private void checkOutputs(Setup activity, EditText sample) throws Exception {
    android.content.ClipboardManager clipboard =
        activity.getSystemService(android.content.ClipboardManager.class);
    ClipData saved = main(clipboard::getPrimaryClip);
    try {
      for (Output mode : Output.values()) {
        stage = "Checking destination " + mode.name();
        mode.save(activity);
        main(
            () -> {
              clipboard.setPrimaryClip(ClipData.newPlainText("Pocket check", "baseline"));
              sample.setText("before ");
              sample.setSelection(sample.length());
              sample.requestFocus();
              return null;
            });
        shell("ime set app.kotodama.pocket/.VoiceKeyboard");
        main(
            () ->
                activity
                    .getSystemService(InputMethodManager.class)
                    .showSoftInput(sample, InputMethodManager.SHOW_IMPLICIT));
        View record = waitFor("🎙 Record");
        VoiceKeyboard ime = (VoiceKeyboard) ((ContextWrapper) record.getContext()).getBaseContext();
        main(
            () -> {
              ime.finishTranscript(new Dictation.Result("result", false));
              return null;
            });
        String expected = mode == Output.COPY ? "before " : "before result";
        String copied = mode == Output.INSERT ? "baseline" : "result";
        boolean delivered = false;
        for (int i = 0; i < 40; i++) {
          delivered =
              main(
                  () -> {
                    ClipData item = clipboard.getPrimaryClip();
                    return expected.contentEquals(sample.getText())
                        && item != null
                        && copied.contentEquals(item.getItemAt(0).getText());
                  });
          if (delivered) break;
          Thread.sleep(100);
        }
        verify(delivered, "Delivery " + mode.name());
      }
    } finally {
      main(
          () -> {
            if (saved != null) clipboard.setPrimaryClip(saved);
            else clipboard.clearPrimaryClip();
            return null;
          });
    }
  }

  private void live(String name) throws Exception {
    Context c = getTargetContext();
    Credentials creds = new Credentials(c);
    byte[] clip;
    String token;
    try (LocalServerSocket server = new LocalServerSocket(name);
        LocalSocket peer = server.accept();
        DataInputStream input = new DataInputStream(peer.getInputStream())) {
      verify(
          peer.getPeerCredentials().getUid() == 2000 || peer.getPeerCredentials().getUid() == 0,
          "USB shell required");
      token = input.readUTF();
      int length = input.readInt();
      verify(length > 44 && length < 4000000, "Fixture size");
      clip = new byte[length];
      input.readFully(clip);
    }
    stage = "Checking for unrelated saved credentials";
    Models defaults = new Models(" ", "");
    verify(
        Models.WHISPER.equals(defaults.speech) && Models.CLEANUP.equals(defaults.cleanup),
        "Model defaults");
    verify(!creds.configured() || token.equals(creds.read()), "Use an unused installation");
    boolean hadKey = creds.configured();
    Output oldOutput = Output.load(c);
    int original = Appearance.mode(c);
    try {
      Output.INSERT.save(c);
      stage = "Provider authentication";
      Groq.check(token);
      stage = "Invalid provider key";
      try {
        Groq.check("invalid-testing-key");
        throw new AssertionError("Accepted invalid key");
      } catch (Groq.Failure expected) {
        verify(expected.getMessage().contains("key"), "Expected auth error");
      }
      Appearance.select(c, 2);
      verify(Appearance.dark(c), "Dark mode");
      Appearance.select(c, 1);
      verify(!Appearance.dark(c), "Light mode");
      Appearance.select(c, 2);
      Setup activity =
          (Setup)
              startActivitySync(new Intent(c, Setup.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
      if (activity.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
          != android.content.pm.PackageManager.PERMISSION_GRANTED) {
        click("Allow microphone");
        stage = "Microphone permission dialog";
        for (int i = 0; i < 50; i++) {
          android.view.accessibility.AccessibilityNodeInfo root =
              getUiAutomation().getRootInActiveWindow();
          if (root != null) {
            java.util.List<android.view.accessibility.AccessibilityNodeInfo> buttons =
                root.findAccessibilityNodeInfosByViewId(
                    "com.android.permissioncontroller:id/permission_allow_foreground_only_button");
            if (buttons.isEmpty())
              buttons = root.findAccessibilityNodeInfosByText("While using the app");
            if (!buttons.isEmpty()) {
              buttons
                  .get(0)
                  .performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK);
              break;
            }
          }
          Thread.sleep(100);
        }
        verify(
            activity.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO)
                    == android.content.pm.PackageManager.PERMISSION_GRANTED
                || awaitMic(activity),
            "Permission missing");
      }
      stage = "Microphone capture and stop";
      Capture capture = new Capture();
      java.util.concurrent.CountDownLatch stopped = new java.util.concurrent.CountDownLatch(1);
      java.util.concurrent.atomic.AtomicBoolean healthy =
          new java.util.concurrent.atomic.AtomicBoolean();
      capture.start(
          c.getCacheDir(),
          (bytes, error) -> {
            healthy.set((bytes != null) || "No speech detected. Try again.".equals(error));
            if (bytes != null) bytes.close();
            stopped.countDown();
          });
      Thread.sleep(700);
      capture.stop();
      verify(
          stopped.await(5, java.util.concurrent.TimeUnit.SECONDS) && healthy.get(),
          "Microphone capture failed");
      EditText key = (EditText) waitFor("Groq API key");
      main(
          () -> {
            key.setText(token);
            return null;
          });
      click("Test and save key");
      waitFor("Connected. Key saved on this device.");
      verify(token.equals(creds.read()), "Keystore round trip");
      EditText sample = (EditText) waitFor("Try dictation");
      main(
          () -> {
            sample.requestFocus();
            activity
                .getSystemService(InputMethodManager.class)
                .showSoftInput(sample, InputMethodManager.SHOW_IMPLICIT);
            return null;
          });
      String previous =
          android.provider.Settings.Secure.getString(
              c.getContentResolver(), android.provider.Settings.Secure.DEFAULT_INPUT_METHOD);
      shell("ime enable app.kotodama.pocket/.VoiceKeyboard");
      shell("ime set app.kotodama.pocket/.VoiceKeyboard");
      main(
          () ->
              activity
                  .getSystemService(InputMethodManager.class)
                  .showSoftInput(sample, InputMethodManager.SHOW_IMPLICIT));
      View record = waitFor("🎙 Record");
      verify(
          main(
              () ->
                  ((android.graphics.drawable.ColorDrawable)
                              ((View) record.getParent()).getBackground())
                          .getColor()
                      == Appearance.paper(c)),
          "Keyboard theme background");
      main(
          () -> {
            sample.setInputType(129);
            activity.getSystemService(InputMethodManager.class).restartInput(sample);
            return null;
          });
      waitFor("Dictation unavailable in this field");
      verify(main(() -> !record.isEnabled()), "Password field can record");
      main(
          () -> {
            sample.setInputType(1);
            activity.getSystemService(InputMethodManager.class).restartInput(sample);
            return null;
          });
      waitFor("Ready to dictate");
      click("🎙 Record");
      waitFor("●  Recording");
      waitFor("■  Stop and transcribe");
      Thread.sleep(121000);
      waitFor("●  Recording");
      click("Cancel");
      waitFor("Canceled");
      // Substitute a known utterance at the capture boundary. The actual network,
      // clipboard-independent editor insertion and IME switch run normally.
      VoiceKeyboard ime =
          (VoiceKeyboard) ((android.content.ContextWrapper) record.getContext()).getBaseContext();
      creds.save("invalid-testing-key");
      main(
          () -> {
            Recording audio = new Recording(c.getCacheDir());
            audio.append(clip, 44, clip.length - 44);
            ime.transcribe(audio);
            return null;
          });
      waitFor("Retry transcription");
      verify(main(() -> sample.getText().length() == 0), "Failed request inserted text");
      creds.save(token);
      click("Retry transcription");
      stage = "Live transcription, cleanup and editor insertion";
      for (int i = 0; i < 1000; i++) {
        String action = main(() -> ((Button) record).getText().toString());
        if ("Insert text".equals(action)) {
          Field notice = VoiceKeyboard.class.getDeclaredField("notice");
          notice.setAccessible(true);
          stage = "Live cleanup must succeed";
          verify(!main(() -> ((String) notice.get(ime)).contains("Cleanup unavailable")), stage);
          click("Insert text");
        }
        if ("Retry transcription".equals(action)) {
          Field notice = VoiceKeyboard.class.getDeclaredField("notice");
          notice.setAccessible(true);
          stage = "Retry failed: " + main(() -> (String) notice.get(ime));
          throw new AssertionError(stage);
        }
        if (main(
            () ->
                sample
                    .getText()
                    .toString()
                    .toLowerCase(java.util.Locale.ROOT)
                    .contains("country"))) {
          stage = "Return to previous keyboard";
          for (int j = 0; j < 50; j++) {
            String current =
                android.provider.Settings.Secure.getString(
                    c.getContentResolver(), android.provider.Settings.Secure.DEFAULT_INPUT_METHOD);
            if (previous.equals(current)) {
              checkOutputs(activity, sample);
              return;
            }
            Thread.sleep(100);
          }
          throw new AssertionError(stage);
        }
        Thread.sleep(100);
      }
      throw new AssertionError(stage);
    } finally {
      if (hadKey) creds.save(token);
      else creds.clear();
      oldOutput.save(c);
      Appearance.select(c, original);
    }
  }
}
