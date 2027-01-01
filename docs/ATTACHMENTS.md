# Local attachments
- Android SAF grants selected file access; original is never modified. Document extraction is limited to 32 MiB file, 100,000 characters, 100 PDF pages, and 16 MiB per Office XML part. PDF text uses Android 15+ native extraction; scanned PDFs need a separate OCR engine.
- DOCX/DOCM main body and XLSX/XLSM cell data including cached formula results are read without executing macros or evaluating formulas. Old binary DOC/XLS are unsupported.
- Document retrieval uses lexical search with Arabic normalization and two local excerpts. It is an initial RAG-style component, not a complete semantic index.
- Images are decoded locally and resized to 1280 pixels maximum. Gemma image inference is experimental and not deterministic OCR. Images are not included in historical turns or retained on disk.
- Test gate: unit fixture tests for Arabic DOCX, Excel sheet/cell values, malicious XML and retriever; Android inference on real Gemma weights still pending.

## Memory and voice
Local SQLite stores up to 100 chat turns and 30 opt-in saved documents. Users can clear conversation history, select a stored document, and delete it. No cloud sync. Voice input uses Android's on-device recognizer (API 31+, installed language required), never a network recognizer fallback. Playback selects only installed non-network TTS voices; Arabic availability and quality depend on device voices. A dedicated neural ASR/TTS runtime remains a separate milestone.

Smart model selection chooses the smallest eligible installed artifact for simple chat and the largest eligible artifact for reasoning or attachments, using conservative available-RAM bounds. Manual selection remains available. This is not a benchmark-based ranking.

## Audio and video
Audio/video files are opened through the Android content resolver. Audio tracks decode with Android MediaExtractor/MediaCodec, convert to mono 16 kHz WAV, and are capped at 30 seconds. Gemma audio input is experimental; this is not a verified long-form ASR engine. Video analysis uses four timestamped sampled stills in one contact sheet, not full video understanding or audio. Select Audio clip to analyze the first 30 seconds of a video's audio separately. Both remain in memory only and are cleared when removed.
