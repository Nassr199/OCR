package com.abdulrahman.hardsubocr.ui

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.abdulrahman.hardsubocr.core.Bytes
import com.abdulrahman.hardsubocr.core.ChannelBytes
import com.abdulrahman.hardsubocr.core.DiagLog
import com.abdulrahman.hardsubocr.core.Film
import com.abdulrahman.hardsubocr.core.FontNames
import com.abdulrahman.hardsubocr.core.Matroska
import com.abdulrahman.hardsubocr.core.SubDoc
import com.abdulrahman.hardsubocr.core.SubEntry
import com.abdulrahman.hardsubocr.core.SubFormat
import com.abdulrahman.hardsubocr.data.FontShelf
import com.abdulrahman.hardsubocr.data.Saf
import java.io.FileInputStream
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 3.0.62: the subtitles inside the editor's film. A film that is opened is looked into: which it has, in what language and what it is
 * written in, how many lines, and a line of each to know it by. The one that is chosen is opened as a file of its own would be, its
 * styles and its places with it, and the film stays with it; it is saved to a new file. Subtitle Edit has the like (PickMatroskaTrack),
 * and Aegisub («Open Subtitles from Video»).
 *
 * A Matroska film (MKV, WebM) is read by [Matroska]; any other (MP4, MOV) through FFmpeg ([Film]).
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Stable
class FilmSubs(private val ctx: Context, private val scope: CoroutineScope, private val ed: SubtitleEditor, private val fonts: FontShelf, private val say: (String) -> Unit) {
    /** One of them; [format] is null where it cannot be opened as text: it is of [pictures], or of a kind the app does not read. */
    class One(
        val index: Int, val format: SubFormat?, val pictures: Boolean, codec: String, val language: String, val title: String,
        val default: Boolean, val forced: Boolean, val hearing: Boolean, val comment: Boolean, val count: Int?, val sample: String?
    ) {
        /** Three letters for what it is written in. */
        val sign: String = format?.short ?: codec.uppercase(java.util.Locale.ROOT).let { c -> when { "PGS" in c -> "PGS"; "VOB" in c || "DVD" in c -> "VOB"; "DVB" in c -> "DVB"; else -> c.substringAfterLast('/').removePrefix("S_").take(3) } }
        val name: String get() = listOfNotNull(Words.language(language).takeIf { language.isNotBlank() || title.isBlank() }, title.takeIf { it.isNotBlank() }?.let { Words.apart(it) }).joinToString(" • ")
        val note: String get() = listOfNotNull(
            if (pictures) "صور، لا تُفتح نصًا" else if (format == null) "صيغة غير مدعومة" else null, count?.takeIf { format != null }?.let { Words.lines(it) },
            "افتراضية".takeIf { default }, "أسطر محددة فقط".takeIf { forced }, "لضعاف السمع".takeIf { hearing }, "تعليق".takeIf { comment }
        ).joinToString(" • ")
        internal fun with(sample: String?) = One(index, format, pictures, sign, language, title, default, forced, hearing, comment, count, sample)
    }

    /** The film they are in. */
    var film by mutableStateOf<Uri?>(null); private set
    var all by mutableStateOf<List<One>>(emptyList()); private set
    val written: List<One> get() = all.filter { it.format != null }
    /** The one that is being read, and how far it is. */
    var reading by mutableStateOf<One?>(null); private set
    var part by mutableFloatStateOf(0f); private set
    /** The editor's subtitle has changes that are not saved: asked about before this one takes its place. */
    var asked by mutableStateOf<One?>(null)
    /** Out of a film chosen where a subtitle's file was asked for: which of its several? */
    var choosing by mutableStateOf(false); private set

    private var looks: Job? = null
    private var job: Job? = null
    /** All that reads the film is done one after another: the file is held open meanwhile. */
    private val hand = Dispatchers.IO.limitedParallelism(1)
    private var held: Held? = null
    private class Held(val uri: Uri, val file: ParcelFileDescriptor, val mkv: Matroska?) { fun shut() { runCatching { file.close() } } }

