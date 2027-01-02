package com.abdulrahman.hardsubocr.data

import android.content.Context
import com.abdulrahman.hardsubocr.core.DiagLog
import com.abdulrahman.hardsubocr.core.Extraction
import java.io.File

/** 3.0.60: the extractions of this phone ([Extraction]), the newest first, in a file of the app's own. */
object Extractions {
    private var known: List<Extraction>? = null
    private fun file(context: Context) = File(context.filesDir, "extractions.json")

    @Synchronized fun all(context: Context): List<Extraction> =
        known ?: (runCatching { file(context).takeIf { it.exists() }?.readText()?.let { Extraction.all(it) } }.getOrNull() ?: emptyList()).also { known = it }

    @Synchronized private fun keep(context: Context, all: List<Extraction>) {
        known = all.take(Extraction.MOST)
        runCatching {
            val f = file(context); val t = File(f.path + ".new"); t.writeText(Extraction.text(known!!))
            if (!t.renameTo(f)) { f.delete(); t.renameTo(f) }
        }.onFailure { DiagLog.w("Job", "تعذر حفظ سجل الاستخراجات: $it") }
    }

    /** [e], known by its folder: added, or in place of what was known of it. */
    fun put(context: Context, e: Extraction) = synchronized(this) { keep(context, listOf(e) + all(context).filter { it.folder != e.folder }) }

    /** The extraction whose pictures are in [folder] (of its lines, or of the picture's texts), or that is in it. */
    fun of(context: Context, folder: FolderRef): Extraction? {
        fun same(s: String?) = s != null && FolderRef.parse(s)?.let { it.docId == folder.docId && it.treeUri.authority == folder.treeUri.authority } == true
        return all(context).firstOrNull { same(it.pictures) || same(it.texts) || same(it.folder) }
    }

    /** How a film is known ([Extraction.film]): asks its provider for its size. */
    fun film(context: Context, uri: android.net.Uri, name: String, durationUs: Long) = Extraction.film(name, Saf.size(context, uri), durationUs / 1000)
    fun recipe(regions: List<RoiRect>, dark: Boolean, wanted: Wanted, lang: com.abdulrahman.hardsubocr.core.SubLang) = Extraction.recipe(regions.map { r -> r.normalized().let { floatArrayOf(it.left, it.top, it.right, it.bottom) } }, dark, wanted.dialogue, wanted.texts, lang)

    /** The newest extraction of [film] by [recipe] whose pictures are still there. Asks the folders: not on the main thread. */
    fun ready(context: Context, film: String, recipe: String): Extraction? =
        all(context).firstOrNull { e -> e.film == film && e.recipe == recipe && e.lines + e.textCount > 0 && FolderRef.parse(e.pictures ?: e.texts)?.let { Saf.exists(context, it) } == true }

    /** The pictures there are to read in a folder: its [lines]', the [texts] of the picture beside them, and the extraction's own folder ([home]), whose files are called [name]. */
    class Inside(val lines: FolderRef?, val texts: FolderRef?, val home: FolderRef?, val name: String?, val known: Extraction?)

    /**
     * What is read when [folder] is chosen: an extraction's own folder, or the one of its pictures in it, is all of that
     * extraction, whether this phone made it or it was copied here; any other is the pictures it holds.
     */
    fun inside(context: Context, folder: FolderRef): Inside {
        of(context, folder)?.let { e ->
            val lines = FolderRef.parse(e.pictures); val texts = FolderRef.parse(e.texts); val home = FolderRef.parse(e.folder)?.takeIf { Saf.exists(context, it) }
            if (texts?.docId == folder.docId) return Inside(null, texts, home, e.name, e)
            if (lines?.docId == folder.docId || lines != null && Saf.exists(context, lines)) return Inside(lines, texts?.takeIf { Saf.exists(context, it) }, home, e.name, e)
        }
        val there = Saf.listChildren(context, folder)
        if (there.none { !it.isDir && Saf.isPicture(it.name) }) {
            val lines = there.filter { it.isDir && it.name.endsWith(Extraction.PICTURES) }; val texts = there.filter { it.isDir && it.name.endsWith(Extraction.TEXTS) }
            fun ref(d: DocEntry) = FolderRef(folder.treeUri, d.docId, d.name)
            if (lines.size <= 1 && texts.size <= 1 && lines.size + texts.size > 0) return Inside(lines.firstOrNull()?.let(::ref), texts.firstOrNull()?.let(::ref), folder,
                (lines.firstOrNull()?.name?.removeSuffix(Extraction.PICTURES) ?: texts[0].name.removeSuffix(Extraction.TEXTS)), null)
        }
        return if (folder.name.endsWith(Extraction.TEXTS)) Inside(null, folder, null, null, null) else Inside(folder, null, null, null, null)
    }

    /** How many pictures there are to read in [folder] ([inside]). */
    fun pictures(context: Context, folder: FolderRef): Int = inside(context, folder).let { i -> listOfNotNull(i.lines, i.texts).sumOf { Saf.listImages(context, it).size } }

    /** The folders with pictures in [parent]: those in it, each extraction's own as one, and [parent] itself where it has any. */
    fun foldersIn(context: Context, parent: FolderRef): List<Pair<FolderRef, Int>> {
        val there = Saf.listChildren(context, parent)
        // an extraction's own folder, chosen itself
        val mine = there.filter { it.isDir && it.name.endsWith(Extraction.PICTURES) }
        if (mine.size == 1 && there.any { it.name.equals(mine[0].name.removeSuffix(Extraction.PICTURES) + ".srt", ignoreCase = true) || it.name.endsWith("_report.txt") }) return pictures(context, parent).let { if (it > 0) listOf(parent to it) else emptyList() }
        val out = ArrayList<Pair<FolderRef, Int>>()
        val own = there.count { !it.isDir && Saf.isPicture(it.name) }; if (own > 0) out.add(parent to own)
        for (d in there.filter { it.isDir }.sortedBy { it.name.lowercase() }) {
            val f = FolderRef(parent.treeUri, d.docId, d.name)
            val n = runCatching { pictures(context, f) }.getOrDefault(0)
            if (n > 0) out.add(f to n)
        }
        return out
    }

    /** Its pictures were deleted. */
    fun withoutPictures(context: Context, folder: FolderRef) { of(context, folder)?.let { put(context, it.copy(pictures = null, texts = null)) } }
}
