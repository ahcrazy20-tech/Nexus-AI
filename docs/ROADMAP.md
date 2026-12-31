# Nexus AI — delivery gates
Target: Android, primarily Galaxy S26 Ultra with 12 GB RAM. Never assume total RAM is available to inference. No cloud inference. Download weights after install; no weights in APK. Candidate names are planning inputs and not confirmed artifact availability or compatibility.

| Phase | Deliverable | Exit evidence |
|---|---|---|
| 1 | Compose project, Android CI | compile, lint, tests, APK |
| 2 | Local engines (llama.cpp, LiteRT-LM, sherpa-onnx) | real inference with pinned runtime and fixtures |
| 3 | Model manager | verified catalog, resume/cancel/storage checks, download integration tests |
| 4 | Conversation and reasoning | token stream, cancel, chat history, real outputs |
| 5 | Images/OCR | tested offline image pipeline |
| 6 | PDF/Word/Excel | extraction with limits and clear unsupported-format errors |
| 7 | Video/audio | offline media extraction and ASR |
| 8 | Coding/projects | local scoped files, safe diffs and confirmation |
| 9 | Memory/RAG | local indexing, search, delete/export |
| 10 | Arabic voice assistant | Arabic speech input/output on-device |
| 11 | Router | task and memory-aware routing with manual override |
| 12 | Device optimization | measured latency, peak PSS, temperature, battery |
| 13 | Tests | automated + real Android ARM64 device verification |
| 14 | APK | reproducible build, stable signing plan, installation and migration test |

## Foundation status
Initial Android source, CI, artifact metadata validation, SHA-256 download and resumable WorkManager job. CI and runtime verification are pending. Models are candidates only until their exact artifact URLs, sizes, digests, licenses and compatible engines are checked. Imports, device-specific optimization and inference are not claimed operational yet.

Quantization experiments: 4B Q6/Q8, 9B Q4/Q5, 12/14B Q3/Q4, 27/32B Q2 experimental only; test peak memory and quality before enabling. Use one heavy model at a time, cap context/KV cache, unload under pressure. Larger models may be unsuitable on 12 GB RAM.

Privacy: weights in app-private storage; network permissions for downloads only. Do not upload user prompts or documents, or persist credentials/log sensitive content. Do not ship unverified downloads. No release signing key is created or committed by this foundation.
