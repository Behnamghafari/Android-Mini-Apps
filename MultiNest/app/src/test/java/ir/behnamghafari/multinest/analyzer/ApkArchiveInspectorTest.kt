package ir.behnamghafari.multinest.analyzer

import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Test

class ApkArchiveInspectorTest {
    private val inspector = ApkArchiveInspector()

    @Test
    fun recognizesValidApkStructure() {
        val apk = createArchive(
            "AndroidManifest.xml",
            "classes.dex",
            "resources.arsc",
            "assets/config.json",
            "lib/arm64-v8a/libsample.so",
            "META-INF/CERT.RSA"
        )
        val result = inspector.inspect(apk)
        assertTrue(result.isValidZip)
        assertTrue(result.hasManifest)
        assertEquals(1, result.dexFileCount)
        assertEquals(setOf("arm64-v8a"), result.nativeAbis)
        assertTrue(result.hasResources)
        assertTrue(result.hasAssets)
        assertTrue(result.hasLegacySignatureFiles)
        assertTrue(result.hasMinimumStructure)
    }

    @Test
    fun reportsMissingManifestAndDex() {
        val result = inspector.inspect(createArchive("resources.arsc"))
        assertFalse(result.hasManifest)
        assertEquals(0, result.dexFileCount)
        assertEquals(2, result.errors.size)
        assertFalse(result.hasMinimumStructure)
    }

    @Test
    fun countsMultipleDexFilesIncludingDoubleDigitNames() {
        val result = inspector.inspect(
            createArchive(
                "AndroidManifest.xml",
                "classes.dex",
                "classes2.dex",
                "classes3.dex",
                "classes10.dex",
                "classes12.dex"
            )
        )
        assertEquals(5, result.dexFileCount)
        assertTrue(result.hasMinimumStructure)
    }

    @Test
    fun ignoresInvalidDexSuffix() {
        val result = inspector.inspect(
            createArchive("AndroidManifest.xml", "classes.dex", "classes1.dex")
        )
        assertEquals(1, result.dexFileCount)
    }

    @Test
    fun rejectsNonZipFile() {
        val file = File.createTempFile("not-an-apk", ".apk")
        file.writeText("this is not a zip")
        val result = inspector.inspect(file)
        assertFalse(result.isValidZip)
        assertTrue(result.errors.isNotEmpty())
        file.delete()
    }

    private fun createArchive(vararg names: String): File {
        val file = File.createTempFile("sample-apk", ".apk")
        ZipOutputStream(file.outputStream()).use { output ->
            names.forEach { name ->
                output.putNextEntry(ZipEntry(name))
                output.write(byteArrayOf(1, 2, 3))
                output.closeEntry()
            }
        }
        file.deleteOnExit()
        return file
    }
}
