package com.ahcrazy.nexusai.model

/**
 * Publisher LFS metadata, pinned to immutable revisions.
 * Listed for downloading, not a claim of successful Android inference.
 */
val verifiedCatalog = listOf(
    ModelSpec(
        "gemma4-e2b", "Gemma 4 E2B",
        "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/ee5aff3ceb300961612fa38b314dd4ff8dfabea0/gemma-4-E2B-it.litertlm",
        "3bbd6af6e175fec302cf1a0ebbbf13a0dd15a446215e20abec980042d9f27415",
        2481831936L
    ),
    ModelSpec(
        "gemma4-e4b", "Gemma 4 E4B",
        "https://huggingface.co/litert-community/gemma-4-E4B-it-litert-lm/resolve/80a37bb066c198b9464c839124b8541c33d5463f/gemma-4-E4B-it.litertlm",
        "5fe10535721076d52470ace26f54952b1648fbbaf5e56f707e5432a74dc5bd1d",
        3486040064L
    ),
    ModelSpec("qwen35-4b-q4", "Qwen 3.5 4B Q4_K_M",
        "https://huggingface.co/ggml-org/Qwen3.5-4B-GGUF/resolve/8d43d974efc48399cb58957ad49c8b26bf5a109c/Qwen3.5-4B-Q4_K_M.gguf",
        "217002fa8008ef4fc6d548353a3aebef055a96e6ff8e0e2c0953ef8254a89c14", 3032091584L),
    ModelSpec("qwen35-9b-q4", "Qwen 3.5 9B Q4_K_M",
        "https://huggingface.co/gguf/Qwen3.5-9B-GGUF/resolve/4ecffc987aebedd96bb275117b7be71ba6b8d430/qwen3.5-9b-Q4_K_M.gguf",
        "d784ce9eda1a5a7b51e8f705a9e6310844bf4f173654d115823c775fdea56d43", 6169341984L)
)
