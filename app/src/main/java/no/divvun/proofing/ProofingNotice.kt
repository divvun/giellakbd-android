package no.divvun.proofing

import android.content.Context
import android.content.Intent
import android.preference.PreferenceActivity
import com.android.inputmethod.latin.RichInputMethodManager
import com.android.inputmethod.latin.settings.ProofingSettingsFragment
import com.android.inputmethod.latin.settings.SettingsActivity
import no.divvun.domain.Proofing

/**
 * The line in the empty suggestion strip that says the keyboard has no spelling suggestions yet.
 * Touching it opens the settings that say why, and it does not come back for that language.
 */
object ProofingNotice {
    private const val PREFERENCES = "proofing_notice"

    fun isDue(context: Context): Boolean {
        val packageId = current()?.packageId ?: return false
        val status = ProofingPackages.status.value!!
        return packageId !in status.installed && packageId !in status.unavailable && !seen(context).getBoolean(packageId, false)
    }

    fun open(context: Context) {
        current()?.let { seen(context).edit().putBoolean(it.packageId, true).apply() }
        context.startActivity(Intent(context, SettingsActivity::class.java)
                .putExtra(PreferenceActivity.EXTRA_SHOW_FRAGMENT, ProofingSettingsFragment::class.java.name)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
    }

    private fun current(): Proofing? =
            ProofingBundles[RichInputMethodManager.getInstance().currentSubtypeLocale.toLanguageTag()]

    private fun seen(context: Context) = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
}
