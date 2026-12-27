# LBN Studio

Private, local-first Android application for comprehensive Lecture-Based Notes (LBN 2).

## Current foundation — 0.5.0
- Native lecture sessions with ordered, private audio intake.
- Audio metadata validation and duration tracking.
- Versioned SQLite schema with foreign-key enforcement.
- Durable processing-job records and ordered audio chunk manifests.
- Ten-minute chunk windows with fifteen-second overlap metadata.
- WorkManager-backed local preparation task with unique-work protection.
- Session UI displays processing-plan state and planned chunk count.

## Processing boundary
The preparation worker currently creates a persistent chunk manifest only. It does **not** split or transcode audio, run speech recognition, or generate notes. Those capabilities will be added as separate local-only engine stages and validated before being presented as complete.

## Privacy and permissions
- No Internet permission is declared by the Android app.
- No cloud transcription, AI fallback, telemetry, or automatic cloud backup.
- Audio remains in app-private internal storage.
- User-selected document URIs are read through Android's document picker.
- Hosted CI workflows must not be triggered without explicit approval.

## Build and validation
Open in Android Studio and allow Gradle sync. Android Gradle Plugin 8.7.3 and Kotlin 2.0.21 are configured. This source milestone has not yet been compiled or device-tested.
