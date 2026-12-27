# LBN Studio

Private, local-first Android application for comprehensive Lecture-Based Notes (LBN 2).

## Current foundation — 0.7.0
- Ordered lecture sessions and private audio intake.
- Durable audio chunk preparation with per-chunk checkpoints.
- sherpa-onnx v2.0.4 Android runtime integration.
- Offline multilingual Whisper tiny model installation from user-selected local files.
- Speech-to-English translation using Whisper's `translate` task.
- Local MediaCodec decoding and 16 kHz mono PCM preparation.
- Sequential on-device transcription with WorkManager foreground execution.
- Transcript chunks persisted in SQLite and incrementally exported to `Transcript.txt`.
- Session-isolated transcript viewer.

## One-time model setup
The model is intentionally not bundled into the APK. Download and extract the multilingual `sherpa-onnx-whisper-tiny` archive from the [official sherpa-onnx ASR model releases](https://github.com/k2-fsa/sherpa-onnx/releases/tag/asr-models), then import these three files in the app:
- `tiny-encoder.int8.onnx`
- `tiny-decoder.int8.onnx`
- `tiny-tokens.txt`

The app copies them into its private internal model directory. Model import is local; the app does not download model weights.

## Processing boundary
The current pipeline prepares audio chunks, decodes them to PCM and runs local Whisper translation. Transcript timestamps currently identify the source audio-part and chunk time window; word-level alignment and overlap de-duplication are not yet implemented. The small Whisper model is an initial engine baseline, not a quality guarantee for every language, accent, or lecture recording. Benchmark it against whisper.cpp before declaring the engine production-ready.

Android media decoder/muxer support depends on the source format and device codecs. Unsupported audio is reported rather than silently treated as processed.

## Privacy and permissions
- No Internet permission is declared by the Android app.
- No cloud transcription, AI fallback, telemetry, or automatic cloud backup.
- Original audio, prepared chunks, model weights and transcripts remain in app-private internal storage.
- User-selected files are read through Android's document picker and copied into app-private storage.
- Hosted CI workflows must not be triggered without explicit approval.

## Build and validation
Open in Android Studio and allow Gradle sync. The sherpa-onnx Android dependency is resolved from JitPack. Android Gradle Plugin 8.7.3 and Kotlin 2.0.21 are configured. This source milestone has not yet been compiled or device-tested. Validate model loading, multilingual-to-English quality, codec coverage, long-running foreground execution, memory use and interruption recovery on-device before relying on it.
