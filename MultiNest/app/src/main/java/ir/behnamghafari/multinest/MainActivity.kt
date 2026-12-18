package ir.behnamghafari.multinest

import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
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
import androidx.compose.ui.unit.dp
import androidx.core.net.toFile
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
            Thread {
                val result = inspectSelectedApk(context, uri)
                activity.runOnUiThread { uiState.value = result }
            }.start()
        }
    }

    MaterialTheme {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Top
            ) {
                Text(
                    text = "MultiNest",
                    style = MaterialTheme.typography.headlineLarge
                )
                Text(
                    text = "Independent app copies — without root",
                    modifier = Modifier.padding(top = 8.dp),
                    style = MaterialTheme.typography.bodyLarge
                )

                Spacer(Modifier.height(24.dp))

                Button(
                    onClick = { apkPicker.launch(arrayOf("*/*")) },
                    enabled = !uiState.value.isLoading,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("انتخاب فایل APK")
                }

                if (uiState.value.isLoading) {
                    Spacer(Modifier.height(20.dp))
                    CircularProgressIndicator()
                    Text(
                        text = "در حال بررسی فایل…",
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }

                uiState.value.selectedFileName?.let { fileName ->
                    Spacer(Modifier.height(20.dp))
                    Text("فایل: $fileName", style = MaterialTheme.typography.titleMedium)
                }

                uiState.value.error?.let { error ->
                    Spacer(Modifier.height(12.dp))
                    Text(error, color = MaterialTheme.colorScheme.error)
                }

                uiState.value.metadata?.let { metadata ->
                    Spacer(Modifier.height(16.dp))
                    Text("اطلاعات برنامه", style = MaterialTheme.typography.titleLarge)
                    Text("نام: ${metadata.applicationLabel ?: "نامشخص"}")
                    Text("Package: ${metadata.packageName}")
                    Text("نسخه: ${metadata.versionName ?: "نامشخص"} (${metadata.versionCode})")
                    Text("حداقل SDK: ${metadata.minSdkVersion ?: "نامشخص"}")
                    Text("Target SDK: ${metadata.targetSdkVersion ?: "نامشخص"}")
                    Text(
                        "گواهی امضا (SHA-256): " +
                            (metadata.signerCertificateSha256.joinToString().ifBlank { "یافت نشد" })
                    )
                }

                uiState.value.analysis?.let { analysis ->
                    Spacer(Modifier.height(16.dp))
                    Text("گزارش ساختاری APK", style = MaterialTheme.typography.titleLarge)
                    Text("ZIP معتبر: ${if (analysis.isValidZip) "بله" else "خیر"}")
                    Text("AndroidManifest: ${if (analysis.hasManifest) "موجود" else "موجود نیست"}")
                    Text("تعداد DEX: ${analysis.dexFileCount}")
                    Text("معماری‌های Native: ${analysis.nativeAbis.joinToString().ifBlank { "ندارد" }}")
                    Text(
                        "نتیجه اولیه: " +
                            if (analysis.isProbablyInstallable) "ساختار اولیه قابل‌قبول" else "نیازمند بررسی"
                    )
                    analysis.errors.forEach { Text("خطا: $it", color = MaterialTheme.colorScheme.error) }
                    analysis.warnings.forEach { Text("هشدار: $it") }
                    Text(
                        "این گزارش نصب‌پذیری واقعی یا اعتبار رمزنگاری امضا را تضمین نمی‌کند.",
                        modifier = Modifier.padding(top = 8.dp),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }
}

private fun inspectSelectedApk(context: Context, uri: Uri): InspectionUiState {
    val displayName = queryDisplayName(context, uri) ?: "selected.apk"
    var temporaryFile: File? = null

    return try {
        temporaryFile = File.createTempFile("multinest-", ".apk", context.cacheDir)
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(temporaryFile).use { output ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                var totalBytes = 0L
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    totalBytes += read
                    if (totalBytes > MAX_SELECTED_APK_BYTES) {
                        throw IOException("حجم فایل از سقف مجاز یک گیگابایت بیشتر است.")
                    }
                    output.write(buffer, 0, read)
                }
            }
        } ?: throw IOException("امکان خواندن فایل انتخاب‌شده وجود ندارد.")

        val analysis = ApkArchiveInspector().inspect(temporaryFile)
        val metadata = InstalledPackageMetadataReader(context).read(temporaryFile)

        InspectionUiState(
            selectedFileName = displayName,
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
            error = exception.message ?: "بررسی فایل ناموفق بود."
        )
    } finally {
        temporaryFile?.delete()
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
