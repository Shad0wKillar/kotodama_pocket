# Kotodama Pocket implementation plan

## Scope and delivery

Build a native Android voice input method and setup activity in this directory. Distribute a release-signed APK as a GitHub Release asset. Leave Git initialization, publication and repository ownership to the maintainer. Keep temporary tooling and fixtures in a temporary directory. Use the connected Realme C75 for installation and verification.

## Architecture and environment

- Use Java with the Android SDK for InputMethodService, microphone capture, networking, Keystore and the setup screen. Use a standard Android Gradle project for future development with JDK 17, Gradle 8.9 and SDK 35. The app requires Android 9 or later.
- Use native platform APIs and HTTPS. Each installation talks directly to Groq. There is no VPS, shared subscription or Kotodama account.
- For development-only credentialed smoke tests, read GROQ_API_KEY from the authorized desktop project's .env in memory. Never copy that file into the Android project, print the key, put it in build constants, or ship it in either APK. Exclude .env files and signing material from Git. The installed app takes its own user's key through setup.
- Use npm for JavaScript or a venv for Python tooling if needed. Neither runtime is required by the app. Place any temporary Python test environment in the temporary workspace.

## Single responsibility and interaction

- Setup owns onboarding, key entry/removal, permission requests and navigation to Android's input method settings.
- Support system, light and dark appearance for both setup and keyboard. Verify the saved selection across restarts.
- Credential storage owns encryption and retrieval. An Android Keystore AES key protects the provider credential. Disable backup.
- Capture owns bounded, mono microphone recording and silence detection.
- The provider client owns audio transcription, cleanup, timeouts and actionable provider errors. Keep transcript text as user data in a separate message. Preserve raw text on cleanup failure.
- The voice input method owns visible state, record/stop/cancel, retry, editor lifecycle and insertion. Use an editor-session guard to prevent a late result from entering a different field. Block password fields and return to the previous input method after insertion.
- Send only an explicitly recorded clip and its transcript. Buffer audio in an unlinked app-private temporary file, upload bounded parts, avoid content logs and clear abandoned work. Keep networking off the UI thread.
- Use readable methods, bounded resources and explicit error states. Review behavior with rapid taps, missing configuration, denied permissions, silence, focus loss, network errors and provider limits.

## Verification and handoff

1. Compile resources and Java, build the APK, sign it and verify its signature. Keep signing secrets private and document update signing.
2. Exercise the normal setup and input-method paths on the connected phone. Verify core pipeline behavior with deterministic fixtures and a live Groq call using the authorized test credential. Document exactly which cases were exercised.
3. Check the release for leaked credentials and test-only material. Include a checksum. Record outstanding limitations and manual checks.
4. Write mobile-first installation steps, first-use instructions, privacy behavior and maintainer release instructions. Use relative or repository-independent directions until the GitHub repository exists.

## Release verification for 1.0.0

- Gradle built the debug APK, signed release APK and device test APK. Release lint finished with zero errors and two warnings concerning the Android Gradle plugin version and backup configuration.
- The signed release passed signature, alignment and SHA-256 checks and installed on the realme C75 running Android 16.
- Offline checks passed for sensitive-field classification, WAV packaging, provider error messages, cancellation, empty transcripts and cleanup fallback.
- The device test exercised microphone capture and stop, keyboard recording and cancel, encrypted key setup, password-field blocking, invalid credentials and retry. A known speech recording then went through live Groq transcription and cleanup. The keyboard inserted the result into the setup screen’s test field and returned to Gboard.
- The phone was left with Gboard selected, Pocket in Dark mode and the test credential removed. The APK defaults to the system theme on a fresh install.
- The credential check covered the files Git would include and the decompressed release APK. The signing directory and .env files are ignored.
- Physical-device coverage was one Android 16 phone. Earlier Android versions and individual third-party editors remain unverified.

## Release verification for 1.1.0

The Realme C75 kept recording past two minutes with the recording indicator active. The device suite exercised all three transcript destinations against an Android editor and clipboard, live Groq transcription and cleanup, microphone cancellation, password protection and retry. An offline multi-part test checked ordered text and retry from the failed part. The debug and release builds and release lint completed. The signed APK matched the installed package by SHA-256.
