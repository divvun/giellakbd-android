package no.divvun.proofing

import io.sentry.Sentry
import no.divvun.domain.Proofing
import no.divvun.runtime.Bundle
import no.divvun.runtime.DivvunRuntimeException
import no.divvun.runtime.SpelledWord
import no.divvun.runtime.Speller
import timber.log.Timber
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executors

/**
 * The spellers in use, each loaded once however many use it: the keyboard, and every session of
 * the system's spell checker. A speller is loaded when its first user opens it, loaded anew when
 * its package changes, and closed when its last user closes it.
 */
object Spellers {
    private val spellers = HashMap<Proofing, SharedSpeller>()
    private val loader = Executors.newSingleThreadExecutor { Thread(it, "speller-loader") }

    @Synchronized
    fun open(proofing: Proofing): SharedSpeller {
        val speller = spellers.getOrPut(proofing) {
            SharedSpeller(proofing).also { loader.execute(it::load) }
        }
        speller.users++
        return speller
    }

    @Synchronized
    internal fun close(speller: SharedSpeller) {
        if (--speller.users > 0) return
        spellers.remove(speller.proofing)
        loader.execute(speller::unload)
    }

    @Synchronized
    fun reload(packageId: String) {
        spellers.values.filter { it.proofing.packageId == packageId }.forEach { loader.execute(it::load) }
    }
}

/**
 * One bundle's speller, for any thread. Without the bundle, while its package is not installed or
 * does not open, every answer is null.
 */
class SharedSpeller internal constructor(internal val proofing: Proofing) : AutoCloseable {
    /**
     * The keyboard has a speller of its own, since it wants alternatives to correct words too, and
     * each word it asks about takes the place of the one before, to which the texts of other apps
     * must not be lost. The two share the models.
     */
    private class Loaded(bundle: Bundle) {
        val typing = Speller(bundle, Speller.Suggestions.ALL)
        val texts = Speller(bundle)

        fun close() {
            typing.close()
            texts.close()
        }
    }

    internal var users = 0

    /** Done once the first load is, and never holding a speller that is closed. */
    @Volatile
    private var loaded = CompletableFuture<Loaded?>()

    internal fun load() {
        val box = ProofingPackages.box(proofing.packageId)
        val fresh = box?.let {
            try {
                Bundle.fromBox(it.path, proofing.path, "speller").use(::Loaded)
            } catch (e: Exception) {
                failed(e)
            }
        }
        if (box != null) ProofingPackages.reportOpened(proofing.packageId, fresh != null)
        replace(fresh)
    }

    internal fun unload() = replace(null)

    private fun replace(fresh: Loaded?) {
        val old = loaded.getNow(null)
        if (!loaded.complete(fresh)) loaded = CompletableFuture.completedFuture(fresh)
        old?.close()
    }

    private fun failed(error: Throwable): Loaded? {
        Timber.e(error, "Could not open $proofing")
        Sentry.captureException(error)
        return null
    }

    /** The word being typed, checked in place of the one before it, whose answer is then null. */
    fun checkTyped(text: String): List<SpelledWord>? =
            ask({ loaded.getNow(null) }) { it.typing.checkLatest(text).orElse(null) }

    fun cancelTyped() {
        ask({ loaded.getNow(null) }) { it.typing.cancel() }
    }

    /** Checks a text of any length, waiting for the speller if it is still being loaded. */
    fun check(text: String): List<SpelledWord>? = ask({ loaded.get() }) { it.texts.check(text) }

    fun isCorrect(text: String): Boolean? = ask({ loaded.getNow(null) }) { it.typing.isCorrect(text) }

    /** Asks again when an update closes the speller under the question. */
    private fun <T> ask(speller: () -> Loaded?, question: (Loaded) -> T): T? {
        while (true) {
            val asked = speller() ?: return null
            try {
                return question(asked)
            } catch (e: IllegalStateException) {
                if (asked === speller()) throw e
            } catch (e: DivvunRuntimeException) {
                if (asked === speller()) {
                    Timber.e(e)
                    return null
                }
            }
        }
    }

    override fun close() = Spellers.close(this)
}

/** The suggestions for a word, best first, without the word itself, or the nothing a short one may get. */
val SpelledWord.alternatives: List<String>
    get() = suggestions().map { it.value() }.filter { it.isNotEmpty() && it != word() }

/**
 * [text] with each suggestion in place of the word it is for, best first. That is the last
 * misspelt word, or the last of all if there is none.
 */
fun List<SpelledWord>.alternatives(text: String): List<String> {
    val word = lastOrNull { !it.isCorrect } ?: lastOrNull() ?: return emptyList()
    val start = word.startIn(text)
    if (start < 0) return emptyList()
    return word.alternatives.map { text.replaceRange(start, start + word.word().length, it) }
}
