package no.divvun.domain

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import no.divvun.runtime.Notice

/** The licence of a piece of open-source software in the app, with the [text] it asks to be shown. */
data class Licence(val name: String, val licence: String, val url: String?, val text: String)

private const val DIRECTORY = "licences"

/** One of the app's own libraries in `libraries.json`, whose licence's text is in the file of its name. */
private data class Library(val name: String, val url: String, val licence: String, val copyright: String)

/** What the app is made of: its own libraries, and what the libraries with native code say is in them. */
fun loadLicences(context: Context): List<Licence> {
    fun read(file: String) = context.assets.open("$DIRECTORY/$file").reader().use { it.readText() }

    val libraries: List<Library> = Gson().fromJson(read("libraries.json"), object : TypeToken<List<Library>>() {}.type)
    val texts = libraries.map { it.licence }.distinct().associateWith { read("$it.txt") }
    val own = libraries.map { Licence(it.name, it.licence, it.url, "${it.copyright}\n\n${texts[it.licence]}") }

    val runtime = Notice.all().map {
        val name = listOfNotNull(it.name(), it.version().orElse(null)).joinToString(" ")
        Licence(name, it.licence(), it.url().orElse(null), it.text())
    }

    return (own + runtime).sortedBy { it.name.lowercase() }
}
