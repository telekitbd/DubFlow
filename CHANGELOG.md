# Changelog

## 0.2.0 — expanded development build
- Added native audio extraction and MP4 audio-track replacement/export pipeline.
- Added optional Whisper transcription adapter through Hugging Face Inference Router.
- Added configurable LibreTranslate translation client.
- Added optional TTS adapters and provider fallback: ElevenLabs, Sarvam AI, Google Cloud TTS, Azure Speech.
- Added Bengali, Hindi and extended language selection.
- Added device speech-recognition entry point and local project text persistence.
- Updated GitHub Actions to run tests, lint and assemble the APK.

## Known limitations
- Android native stream-copy compatibility is not universal; full FFmpeg re-encoding is not included.
- Automatic diarization and word-level timestamps are not implemented.
- API keys are session-only in this development build.
