package no.divvun

import android.app.Application
import android.content.Context
import no.divvun.packageobserver.PackageObserver
import no.divvun.pahkat.UpdateWorker
import timber.log.Timber

fun prefixPath(context: Context): String = "${context.applicationInfo.dataDir}/no_backup/pahkat"

@Suppress("unused")
class App : Application() {
    /** No keyboard is shown until this returns, so nothing here may wait for the network. */
    override fun onCreate() {
        super.onCreate()

        val tree = Timber.DebugTree()
        Timber.plant(tree)
        Timber.d("onCreate")

        Spellers.init(this)
        PackageObserver.init(this)

//        val bugfenderId = getString(R.string.bugfender_id)
//        if (bugfenderId != "") {
//            Bugfender.init(this, bugfenderId, BuildConfig.DEBUG)
//            Bugfender.enableUIEventLogging(this)
//            Bugfender.enableLogcatLogging()
//        }

        // This is enabled to ensure periodic update is ran on each App start
        // workManager().cancelUniqueWork(WORKMANAGER_NAME_UPDATE)

        UpdateWorker.ensurePeriodicPackageUpdates(this, prefixPath(this))
    }
}

