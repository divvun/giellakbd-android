package com.android.inputmethod.latin.settings

import android.app.AlertDialog
import android.os.Bundle
import android.preference.Preference
import androidx.core.content.ContextCompat
import com.android.inputmethod.latin.R
import no.divvun.domain.Licence
import no.divvun.domain.loadLicences
import kotlin.concurrent.thread

/** "Open-source licenses": the software in the app, each with its licence behind it. */
class LicencesSettingsFragment : SubScreenFragment() {
    override fun onCreate(icicle: Bundle?) {
        super.onCreate(icicle)
        preferenceScreen = preferenceManager.createPreferenceScreen(activity)
        preferenceScreen.setTitle(R.string.settings_screen_licences)

        val context = activity.applicationContext
        thread(name = "licences") {
            val licences = loadLicences(context)
            ContextCompat.getMainExecutor(context).execute { if (isAdded) licences.forEach(::add) }
        }
    }

    private fun add(licence: Licence) {
        preferenceScreen.addPreference(Preference(activity).apply {
            title = titleOf(licence)
            summary = licence.licence
            isPersistent = false
            setOnPreferenceClickListener {
                show(licence)
                true
            }
        })
    }

    private fun show(licence: Licence) {
        AlertDialog.Builder(activity)
                .setTitle(titleOf(licence))
                .setMessage(listOfNotNull(licence.url, licence.text).joinToString("\n\n"))
                .setPositiveButton(android.R.string.ok, null)
                .show()
    }

    private fun titleOf(licence: Licence) = listOfNotNull(licence.name, licence.version).joinToString(" ")
}
