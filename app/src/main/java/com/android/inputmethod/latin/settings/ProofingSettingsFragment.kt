package com.android.inputmethod.latin.settings

import android.os.Bundle
import android.preference.Preference
import android.text.format.Formatter
import androidx.lifecycle.Observer
import com.android.inputmethod.latin.R
import no.divvun.proofing.EnabledKeyboard
import no.divvun.proofing.ProofingPackages
import no.divvun.proofing.ProofingRun
import no.divvun.proofing.ProofingStatus
import no.divvun.proofing.enabledKeyboards

/**
 * "Spelling suggestions": what each enabled keyboard has, what is being downloaded, and what the
 * user may ask for.
 */
class ProofingSettingsFragment : SubScreenFragment() {
    private val observer = Observer<ProofingStatus>(::show)

    override fun onCreate(icicle: Bundle?) {
        super.onCreate(icicle)
        preferenceScreen = preferenceManager.createPreferenceScreen(activity)
        preferenceScreen.setTitle(R.string.settings_screen_proofing)
    }

    override fun onResume() {
        super.onResume()
        ProofingPackages.followKeyboards()
        ProofingPackages.status.observeForever(observer)
    }

    override fun onPause() {
        super.onPause()
        ProofingPackages.status.removeObserver(observer)
    }

    private fun show(status: ProofingStatus) {
        preferenceScreen.removeAll()

        val keyboards = activity.enabledKeyboards()
        keyboards.forEach { add(it.name, stateOf(it, status)) }
        if (keyboards.isEmpty()) add(getString(R.string.proofing_no_keyboards))

        val run = status.run
        if (run != null) add(describe(run))
        if (run is ProofingRun.WaitingForWifi) {
            add(getString(R.string.proofing_mobile_data, size(run.bytes)),
                    getString(R.string.proofing_mobile_data_summary), ProofingPackages::downloadOnMobileData)
        }
        if (run == null) {
            status.failure?.let { add(getString(R.string.proofing_failed), it) }
            status.updateBytes?.let { add(getString(R.string.proofing_update, size(it)), action = ProofingPackages::update) }
            if (keyboards.isNotEmpty()) add(getString(R.string.check_for_updates_now), action = ProofingPackages::refresh)
        }
    }

    private fun add(title: String, summary: String? = null, action: (() -> Unit)? = null) {
        preferenceScreen.addPreference(Preference(activity).apply {
            this.title = title
            this.summary = summary
            isPersistent = false
            isSelectable = action != null
            action?.let {
                setOnPreferenceClickListener {
                    it()
                    true
                }
            }
        })
    }

    private fun stateOf(keyboard: EnabledKeyboard, status: ProofingStatus) = getString(when (keyboard.proofing.packageId) {
        in status.broken -> R.string.proofing_broken
        in status.installed -> R.string.dictionary_installed
        in status.unavailable -> R.string.proofing_unavailable
        else -> R.string.proofing_missing
    })

    private fun describe(run: ProofingRun) = when (run) {
        is ProofingRun.Checking -> getString(R.string.proofing_checking)
        is ProofingRun.WaitingForWifi -> getString(R.string.proofing_waiting, size(run.bytes))
        is ProofingRun.Downloading -> getString(R.string.proofing_downloading, size(run.downloaded), size(run.total))
        is ProofingRun.Installing -> getString(R.string.proofing_installing)
    }

    private fun size(bytes: Long) = Formatter.formatShortFileSize(activity, bytes)
}