    private fun held(uri: Uri): Held {
        held?.let { if (it.uri == uri) return it; it.shut(); held = null }
        val f = ctx.contentResolver.openFileDescriptor(uri, "r") ?: throw java.io.IOException("no file")
        return Held(uri, f, Matroska.open(bytes(f))).also { held = it }
    }
    private fun bytes(f: ParcelFileDescriptor): Bytes = ChannelBytes(FileInputStream(f.fileDescriptor).channel)

    /** The film in the editor is [uri] now; null: there is none. */
    fun look(uri: Uri?): Job? {
        if (uri == film) return looks
        stop(); looks?.cancel()
        film = uri; all = emptyList(); choosing = false
        fonts.film(emptyList())
        if (uri == null) { scope.launch(hand) { held?.shut(); held = null }; return null }
        return scope.launch {
            val got = withContext(hand) { runCatching { list(uri) }.onFailure { DiagLog.i("Film", "لا تُقرأ ترجمات الفيديو: $it") }.getOrDefault(emptyList()) }
            if (film != uri) return@launch
            all = got
            if (got.isNotEmpty()) DiagLog.i("Film", "ترجمات الفيديو: " + got.joinToString { "${it.sign} ${it.language} ${it.count ?: "؟"}" })
            launch {
                val said = withContext(hand) { runCatching { samples(uri, got) }.getOrDefault(emptyMap()) }
                if (film == uri && said.isNotEmpty()) all = all.map { o -> said[o.index]?.let(o::with) ?: o }
            }
            val with = withContext(hand) { runCatching { fontsIn(uri) }.getOrDefault(emptyList()) }
            if (film == uri) fonts.film(with)
        }.also { looks = it }
    }

    private fun list(uri: Uri): List<One> {
        val h = held(uri)
        h.mkv?.let { m -> return m.tracks.map { t -> One(t.number, t.format, t.pictures, t.codec, t.language, t.title, t.default, t.forced, t.hearing, t.comment, t.count, null) } }
        return Film.open(h.file.fd)?.use { f ->
            f.tracks.filter { it.kind != Film.Kind.SOUND }.map { t -> One(t.index, if (t.kind == Film.Kind.WRITTEN) SubFormat.SUBRIP else null, t.kind == Film.Kind.PICTURES, t.codec, t.language, t.title, t.default, t.forced, t.hearing, t.comment, null, null) }
        } ?: emptyList()
    }

    private fun samples(uri: Uri, of: List<One>): Map<Int, String> {
        val h = held(uri)
        h.mkv?.let { return it.samples() }
        return of.filter { it.format != null }.mapNotNull { o ->
            val l = ArrayList<SubEntry>()
            Film.open(h.file.fd)?.use { it.lines(o.index, 24, l) }
            val w = l.map { it.text.replace(Regex("<[^>]*>|\\{\\\\[^}]*\\}"), "").replace(Regex("\\s+"), " ").trim() }.filter { it.isNotEmpty() }
            (w.firstOrNull { x -> x.count(Char::isLetter) in 9..60 } ?: w.firstOrNull())?.let { o.index to it }
        }.toMap()
    }

    /** The fonts that came with it, by what each says of itself; what is in them is read as it is needed. */
    private fun fontsIn(uri: Uri): List<FontShelf.Font> {
        val h = held(uri)
        val src = bytes(h.file)
        return h.mkv?.attached.orEmpty().filter { it.isFont }.take(300).flatMap { a ->
            FontNames.of(src, a.at, a.size).takeIf { it.isNotEmpty() }?.let { faces -> listOf(Triple(faces.first().family, faces, a)) } ?: emptyList()
        }.map { (name, faces, a) ->
            FontShelf.Font(name, FontShelf.From.FILM, null, faces, named = a.name, long = a.size) {
                // (asked for at any time, by whoever draws: from the file anew, whether it is still held or not)
                runCatching { ctx.contentResolver.openFileDescriptor(uri, "r")?.use { f -> val b = bytes(f); val out = ByteArray(a.size.toInt()); var k = 0; while (k < out.size) { val n = b.read(a.at + k, out, k, out.size - k); if (n <= 0) return@use null; k += n }; out } }.getOrNull()
            }
        }
    }

    fun stop() { job?.cancel(); job = null; reading = null }

    /** [one] is wanted in the editor: at once, or after what is there is seen to. Touched again while it is read, it is given up. */
    fun want(one: One) {
        when {
            reading === one -> stop()
            one.format == null || ed.filmTrack == one.index && film == ed.video -> choosing = false
            ed.dirty -> asked = one
            else -> take(one)
        }
    }

