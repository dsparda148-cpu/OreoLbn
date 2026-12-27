# LBN Studio

Private, local-first Android application for comprehensive Lecture-Based Notes (LBN 2).

## Current foundation — 2.5.0

- Routes detailed notes generation, semantic omission auditing and correction suggestions through the same local LiteRT-LM / llama.cpp runtime router.
- Audit and correction stages freeze their own runtime ID and exact model SHA-256 per lecture session. Interrupted work cannot silently resume on a different model.
- Adds a private append-only JSONL execution ledger with session/stage, runtime/model fingerprint, prompt version, batch index, character counts, elapsed time and outcome. Transcript, prompt and generated text are never written to the ledger.
- LiteRT-LM remains the established default. llama.cpp remains experimental and requires its matching local smoke test.
- The independent two-model council retains its two distinct LiteRT-LM files and role-specific checkpoints, while both reviewer passes now use the common router and private execution ledger. No single-model selection replaces either reviewer; llama.cpp council execution remains disabled.
- No cloud inference, external telemetry, model downloads or automatic fallback.

## Previous foundation — 2.4.0

- Adds a common local notes-runtime router with selectable LiteRT-LM and llama.cpp backends.
- Connects GGUF/llama.cpp to the real detailed-notes generation worker; the model is loaded once per batch sequence and released afterward.
- Adds explicit in-app runtime selection. llama.cpp can only be selected after its smoke test passes for the exact installed GGUF SHA-256.
- Freezes runtime identity and model fingerprint per lecture-generation run. Paused/failed jobs cannot silently resume with a different runtime or replaced model.
- LiteRT-LM remains the established default. Audit, correction and council stages remain on their existing LiteRT-LM paths until separately adapted and validated.
- No automatic runtime fallback, cloud processing, model downloads or telemetry.
- Runtime switching is a new-run choice; it never changes a job already in progress.

## Previous foundation — 2.3.0

- Pins upstream llama.cpp as a source submodule and adds native Android CMake/JNI CPU inference for GGUF.
- Adds private GGUF import, header/version screening, SHA-256 fingerprinting and atomic replacement.
- Adds an explicit foreground model load/inference smoke test; header screening alone is not proof of compatibility.
- Uses model-provided chat templates when available. CPU-first backend; GPU acceleration and notes/council routing await device fidelity, memory and thermal tests.
- LiteRT-LM remains active notes/council backend. Existing lecture jobs are not silently switched.
- Requires NDK 29.0.13113456 and CMake 3.31.6; initial native ABI arm64-v8a.
- No cloud fallback, model downloads, model weights or network permission.

## Previous foundation — 2.2.0

## Open-source integration and model intelligence — 2.2.0
- Adds an opt-in, fully local benchmark over installed LiteRT-LM models, executed sequentially on CPU.
- Uses synthetic, transcript-free cases for qualifier preservation, detail retention, source attribution, unsupported-addition restraint and progressively larger context-boundary probes.
- Reports per-case PASS/FAIL/NOT_RUN, elapsed time, output length, model SHA-256, runtime version, prompt version and suite version. It avoids universal quality scores and unverified context-window claims.
- Benchmark reports remain in app-private storage; no lecture transcript, audio, user file or telemetry is uploaded.
- Adds an in-app Model Intelligence Lab. Benchmarking is opt-in because it can consume significant time, battery and memory.
- Adds docs/OPEN_SOURCE_ECOSYSTEM.md, documenting how DeepEval, Opik, Langfuse, Handy, llama.cpp and RAGFlow inform native design and why server/desktop products are not bundled as Android dependencies.
- LiteRT-LM and sherpa-onnx remain current execution backends. llama.cpp remains a runtime-portability candidate pending measured Android compatibility.
- No new external runtime dependency, network permission, cloud fallback or automatic model download is introduced.

## Previous foundation — 2.1.0

Private, local-first Android application for comprehensive Lecture-Based Notes (LBN 2).

## Genuine multi-model local council — 2.0.0
- Adds a private local registry for additional user-imported `.litertlm` reviewer models. Every import is copied into app-private storage, hashed to avoid duplicate model files, initialized and inference-tested locally before activation.
- The existing notes-generation model is the first council candidate; a second, distinct model file must be imported before a council can run. A single model cannot masquerade as two independent reviewers.
- The fidelity and skeptical-claim reviewers execute on two different model files. Both passes retain strict source-ID validation and durable per-reviewer checkpoints.
- Models are loaded sequentially; LiteRT-LM engines close between passes to reduce simultaneous memory pressure. An interrupted second pass can resume without rerunning the completed first pass.
- Council reports identify the actual model names used. Different models reduce shared-model coupling but do not prove statistical independence, factual correctness or completeness.
- No model weights are bundled or downloaded. Users choose each model file; all inference and model storage remain local. Existing 1.9.0 reports remain readable.

