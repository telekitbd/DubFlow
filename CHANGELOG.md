# Changelog

## 0.5.0 - Audio projects and natural Gemini voices
- You can now import an MP3 (or any audio file) as the project, not only a video. Transcript, translate and voice work the same; the result is exported as an MP3 to Music/DubFlow.
- New "Gemini voices" provider: natural male/female voices from the same free Gemini API key already used for translation. It is tried after any other configured voice provider and shows in the Voice tab.
- Dubbed audio for audio projects is written as MP3 directly. Video projects are unchanged (AAC inside MP4).
- Speech-to-text still needs a free Groq or Gemini key (Settings), or phone dictation.

## 0.4.1 - MP3 audio extraction
- "Extract audio" now saves a standard MP3 (192 kbps, stereo kept) instead of an AAC .m4a that some players refused to play.
- MP3 audio inside a video is copied losslessly; AAC / Opus / Vorbis / AC-3 etc. are decoded and encoded with the bundled LAME encoder (pure Java, no extra download or permissions). 5.1 / 7.1 audio is folded down to stereo.
- Clear error messages when the phone cannot decode the video's audio format, and empty output files are rejected.

## 0.4.0 - On-device dubbing, permanent keys, UI refresh
- Keys are mirrored to DubFlow/settings.json (MANAGE_EXTERNAL_STORAGE / legacy storage permission) and restored after reinstall; "Delete all saved keys" is the only way to remove them.
- Added the "On this phone" engine: ML Kit offline translation + Android TextToSpeech voices (male/female via voice names or pitch).
- Fixed silent exports: default audio choice is now Original, video/audio samples are interleaved, silent/quiet voice tracks are detected and boosted, silent extractions are flagged.
- Redesigned screens (pipeline tracker, device card, previews, tile pickers, key status).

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
