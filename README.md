# LBN Studio

Private, local-first Android application for comprehensive Lecture-Based Notes (LBN 2).

## Milestone 0.4.0 — Audio intake hardening
- Native lecture session creation and listing.
- SQLite-backed session and audio-part metadata, including duration.
- Android document picker supports multiple audio files.
- Selected audio is copied into private app storage, grouped by lecture.
- Import order is recorded for each session.
- Audio files are checked for readable media duration before being accepted.
- Failed or invalid imports clean up partial files and report per-file errors.
- Sessions cannot be marked ready until at least one valid audio part is present.
- SQLite foreign-key enforcement and a versioned schema migration are enabled.

## Principles
- Local-first processing; no cloud transcription or AI fallback.
- Preserve lecturer explanations, examples and qualifications.
- Personal-use application; no public service.
- No automatic cloud backup or memory synchronisation.
- Do not trigger hosted CI workflows without explicit approval.

## Build
Open in Android Studio and allow Gradle sync. Android Gradle Plugin 8.7.3 and Kotlin 2.0.21 are configured. This milestone has not yet been compiled or tested on a device.

## Privacy
Audio is copied to the app's private internal files directory. No broad shared-storage permission or upload is used. Automatic source-audio deletion after successful transcription is not implemented yet.
