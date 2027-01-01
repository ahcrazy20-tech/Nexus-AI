# Optional capability packs
All downloads are optional, immutable URLs with exact sizes and SHA-256 checks before publication. Custom metadata is supplied by the user, and not proof of runtime compatibility. 
- Fast: Gemma 4 E2B (user confirmed on Galaxy S26 Ultra).
- Power: Qwen 3.5 4B / 9B GGUF, CPU inference; compatibility and speed depend on available memory.
- Multimodal: Gemma 4 E4B; use device tests, not family claims.
- OCR: download selected fast Arabic or English packs, or explicitly select the experimental accuracy mode and matching packs. Both mode requires both languages. Fast remains the default; downloading an accuracy pack does not change it. Accuracy packs total 28,004,325 bytes; publisher tag 4.1.0, exact bytes verified in [CI](https://github.com/ahcrazy20-tech/Nexus-AI/actions/runs/53119088274). Improvement is expected relative to fast but document-specific accuracy is not guaranteed.
- Speech: Qwen3-ASR archive, requires an additional 2 GiB extraction reserve and 3 GiB available RAM minimum. Arabic neural voice: 256 MiB extraction reserve.
RAM estimates are planning heuristics, not measured peaks. Only device benchmark and actual inference verify performance. No automatic pack downloading.
Wikipedia live API response validated in the same CI run; Brave/Tavily parser tests use fixtures, live service requires user's own key.

Host English OCR recognized a generated sample; Arabic host smoke returned unexpected text [run](https://github.com/ahcrazy20-tech/Nexus-AI/actions/runs/53119926075). Arabic accuracy mode remains experimental, not a validated improvement. Use fast or select individual languages and review the extracted text.

Independent host Tesseract 5.5.0 with the exact SHA-256 verified Arabic pack returned blank in ordinary PSM modes but recognized `مرحبا بكم في مصر.` after whitespace cropping and raw-line mode (PSM 13). 0.7.2 retries blank page OCR using cropped light-background input in raw-line mode. This is a host sample, not proof of Android accuracy or general documents.
