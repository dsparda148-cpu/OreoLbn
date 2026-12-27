# Local model runtime architecture

## Runtime selection
Detailed note generation supports two local backends:
- LiteRT-LM (.litertlm), the established default.
- llama.cpp (GGUF), experimental and selectable only after a successful local smoke test matching the installed model's SHA-256.

Both are behind NotesRuntimeRouter. The notes-generation worker does not call either inference engine directly.

## Run integrity
Before WorkManager queues a run, NotesRuntimeSelection freezes the chosen runtime ID and exact model SHA-256 for that lecture session in app-private SharedPreferences. A paused/failed run validates both before resuming. Missing or changed model bytes block recovery; no fallback or model substitution occurs. Starting a fresh run from NOTES_READY captures the currently selected runtime again.

## Execution
Both backends process prompts sequentially. llama.cpp creates one native model/context for the batch sequence, reuses it for each batch and releases it at completion. The pinned C API supports a finite set of built-in chat templates rather than arbitrary Jinja templates; unsupported templates fall back to a plain system/user prompt, which can reduce instruction-following quality and must be checked during model acceptance. Each completed batch still passes the existing strict JSON and source-block coverage validation before its SQLite checkpoint is accepted.

## Scope
This milestone routes detailed note generation only. Semantic omission audit, correction proposals, benchmark harness and council remain on their established LiteRT-LM paths. Their migration requires explicit role-specific runtime assignments, frozen model identities and independent tests; it is not implied by this router.

## Privacy and limits
All model files and run metadata stay in app-private storage. No Internet permission, cloud fallback, automatic download or telemetry is introduced. llama.cpp is CPU-first and experimental. Long JNI inference calls cannot be interrupted mid-token by WorkManager; cancellation is observed between batches. Memory use, thermal behavior, prompt limits and output fidelity require real-device validation.
