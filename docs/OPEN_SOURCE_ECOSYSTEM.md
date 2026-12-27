# Open-source integration register

## Selection policy

The SaaS is dead AI & Agents catalogue (https://saasisdead.si/ai-and-agents) is a discovery index, not a dependency specification. It lists locally embeddable libraries alongside server/desktop products. LBN evaluates Android/JVM compatibility, offline operation, code and model-weight licensing, maintenance, resource use and data flow. Stars are discovery signals, not quality guarantees.

## Adopted patterns in 2.2.0

| Project | Relevant capability | LBN adoption |
|---|---|---|
| DeepEval (https://github.com/confident-ai/deepeval) | Test-case-oriented LLM evaluation | Native synthetic fidelity, grounding, qualifier, source-ID and context-boundary cases; no Python service or cloud judge. |
| Opik (https://github.com/comet-ml/opik) | Experiment tracking and evaluation observability | Local records capture model SHA-256, runtime/prompt/suite versions, per-case status, latency and output size. No telemetry upload. |
| Langfuse (https://github.com/langfuse/langfuse) | Trace/run observability | Local run-report design with model identity and per-case outcomes; server/client not bundled. |
| Handy (https://github.com/cjpais/Handy) | Local speech/dictation workflows | Alternative transcription UX/engine research candidate; sherpa-onnx remains until comparative audio tests justify change. |
| llama.cpp (https://github.com/ggml-org/llama.cpp) | Portable quantized local inference | Runtime portability candidate. Benchmark baseline first; a second Android native runtime needs a separate compatibility milestone. |
| RAGFlow (https://github.com/infiniflow/ragflow) | Document ingestion/retrieval | Retrieval design reference; server stack is not embedded. Future on-device retrieval must preserve transcript-block provenance. |

## Deliberately not bundled

- Ollama: useful local model server, but its normal daemon deployment is not an embedded Android runtime.
- Langfuse, Opik, Phoenix and DeepEval servers: their evaluation ideas are adopted; server infrastructure and telemetry are unnecessary for a private single-device app.
- RAGFlow: a substantial server platform that would duplicate native Android storage and workflows.
- Open WebUI, AnythingLLM, LobeHub, Dify, OpenClaw, AutoGPT, OpenHands, OpenCode and Goose: standalone products, not drop-in Android libraries. Their workflow ideas may inform future features.
- Fish Speech and other voice models: verify model-weight licenses separately from source-code licenses before redistribution or bundling.

## 2.2.0 local model benchmark

The opt-in benchmark runs sequentially over installed .litertlm models using LiteRT-LM on CPU. It uses synthetic examples only; no lecture transcript, user document or audio is read.

It checks modal qualifier preservation, retention of a count/sequence/location/date, source-block attribution, restraint from unsupported additions, and recovery of synthetic start/end markers at source lengths of 1,024, 3,072 and 6,144 characters.

Each case reports PASS, FAIL or NOT_RUN with elapsed time, output length and explanation. Context probes are observed prompt-size tests, not a declared context-window measurement. Runtime failure, memory pressure and truncation are outcomes, not invented context claims.

Reports are stored in app-private storage and contain model hashes and synthetic test results only. No benchmark data is uploaded. The benchmark is opt-in because it can consume significant time, battery and memory. It never changes model assignments or note-generation settings automatically.

## Future integration gates

1. Verify upstream repository, maintenance, source license and model-weight license separately.
2. Confirm Android ABI/runtime compatibility and offline behavior.
3. Benchmark on-device before making a backend or model the default.
4. Keep inference adapters replaceable; transcript and note persistence must not depend on one runtime.
5. Preserve original transcripts, source IDs, time ranges and revision history through retrieval and agent workflows.
