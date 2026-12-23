package ir.behnamghafari.multinest.analyzer

import java.io.File
import java.util.zip.ZipException
import java.util.zip.ZipFile

/**
 * Performs structural inspection only. It does not verify signatures
 * and cannot guarantee that Android will install or run the package.
 */
class ApkArchiveInspector(
    private val limits: ApkInspectionLimits = ApkInspectionLimits()
) {
    fun inspect(file: File): ApkAnalysisResult {
        val warnings = mutableListOf<String>()
        val errors = mutableListOf<String>()

        if (!file.exists() || !file.isFile) {
            return failed(file, "The selected file does not exist or is not a regular file.")
        }
        if (file.length() <= 0L) {
            return failed(file, "The selected file is empty.")
        }

        return try {
            ZipFile(file).use { zip ->
                val entries = zip.entries()
                var entryCount = 0
                var totalUncompressedBytes = 0L
                var hasManifest = false
                var hasResources = false
                var hasAssets = false
                var hasLegacySignatureFiles = false
                var dexFileCount = 0
                val nativeAbis = linkedSetOf<String>()

                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    entryCount++

                    if (entryCount > limits.maxEntries) {
                        errors += "The archive contains too many entries."
                        break
                    }

                    val entrySize = entry.size
                    if (entrySize > limits.maxSingleEntryBytes) {
                        errors += "An archive entry exceeds the inspection size limit."
                        break
                    }
                    if (entrySize > 0L) {
                        if (entrySize > limits.maxTotalUncompressedBytes - totalUncompressedBytes) {
                            errors += "The archive exceeds the total uncompressed size limit."
                            break
                        }
                        totalUncompressedBytes += entrySize
                    }

                    val name = entry.name
                    when {
                        name == "AndroidManifest.xml" -> hasManifest = true
                        name == "resources.arsc" -> hasResources = true
                        name.startsWith("assets/") -> hasAssets = true
                        name == "classes.dex" ||
                            name.matches(Regex("""classes(?:[2-9]|[1-9][0-9]+)\.dex""")) -> dexFileCount++
                        name.startsWith("lib/") && name.endsWith(".so") -> {
                            val parts = name.split('/')
                            if (parts.size >= 3 && parts[1].isNotBlank()) nativeAbis += parts[1]
                        }
                        name.startsWith("META-INF/") &&
                            (name.endsWith(".RSA", true) || name.endsWith(".DSA", true) ||
                                name.endsWith(".EC", true) || name.endsWith(".SF", true)) -> {
                            hasLegacySignatureFiles = true
                        }
                    }
                }

                if (!hasManifest) errors += "AndroidManifest.xml is missing."
                if (dexFileCount == 0) errors += "No classes*.dex file was found."
                if (!hasResources) warnings += "resources.arsc was not found; this may be an unusual APK."
                if (nativeAbis.isNotEmpty()) {
                    warnings += "Native libraries were found. ABI compatibility must be checked on the target device."
                }
                if (!hasLegacySignatureFiles) {
                    warnings += "No legacy META-INF signature files were found; APK v2/v3 signing is not checked here."
                } else {
                    warnings += "Legacy signature-related files exist, but their cryptographic validity has not been verified."
                }

                ApkAnalysisResult(
                    fileName = file.name,
                    fileSizeBytes = file.length(),
                    isValidZip = true,
                    hasManifest = hasManifest,
                    dexFileCount = dexFileCount,
                    nativeAbis = nativeAbis,
                    hasResources = hasResources,
                    hasAssets = hasAssets,
                    hasLegacySignatureFiles = hasLegacySignatureFiles,
                    warnings = warnings,
                    errors = errors
                )
            }
        } catch (_: ZipException) {
            failed(file, "The file is not a readable ZIP/APK archive.")
        } catch (_: SecurityException) {
            failed(file, "The app does not have permission to read this file.")
        } catch (exception: Exception) {
            failed(file, "APK inspection failed: " + (exception.message ?: "unknown error"))
        }
    }

    private fun failed(file: File, message: String) = ApkAnalysisResult(
        fileName = file.name,
        fileSizeBytes = file.length(),
        isValidZip = false,
        hasManifest = false,
        dexFileCount = 0,
        nativeAbis = emptySet(),
        hasResources = false,
        hasAssets = false,
        hasLegacySignatureFiles = false,
        warnings = emptyList(),
        errors = listOf(message)
    )
}
