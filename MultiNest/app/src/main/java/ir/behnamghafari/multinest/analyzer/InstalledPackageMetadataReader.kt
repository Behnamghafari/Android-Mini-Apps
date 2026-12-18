package ir.behnamghafari.multinest.analyzer

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import java.io.File

data class ApkPackageMetadata(
    val packageName: String,
    val versionName: String?,
    val versionCode: Long,
    val minSdkVersion: Int?,
    val targetSdkVersion: Int?,
    val applicationLabel: String?,
    val signerCertificateSha256: List<String>
)

/** Reads manifest metadata and signer certificates using Android's package parser. */
class InstalledPackageMetadataReader(private val context: Context) {
    fun read(apkFile: File): ApkPackageMetadata? {
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNATURES
        }

        val packageInfo = context.packageManager.getPackageArchiveInfo(apkFile.absolutePath, flags)
            ?: return null

        packageInfo.applicationInfo?.let { info ->
            info.sourceDir = apkFile.absolutePath
            info.publicSourceDir = apkFile.absolutePath
        }

        val label = packageInfo.applicationInfo
            ?.let(context.packageManager::getApplicationLabel)?.toString()

        return ApkPackageMetadata(
            packageName = packageInfo.packageName,
            versionName = packageInfo.versionName,
            versionCode = packageInfo.compatVersionCode(),
            minSdkVersion = packageInfo.applicationInfo?.minSdkVersion,
            targetSdkVersion = packageInfo.applicationInfo?.targetSdkVersion,
            applicationLabel = label,
            signerCertificateSha256 = signerSha256(packageInfo)
        )
    }

    private fun signerSha256(info: PackageInfo): List<String> {
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.signingInfo?.apkContentsSigners?.toList().orEmpty()
        } else {
            @Suppress("DEPRECATION")
            info.signatures?.toList().orEmpty()
        }
        return signatures.map { signature ->
            val bytes = java.security.MessageDigest.getInstance("SHA-256")
                .digest(signature.toByteArray())
            bytes.joinToString("") { "%02X".format(it) }
        }
    }

    @Suppress("DEPRECATION")
    private fun PackageInfo.compatVersionCode(): Long =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) longVersionCode else versionCode.toLong()
}
