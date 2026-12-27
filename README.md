# LBN Studio

Private, local-first Android application for comprehensive Lecture-Based Notes (LBN 2).

## Target device
Xiaomi Pad 6 · Android 14 · 8 GB RAM · 256 GB storage · Snapdragon 870.

## Milestone 0.3.0 — Local audio intake
- Native lecture session creation and listing.
- SQLite-backed session and audio-part metadata.
- Android document picker supports multiple audio files.
- Selected audio is copied into private app storage, grouped by lecture.
- Import order is recorded for each session.
- Sessions can be marked ready to prevent accidental additions.

## Principles
- Local-first processing; no cloud transcription or AI fallback.
- Preserve lecturer explanations, examples and qualifications.
- Personal-use application; no public service.
- No automatic cloud backup or memory synchronisation.
- Do not trigger hosted CI workflows without explicit approval.

## Build
Open in Android Studio and allow Gradle sync. Android Gradle Plugin 8.7.3 and Kotlin 2.0.21 are configured. This milestone has not yet been compiled or tested on a physical device.

## Privacy
Audio is copied to the app's private internal files directory. No broad shared-storage permission or upload is used. Automatic source-audio deletion after successful transcription is not implemented yet.
