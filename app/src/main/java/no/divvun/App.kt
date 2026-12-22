package no.divvun

import android.app.Application
import no.divvun.proofing.OldClient
import no.divvun.proofing.ProofingBundles
import no.divvun.proofing.ProofingPackages
import no.divvun.proofing.UpdateWorker
import timber.log.Timber

@Suppress("unused")
class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Timber.plant(Timber.DebugTree())

        ProofingBundles.init(this)
        ProofingPackages.open(this)
        OldClient.stopUpdates(this)
        UpdateWorker.scheduleDaily(this)
    }
}
