package kr.oilnote.app.receipt

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException

class ReceiptFiles(context: Context) {
    private val appContext = context.applicationContext
    private val authority = appContext.packageName + ".fileprovider"
    private val directory = File(appContext.cacheDir, "receipts")

    fun create(): Uri {
        if (!directory.mkdirs() && !directory.isDirectory) {
            throw IOException("Could not create the receipt cache directory")
        }
        val file = File.createTempFile("receipt-", ".jpg", directory)
        return try {
            uriFor(file)
        } catch (failure: RuntimeException) {
            file.delete()
            throw failure
        }
    }

    fun discard(uri: Uri) {
        if (uri.scheme != ContentResolver.SCHEME_CONTENT || uri.authority != authority) return
        val name = uri.lastPathSegment ?: return
        val file = captureFile(name) ?: return
        if (uri == uriFor(file)) remove(file, uri)
    }

    /** Call after restoring the active capture and review URIs. */
    fun cleanOrphans(active: Set<Uri>) {
        for (entry in directory.listFiles().orEmpty()) {
            val file = captureFile(entry.name)?.takeIf(File::isFile) ?: continue
            val uri = uriFor(file)
            if (uri !in active) remove(file, uri)
        }
    }

    private fun captureFile(name: String): File? {
        if (!captureName.matches(name)) return null
        return File(directory, name).takeIf { it.canonicalFile.parentFile == directory.canonicalFile }
    }

    private fun uriFor(file: File): Uri = FileProvider.getUriForFile(appContext, authority, file)

    private fun remove(file: File, uri: Uri) {
        appContext.revokeUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
        )
        file.delete()
    }

    private companion object {
        val captureName = Regex("""receipt-[0-9-]+\.jpg""")
    }
}
