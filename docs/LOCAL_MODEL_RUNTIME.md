# Local model runtime architecture

## Stage routing
The common NotesRuntimeRouter serves:
- Detailed notes generation.
- Semantic omission auditing.
- Transcript-grounded correction proposals.

Each stage uses LiteRT-LM (.litertlm) or experimental llama.cpp (GGUF). LiteRT-LM remains the default. llama.cpp is selectable only after a local smoke test for the exact installed GGUF SHA-256.

## Run integrity
Generation retains its original per-session runtime and SHA-256 assignment. Audit and correction have independent per-session stage assignments, also frozen by runtime ID and model SHA-256. A resumed stage validates the exact same model bytes; missing, unknown or changed assignments block recovery rather than silently switching engines. A fresh audit after a completed audit can capture the currently selected runtime. Correction keeps its first assignment for the session so WorkManager retries cannot change models mid-task.

## Local execution ledger
filesDir/reports/runtime-execution.jsonl is an append-only, local-only stage ledger. Each batch records UTC timestamp, session ID, stage, runtime, model SHA-256, runtime version, prompt version, batch index, prompt character count, output character count, elapsed milliseconds and outcome/error class. It never records transcript text, prompt text, model output, audio, filenames or personal device details. This is execution observability, not model-quality scoring. The file can grow over time; no automatic deletion policy is currently imposed.

## Council boundary
The two-model fidelity/skeptical-claim council retains its two distinct LiteRT-LM model files and existing independently checkpointed outputs. Each reviewer pass now uses the common inference router and local execution ledger, but its explicit CouncilModelSelection assignment remains authoritative; no single selected notes model replaces either reviewer. llama.cpp council assignments are not enabled. Any future multi-runtime council must preserve separate role-level model fingerprints and dual-pass recovery.

## Execution and limitations
Both stage engines process batches sequentially. llama.cpp creates one native model/context for a batch sequence and releases it afterward. The pinned C API supports a finite set of built-in chat templates rather than arbitrary Jinja templates; unsupported templates use a plain system/user prompt fallback, which can reduce instruction-following quality and must be checked during model acceptance. Long JNI inference calls cannot be interrupted mid-token; cancellation is observed between batches.

## Privacy
Model files, checkpoints, stage assignments and ledger remain in app-private storage. No Internet permission, cloud fallback, automatic model download or external telemetry is introduced. No lecture content is written to the execution ledger.
