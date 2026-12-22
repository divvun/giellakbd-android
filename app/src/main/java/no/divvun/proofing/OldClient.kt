package no.divvun.proofing

import android.content.Context
import androidx.work.WorkManager
import java.io.File
import kotlin.concurrent.thread

/**
 * What versions of the app before the proofing packages left on the phone: spellers from the old
 * Pahkat server, which nothing can read now, and the work that updated them.
 */
internal object OldClient {
    private const val UPDATES = "no.divvun.pahkat.client.UPDATE_NAME"
    private const val SUBTYPES = "SUBTYPES_SHARED_PREFERENCES"

    private fun packages(context: Context) = File(context.noBackupFilesDir, "pahkat")

    fun stopUpdates(context: Context) {
        if (packages(context).exists()) WorkManager.getInstance(context).cancelUniqueWork(UPDATES)
    }

    fun removeFiles(context: Context) {
        val packages = packages(context)
        if (!packages.exists()) return
        thread(name = "old-client") {
            context.deleteSharedPreferences(SUBTYPES)
            File(context.cacheDir, "Pahkat").deleteRecursively()
            packages.deleteRecursively()
        }
    }
}
