# DubFlow — Android video dubbing studio

Import a video → transcript → translate → dubbed voice (male/female per speaker) → export MP4. All on the phone, with your own free API keys.

## What's new in 0.4.0
- **Keys survive uninstall**: API keys are also saved to `DubFlow/settings.json` on the phone (allow storage access once). After a reinstall they come back automatically. They are removed only by **Settings → Delete all saved keys**.
- **On this phone engine**: translation (Google ML Kit, offline after a one-time ~30 MB language pack) and voice (the phone's own speech engine, male/female) run on your CPU and RAM, with no key. Cloud APIs remain available.
- **"No sound" fixes**: exports now default to *Original audio* (they used to default to *Silent*), video and audio are interleaved when muxing, silent voice tracks are detected with a clear error, and quiet voices are auto-boosted.
- **New UI**: step tracker with a "Continue" button, device card (CPU / RAM / storage), transcript and translation previews, tile pickers for engine and audio, key-status badges.

## What's new in 0.3.0
- **Real import with progress**: the video is copied into the project with a live % bar, then shown with thumbnail, duration, resolution, size and codecs plus an "Imported" badge. Restored automatically on next launch.
- **Progress + Cancel for every task** (import, audio extraction, transcription, translation, voice generation, export), always visible at the top.
- **Share into DubFlow** from the gallery/file manager.
- **Full dubbing pipeline**: each line is spoken separately, placed at its timestamp, sped up slightly when too long, and mixed into one AAC track.
- **Speakers & gender**: male/female voice per speaker (Gemini can detect both automatically).
- **Groq Whisper** (timestamps), **Gemini** (speakers + translation), plus Hugging Face / device speech.
- **Any audio file works** for replacement (MP3/WAV/OGG are converted to AAC).
- Keys are now **saved on the device**. New launcher icon (with themed-icon support). Cleaner 4-tab UI.

## Build the APK (GitHub Actions)
Push this folder to GitHub → **Actions → Android APK Build → Run workflow** → download **DubFlow-debug-apk**. `build.log` is included in the artifact if compilation fails.

## Keys (Settings, all optional)
- Groq (transcription, free): console.groq.com
- Gemini (speakers + translation, free): aistudio.google.com — model name is editable (default `gemini-flash-latest`)
- Voices: Azure Speech, Google Cloud TTS, Sarvam AI, ElevenLabs (tried in that order of availability: ElevenLabs → Sarvam → Google → Azure)
- Translation fallback: any LibreTranslate-compatible URL

## Limits
- Video is stream-copied (no re-encode): H.264/H.265 in MP4/MOV/MKV-with-supported-codecs works; VP9/AV1 may be rejected by Android's MP4 muxer.
- Groq free tier accepts about 25 MB of prepared audio (roughly 100 minutes at the 16 kHz mono used here); Gemini inline upload about 55 minutes.
- Original background music is not mixed under the dub yet (voice replaces the track).
- Speed-fitting uses simple resampling, so a sped-up line also sounds slightly higher.
- Long jobs run while the app is open (screen is kept awake); a background service is not implemented.
- Needs Android 10+ for saving to Movies/Music via MediaStore.
- Transcription (speech to text) still needs a free Groq or Gemini key; only translation and voice are fully on-device.
- Offline voices need the phone's voice data for the target language (Settings → Phone voice settings).

## Third-party code

MP3 export uses a Java port of the LAME encoder (jump3r / java-lame 3.98.4, LGPL), vendored under `app/src/main/java/net/sourceforge/lame`. Its licence is in `LICENSE-LAME-LGPL.txt` next to the sources.
