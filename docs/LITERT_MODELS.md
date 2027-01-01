# First local inference adapter (experimental until Android smoke test)

Engine pinned at LiteRT-LM 0.21.0. Source API was inspected at the corresponding tag: https://github.com/google-ai-edge/LiteRT-LM/tree/v0.21.0/kotlin/java/com/google/ai/edge/litertlm

Gemma 4 model license on publisher cards: Apache-2.0.
- E2B publisher pointer: https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/raw/main/gemma-4-E2B-it.litertlm. Commit `ee5aff3ceb300961612fa38b314dd4ff8dfabea0`.
- E4B publisher pointer: https://huggingface.co/litert-community/gemma-4-E4B-it-litert-lm/blame/main/gemma-4-E4B-it.litertlm. Commit `80a37bb066c198b9464c839124b8541c33d5463f`.
- Exact URL, SHA-256, byte counts in VerifiedCatalog.kt.

Initial adapter CPU only, 4096 context tokens and max 768 output tokens. Thinking option requests the engine's reasoning mode; only final answer text is shown. No model-generated tool execution. Chat history retained in ViewModel; durable conversation storage is not implemented yet. Reinitializes engine every turn to bound resource residence; optimize after real device measurements. Available memory preflight is conservative, not a guarantee against OOM.

Verification needed: compile and lint; E2B and E4B download with known hash; airplane-mode Arabic/English chat, cancel, rotation and memory pressure on ARM64; measure CPU/GPU time and peak PSS. No claims about measured performance or tested model compatibility yet.

## On-device smoke test

Build both APKs with `gradle :app:assembleDebug :app:assembleDebugAndroidTest`. Install both APKs on the same Android device with matching debug signing. In Nexus AI, download E2B and wait until verified; then switch on airplane mode and run from the connected development PC:

```sh
adb shell am instrument -w -e class com.ahcrazy.nexusai.LocalModelSmokeTest -e modelId gemma4-e2b com.ahcrazy.nexusai.test/androidx.test.runner.AndroidJUnitRunner
```

Repeat with `gemma4-e4b`; also inspect available RAM and capture the peak PSS during generation. A skipped test (no modelId) is not proof of inference. Debug signing keys should not be relied on for production updates.
