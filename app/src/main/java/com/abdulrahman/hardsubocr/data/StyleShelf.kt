package com.abdulrahman.hardsubocr.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.abdulrahman.hardsubocr.core.AssStyle
import com.abdulrahman.hardsubocr.core.AssStylesFile
import com.abdulrahman.hardsubocr.core.scaled
import java.io.File

/**
 * 3.0.59: styles kept from one file to the next, in storages of their own names, each a file as Aegisub's catalog has them
 * (src/ass_style_storage.cpp: a «.sty», a «Style:» line for each). Their measures are those of a film [HIGH] points high, whatever the
 * script they came from: one taken into another script is as large on the picture there as it was here.
 */
class StyleShelf(ctx: Context, private val settings: Settings) {
    private val folder = File(ctx.filesDir, "styles")
    /** What is not in its file yet: written after, not while a finger turns a wheel. */
    private val due = java.util.concurrent.ConcurrentHashMap<File, List<AssStyle>>()
    /** The storages there are, the first one always there. */
    var names by mutableStateOf(found()); private set
    /** The one that is open. */
    var name by mutableStateOf(settings.styleStorage.takeIf { it in names } ?: FIRST); private set
    var styles by mutableStateOf(read(name)); private set

    private fun found() = (listOf(FIRST) + folder.listFiles().orEmpty().filter { it.extension == "sty" }.map { it.nameWithoutExtension }.sorted()).distinct()
    private fun file(n: String) = File(folder, "$n.sty")
    private fun read(n: String): List<AssStyle> = due[file(n)] ?: runCatching { file(n).readText().trimStart('\uFEFF').lineSequence().mapNotNull { AssStyle.parse(it) }.toList() }.getOrDefault(emptyList())

    fun open(n: String) { if (n in names) { name = n; settings.styleStorage = n; styles = read(n) } }
    /** A storage named [n], as a file can be; false: there is one already, or it is no name. */
    fun create(n: String): Boolean {
        val c = named(n)
        if (c.isEmpty() || names.any { it.equals(c, true) }) return false
        runCatching { folder.mkdirs(); file(c).writeText("") }
        names = found(); open(c)
        return true
    }
    /** What a storage out of a file named [n] is called: as the file, or the next number after it where there is one of that name. */
    fun free(n: String): String {
        val c = named(n).ifEmpty { "Styles" }
        fun taken(x: String) = names.any { it.equals(x, true) }
        if (!taken(c)) return c
        var k = 2
        while (taken("$c ($k)")) k++
        return "$c ($k)"
    }
    /**
     * 3.0.62: styles of a script [high] points high taken in: into a storage of their own named [into], or into the one that is open, there
     * in the place of those of their names ([instead]) or beside them. How many of it are other than they were.
     */
    fun takeIn(more: List<AssStyle>, high: Int, instead: Boolean, into: String?): Int {
        if (into != null && !create(into)) return 0
        val was = styles.map { taken(it, high) }
        val now = AssStylesFile.joined(was, more, instead)
        val new = now.withIndex().count { (k, s) -> was.getOrNull(k) != s }
        // (what was there stays as it is kept: not measured anew)
        if (new > 0) put(now.mapIndexed { k, s -> if (was.getOrNull(k) == s) styles[k] else kept(s, high) })
        return new
    }
    fun delete(n: String) { if (n == FIRST) return; due.remove(file(n)); file(n).delete(); names = found().filter { it != n }; open(FIRST) }

    fun has(n: String) = styles.any { it.name == n }
    fun put(next: List<AssStyle>) {
        styles = next
        val f = file(name)
        due[f] = next
        pen.execute {
            val now = due[f] ?: return@execute
            runCatching {
                folder.mkdirs()
                val new = File(folder, "${f.name}.new")
                new.writeText(now.joinToString("\n", postfix = "\n"))
                if (!new.renameTo(f)) { f.writeText(new.readText()); new.delete() }
            }
            due.remove(f, now)
        }
    }
    /** [s] of a script [high] points high, in place of the one of its name. */
    fun keep(s: AssStyle, high: Int) {
        val own = kept(s, high)
        val at = styles.indexOfFirst { it.name == s.name }
        put(if (at < 0) styles + own else styles.toMutableList().also { it[at] = own })
    }

    companion object {
        private val pen by lazy { java.util.concurrent.Executors.newSingleThreadExecutor { Thread(it, "styles").apply { isDaemon = true } } }
        const val HIGH = 1080
        const val FIRST = "Default"
        /** What the first storage's file is called outside the app: «Default.sty» in Aegisub's catalog is a storage of its own. */
        const val FIRST_FILE = "HardSub OCR"
        fun named(n: String) = n.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ").trim().trim('.').take(60).trim()
        fun kept(s: AssStyle, high: Int): AssStyle = (HIGH.toDouble() / high.coerceAtLeast(1)).let { s.scaled(it, it) }
        /** One of the shelf for a script [high] points high. */
        fun taken(s: AssStyle, high: Int): AssStyle = (high.toDouble() / HIGH).let { s.scaled(it, it) }
    }
}
