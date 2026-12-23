package ir.behnamghafari.multinest.analyzer

data class ApkAnalysisResult(
    val fileName: String,
    val fileSizeBytes: Long,
    val isValidZip: Boolean,
    val hasManifest: Boolean,
    val dexFileCount: Int,
    val nativeAbis: Set<String>,
    val hasResources: Boolean,
    val hasAssets: Boolean,
    val hasLegacySignatureFiles: Boolean,
    val warnings: List<String>,
    val errors: List<String>
) {
    /**
     * Confirms only the minimum archive structure expected by this inspector.
     * It does not prove that Android can install or run the APK.
     */
    val hasMinimumStructure: Boolean
        get() = isValidZip && hasManifest && dexFileCount > 0 && errors.isEmpty()
}

data class ApkInspectionLimits(
    val maxEntries: Int = 100_000,
    val maxTotalUncompressedBytes: Long = 2L * 1024 * 1024 * 1024,
    val maxSingleEntryBytes: Long = 512L * 1024 * 1024
)
