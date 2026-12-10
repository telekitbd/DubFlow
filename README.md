# DubFlow — Android video audio replacement studio

DubFlow is a free, no-premium-lock Android project focused on importing a video, extracting its audio, editing/recognizing a transcript, translating text, generating optional speech with user-configured providers, replacing the video's audio track, and exporting an MP4.

## Build an APK with GitHub Actions

The workflow explicitly installs Gradle 8.9 and Android SDK platform/build-tools 35 before compiling. It builds the APK before running optional diagnostics, and uploads the APK plus lint/test reports even when a later diagnostic step fails.


1. Create a GitHub repository and push the complete contents of this folder to `main`.
2. Open **Actions → Android APK Build → Run workflow**.
3. Wait for the workflow to finish.
4. Download **DubFlow-debug-apk** from the run's Artifacts.

The workflow runs Gradle tests, Android lint and `assembleDebug`. It also publishes a GitHub Release when a `v*` tag is pushed.

## Implemented in this source

- Compact Material 3 dark UI (version 0.2.1).
- Android document picker for `video/*` and `audio/*` (the picker is not limited to a short extension list).
- Android `MediaExtractor` + `MediaMuxer` audio extraction to `Music/DubFlow`.
- Transcript editor and on-device speech-recognition intent (uses whichever recognition service is installed; may need internet).
- Optional Whisper transcription through Hugging Face Inference Router using the user's own token.
- Translation through a configurable LibreTranslate-compatible endpoint.
- Optional TTS adapters with fallback order: ElevenLabs → Sarvam AI → Google Cloud TTS → Azure Speech. Only configured providers are called.
- MP4 audio replacement/export using Android stream-copy muxing; can mute original audio or add a replacement audio track.
- Project text/video URI saved locally for reopening.
- Bengali, Hindi and additional language choices.

## Important media compatibility limits

The app can select many video formats because it uses Android's `video/*` document picker. That does **not** mean every container and codec can be decoded or exported on every Android device. Extraction and export currently rely on Android's native demuxer/muxer and stream-copy support. MP4 with H.264 video and AAC audio is the most reliable export combination. Unsupported codecs will produce an error message; this build does not bundle a full FFmpeg codec suite and does not re-encode arbitrary inputs. MP3/WAV replacement audio may not be accepted by the native MP4 muxer unless the device's muxer supports that codec. A future FFmpeg/transcoding module is required for broad, dependable all-container/all-codec support.

## AI and API notes

- Core media operations and manual transcript/translation editing do not require an API key.
- Whisper adapter: Hugging Face token is required. Inference availability, model cold starts, payload limits and free credits are controlled by Hugging Face and can change.
- Translation: enter a working LibreTranslate-compatible `/translate` endpoint. Public instances can be rate-limited, unavailable, or require an API key. The app does not promise a permanently free public endpoint.
- TTS: add your own credentials and voice ID/region where required. Provider free plans have quotas and may require account verification or billing setup. Provider order is a fallback attempt, not a guarantee of free daily videos.
- Speech recognition via Android uses the device's installed recognition service. Word timestamps and automatic speaker diarization are not provided by this service.
- Speaker labels and timestamps can be added/edited manually in the transcript. Automatic diarization is not implemented in this build.
- API keys are held in app memory for the current session in this build and are not embedded in the repository. Do not use a shared key or commit secrets.

## Provider configuration

Open **API & Settings** inside the app:

- **Hugging Face Whisper Token** — optional transcription.
- **LibreTranslate URL / API Key** — translation.
- **ElevenLabs API Key / Voice ID** — multilingual TTS.
- **Sarvam AI API Key** — supported Indian-language TTS.
- **Google Cloud TTS API Key** — TTS.
- **Azure Speech Key / Region** — TTS.

Use credentials only from accounts you control and follow each provider's current terms, rate limits and data handling policy. Video/audio may be sent to the selected cloud provider when you invoke a cloud feature.

## Known gaps before a production release

- Full FFmpeg-based container/codec support and audio/video re-encoding.
- Reliable AAC conversion for every replacement audio type before muxing.
- Automatic speaker diarization and speaker-gender estimation.
- Word-level timestamps and timeline-based subtitle/segment editor.
- Persistent encrypted API-key storage, project database and background task recovery.
- Device-side offline Whisper/TTS model download and execution.
- Automated integration tests on a range of physical Android devices.

This repository is a functional development build, not a claim that all formats, languages, providers or codecs work on every device. Test with copies of media before relying on it for important work.


### GitHub Actions SDK setup note
The workflow uses the Android SDK already installed on GitHub-hosted Ubuntu runners. It intentionally does not call `android-actions/setup-android`, because that action's setup attempted to request the retired `tools` SDK package in the reported environment. The workflow installs only `platform-tools`, `platforms;android-35`, and `build-tools;35.0.0`.
