package ir.behnamghafari.multinest

import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.CompositionLocalProvider
import ir.behnamghafari.multinest.analyzer.ApkAnalysisResult
import ir.behnamghafari.multinest.analyzer.ApkArchiveInspector
import ir.behnamghafari.multinest.analyzer.ApkPackageMetadata
import ir.behnamghafari.multinest.analyzer.InstalledPackageMetadataReader
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

private const val MAX_SELECTED_APK_BYTES = 1024L * 1024 * 1024

private data class InspectionUiState(
    val selectedFileName: String? = null,
    val storedFileSize: Long? = null,
    val analysis: ApkAnalysisResult? = null,
    val metadata: ApkPackageMetadata? = null,
    val error: String? = null,
    val isLoading: Boolean = false
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MultiNestApp() }
    }
}

@Composable
private fun MultiNestApp() {
    val context = LocalContext.current
    val activity = context as ComponentActivity
    val uiState = remember { mutableStateOf(InspectionUiState()) }

    val apkPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            uiState.value = InspectionUiState(isLoading = true)
            Thread({
                val result = inspectSelectedApk(context, uri)
                activity.runOnUiThread { uiState.value = result }
            }, "MultiNest-ApkInspection").start()
        }
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        MaterialTheme {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "MultiNest",
                            style = MaterialTheme.typography.headlineLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "مدیریت و بررسی برنامه‌های اندرویدی",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "نسخه ۰٫۲٫۰",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(24.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                "شروع کار",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                "فایل APK را انتخاب کن تا ساختار، مشخصات بسته، نسخه، معماری‌ها و گواهی امضای آن بررسی شود.",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Button(
                                onClick = {
                                    apkPicker.launch(
                                        arrayOf(
                                            "application/vnd.android.package-archive",
                                            "application/octet-stream"
                                        )
                                    )
                                },
                                enabled = !uiState.value.isLoading,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("انتخاب فایل APK")
                            }
                            if (uiState.value.isLoading) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.Center,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    CircularProgressIndicator()
                                    Text("  در حال ذخیره و بررسی فایل…")
                                }
                            }
                        }
                    }

                    uiState.value.error?.let { error ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer
                            )
                        ) {
                            Text(
                                error,
                                modifier = Modifier.padding(16.dp),
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }

                    uiState.value.selectedFileName?.let { fileName ->
                        SectionCard("فایل انتخاب‌شده") {
                            InfoRow("نام فایل", fileName)
                            uiState.value.storedFileSize?.let {
                                InfoRow("حجم", formatBytes(it))
                            }
                            Text(
                                "یک نسخه از فایل در فضای خصوصی MultiNest نگهداری می‌شود تا در مراحل بعدی پردازش قابل استفاده باشد.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    uiState.value.metadata?.let { metadata ->
                        SectionCard("مشخصات برنامه") {
                            InfoRow("نام برنامه", metadata.applicationLabel ?: "نامشخص")
                            InfoRow("شناسه بسته", metadata.packageName)
                            InfoRow(
                                "نسخه",
                                (metadata.versionName ?: "نامشخص") + " (" + metadata.versionCode + ")"
                            )
                            InfoRow("حداقل اندروید", metadata.minSdkVersion?.toString() ?: "نامشخص")
                            InfoRow("اندروید هدف", metadata.targetSdkVersion?.toString() ?: "نامشخص")
                            InfoRow(
                                "گواهی امضا (SHA-256)",
                                metadata.signerCertificateSha256.joinToString().ifBlank { "یافت نشد" }
                            )
                        }
                    }

                    uiState.value.analysis?.let { analysis ->
                        SectionCard("گزارش ساختاری APK") {
                            InfoRow("ساختار ZIP", if (analysis.isValidZip) "قابل خواندن" else "نامعتبر")
                            InfoRow("AndroidManifest", if (analysis.hasManifest) "موجود" else "موجود نیست")
                            InfoRow("تعداد فایل‌های DEX", analysis.dexFileCount.toString())
                            InfoRow(
                                "معماری‌های Native",
                                analysis.nativeAbis.joinToString().ifBlank { "کتابخانه Native ندارد" }
                            )
                            InfoRow("resources.arsc", if (analysis.hasResources) "موجود" else "موجود نیست")
                            InfoRow("پوشه Assets", if (analysis.hasAssets) "موجود" else "موجود نیست")
                            InfoRow(
                                "حداقل ساختار مورد انتظار",
                                if (analysis.hasMinimumStructure) "تأیید شد" else "تأیید نشد"
                            )
                            analysis.errors.forEach {
                                Text("خطا: " + it, color = MaterialTheme.colorScheme.error)
                            }
                            analysis.warnings.forEach {
                                Text(
                                    "هشدار: " + it,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }

                    SectionCard("وضعیت کلون‌سازی") {
                        Text(
                            "در نسخه ۰٫۲٫۰ هنوز نسخه مستقل و قابل نصب از APK ساخته نمی‌شود.",
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            "این نسخه مرحله آماده‌سازی است: فایل اصلی را نگهداری می‌کند و اطلاعات لازم برای بررسی سازگاری را استخراج می‌کند. موتور کلون‌سازی در مراحل بعدی توسعه داده خواهد شد."
                        )
                    }

                    Spacer(Modifier.height(8.dp))
                    Text(
                        "فایل‌های انتخاب‌شده فقط در فضای خصوصی همین برنامه ذخیره می‌شوند و به سرور ارسال نمی‌شوند.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionCard(
    title: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            content()
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium.copy(
                textDirection = TextDirection.ContentOrLtr
            )
        )
    }
}

private fun inspectSelectedApk(context: Context, uri: Uri): InspectionUiState {
    val displayName = queryDisplayName(context, uri) ?: "selected.apk"
    return try {
        val storedFile = copyApkToPrivateStorage(context, uri)
        val analysis = ApkArchiveInspector().inspect(storedFile)
        val metadata = InstalledPackageMetadataReader(context).read(storedFile)

        InspectionUiState(
            selectedFileName = displayName,
            storedFileSize = storedFile.length(),
            analysis = analysis,
            metadata = metadata,
            error = if (metadata == null) {
                "اطلاعات Manifest توسط PackageManager اندروید قابل استخراج نبود."
            } else {
                null
            }
        )
    } catch (exception: Exception) {
        InspectionUiState(
            selectedFileName = displayName,
            error = exception.message ?: "ذخیره یا بررسی فایل ناموفق بود."
        )
    }
}

private fun copyApkToPrivateStorage(context: Context, uri: Uri): File {
    val directory = File(context.filesDir, "source-apks")
    if (!directory.exists() && !directory.mkdirs()) {
        throw IOException("ساخت پوشه خصوصی برنامه ناموفق بود.")
    }

    val temporaryFile = File.createTempFile("import-", ".apk", directory)
    try {
        val input = context.contentResolver.openInputStream(uri)
            ?: throw IOException("امکان خواندن فایل انتخاب‌شده وجود ندارد.")
        input.use { source ->
            FileOutputStream(temporaryFile).use { output ->
                val buffer = ByteArray(64 * 1024)
                var totalBytes = 0L
                while (true) {
                    val read = source.read(buffer)
                    if (read < 0) break
                    totalBytes += read
                    if (totalBytes > MAX_SELECTED_APK_BYTES) {
                        throw IOException("حجم فایل از سقف مجاز یک گیگابایت بیشتر است.")
                    }
                    output.write(buffer, 0, read)
                }
            }
        }

        val destination = File(directory, "selected.apk")
        if (destination.exists() && !destination.delete()) {
            throw IOException("جایگزینی فایل قبلی امکان‌پذیر نیست.")
        }
        if (!temporaryFile.renameTo(destination)) {
            throw IOException("ذخیره فایل در فضای خصوصی برنامه ناموفق بود.")
        }
        return destination
    } catch (exception: Exception) {
        temporaryFile.delete()
        throw exception
    }
}

private fun queryDisplayName(context: Context, uri: Uri): String? {
    return context.contentResolver.query(
        uri,
        arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
        null,
        null,
        null
    )?.use { cursor ->
        if (cursor.moveToFirst()) {
            val nameIndex = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (nameIndex >= 0) cursor.getString(nameIndex) else null
        } else {
            null
        }
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kib = bytes / 1024.0
    if (kib < 1024) return String.format("%.1f KB", kib)
    val mib = kib / 1024.0
    return String.format("%.1f MB", mib)
}
