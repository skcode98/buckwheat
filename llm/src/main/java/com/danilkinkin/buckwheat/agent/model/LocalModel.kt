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

    val all: List<LocalModel> = listOf(qwen, gemma)

    val default: LocalModel = qwen

    fun byId(id: String?): LocalModel = all.firstOrNull { it.id == id } ?: default

    // SAF/local-file pick: identify a catalog model by exact byte size (plan §4).
    fun modelForSize(sizeBytes: Long): LocalModel? = all.firstOrNull { it.sizeBytes == sizeBytes }
}
