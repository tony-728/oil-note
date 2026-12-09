package kr.oilnote.app.receipt

import android.content.Context
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.io.FileNotFoundException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReceiptFilesTest {
    @Test
    fun cleansUnreferencedCapturesAndKeepsRestoredReferencesReadable() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val files = ReceiptFiles(context)
        val resolver = context.contentResolver
        val authority = context.packageName + ".fileprovider"
        val existingCaptures = File(context.cacheDir, "receipts").listFiles().orEmpty()
            .filter(File::isFile)
            .map { file -> FileProvider.getUriForFile(context, authority, file) }
            .toSet()

        val active = files.create()
        val orphan = files.create()
        val outsideCacheFolder = File.createTempFile("receipt-", ".jpg", context.cacheDir)
        try {
            assertEquals("content", active.scheme)
            assertEquals(authority, active.authority)
            assertThrows(IllegalArgumentException::class.java) {
                FileProvider.getUriForFile(context, authority, outsideCacheFolder)
            }

            checkNotNull(resolver.openOutputStream(active)).use { it.write(42) }
            files.discard(active.buildUpon().authority("other.fileprovider").build())
            files.cleanOrphans(existingCaptures + active)

            checkNotNull(resolver.openInputStream(active)).use { assertEquals(42, it.read()) }
            assertThrows(FileNotFoundException::class.java) {
                resolver.openInputStream(orphan)?.close()
            }
            files.discard(active)
            files.discard(active)
            assertThrows(FileNotFoundException::class.java) {
                resolver.openInputStream(active)?.close()
            }
        } finally {
            files.discard(active)
            files.discard(orphan)
            outsideCacheFolder.delete()
        }
    }
}
