package com.abdulrahman.hardsubocr.ui

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.abdulrahman.hardsubocr.core.AutoSync
import com.abdulrahman.hardsubocr.core.Film
import com.abdulrahman.hardsubocr.core.RustSync
import com.abdulrahman.hardsubocr.core.SeEncoding
import com.abdulrahman.hardsubocr.core.SubEntry
import com.abdulrahman.hardsubocr.core.SubFormats
import com.abdulrahman.hardsubocr.core.SyncTools
import com.abdulrahman.hardsubocr.data.Saf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What the open subtitle is put in step with: another subtitle file, the one inside the film, or what is said in it. */
enum class SyncBy { FILE, TRACK, SOUND }

/**
 * 3.0.54: the automatic synchronization of the open subtitle: its reference, the work under way and what was found, kept while
 * the editor's pages come and go. Nothing is changed in the subtitle before [apply], and that is one step to undo.
 */
class AutoSyncModel(private val ctx: Context, private val scope: CoroutineScope, private val ed: SubtitleEditor, private val say: (String) -> Unit) {
    /** What is being done: the reference opened, the film's lines read, its sound heard, the two matched. */
    enum class Stage(val title: String) { OPEN("فتح المرجع"), READ("قراءة الترجمة المضمّنة"), LISTEN("تحليل صوت الفيديو"), MATCH("مطابقة الأسطر") }

    var by by mutableStateOf(SyncBy.FILE); private set
    /** A line's time as the editor's file has it. */
    fun time(ms: Long): String = ed.time(ms)

    /** The reference as it was read: its name, and its lines when it has any (the sound has none). */
    var referenceName by mutableStateOf<String?>(null); private set
    var reference by mutableStateOf<List<SubEntry>>(emptyList()); private set

    /** The film: the editor's own video, or one chosen here when it has none. */
    private var chosen by mutableStateOf<Pair<Uri, String>?>(null)
    val film: Pair<Uri, String>? get() = ed.video?.let { it to (ed.videoName ?: "") } ?: chosen
    private var looked by mutableStateOf<Uri?>(null)
    var tracks by mutableStateOf<List<Film.Track>>(emptyList()); private set
    var track by mutableStateOf<Int?>(null); private set

    var stage by mutableStateOf<Stage?>(null); private set
    var part by mutableFloatStateOf(0f); private set
    var error by mutableStateOf<String?>(null); private set

    var result by mutableStateOf<AutoSync.Result?>(null); private set
    /** The lines [result] is of, and their places in the order of their starts. */
    var base by mutableStateOf<List<SubEntry>>(emptyList()); private set
    var order by mutableStateOf<List<Int>>(emptyList()); private set

    /** A line whose partner is known begins and ends exactly as it does. */
    var onPartner by mutableStateOf(true); private set

    /** [onPartner] chosen; when the result is already applied, the subtitle takes the other times at once, still one step. */
    fun edges(on: Boolean) {
        if (on == onPartner) return
        val had = now == Now.APPLIED && ed.canUndo
        if (had) ed.undo()
        onPartner = on
        if (had && now == Now.READY) ed.retimeAll(preview)
    }

    /** What was heard in a film's sound, so that matching again after an edit takes no listening. */
    private var heard: Triple<Uri, Int, ByteArray>? = null
    private var job: Job? = null
    private var told: RustSync.Told? = null

    val running: Boolean get() = stage != null

    enum class Now { READY, APPLIED, CHANGED }

    private val moved by derivedStateOf { result?.let { it.applied(base, false) to it.applied(base, true) } }

    /** Where the subtitle stands beside the result: as it was matched, with its new times, or edited since. */
    val now: Now by derivedStateOf {
        val lines = ed.cues.map { it.e }
        when {
            result == null || lines == base -> Now.READY
            lines == moved?.first || lines == moved?.second -> Now.APPLIED
            else -> Now.CHANGED
        }
    }

    /** The lines with the times the result gives them, as chosen. */
    val preview: List<SubEntry> get() = moved?.let { if (onPartner && result?.bySound == false) it.second else it.first } ?: emptyList()

    fun choose(what: SyncBy) {
        if (what == by) return
        stop()
        by = what
        clear()
        if (what != SyncBy.FILE) lookInFilm()
    }

    private fun clear() {
        referenceName = null; reference = emptyList(); track = null
        result = null; base = emptyList(); order = emptyList(); error = null
    }

    private var of = -1

    /** The page is shown on the editor's subtitle number [document]: what was found for another one is let go. */
    fun shownOn(document: Int) {
        if (of == document) return
        if (of >= 0) { stop(); clear(); by = SyncBy.FILE; chosen = null }
        of = document
    }

