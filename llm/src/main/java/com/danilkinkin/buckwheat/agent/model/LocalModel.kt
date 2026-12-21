package com.danilkinkin.buckwheat.agent.model

// One downloadable on-device model. Values are taken from the publisher's model card and the
// LiteRT community repository so the manager can show real sizes and check the download.
data class LocalModel(
    val id: String,
    val displayName: String,
    val fileName: String,
    val downloadUrl: String,
    val sizeBytes: Long,
    // Null when the publisher gates the weights and does not expose a public hash.
    val sha256: String?,
    val licenseName: String,
    val licenseUrl: String,
    val requiresLicenseAcceptance: Boolean,
    // Peak memory measured by the publisher on a flagship phone, used for the device check.
    val peakMemoryBytes: Long,
    val contextTokens: Int,
    val supportsToolCalling: Boolean,
)

object ModelCatalog {
    // Default: Apache-2.0 and ungated, so it downloads in one tap without a license round trip.
    val qwen = LocalModel(
        id = "qwen3.5-0.8b",
        displayName = "Qwen3.5 0.8B",
        fileName = "Qwen3.5-0.8B_mixed48_h1024.litertlm",
        // Pinned to immutable HF commit (verified 2026-12-10) so URL+SHA stay paired.
        downloadUrl =
            "https://huggingface.co/litert-community/Qwen3.5-0.8B/resolve/" +
                "3c9bcc8abb15bb26e89ed2b046b9cc800a606760/" +
                "Qwen3.5-0.8B_mixed48_h1024.litertlm",
        sizeBytes = 486_539_264,
        sha256 = "61c65dbcaa86461184df1b60a82941c5d3e65fb535411d1b2192ccf222e98b35",
        licenseName = "Apache 2.0",
        licenseUrl = "https://huggingface.co/litert-community/Qwen3.5-0.8B/blob/main/README.md",
        requiresLicenseAcceptance = false,
        peakMemoryBytes = 1_300_000_000,
        contextTokens = 4096,
        supportsToolCalling = true,
    )

    // Cashiro's model family, verified 2026-12-21 from the Hugging Face API and model card:
    // immutable commit 60257f9f1d00ca1f24cc5ce3b829b4139be1ca2b, LFS sha256
    // c4a9b7289365ab80fe599b844b77ad253eb3c53fb0e5d963d699146a6f01255e, size 1,597,922,856 B,
    // Apache-2.0 (upstream Qwen/Qwen2.5-1.5B-Instruct card), 4096-token KV cache (the file name
    // says ekv4096 and the card benchmarks it at 4096). The q8 variant is the one its card
    // documents for LiteRT-LM (0.18.0+; this project is on 0.20.1).
    val qwen25 = LocalModel(
        id = "qwen2.5-1.5b-instruct",
        displayName = "Qwen2.5 1.5B Instruct",
        fileName = "Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm",
        downloadUrl =
            "https://huggingface.co/litert-community/Qwen2.5-1.5B-Instruct/resolve/" +
                "60257f9f1d00ca1f24cc5ce3b829b4139be1ca2b/" +
                "Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm",
        sizeBytes = 1_597_922_856,
        sha256 = "c4a9b7289365ab80fe599b844b77ad253eb3c53fb0e5d963d699146a6f01255e",
        licenseName = "Apache 2.0",
        licenseUrl = "https://huggingface.co/Qwen/Qwen2.5-1.5B-Instruct/blob/main/LICENSE",
        requiresLicenseAcceptance = false,
        // Model card peak RSS: 2216 MB on a Galaxy S25 Ultra, CPU, 4096 context.
        peakMemoryBytes = 2_216_000_000,
        contextTokens = 4096,
        // Qwen2.5 supports tool calling, and its LiteRT card documents tools in this file's
        // chat template (the known template issue covers a tools-only preface).
        supportsToolCalling = true,
    )

    // Recommended on 8 GB devices. Verified 2026-12-21 from the Hugging Face API and model
    // card: immutable commit b14a9e8a2b47554364a7b510fb7783590c83805e, LFS sha256
    // 309897ee0d757f68bb9026c2a18c0379bbfad7d7c4161b556b484ed129d0ade3, size 1,441,677,312 B,
    // LFM Open License v1.0 (custom terms, so acceptance is required), 2048-token KV cache
    // (ekv2048; the card says prompt and thought included). Its card recommends an original
    // mixed int4 file for CPU, which is this one; the int4 GPU variant is GPU-only.
    val lfm3 = LocalModel(
        id = "lfm3-1.7b",
        displayName = "LFM3 1.7B",
        fileName = "LFM3-1.7B_mixed_int4_ekv2048.litertlm",
        downloadUrl =
            "https://huggingface.co/litert-community/LFM3-1.7B-LiteRT/resolve/" +
                "b14a9e8a2b47554364a7b510fb7783590c83805e/" +
                "LFM3-1.7B_mixed_int4_ekv2048.litertlm",
        sizeBytes = 1_441_677_312,
        sha256 = "309897ee0d757f68bb9026c2a18c0379bbfad7d7c4161b556b484ed129d0ade3",
        licenseName = "LFM Open License v1.0",
        licenseUrl =
            "https://huggingface.co/litert-community/LFM3-1.7B-LiteRT/blob/main/LICENSE",
        requiresLicenseAcceptance = true,
        // Model card peak memory on a Pixel 8a: 1966-1971 MB, CPU, mixed int4, 2048 cache.
        peakMemoryBytes = 1_971_000_000,
        contextTokens = 2048,
        // The card documents XML tool calls and a tool round trip for these files.
        supportsToolCalling = true,
    )

    // Alternative: slightly more coherent wording, but the weights are gated behind the Gemma
    // terms, so it needs a license acknowledgement before the download can start.
    val gemma = LocalModel(
        id = "gemma3-1b",
        displayName = "Gemma 3 1B",
        fileName = "gemma3-1b-it-int4.litertlm",
        // Pinned to the HF commit verified against the model API (see sha256 below,
        // recomputed 2026-12-09): a moving `main` branch would break the integrity
        // check if the file ever changed upstream.
        downloadUrl =
            "https://huggingface.co/litert-community/Gemma3-1B-IT/resolve/" +
                "a9bd85643f05cdb1e5cd5af7ba4e74b0e8210ca0/" +
                "gemma3-1b-it-int4.litertlm",
        sizeBytes = 584_417_280,
        // Pinned from the Hugging Face model API (gemma3-1b-it-int4.litertlm LFS sha256).
        // Lets the downloader verify integrity for this gated model like it does for Qwen.
        sha256 = "1325ae366d31950f137c9c357b9fa89448b176d76998180c08ceaca78bba98be",
        licenseName = "Gemma Terms of Use",
        licenseUrl = "https://ai.google.dev/gemma/terms",
        requiresLicenseAcceptance = true,
        peakMemoryBytes = 1_200_000_000,
        contextTokens = 1280,
        supportsToolCalling = false,
    )

    val all: List<LocalModel> = listOf(qwen, gemma, qwen25, lfm3)

    val default: LocalModel = qwen

    fun byId(id: String?): LocalModel = all.firstOrNull { it.id == id } ?: default

    // SAF/local-file pick: identify a catalog model by exact byte size (plan §4).
    fun modelForSize(sizeBytes: Long): LocalModel? = all.firstOrNull { it.sizeBytes == sizeBytes }
}
