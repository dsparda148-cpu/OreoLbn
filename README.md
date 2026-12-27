# LBN Studio

Private, local-first Android application for comprehensive Lecture-Based Notes (LBN 2).

## Current foundation — 0.9.0
- Ordered lecture sessions and private audio intake.
- Durable audio chunk preparation with per-chunk checkpoints.
- sherpa-onnx v2.0.4 Android runtime integration.
- Offline multilingual Whisper tiny model installation from user-selected local files.
- Speech-to-English translation using Whisper's `translate` task.
- Local MediaCodec decoding and 16 kHz mono PCM preparation.
- Sequential on-device transcription with WorkManager foreground execution.
- Per-chunk transcript checkpoints in SQLite; interrupted sessions can resume without retranscribing completed chunks.
- Atomic exports: `Transcript.txt` and `Transcript.timing.json`.
- Optional token timing is retained only when the runtime returns matching token/timestamp arrays.
- Conservative overlap-aware transcript de-duplication across adjacent chunks from the same source audio part.
- Original chunk timing sidecar and per-chunk source boundaries remain intact.
- Unit tests cover de-duplication thresholds, punctuation, and non-overlapping windows.

## One-time model setup
The model is intentionally not bundled into the APK. Download and extract the multilingual `sherpa-onnx-whisper-tiny` archive from the [official sherpa-onnx ASR model releases](https://github.com/k2-fsa/sherpa-onnx/releases/tag/asr-models), then import:
- `tiny-encoder.int8.onnx`
- `tiny-decoder.int8.onnx`
- `tiny-tokens.txt`

The app copies them into its private internal model directory. Installation stages all three files before switching the directory; if activation fails, it attempts to restore the previous complete model. Model import is local; the app does not download weights.

## Transcript overlap and fidelity
The chunk planner uses a 15-second overlap to reduce boundary omissions. The readable transcript now compares only adjacent chunks from the same audio part whose source time windows overlap. It removes a repeated prefix only when at least four consecutive words match the previous chunk's suffix. This intentionally conservative rule avoids aggressive fuzzy deletion; unmatched or short repetitions remain. The timing sidecar preserves original per-chunk timing and text provenance is represented by the audio-part/chunk boundaries.

The sherpa-onnx v2.0.4 Kotlin binding exposes token strings and token timestamps, but not the native segment timestamp arrays. LBN stores usable token timing in `Transcript.timing.json`; it does not invent alignment when the model does not return matching timestamps.

Whisper tiny is an initial engine baseline, not a quality guarantee for every language, accent, or lecture recording. Benchmark it against whisper.cpp and stronger local models before declaring the engine production-ready.

## Privacy and permissions
- No Internet permission is declared by the Android app.
- No cloud transcription, AI fallback, telemetry, or automatic cloud backup.
- Original audio, prepared chunks, model weights and transcripts remain in app-private internal storage.
- User-selected files are read through Android's document picker and copied into app-private storage.
- Hosted CI workflows must not be triggered without explicit approval.

## Build and validation
Open in Android Studio and allow Gradle sync. sherpa-onnx resolves from JitPack. Android Gradle Plugin 8.7.3 and Kotlin 2.0.21 are configured. This source milestone has not yet been compiled or device-tested. Unit tests are included but have not yet been run. Validate dependency resolution, model loading, translation quality, token timestamp availability, codec coverage, foreground execution, memory use, interruption recovery and model replacement on-device before relying on it.
