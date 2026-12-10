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
