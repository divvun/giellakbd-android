package no.divvun.spellchecker

import android.service.textservice.SpellCheckerService
import android.view.textservice.SentenceSuggestionsInfo
import android.view.textservice.SuggestionsInfo
import android.view.textservice.TextInfo
import no.divvun.proofing.ProofingBundles
import no.divvun.proofing.SharedSpeller
import no.divvun.proofing.Spellers
import no.divvun.proofing.alternatives
import no.divvun.runtime.SpelledWord
import no.divvun.toLanguageTag

/** Android's own spell checker, for the text fields of every app. */
class DivvunSpellCheckerService : SpellCheckerService() {
    override fun createSession(): Session = DivvunSpellCheckerSession()

    /** One text field's session. Android calls several at once, each on threads of its own. */
    class DivvunSpellCheckerSession : Session() {
        private var speller: SharedSpeller? = null

        override fun onCreate() {
            speller = ProofingBundles[locale.toLanguageTag()]?.let(Spellers::open)
        }

        override fun onClose() {
            speller?.close()
            speller = null
        }

        override fun onGetSuggestions(textInfo: TextInfo, suggestionsLimit: Int): SuggestionsInfo {
            val words = speller?.check(textInfo.text).orEmpty()
            return if (words.all(SpelledWord::isCorrect)) {
                correct()
            } else {
                misspelt(words.alternatives(textInfo.text), suggestionsLimit)
            }
        }

        override fun onGetSentenceSuggestionsMultiple(
                textInfos: Array<out TextInfo>,
                suggestionsLimit: Int
        ): Array<SentenceSuggestionsInfo> =
                textInfos.map { checkSentence(it, suggestionsLimit) }.toTypedArray()

        private fun checkSentence(sentence: TextInfo, suggestionsLimit: Int): SentenceSuggestionsInfo {
            val words = speller?.check(sentence.text).orEmpty()
                    .map { it to it.startIn(sentence.text) }
                    .filter { (_, start) -> start >= 0 }
            val answers = words.map { (word, _) ->
                val answer = if (word.isCorrect) correct() else misspelt(word.alternatives, suggestionsLimit)
                // The text field drops an answer that does not carry its question's numbers.
                answer.apply { setCookieAndSequence(sentence.cookie, sentence.sequence) }
            }
            return SentenceSuggestionsInfo(
                    answers.toTypedArray(),
                    IntArray(words.size) { words[it].second },
                    IntArray(words.size) { words[it].first.word().length })
        }

        private fun correct() = SuggestionsInfo(SuggestionsInfo.RESULT_ATTR_IN_THE_DICTIONARY, emptyArray())

        private fun misspelt(suggestions: List<String>, limit: Int) = SuggestionsInfo(
                SuggestionsInfo.RESULT_ATTR_LOOKS_LIKE_TYPO,
                suggestions.take(limit.coerceAtLeast(0)).toTypedArray())
    }
}