    fun stop() {
        told?.stop(); told = null
        job?.cancel(); job = null
        stage = null; part = 0f
    }

    fun pickFilm(uri: Uri) {
        stop(); clear()
        ed.linkVideo(uri)
        chosen = uri to Saf.displayName(ctx, uri)
        lookInFilm()
    }

    /** The streams of the film; when there is one that serves, it is used at once. */
    fun lookInFilm() {
        val f = film ?: return
        if (looked == f.first) { if (result == null && !running) useOnly(); return }
        stop(); error = null
        stage = Stage.OPEN
        job = scope.launch {
            val got = withContext(Dispatchers.IO) { open(f.first)?.use { it.tracks } }
            stage = null
            if (got == null) { error = if (Film.usable) "تعذر قراءة ملف الفيديو. جرّب ملفًا محفوظًا في ذاكرة الجهاز." else "قراءة الفيديو غير متاحة على هذا الجهاز."; return@launch }
            looked = f.first; tracks = got
            useOnly()
        }
    }

    /** The streams that serve what was chosen. */
    val offered: List<Film.Track> get() = tracks.filter { if (by == SyncBy.SOUND) it.kind == Film.Kind.SOUND else it.kind != Film.Kind.SOUND }

    private fun useOnly() {
        val o = offered
        when {
            o.isEmpty() -> error = if (by == SyncBy.SOUND) "لا يحتوي هذا الفيديو على مسار صوت." else "لا توجد ترجمة مضمّنة في هذا الفيديو. اختر ملف ترجمة أو صوت الفيديو مرجعًا."
            // sound: the film's own; a commentary is never the first choice
            by == SyncBy.SOUND -> useTrack((o.filter { !it.comment }.let { m -> m.firstOrNull { it.default } ?: m.firstOrNull() } ?: o.first()).index)
            o.size == 1 -> useTrack(o.first().index)
        }
    }

    fun useTrack(index: Int) {
        val f = film ?: return
        val t = tracks.firstOrNull { it.index == index } ?: return
        stop(); result = null; error = null
        track = index
        if (t.kind == Film.Kind.SOUND) listen(f, t) else readLines(f, t)
    }

    fun useFile(uri: Uri) {
        stop(); clear()
        stage = Stage.OPEN
        job = scope.launch {
            val loaded = withContext(Dispatchers.IO) {
                runCatching {
                    val name = Saf.displayName(ctx, uri)
                    val bytes = Saf.readBytes(ctx, uri)
                    name to SubFormats.load(SeEncoding.read(bytes, SeEncoding.detect(bytes)), name).entries
                }
            }
            stage = null
            loaded.onFailure { error = "تعذر فتح الملف المرجعي: ${it.message}" }
            loaded.onSuccess { (name, lines) -> useLines(name, lines) }
        }
    }

    /** Matches the open subtitle with these lines. */
    fun useLines(name: String, lines: List<SubEntry>) {
        referenceName = name; reference = lines
        if (lines.size < 5) error = "المرجع قصير جدًا للمطابقة (${Words.lines(lines.size)})." else match { told, mine -> AutoSync.sync(lines, mine, told) }
    }

    /** The same reference once more, after the subtitle was edited. */
    fun again() {
        val f = film; val t = track
        when {
            by == SyncBy.SOUND && f != null && t != null -> useTrack(t)
            reference.isNotEmpty() -> useLines(referenceName ?: "", reference)
        }
    }

    private fun open(uri: Uri): Film? = runCatching { ctx.contentResolver.openFileDescriptor(uri, "r")?.use { Film.open(it.fd) } }.getOrNull()

    private fun readLines(f: Pair<Uri, String>, t: Film.Track) {
        stage = Stage.READ; part = 0f
        job = scope.launch {
            val lines = withContext(Dispatchers.IO) {
                open(f.first)?.use { film ->
                    val out = ArrayList<SubEntry>()
                    while (isActive && film.lines(t.index, 400, out)) part = film.done
                    if (isActive) out else null
                }
            }
            stage = null
            if (lines == null) { error = "تعذر قراءة الترجمة المضمّنة."; return@launch }
            useLines(trackName(t), lines)
        }
    }

