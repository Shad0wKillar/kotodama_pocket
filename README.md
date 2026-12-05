# Kotodama Pocket

Dictate into an Android text field, get the cleaned text at your cursor, and keep dictating. Pocket connects directly to Groq using your own API key.

## [⬇ Download Kotodama Pocket for Android](https://raw.githubusercontent.com/Shad0wKillar/kotodama_pocket/main/release/Kotodama-Pocket.apk)

Android 9 or later. The link downloads the app directly.

## Install on your phone

1. Tap **Download Kotodama Pocket for Android** above. If GitHub Mobile doesn’t start the download, open this README in your phone’s browser and tap the link there.
2. When the download finishes, tap **Open** in the download notification, or open **Files → Downloads → Kotodama-Pocket.apk**. Tap **Install**. If Android asks for permission, tap **Settings**, enable **Allow from this source** for the app opening the file, then go back and tap **Install**.
3. Open **Kotodama Pocket**. Tap **Get a Groq key**, create a key in your own Groq account, paste it into Pocket, and tap **Test and save key**.
4. Tap **Allow microphone**, then **Enable voice keyboard**. Turn on **Kotodama Pocket** in Android’s keyboard settings. Keep your usual keyboard enabled too.
5. Return to Pocket, tap **Try dictation**, then tap **Choose keyboard** and select **Kotodama Pocket**. Tap **Record**, speak, and tap **Stop and transcribe**.

## Use it while typing

In a chat, note, or other text field, open the keyboard and use Android’s keyboard switcher to select **Kotodama Pocket**. The position of the switcher depends on your phone and navigation settings. Pocket has its own mic button. Android displays one keyboard at a time.

Pocket stays selected after delivering a transcript. Tap **Back to typing** when you want your previous keyboard. The sample field in Pocket is a good place to practice.

- **Theme** in the app selects **System default**, **Light**, or **Dark** for both setup and dictation.
- **Use device colors** follows the Android 12+ system palette. Turn it off for Pocket’s own colors.
- **Dictation output** selects **Insert into field**, **Copy to clipboard**, or **Insert and copy**. Insert is the default. Copied text is available on the Android clipboard.
- **Choose models** changes the Groq speech and cleanup model IDs. The defaults are Whisper Large V3 Turbo and GPT-OSS 120B. **Use defaults** restores them.
- A red recording indicator, elapsed timer and Stop button stay visible while listening. You can hide the keyboard, open notifications, or leave the app while recording or transcribing. Allow recording notifications in Setup to stop or cancel from the notification shade. **Cancel** discards the current operation. If transcription fails, **Retry transcription** reuses the clip when you reopen Pocket’s keyboard.
- If cleanup fails, Pocket offers the raw transcript. For either insertion mode, Pocket asks for confirmation if the cursor moves during processing. If the original field is no longer active, Pocket copies the result to the clipboard. Dictation is disabled in standard password fields.
- If Android stops showing the microphone permission prompt, open **Settings → Apps → Kotodama Pocket → Permissions → Microphone**. Groq errors can also mean that your account has reached its usage limit or lacks access to a selected model.

## Screenshots

**Settings** · Choose the theme, device colors and where dictated text goes.

<img src="docs/screenshots/setup.png" width="420" alt="Kotodama Pocket settings with Dark theme, device colors enabled and Insert into field selected.">

**Ready to dictate** · Tap **Record** on the voice keyboard.

<img src="docs/screenshots/keyboard.png" width="420" alt="Idle voice keyboard with Record, Back to typing and Setup controls.">

**Recording** · The timer shows elapsed time. Tap **Stop and transcribe** when finished.

<img src="docs/screenshots/recording.png" width="420" alt="Active keyboard recording at two seconds with Stop and transcribe and Cancel available.">

## Privacy and credentials

Recordings and transcripts go directly to Groq for processing. Your account’s limits, pricing, and data policies apply. Pocket buffers audio in a private temporary file, releases it on completion or cancellation, transcribes long recordings in parts, and has no dictation history, analytics, or relay server. Canceling cannot recall data already sent to Groq. The app encrypts your provider key using Android Keystore. **Forget saved key** removes the stored credential from Pocket. You can revoke the key in the Groq console.

## Build, test and publish

Open this directory in Android Studio with SDK Platform 35, Android Build Tools 34.0.0 and JDK 17. The project includes the Gradle 8.9 wrapper. Point `ANDROID_HOME` or an ignored `local.properties` file at your SDK.

```sh
./gradlew :app:assembleDebug :app:assembleRelease
```

The release APK in **release/** is signed. **Back up the private .signing directory securely before publishing.** It contains the update signing key and its password. Keep both out of Git and release assets. On the original build machine Gradle uses those files automatically. Without them the release build is unsigned. Future updates to this app need the same signing key and a higher version code.

To publish on GitHub, include the signed APK and checksum in **release/** so the download link above works immediately. Create a GitHub Release and attach those same two files as assets. For an update, replace both files together. To verify the download on a computer, run `sha256sum -c SHA256SUMS` from the directory containing both files.

### Device checks

Use an unlocked, dedicated Android 10+ test phone with USB debugging. For a development installation, build and install the debug app and its matching test APK with `./gradlew :app:installDebug :app:installDebugAndroidTest`. Android requires matching signatures. A debug build and the published build use different keys, so use a separate test device for development.

Run the offline assertions with:

```sh
adb shell am instrument -w app.kotodama.pocket.test/app.kotodama.pocket.DeviceChecks
```

For the live test, use a fresh, unconfigured test installation, an English system permission dialog and the standard JFK speech fixture. The test exercises setup, Keystore, both provider calls, a microphone session longer than two minutes, password protection, retry, and all three output destinations. The destination checks temporarily use the Android clipboard and restore its prior contents. It uses actual microphone controls and supplies known speech at the recording boundary. The script restores the previously selected keyboard and restores the prior credential state on normal completion. If interrupted, use **Forget saved key** before handing off the phone.

```sh
python3 -m venv /tmp/kotodama-test
curl -fL https://raw.githubusercontent.com/ggml-org/whisper.cpp/master/samples/jfk.wav -o /tmp/kotodama-jfk.wav
/tmp/kotodama-test/bin/python tools/device_check.py /private/path/to/.env /tmp/kotodama-jfk.wav
```

The test reads `GROQ_API_KEY` from the supplied private file. No provider key belongs in this repository. APK users configure everything in the app.

To run the background regression on a configured test phone, enable Pocket’s keyboard and recording notifications, then select your usual typing keyboard before starting. This check records for two minutes after removing the app task, cancels that audio, and sends the JFK fixture through the saved Groq account while Settings is open. It checks clipboard delivery and verifies that Pocket is still selected after completion.

```sh
previous_ime=$(adb shell settings get secure default_input_method | tr -d '\r')
adb push /tmp/kotodama-jfk.wav /data/local/tmp/pocket-test-speech.wav
adb shell am instrument -w -e background true app.kotodama.pocket.test/app.kotodama.pocket.DeviceChecks
adb shell ime set "$previous_ime"
adb shell rm /data/local/tmp/pocket-test-speech.wav
```
