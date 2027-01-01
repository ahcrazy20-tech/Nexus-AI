# Local attachments
- Android SAF grants selected file access; original is never modified. Document extraction is limited to 32 MiB file, 100,000 characters, 100 PDF pages, and 16 MiB per Office XML part. PDF text uses Android 15+ native extraction; scanned PDFs need a separate OCR engine.
- DOCX/DOCM main body and XLSX/XLSM cell data including cached formula results are read without executing macros or evaluating formulas. Old binary DOC/XLS are unsupported.
- Document retrieval uses lexical search with Arabic normalization and two local excerpts. It is an initial RAG-style component, not a complete semantic index.
- Images are decoded locally and resized to 1280 pixels maximum. Gemma image inference is experimental and not deterministic OCR. Images are not included in historical turns or retained on disk.
- Test gate: unit fixture tests for Arabic DOCX, Excel sheet/cell values, malicious XML and retriever; Android inference on real Gemma weights still pending.