    fun take(one: One) {
        val uri = film ?: return
        stop(); asked = null
        part = 0f; reading = one
        job = scope.launch {
            val alive = this
            val doc = withContext(hand) { runCatching { read(uri, one) { part = it; alive.isActive } }.onFailure { DiagLog.i("Film", "تعذرت قراءة ترجمة الفيديو: $it") }.getOrNull() }
            if (!isActive) return@launch
            reading = null; choosing = false
            when {
                doc == null -> say("تعذرت قراءة الترجمة المضمّنة")
                doc.entries.isEmpty() -> say("لا أسطر في هذه الترجمة")
                else -> {
                    ed.openFromFilm(doc, uri, runCatching { Saf.displayName(ctx, uri) }.getOrDefault("الفيديو"), one.index)
                    say("فُتحت الترجمة المضمّنة: ${one.name} (${Words.lines(doc.entries.size)})")
                }
            }
        }
    }

    private fun read(uri: Uri, one: One, told: (Float) -> Boolean): SubDoc? {
        val h = held(uri)
        h.mkv?.let { m -> val t = m.tracks.firstOrNull { it.number == one.index } ?: return null; return m.subtitle(t, m.lines(t, told) ?: return null) }
        return Film.open(h.file.fd)?.use { f ->
            val l = ArrayList<SubEntry>()
            while (f.lines(one.index, 400, l)) if (!told(f.done)) return null
            SubDoc(SubFormat.SUBRIP, null, null, l.filter { it.text.isNotBlank() }.sortedBy { it.startMs })
        }
    }

    /** A film chosen where a subtitle's file was asked for: the one inside it is opened; of several, one is chosen first. */
    fun openIn(uri: Uri) {
        scope.launch {
            look(uri)?.join()
            if (film != uri) return@launch
            val w = written
            when {
                w.size == 1 -> take(w[0])
                w.isEmpty() -> { say(if (all.any { it.pictures }) "الترجمة المضمّنة في هذا الفيديو صور، ولا تُفتح نصًا" else "لا توجد ترجمة مضمّنة في هذا الفيديو"); look(ed.video) }
                ed.open -> choosing = true
                // (over the film itself, where its lines will be)
                else -> ed.openVideoOnly(uri)
            }
        }
    }
    /** Not that film after all. */
    fun leave() { stop(); choosing = false; look(ed.video) }

    /** As if [uri] had been looked into and these found (the JVM's pictures). */
    internal fun preview(uri: Uri, found: List<One>, now: One? = null, done: Float = 0f) { film = uri; all = found; reading = now; part = done }

    companion object {
        /** A file that begins with these bytes is a film, by the kinds that have subtitles inside them. */
        fun isFilm(b: ByteArray): Boolean = Matroska.isOne(b) || b.size >= 12 && String(b, 4, 4, Charsets.ISO_8859_1) in setOf("ftyp", "moov", "mdat", "free", "skip", "wide") ||
            b.size >= 12 && String(b, 0, 4, Charsets.ISO_8859_1) == "RIFF" && String(b, 8, 4, Charsets.ISO_8859_1) == "AVI "
    }
}

/** What they are, to choose one of: its language and its name, how many lines, and one of them. */
@Composable
internal fun FilmSubRows(vm: MainViewModel, modifier: Modifier = Modifier) {
    val f = vm.filmSubs
    val ed = vm.editor
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (o in f.all) {
            val reads = f.reading === o
            // (most are read before anything could be said of it)
            var told by remember(reads) { mutableStateOf(false) }
            LaunchedEffect(reads) { if (reads) { delay(250); told = true } }
            val note = if (reads && told) "جارٍ القراءة: ${Words.ltr("${(f.part * 100).toInt()}%")}" else o.note
            val on = f.film == ed.video && ed.filmTrack == o.index
            PanelChoice(o.name, listOfNotNull(note.takeIf { it.isNotEmpty() }, o.sample?.let { Words.apart(it) }).joinToString("\n").ifEmpty { null }, on, enabled = o.format != null, sign = o.sign) { f.want(o) }
        }
    }
}
