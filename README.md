# LBN Studio

Private, local-first Android application for creating comprehensive Lecture-Based Notes (LBN 2) from lecture audio.

## Target device
- Xiaomi Pad 6 · Android 14 · 8 GB RAM · 256 GB storage · Snapdragon 870

## Principles
- Local-first processing; no cloud transcription or AI fallback.
- Multiple ordered audio parts belong to an explicitly created lecture session.
- Preserve lecturer explanations, examples, qualifications and academic detail.
- Personal-use application; no public service.
- No automatic cloud backup or memory synchronisation.
- Never trigger hosted CI workflows without explicit approval.

## Current milestone
Foundation 0.2.0 establishes the Kotlin Android shell and bundled WebView interface. Transcription, local model inference, Model Council, persistent background recovery and document export remain future milestones.

## Build
Open in Android Studio and allow Gradle sync. This source milestone has not yet been compiled or validated on a device.

## Privacy
Audio is intended to remain in private app storage for local processing. External processing, cloud upload and automatic cloud backup are not part of the default design.