## Model assignment and run integrity — 2.1.0
- Adds explicit user assignment of installed local models to the fidelity and skeptical-claim reviewer roles. The same model cannot fill both roles.
- Model choices persist locally. Each lecture session freezes its model pair when a council run begins; paused or failed sessions resume with that same pair rather than silently switching models under saved checkpoints.
- A fresh council run after a completed report uses the currently selected pair. If a model required by an interrupted run is missing, resume is blocked with a recovery explanation rather than mixing model outputs.
- The council panel lists installed model names and file sizes and exposes the current role assignments.
- Adds focused unit tests for distinct-model enforcement, missing-model rejection and valid role assignments.
- This is explicit user-controlled assignment, not automatic capability ranking. LBN does not claim to infer model quality or context capacity from filenames or file size.

## Current foundation — 1.5.0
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
- Deterministic transcript structuring into bounded ordered blocks with source chunk IDs, audio-part position and source time ranges.
- Derived structure does not rewrite the immutable source transcript; overlap de-duplication is applied only to the derived view.
- SQLite foundation for note documents, ordered note sections, per-source coverage records and verification findings.
- User-triggered, recoverable WorkManager transcript-structure pass with visible session states.
- Rebuilds invalidate previous note sections and verification records so stale notes cannot silently survive a changed source structure.
- LiteRT-LM 0.16.1 Android runtime integrated for private on-device text inference.
- User-imported `.litertlm` notes model is staged, inference-tested on CPU, then activated atomically; previous model is preserved if validation or activation fails.
- Transcript-grounded local note generation through LiteRT-LM, with bounded source batches and durable per-batch output checkpoints.
- Strict JSON response validation rejects missing/unknown source IDs and sections that fail to map every source block.
- Generated notes include detailed sections, Key Points, Active Recall Q&A, and flagged uncertainties; SQLite coverage records map every source block to a note section.
- Unit tests cover overlap de-duplication, source mapping, block ordering/splitting, invalid timing, notes batch preservation, required output sections and incomplete-coverage rejection.

## Independent local model-council review — 1.9.0
- Adds two separately prompted, sequential review passes over every source block and its mapped notes: a fidelity reviewer focused on omissions and preservation, and a skeptical-claim reviewer focused on unsupported assertions and distorted qualifications.
- Each pass returns strict, source-ID-validated findings with confidence and rationale. The app compares findings, shows exact-text overlap and reviewer-specific concerns, and retains both reviewers' complete observations.
- Council batches checkpoint each reviewer result independently, allowing interrupted runs to resume without repeating completed passes.
- The council never rewrites or auto-accepts note content. Findings are review targets for the user.
- In 1.9.0 both passes used the same imported local model. Version 2.0.0 replaces that limitation with two different user-imported local model files.

## Revision intelligence and source traceability — 1.8.0
- Adds a section-level evidence viewer showing the exact stored transcript-structure passages linked to each note section, including audio-part position, source time range and originating chunk IDs.
- Adds chronological revision history for manual edits, accepted AI proposals and restores; both before and after text remain available.
- Any saved revision can be restored to either its before or after state. A restore is recorded as a new revision rather than overwriting history.
- Manual edits, accepted corrections and restores mark outstanding proposals stale and invalidate semantic-audit/final-review records.
- Adds a final verification and provenance export containing the latest semantic omission audit, section-by-section transcript evidence and complete revision ledger.
- The final report is blocked when the latest semantic audit predates any recorded note revision; rerun the local omission audit after edits before exporting.
- This is a traceability and freshness record, not proof of factual correctness or a guarantee that the local model detected every omission.

## AI-assisted correction review — 1.7.0
- Adds local LiteRT-LM correction proposals driven by the latest semantic omission audit.
- Each proposal is scoped to a note section and includes linked transcript blocks and audit findings.
- The model must return a complete replacement section, preserve supported details, avoid outside facts and disclose ambiguity.
- Suggestions are stored locally and shown as original-versus-proposed text with source identifiers and rationale.
- No change is applied automatically. Explicit per-proposal approval is required.
- Acceptance checks that the original section has not changed, records revision history, updates Markdown and invalidates the old semantic audit. Rejected suggestions leave notes unchanged.
- Manual edits also enter local revision history. Suggestions are aids, not proof of factual accuracy.

