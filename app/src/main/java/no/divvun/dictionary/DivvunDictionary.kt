package no.divvun.dictionary

import com.android.inputmethod.latin.Dictionary
import com.android.inputmethod.latin.NgramContext
import com.android.inputmethod.latin.SuggestedWords.SuggestedWordInfo
import com.android.inputmethod.latin.common.ComposedData
import com.android.inputmethod.latin.settings.SettingsValuesForSuggestion
import no.divvun.proofing.ProofingBundles
import no.divvun.proofing.SharedSpeller
import no.divvun.proofing.Spellers
import no.divvun.proofing.alternatives
import java.util.*
import kotlin.collections.ArrayList

/** The typed word and the speller's suggestions for it, in the speller's order. */
class DivvunDictionary(locale: Locale?) : Dictionary(TYPE_MAIN, locale) {
    @Volatile
    private var speller: SharedSpeller? =
            locale?.let { ProofingBundles[it.toLanguageTag()] }?.let(Spellers::open)

    override fun getSuggestions(
            composedData: ComposedData,
            ngramContext: NgramContext,
            proximityInfoHandle: Long,
            settingsValuesForSuggestion: SettingsValuesForSuggestion,
            sessionId: Int,
            weightForLocale: Float,
            inOutWeightOfLangModelVsSpatialModel: FloatArray
    ): ArrayList<SuggestedWordInfo> {
        val typed = composedData.mTypedWord
        if (typed.isBlank()) {
            return ArrayList()
        }

        val suggestions = speller?.checkTyped(typed)?.alternatives(typed).orEmpty().take(MAX_SUGGESTIONS)
        val context = ngramContext.extractPrevWordsContext()
        return ArrayList(listOf(word(typed, 0, SuggestedWordInfo.KIND_TYPED, context)) +
                suggestions.mapIndexed { index, suggestion ->
                    word(suggestion, index + 1, SuggestedWordInfo.KIND_CORRECTION, context)
                })
    }

    private fun word(word: String, rank: Int, kind: Int, context: String) = SuggestedWordInfo(
            word, context, SuggestedWordInfo.MAX_SCORE - rank, kind, this,
            SuggestedWordInfo.NOT_AN_INDEX, SuggestedWordInfo.NOT_A_CONFIDENCE)

    /** Gives up on the word [getSuggestions] is looking up, which then has no suggestions. */
    fun cancelSuggestions() {
        speller?.cancelTyped()
    }

    override fun isInDictionary(word: String): Boolean = speller?.isCorrect(word) ?: false

    override fun close() {
        speller?.close()
        speller = null
    }

    companion object {
        private const val MAX_SUGGESTIONS = 3

        /** The best score of a word of another dictionary, which comes after the speller's. */
        const val NEXT_SCORE = Int.MAX_VALUE - MAX_SUGGESTIONS - 1
    }
}
