# GGUF runtime (experimental)
Pinned llama.cpp commit 2836c22f36f803f83b7bf6804f52f3d8ace96562 from https://github.com/ggml-org/llama.cpp. NDK 28.2, CMake 3.22.1, CPU ARM64 only. No executable server or external API. Model URLs and exact SHA-256/length checked against upstream LFS pointers:
- https://huggingface.co/ggml-org/Qwen3.5-4B-GGUF/raw/main/Qwen3.5-4B-Q4_K_M.gguf
- https://huggingface.co/gguf/Qwen3.5-9B-GGUF/raw/main/qwen3.5-9b-Q4_K_M.gguf
Catalog preserves the immutable revision of the uploaded artifact. Native adapter uses GGUF chat templates, 4096 context, 768 output cap, streaming UTF-8 text, exclusive engine lock, cancellation checked between prompt batches and generated tokens. GGUF multimodal projection not implemented; Gemma remains image route. No claim of Qwen model success until real weights run on a compatible device. Large 9B artifact may not fit current available RAM.

## ARM acceleration

Enable upstream KleidiAI CPU kernels for arm64-v8a with automatic capability dispatch; no forced global march flags. The upstream pinned llama.cpp selects its compatible KleidiAI release. This is not GPU offload. Compare actual generation token throughput and peak RAM on Galaxy S26 Ultra before claiming a speed improvement. OpenCL remains a separately gated experiment.