## Editable notes and DOCX export — 1.6.0
- Adds a local section-by-section review editor for generated notes; headings and Markdown content can be corrected without rebuilding the transcript.
- Saves corrections transactionally in SQLite and reconstructs the complete Markdown document from ordered note sections.
- Any correction invalidates prior semantic omission audit batches and reports, ensuring an old audit is never presented as validation of edited content. Rerun the audit after editing.
- Adds a dependency-free OOXML DOCX writer using Android/JVM ZIP support; exports locally through the Android document picker with headings, paragraphs, lists and quote styling.
- DOCX generation is source-only at this milestone and still requires validation in Word-compatible readers on-device.

## Semantic omission audit — 1.5.0
- Adds a user-triggered, fully local second-pass comparison between every transcript structure block and the note-section text linked to that block.
- Audit output classifies each block as PRESERVED, PARTIAL, or OMITTED; records potentially missing details and potentially unsupported note claims; and requires exactly one validated result per source block.
- Audit batches are checkpointed in SQLite and can resume after interruption. Reports are persisted as verification records and can be viewed or exported as Markdown.
- A clean report means the local model did not flag an issue; it is not proof of completeness or external factual verification. Human review against the original transcript/audio remains necessary.

## Local exports and source-coverage audit — 1.4.0
- Export complete notes as Markdown or paginated PDF through Android's document picker.
- Export the source transcript as plain UTF-8 text.
- Export a block-by-block structural coverage report as Markdown.
- Exports are generated locally and written only to a destination explicitly selected by the user.
- PDF output uses Android's native PdfDocument API; no network access or external document service is involved.
- The coverage audit checks that every transcript structure block has a valid database mapping to a note section. A PASS means structural links are present; it is not a semantic omission audit or factual verification.

## Transcript structure and notes foundation
The structure pass is deterministic and conservative. It groups existing transcript sentences into bounded blocks (up to four sentences or approximately 1,200 characters), retains each block's originating audio-part/chunk reference and source time window, and records invalid timing as a flag rather than correcting it. It does not invent topic headings, paraphrase the lecturer, or generate notes. Original chunk transcripts remain unchanged.

SQLite stores structured transcript blocks, note documents, ordered note sections, per-source coverage records, verification findings and resumable note-generation batch checkpoints. The current notes pass verifies structural coverage, but independent factual verification and model-council review remain future stages.

## Offline notes model setup
Import a compatible `.litertlm` model from the Offline notes model panel. The file is copied into app-private storage, initialized with LiteRT-LM on CPU, and sent a short local smoke-test prompt before it becomes active. Failed imports do not replace a previously working model. Model weights are not bundled or downloaded by the app. The current runtime uses CPU as the conservative baseline; GPU/NPU backends require separate compatibility and thermal benchmarks before being enabled.

The project toolchain was advanced to Android Gradle Plugin 8.10.0 and Kotlin 2.2.10 for LiteRT-LM 0.16.1 compatibility. Use Gradle 8.11.1 or newer within the AGP 8.10 line. The latest LiteRT-LM release line requires a newer Kotlin metadata level, so the dependency is deliberately pinned rather than using `latest.release`.

## Generating complete lecture notes
After a session reaches `STRUCTURE_READY`, choose **Generate detailed notes**. LBN processes bounded source batches sequentially through the imported local model, stores each validated batch result in SQLite, and resumes completed batches after an interruption. Every response must account for every source block in its batch; unknown or omitted IDs are rejected. The final document includes topic/subtopic sections, Key Points, Active Recall questions with answers, and passages the model flagged for review. Each source block receives a coverage record linking it to a generated note section. This is structural coverage checking, not an independent fact-check or proof that the model preserved every nuance perfectly.

## Running transcript structure
After a session reaches `TRANSCRIPTION_READY`, choose **Build structure**. LBN creates deterministic transcript blocks locally and exposes their source audio-part, time-window and chunk references. The pass is idempotent and can be retried; rebuilding clears stale note sections and verification records and advances the source revision. It does not generate topic labels, summaries or AI notes yet.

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
Open in Android Studio and allow Gradle sync. sherpa-onnx resolves from JitPack. Android Gradle Plugin 8.10.0 and Kotlin 2.2.10 are configured; Gradle 8.11.1 or newer is required. The `dev/lbn-studio-foundation` GitHub Actions workflow runs JVM unit tests, Android lint and a debug APK build, then checks the packaged application ID/version and verifies that the APK does not declare `android.permission.INTERNET`. The first complete green CI run was verified on 2026-12-27 at commit `de77eb641cddc3a647e64901b50819a31d71ca12`; it uploaded the `LBN-Studio-debug` APK and test reports. This confirms compilation and JVM tests, not installation or runtime correctness on a physical device. Still validate model import/loading and generation, JSON response compatibility, Whisper translation quality, token timestamp availability, codec coverage, foreground execution, memory/thermal behaviour, interruption recovery and model replacement on-device before relying on those paths.
