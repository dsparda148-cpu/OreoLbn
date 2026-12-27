# llama.cpp Android integration
- Upstream: https://github.com/ggml-org/llama.cpp
- Pinned commit: a7309679fed956cbe27856a5e013835b8c658db5
- License: MIT; retain upstream LICENSE when distributing.
- Git submodule: third_party/llama.cpp. Initialize submodules before building.
- No model weights are bundled/downloaded; verify model licences independently.

## Build
Requires NDK 29.0.13113456 and CMake 3.31.6. Initial native ABI arm64-v8a. CPU-first build disables OpenMP, llamafile and OpenSSL; KleidiAI is enabled only for arm64. No global -march flags. App minSdk unchanged.

## Runtime
JNI wrapper around upstream C API. Uses model-provided chat templates when supported by the pinned llama.cpp formatter; unsupported custom/Jinja templates fall back to a plain system/user prompt. This fallback may reduce instruction-following quality and must be included in model acceptance testing. CPU-only first backend; native model/context resources are released after each inference call.

GGUF import checks magic/version, computes SHA-256 and atomically copies the file into app-private storage. Header screening is not proof of supported architecture or valid weights. Explicit foreground smoke test loads the model and generates a readiness phrase. Large models can exhaust memory or cause Android to terminate the process; start small and quantized.

LiteRT-LM remains active notes/council backend. No existing lecture jobs silently switch. GPU acceleration and production notes/council routing require device fidelity, memory, thermal and recovery tests.
