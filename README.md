# SC keyboard

Comfort-first Android custom keyboard (`InputMethodService`) built with Kotlin, designed to operate **without `AccessibilityService`** so banking apps (such as CBE) do not trigger security warnings.

## Key Features
- **Layouts & UI:** English QWERTY, Amharic (Gboard style & Fyn Ge'ez 2 style), Gboard-style Emoji panel, suggestion strip, optional Auto-Correct toggle, height presets (85% / 100% / 115%), and dark themes (`#000000`, `#121212`, `#0B192C`).
- **Dual-Layer Blocking:** Real-time typing buffer + pre-search gate (`performEditorAction`), deleting only the matched word.
- **Clipboard Protection:** Scanned on paste with background safety for long text.
- **Banking & Password Bypass:** Skips blocking/scanning on password fields and allowlisted banking packages.
- **Alerts:** User choice between randomized prayer audio (`prayer_1.mp3` / `prayer_2.mp3`) or continuous 4-second vibration.
- **Controls & Lockdown:** Keywords manager (Hide/Show + `2948` delete lock), hybrid `KeyboardWatchService` (`DEFAULT_INPUT_METHOD` + `UsageStats` + overlay), Device Admin (`4829`), and local 6-day trial state.

## Audio Assets
Place optional lowercase MP3 files at:
- `app/src/main/res/raw/prayer_1.mp3`
- `app/src/main/res/raw/prayer_2.mp3`

If either file is missing or playback fails, `AlertController` safely falls back to vibration.

## Building the APK (GitHub Actions)
1. Push the project and `.github/workflows/android-apk.yml` to a valid GitHub repository.
2. Open **Actions** -> **Build SC Keyboard APK** -> **Run workflow**.
3. Wait for the build (JDK 17, Android SDK 35, `./gradlew assembleDebug`) to finish.
4. Download `sc-keyboard-debug-apk` from **Artifacts** and install on your device.

## Post-Install Verification
- Type a blocked keyword and confirm only that word is removed.
- Open a banking/password field and confirm no security warning or false alert fires.
- Switch away from SC keyboard and confirm the overlay + picker prompt appear.
- Test deleting a keyword and confirm Turn-Off Key `2948` is required.
