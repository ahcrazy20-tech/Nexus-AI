# Nexus AI

Android-only on-device AI assistant for the Galaxy S26 Ultra and compatible Android devices. Model weights are downloaded after installation, not embedded in the APK. No cloud inference.

## Development status
Foundation build: Compose application, model artifact validation, local storage, resumable background download with SHA-256 verification, device information and CI. Actual inference adapters and catalog validation are upcoming; do not treat listed candidate models as supported yet.

## Build
JDK 17, Android SDK 35, Gradle 8.9: `gradle :app:testDebugUnitTest :app:lintDebug :app:assembleDebug`. CI publishes a debug APK only after checks pass. A stable release signing setup is required before production distribution.

[Delivery roadmap](docs/ROADMAP.md)
