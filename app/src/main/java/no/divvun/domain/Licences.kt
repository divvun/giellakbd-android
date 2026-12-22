package no.divvun.domain

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import no.divvun.pahkat.Notice as PahkatNotice
import no.divvun.runtime.Notice as RuntimeNotice

/** The licence of a piece of open-source software in the app, with the [text] it asks to be shown. */
data class Licence(val name: String, val version: String?, val licence: String, val url: String?, val text: String)

private const val DIRECTORY = "licences"

/**
 * One of the app's own libraries in `libraries.json`, whose licence's text is in the file of its
 * name. [artifacts] says how the names of its Maven artifacts begin, where others list those.
 */
private data class Library(
        val name: String,
        val url: String,
        val licence: String,
        val copyright: String,
        val artifacts: List<String>?
)

/**
 * What the app is made of, by name: its own libraries, and what Pahkat's client and Divvun Runtime
 * say is in them. What several of them list, in whatever versions, comes once.
 */
fun loadLicences(context: Context): List<Licence> {
    val pahkat = PahkatNotice.all().map { Licence(it.name, it.version, it.licence, it.url, it.text) }
    val runtime = RuntimeNotice.all().map {
        Licence(it.name(), it.version().orElse(null), it.licence(), it.url().orElse(null), it.text())
    }
    val libraries = ownLibraries(context)
    val artifacts = libraries.flatMap { it.artifacts.orEmpty() }
    val others = (pahkat + runtime).filterNot { artifacts.any(it.name::startsWith) }
    return (licencesOf(libraries, context) + others)
            .groupBy { it.name }
            .map { (_, licences) -> licences.merged() }
            .sortedBy { it.name.lowercase() }
}

private fun read(context: Context, file: String) =
        context.assets.open("$DIRECTORY/$file").reader().use { it.readText() }

private fun ownLibraries(context: Context): List<Library> =
        Gson().fromJson(read(context, "libraries.json"), object : TypeToken<List<Library>>() {}.type)

private fun licencesOf(libraries: List<Library>, context: Context): List<Licence> {
    val texts = libraries.map { it.licence }.distinct().associateWith { read(context, "$it.txt") }
    return libraries.map { Licence(it.name, null, it.licence, it.url, "${it.copyright}\n\n${texts[it.licence]}") }
}

/** One software's licences as one, keeping every text, since two versions may name other people. */
private fun List<Licence>.merged() = Licence(
        name = first().name,
        version = mapNotNull { it.version }.distinct().joinToString(", ").ifEmpty { null },
        licence = map { it.licence }.distinct().joinToString(", "),
        url = firstNotNullOfOrNull { it.url },
        text = map { it.text.trim() }.distinct().joinToString("\n\n"))
