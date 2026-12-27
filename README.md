# LBN Studio

Private, local-first Android application for comprehensive Lecture-Based Notes (LBN 2).

## Current foundation — 0.6.0
- Native lecture sessions with ordered, private audio intake.
- Audio metadata validation and duration tracking.
- Versioned SQLite schema with foreign-key enforcement.
- Durable processing jobs and ordered chunk manifests with overlap windows.
- Local audio sample extraction into per-chunk M4A files using Android MediaExtractor/MediaMuxer.
- Per-chunk completion persisted in SQLite; interrupted jobs can resume without reprocessing completed chunks.
- WorkManager-backed preparation with unique-work protection.

## Processing boundary
This milestone prepares audio chunks only. It does **not** perform speech recognition, transcript merging, model inference, or note generation. The M4A muxer path depends on Android codec/container support; unsupported source audio fails explicitly. Chunk extraction is not a universal audio transcoder. Actual local transcription will be integrated and validated as a separate engine stage.

## Privacy and permissions
- No Internet permission is declared by the Android app.
- No cloud transcription, AI fallback, telemetry, or automatic cloud backup.
- Original audio and prepared chunks remain in app-private internal storage.
- User-selected document URIs are read through Android's document picker.
- Hosted CI workflows must not be triggered without explicit approval.

## Build and validation
Open in Android Studio and allow Gradle sync. Android Gradle Plugin 8.7.3 and Kotlin 2.0.21 are configured. This source milestone has not yet been compiled or device-tested. Validate supported source formats and interruption recovery on-device before relying on this stage.
