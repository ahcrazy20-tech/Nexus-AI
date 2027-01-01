# Nexus AI

Android-only local AI assistant with optional internet research. Model packs download after installation, not inside the APK. Local inference does not require a cloud API.

## What works in the 0.7 series

- Local LiteRT-LM Gemma and llama.cpp GGUF chat, explicit model selection, cancellation, memory checks and CPU benchmark.
- Local document import, OCR, searchable saved documents, code workspace and response export.
- Optional Qwen3-ASR neural transcription (including microphone), Arabic Miro V2 neural voice and system speech fallback.
- Opt-in internet lookup: Brave and Tavily with your API key; Wikipedia without a key (reference lookup, not full-web search). Only the current query goes to the selected search provider, with cited local answer synthesis.
- Calculator, unit and date conversion, and CSV numeric analysis without executing code.
- Optional publisher-pinned model and capability packs; exact sizes and SHA-256 checked, RAM/storage estimates shown. Experimental high-accuracy OCR is selectable; actual accuracy varies.

## Try the app

The owner verified 0.5 Gemma E2B generation on Galaxy S26 Ultra. Later builds pass Android Gradle unit tests, lint and APK assembly; host tests validate specific model operations. This is not proof of physical-device performance for all new features. See the [device acceptance checklist](https://github.com/ahcrazy20-tech/Nexus-AI/issues/17).

Install **Nexus AI Trial** alongside the original app. The trial has separate private data and requires its own model downloads. For an update to the original, the matching original signing key is required. Do not uninstall the working app to test a trial. [Trial installation and signing](docs/INSTALL_TRIAL.md).

1. Open Models and download Gemma 4 E2B, then start local chat.
2. Open Tools for web lookup or deterministic utilities. Internet research is opt-in. Brave/Tavily need user-supplied API keys; live Wikipedia endpoint has been verified.
3. Add optional packs only as needed. [Capability packs and constraints](docs/CAPABILITY_PACKS.md).
4. For device performance, use CPU benchmark. OpenCL is an experimental separate branch, not enabled in main until tested on hardware.

## Build

JDK 21, Android SDK 36, Gradle 8.13:
```sh
gradle -PnexusTrial=true :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:assembleDebugAndroidTest
```

CI publishes a trial APK only after checks pass. CI debug signing is ephemeral; a stable private test signer is used for delivered trial updates when available. Production signing is distinct and owner-managed. Building the instrumentation APK is not equivalent to running it on a device.

[Development roadmap](docs/ROADMAP.md) · [LiteRT notes](docs/LITERT_MODELS.md)
