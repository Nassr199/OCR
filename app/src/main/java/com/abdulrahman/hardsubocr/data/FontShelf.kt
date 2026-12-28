package com.abdulrahman.hardsubocr.data

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.system.Os
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.abdulrahman.hardsubocr.core.AssFonts
import com.abdulrahman.hardsubocr.core.FontFace
import com.abdulrahman.hardsubocr.core.FontNames
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * 3.0.59: the fonts a script can be drawn in: those of the phone, those brought to the app from files (kept in its own folder),
 * and those inside the script itself.
 */
class FontShelf(private val ctx: Context) {
    enum class From { SCRIPT, ADDED, PHONE }
    class Font(val name: String, val from: From, val file: File?, val faces: List<FontFace>, val data: ByteArray? = null) {
        val arabic = faces.any { it.arabic }
        val latin = faces.any { it.latin }
        /** The face that stands for it in a list: the plain one. */
        val plain: FontFace = faces.firstOrNull { !it.bold && !it.italic } ?: faces.first()
    }

    private val folder = File(ctx.filesDir, "fonts")
    /** Counts what is added and taken away: who draws with them begins anew. */
    var version by mutableIntStateOf(0); private set
    var added by mutableStateOf<List<Font>>(emptyList()); private set
    var phone by mutableStateOf<List<Font>>(emptyList()); private set
    var inside by mutableStateOf<List<Font>>(emptyList()); private set
    private var insideOf: String? = null
    private var read = false

    /** Reads what there is; away from the screen's thread, once. */
    @Synchronized
    fun ready() {
        if (read) return
        read = true
        // where fontconfig keeps what it has found of the phone's fonts: read once, not at every start
        runCatching { Os.setenv("XDG_CACHE_HOME", ctx.cacheDir.path, false) }
        added = files(folder.listFiles().orEmpty().toList(), From.ADDED)
        phone = files(phones.flatMap { File(it).listFiles().orEmpty().toList() }, From.PHONE)
    }

    private fun files(all: List<File>, from: From): List<Font> = all.filter { it.extension.lowercase() in KINDS }
        .flatMap { f -> FontNames.of(f.path).map { it to f } }
        .filter { (face, _) -> face.family.isNotEmpty() && !face.family.startsWith('.') }
        .groupBy { it.first.family }
        .map { (name, l) -> Font(name, from, l.firstOrNull { !it.first.bold && !it.first.italic }?.second ?: l.first().second, l.map { it.first }) }
        .sortedWith(compareBy({ !it.arabic }, { it.name.lowercase() }))

    /** The fonts of the script open now, from the end of its file. */
    @Synchronized
    fun script(footer: String?) {
        if (footer == insideOf) return
        insideOf = footer
        val was = inside
        inside = AssFonts.read(footer).mapNotNull { i -> FontNames.of(i.data).takeIf { it.isNotEmpty() }?.let { Font(it.first().family, From.SCRIPT, null, it, i.data) } }
        if (was.isNotEmpty() || inside.isNotEmpty()) version++
    }

    val all: List<Font> get() = inside + added + phone
    /** The font a style's name means; null: it is not on this phone, nor in the script. */
    fun find(name: String): Font? = name.removePrefix("@").let { n -> all.firstOrNull { f -> f.faces.any { it.called(n) } } }

    /** What libass is given beside the phone's own: a name and the file. */
    fun own(): List<Pair<String, ByteArray>> = inside.mapNotNull { f -> f.data?.let { f.name to it } } + folder.listFiles().orEmpty().filter { it.extension.lowercase() in KINDS }.mapNotNull { f -> runCatching { f.name to f.readBytes() }.getOrNull() }

    /** The files the app was given the font [name] in: its plain letters, its bold ones… */
    fun files(name: String): List<File> = folder.listFiles().orEmpty().filter { f -> f.extension.lowercase() in KINDS && FontNames.of(f.path).any { it.called(name) } }.sortedBy { it.name }

    /** A font's file brought to the app: the names in it. Null: it is not a font. */
    fun add(uri: Uri): List<String>? {
        val data = runCatching { Saf.readBytes(ctx, uri) }.getOrNull() ?: return null
        val faces = FontNames.of(data)
        if (faces.isEmpty() || runCatching { Typeface.Builder(tmp(data)).build() }.getOrNull() == null) return null
        val kind = when (String(data, 0, 4, Charsets.ISO_8859_1)) { "ttcf" -> "ttc"; "OTTO" -> "otf"; else -> "ttf" }
        folder.mkdirs()
        val name = (faces.first().postscript ?: faces.first().family).replace(Regex("[^A-Za-z0-9._-]"), "_").ifEmpty { "font" }
        File(folder, "$name.$kind").writeBytes(data)
        again()
        return faces.map { it.family }.distinct()
    }

    fun remove(font: Font) {
        for (f in folder.listFiles().orEmpty()) if (FontNames.of(f.path).any { it.family == font.name }) f.delete()
        again()
    }

    private fun again() { added = files(folder.listFiles().orEmpty().toList(), From.ADDED); faces.clear(); version++ }
    private fun tmp(data: ByteArray): File = File(ctx.cacheDir, "font.tmp").apply { writeBytes(data) }

    private val faces = ConcurrentHashMap<String, Typeface>()
    /** To write a font's name in it. */
    fun face(font: Font): Typeface? = faces[font.from.name + font.name] ?: runCatching {
        val file = font.file ?: File(ctx.cacheDir, "inside_${font.name.hashCode()}.ttf").apply { writeBytes(font.data!!) }
        Typeface.Builder(file).setTtcIndex(font.plain.index).build()
    }.getOrNull()?.also { faces[font.from.name + font.name] = it }

    companion object {
        private val KINDS = setOf("ttf", "otf", "ttc", "otc")
        /** Where a phone keeps its fonts; a test has others. */
        internal var phones = listOf("/system/fonts", "/product/fonts", "/system/font", "/data/fonts")
        /** What libass writes in where a style's font is not there: the phone's own for the Latin letters; the Arabic ones come from its Arabic font. */
        const val INSTEAD = "Roboto"
    }
}
