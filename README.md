# Nexus AI

Android-only on-device AI assistant. Model weights are downloaded after installation, not embedded in the APK. No cloud inference.

## Development status

Foundation plus experimental LiteRT-LM chat adapter, including publisher-pinned Gemma 4 E2B/E4B sources, SHA-256 verification, local inference, cancellation, and conservative RAM checks. Actual Android inference and compatibility are not yet verified. Other engines and functions are planned.

## Build

JDK 21, Android SDK 36, Gradle 8.13: `gradle :app:testDebugUnitTest :app:lintDebug :app:assembleDebug`. CI publishes a debug APK only after checks pass. A stable release signing setup is required before production distribution.

[Delivery roadmap](docs/ROADMAP.md) | [LiteRT integration notes](docs/LITERT_MODELS.md)
