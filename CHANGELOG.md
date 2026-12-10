# Changelog

## 0.2.1 - Build reliability fixes
- Explicitly provision Gradle 8.9 and Android SDK 35 in GitHub Actions.
- Compile the debug APK before running test and lint diagnostics.
- Upload APK and reports even when a diagnostic task fails.
- Avoid updating Compose UI state from the IO dispatcher during Whisper/translation calls.

## 0.2.0
- Added the expanded development scaffold and optional provider integrations.


## 0.2.2
- Fixed GitHub Actions Android SDK setup failure caused by the retired `tools` package.
- Removed the setup action that implicitly requested `tools`; use the runner's preinstalled Android command-line tools instead.
- Explicitly configure `ANDROID_HOME` / `ANDROID_SDK_ROOT`, accept licenses, and install platform-tools, Android 35, and Build Tools 35.0.0.


## 0.2.3
- Reworked media extraction and export to use stable non-null local MediaExtractor/MediaMuxer references inside scoped operations.
- Ensured output Uri values are held in non-null local references before opening file descriptors.
- Added full `assembleDebug --stacktrace --info` build log capture to the GitHub Actions artifact so any remaining compiler diagnostic is preserved.

## 0.3.0 - Workflow rewrite
- Import now copies the video into the project with a progress bar and shows thumbnail/metadata and an "Imported" state.
- Global progress card with percentage, step text and Cancel for all long tasks; result card with Open/Share.
- New 4-tab UI (Project, Transcript, Translate, Voice) with a 5-step overview; share-to-DubFlow intent.
- Added Groq Whisper (timestamps), Gemini (speaker + gender detection, translation), per-line TTS with male/female voices, timeline mixing and AAC encoding.
- Audio replacement converts any decodable audio to AAC; non-AAC video audio is transcoded.
- API keys persist locally. New adaptive + monochrome launcher icon inside the safe zone.
