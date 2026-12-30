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
 * and those inside the script itself. 3.0.62: and those that came with the film (in an MKV), as the players have them.
 */
class FontShelf(private val ctx: Context) {
    enum class From { SCRIPT, FILM, ADDED, PHONE }
    class Font(val name: String, val from: From, val file: File?, val faces: List<FontFace>, val data: ByteArray? = null, /** A film's: its file's name there, how large it is, and the file as it is asked for. */ val named: String? = null, val long: Long = 0, private val reads: (() -> ByteArray?)? = null) {
        fun bytes(): ByteArray? = data ?: runCatching { file?.readBytes() ?: reads?.invoke() }.getOrNull()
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
        folder.listFiles().orEmpty().forEach { if (it.extension == "tmp") it.delete() }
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
        // (another script may have another font of the same name)
        faces.keys.removeAll { it.startsWith(From.SCRIPT.name) }
        if (was.isNotEmpty() || inside.isNotEmpty()) version++
    }

    /** The fonts that came with the film in the editor. */
    var film by mutableStateOf<List<Font>>(emptyList()); private set
    /** The names of the fonts the script is written in. */
    private var needed: Set<String> = emptySet()
    // (they may be many and large: libass is given those the script is written in)
    private fun given() = film.filter { f -> needed.any { n -> f.faces.any { it.called(n) } } }
    @Synchronized
    fun film(fonts: List<Font>) {
        if (fonts.isEmpty() && film.isEmpty()) return
        film = fonts
        faces.keys.removeAll { it.startsWith(From.FILM.name) }
        version++
    }
    @Synchronized
    fun needs(names: Set<String>) {
        val was = given()
        needed = names.mapTo(HashSet()) { it.removePrefix("@") }
        if (given() != was) version++
    }

    val all: List<Font> get() = inside + film + added + phone
    /** The font a style's name means; null: it is not on this phone, nor in the script. */
    fun find(name: String): Font? = name.removePrefix("@").let { n -> all.firstOrNull { f -> f.faces.any { it.called(n) } } }

    /** What libass is given beside the phone's own: a name and the file. */
    fun own(): List<Pair<String, ByteArray>> = (inside + synchronized(this) { given() }).mapNotNull { f -> f.bytes()?.let { f.name to it } } + folder.listFiles().orEmpty().filter { it.extension.lowercase() in KINDS }.mapNotNull { f -> runCatching { f.name to f.readBytes() }.getOrNull() }

    /** The files the app was given the font [name] in: its plain letters, its bold ones… */
    private fun files(name: String): List<File> = folder.listFiles().orEmpty().filter { f -> f.extension.lowercase() in KINDS && FontNames.of(f.path).any { it.called(name) } }.sortedBy { it.name }

    /** The same, and those of the film, to be put into a script: a file's name and what is in it. */
    fun toAttach(name: String): List<Pair<String, ByteArray>> = files(name).mapNotNull { f -> runCatching { f.name to f.readBytes() }.getOrNull() }
        .ifEmpty { film.filter { f -> f.faces.any { it.called(name) } }.mapNotNull { f -> f.bytes()?.let { (f.named ?: f.name) to it } } }

    fun weight(name: String): Long = files(name).sumOf { it.length() }.takeIf { it > 0 } ?: film.filter { f -> f.faces.any { it.called(name) } }.sumOf { it.long }

    /** A font's file brought to the app: the names in it. Null: it is not a font. */
    fun add(uri: Uri): List<String>? = runCatching { Saf.readBytes(ctx, uri) }.getOrNull()?.let(::add)
    internal fun add(data: ByteArray): List<String>? {
        val faces = FontNames.of(data)
        if (faces.isEmpty()) return null
        ready()
        val kind = when (String(data, 0, 4, Charsets.ISO_8859_1)) { "ttcf" -> "ttc"; "OTTO" -> "otf"; else -> "ttf" }
        folder.mkdirs()
        val name = (faces.first().postscript ?: faces.first().family).replace(Regex("[^A-Za-z0-9._-]"), "_").ifEmpty { "font" }
        // written beside its place and then put there: a face made of the one that was there goes on reading that one
        val t = written(data, folder)
        if (runCatching { Typeface.Builder(t).build() }.getOrNull() == null || !t.renameTo(File(folder, "$name.$kind"))) { t.delete(); return null }
        again()
        return faces.map { it.family }.distinct()
    }

    fun remove(font: Font) {
        for (f in folder.listFiles().orEmpty()) if (FontNames.of(f.path).any { it.family == font.name }) f.delete()
        again()
    }

    private fun again() { added = files(folder.listFiles().orEmpty().toList(), From.ADDED); faces.clear(); version++ }
    /** A file of its own for these bytes. (A face reads its file as long as it is drawn with: what is written over under it ends the app.) */
    private fun written(data: ByteArray, to: File): File = File.createTempFile("font", null, to).apply { writeBytes(data) }

    private val faces = ConcurrentHashMap<String, Typeface>()
    /** To write a font's name in it; made once, whoever asks first. */
    fun face(font: Font): Typeface? {
        val key = font.from.name + font.name
        return faces[key] ?: synchronized(faces) {
            faces[key] ?: runCatching {
                fun of(f: File) = Typeface.Builder(f).setTtcIndex(font.plain.index).build()
                // (its file is not needed by its name once the face is made)
                if (font.file != null) of(font.file) else written(font.bytes()!!, ctx.cacheDir).let { f -> try { of(f) } finally { f.delete() } }
            }.getOrNull()?.also { faces[key] = it }
        }
    }

    companion object {
        private val KINDS = setOf("ttf", "otf", "ttc", "otc")
        /** Where a phone keeps its fonts; a test has others. */
        internal var phones = listOf("/system/fonts", "/product/fonts", "/system/font", "/data/fonts")
        /** What libass writes in where a style's font is not there: the phone's own for the Latin letters; the Arabic ones come from its Arabic font. */
        const val INSTEAD = "Roboto"
    }
}