    private fun listen(f: Pair<Uri, String>, t: Film.Track) {
        referenceName = trackName(t); reference = emptyList()
        heard?.let { (u, i, said) -> if (u == f.first && i == t.index) { match { told, mine -> AutoSync.syncSound(said, mine, told) }; return } }
        stage = Stage.LISTEN; part = 0f
        job = scope.launch {
            var why = "تعذر قراءة صوت الفيديو."
            val said = withContext(Dispatchers.IO) {
                val net = runCatching { ctx.assets.open("nets/speech.bin").use { it.readBytes() } }.getOrNull()
                val ear = net?.let { RustSync.Ear.open(it) }
                if (ear == null) { why = "تحليل الصوت غير متاح على هذا الجهاز."; return@withContext null }
                val got = open(f.first)?.use { film ->
                    val long = film.lengthMs * 16L
                    if (!film.sound(t.index)) { why = "صيغة الصوت في هذا الفيديو (${Words.ltr(t.codec)}) غير مدعومة."; return@use null }
                    val b = FloatArray(16_000 * 4)
                    var n = 0L
                    while (isActive) {
                        val k = film.read(b)
                        if (k <= 0) break
                        ear.hear(b, k)
                        n += k
                        part = if (long > 0) (n.toFloat() / long).coerceIn(0f, 1f) else film.done
                    }
                    n
                }
                // the ear is let go in any case
                val said = ear.heard()
                if (isActive && got != null && got > 16_000L * 10) said else null
            }
            stage = null
            if (said == null) { error = why; return@launch }
            heard = Triple(f.first, t.index, said)
            match { told, mine -> AutoSync.syncSound(said, mine, told) }
        }
    }

    private fun match(work: (RustSync.Told, List<SubEntry>) -> AutoSync.Result?) {
        val mine = ed.cues.map { it.e }
        result = null; error = null
        if (!RustSync.usable) { error = "محرك المزامنة غير متاح على هذا الجهاز."; return }
        val t = RustSync.Told()
        told = t
        stage = Stage.MATCH; part = 0f
        job = scope.launch {
            val watch = launch { while (true) { part = t.part; delay(60) } }
            val r = withContext(Dispatchers.Default) { work(t, mine) }
            watch.cancel()
            if (t.stopped) return@launch
            stage = null; told = null
            if (r == null) { error = "الأسطر قليلة جدًا للمطابقة (${Words.lines(mine.size)})."; return@launch }
            show(r, mine)
        }
    }

    internal fun show(r: AutoSync.Result, mine: List<SubEntry>) {
        base = mine; order = AutoSync.order(mine); result = r
    }

    /** For the pictures of the page: a film with these streams, and what is being done with it. */
    internal fun previewForTest(what: SyncBy, name: String, streams: List<Film.Track>, use: Int?, at: Stage?, done: Float = 0f, said: ByteArray? = null) {
        val uri = Uri.parse("content://sample/film")
        by = what; chosen = uri to name; looked = uri; tracks = streams; track = use
        referenceName = streams.firstOrNull { it.index == use }?.let { trackName(it) }
        stage = at; part = done
        if (said != null && use != null) { heard = Triple(uri, use, said); useTrack(use) }
    }

    /** The subtitle takes its new times: one step to undo. */
    fun apply() {
        if (result == null || now != Now.READY) return
        val list = preview
        val changed = list.indices.count { list[it] != base[it] }
        ed.retimeAll(list)
        val before = SyncTools.beforeZero(list)
        say("طُبّقت المزامنة على ${Words.ofLines(changed)}" + if (before > 0) " — ${Words.lines(before)} قبل بداية الفيديو" else "")
    }

    fun undo() { if (now == Now.APPLIED && ed.canUndo) ed.undo() }

    /** How a stream of the film is called: its title when it has one, its language, what kind it is. */
    fun trackName(t: Film.Track): String = listOfNotNull(
        t.title.takeIf { it.isNotBlank() }?.let { Words.apart(it) },
        Words.language(t.language).takeIf { t.language.isNotBlank() || t.title.isBlank() }
    ).joinToString(" • ")

    fun trackNote(t: Film.Track): String = listOfNotNull(
        when (t.kind) {
            Film.Kind.SOUND -> when (t.channels) { 0 -> null; 1 -> "أحادي"; 2 -> "ستيريو"; else -> Words.ltr("${t.channels - 1}.1") }
            Film.Kind.WRITTEN -> "نصية"
            Film.Kind.PICTURES -> "صور (بالتوقيت فقط)"
        },
        Words.ltr(t.codec.uppercase(java.util.Locale.ROOT).removePrefix("HDMV_").removeSuffix("_SUBTITLE")),
        "أسطر محددة فقط".takeIf { t.forced }, "لضعاف السمع".takeIf { t.hearing }, "تعليق".takeIf { t.comment }
    ).joinToString(" • ")
}
