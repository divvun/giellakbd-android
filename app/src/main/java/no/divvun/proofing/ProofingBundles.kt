package no.divvun.proofing

import android.content.Context
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.InputMethodSubtype
import com.android.inputmethod.latin.utils.UncachedInputMethodManagerUtils
import com.google.gson.Gson
import no.divvun.domain.Proofing
import no.divvun.toLanguageTag
import timber.log.Timber

/** The proofing bundle of each keyboard in the app, by the keyboard's language tag, as kbdgen wrote it. */
object ProofingBundles {
    private const val LAYOUTS = "layouts"

    private data class Layout(val proofing: Proofing?)

    private lateinit var bundles: Map<String, Proofing>

    fun init(context: Context) {
        val gson = Gson()
        bundles = context.assets.list(LAYOUTS).orEmpty().mapNotNull { file ->
            val proofing = context.assets.open("$LAYOUTS/$file").reader()
                .use { gson.fromJson(it, Layout::class.java) }
                .proofing ?: return@mapNotNull null
            file.removeSuffix(".json") to proofing
        }.toMap()
        Timber.d("Proofing bundles: $bundles")
    }

    operator fun get(languageTag: String): Proofing? = bundles[languageTag]

    /** kbdgen gives every keyboard of an app the same channel. */
    val channel: String? get() = bundles.values.firstNotNullOfOrNull { it.channel }
}

/** A keyboard the user has turned on whose language has a proofing package. */
data class EnabledKeyboard(val name: String, val proofing: Proofing)

/**
 * The keyboards of the languages the user chose. Until then Android has a keyboard on that nobody
 * asked for, the first of them all for most system languages, so it counts only while it is in use.
 */
fun Context.enabledKeyboards(): List<EnabledKeyboard> {
    val imm = getSystemService(InputMethodManager::class.java)
    val ours = imm.enabledInputMethodList.find { it.packageName == packageName } ?: return emptyList()
    val subtypes = imm.getEnabledInputMethodSubtypeList(ours, false).ifEmpty {
        listOfNotNull(imm.currentInputMethodSubtype.takeIf { UncachedInputMethodManagerUtils.isThisImeCurrent(this, imm) })
    }
    return subtypes.mapNotNull { subtype ->
        ProofingBundles[subtype.tag]?.let { proofing ->
            val name = subtype.getDisplayName(this, packageName, applicationInfo).toString()
            EnabledKeyboard(name, proofing)
        }
    }
}

@Suppress("DEPRECATION")
private val InputMethodSubtype.tag get() = locale.toLanguageTag()
