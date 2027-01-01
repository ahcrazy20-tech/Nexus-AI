# 0.6.0 physical-device beta checklist

- Install the ARM64 build. A debug build from a different CI runner may have a different signing key. A signature mismatch is not a migration failure: do not uninstall valuable data without backup. A production signing key is not configured.
- Download Gemma E2B or Qwen 4B from Models, verify download and test text in airplane mode.
- Test a photo/OCR and PDF/Office text; save two documents and use Search saved library.
- Download Qwen3-ASR pack and use audio clip or Neural mic, test Arabic and English with known speech. Check stop/cancel, no network, and thermal/available RAM.
- Download Arabic Miro V2 and play a local Arabic response; stop audio mid-playback.
- On Device screen compare 2, 4, 6 and 8 CPU threads using the same Qwen prompt. Record generated token count, first text, decode rate and available RAM. Do not compare unlike models or context.
- Video stills and audio clips remain bounded previews, not full-video analysis. The independent OpenCL lab has a separate package and is not production-ready.

Record model IDs, APK version, RAM, logs and error messages. CI checks compilation, lint, JVM tests and instrumentation APK assembly; actual on-device model inference and instrumentation execution remain unverified.
