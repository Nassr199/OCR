package com.abdulrahman.hardsubocr.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.abdulrahman.hardsubocr.core.AssHead
import com.abdulrahman.hardsubocr.core.AssStyle
import com.abdulrahman.hardsubocr.core.AssTime
import com.abdulrahman.hardsubocr.core.AssTag
import com.abdulrahman.hardsubocr.core.CueInfo
import com.abdulrahman.hardsubocr.core.Regions
import com.abdulrahman.hardsubocr.core.Rtl
import com.abdulrahman.hardsubocr.core.SeEncoding
import com.abdulrahman.hardsubocr.core.SubDoc
import com.abdulrahman.hardsubocr.core.SubEdit
import com.abdulrahman.hardsubocr.core.SubEntry
import com.abdulrahman.hardsubocr.core.SubFormat
import com.abdulrahman.hardsubocr.core.SubFormats
import com.abdulrahman.hardsubocr.core.TagLine
import com.abdulrahman.hardsubocr.core.TextEnc
import com.abdulrahman.hardsubocr.core.Timestamps
import com.abdulrahman.hardsubocr.core.marginAt
import com.abdulrahman.hardsubocr.core.usual
import com.abdulrahman.hardsubocr.data.FolderRef
import com.abdulrahman.hardsubocr.data.Saf
import com.abdulrahman.hardsubocr.data.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 3.0.62: a line's times to the thousandth, where the format it is in has them as hundredths ([startAs], [endAs]). */
class Exact(val start: Long, val end: Long, val startAs: Long, val endAs: Long)

/** One cue of the editor; [id] stays with it through edits, so the list animates what moved. */
data class Cue(val id: Long, val e: SubEntry, val exact: Exact? = null) {
    /** The line with its times to the thousandth: each of the two that is still as it was written then. */
    val precise: SubEntry get() = exact?.let { x -> e.copy(startMs = if (e.startMs == x.startAs) x.start else e.startMs, endMs = if (e.endMs == x.endAs) x.end else e.endMs) } ?: e
}

/** One subtitle picture of the linked folder: its times (from its name) and where it is; [top]: of a region at the top of the video. */
data class EditorPic(val startMs: Long, val endMs: Long, val uri: Uri, val name: String,
    /** Where its line is written to show: a further region's at the top, a text of the picture itself in the middle. */
    val place: com.abdulrahman.hardsubocr.core.Regions.Place = com.abdulrahman.hardsubocr.core.Regions.Place.BOTTOM)

/** Right-to-left text direction tools applied on one line, selected lines, or the whole file ([Rtl]). */
enum class RtlTool(val title: String, val note: String, val what: String) {
    REVERSE(
        "عكس بداية السطر ونهايته", "ينقل علامات الترقيم والشرطات إلى الطرف الآخر من السطر",
        "ينقل علامات الترقيم والشرطة من أول السطر إلى آخره وبالعكس، فتظهر في موضعها الصحيح في المشغّلات التي تبدأ السطر من اليسار، وتطبيقه مرة أخرى يعيده كما كان."
    ),
    EMBED(
        "تضمين علامات اتجاه يونيكود", "تجعل المشغّل يبدأ السطر من اليمين",
        "يضع حول كل سطر عربي علامتي توجيه غير مرئيتين تجعلان المشغّل يبدأه من اليمين دون تغيير ترتيب الحروف."
    ),
    REMOVE(
        "إزالة علامات الاتجاه", "يحذف علامات الاتجاه غير المرئية من النص",
        "يزيل علامات الاتجاه غير المرئية من الأسطر، ولا يغيّر النص نفسه."
    )
}

/** 3.0.36: how the open file's encoding was found. */
enum class EncHow(val title: String) {
    BOM("من علامة BOM في بداية الملف"),
    DETECTED("اكتُشف تلقائيًا"),
    MANUAL("اختيار يدوي"),
    WRITTEN("كتبه التطبيق عند الاستخراج")
}

/**
 * 3.0.26: the subtitle editor. It holds one subtitle at a time — from a job's result or opened from a
 * file — with the folder of its pictures (the «…_RGBImages» the extraction wrote), so every cue is
 * checked against the picture it was read from, not against the video. Every change is undoable
 * (a run of typing in one cue is one step). As in Subtitle Edit, the text is the file's own text: a
 * result opens as its file was written (the SRT page's right-to-left fix in it), the right-to-left
 * tools change the line chosen or all of them ([rtlTool]), and saving writes the text as it stands
 * (BOM and line endings from the SRT settings).
 *
 * 3.0.36: a subtitle is SubRip, Advanced Sub Station Alpha or WebVTT ([format]), read and written as
 * Subtitle Edit does ([SubFormats]), its header kept; the editor opens on a video alone too (a new
 * subtitle, Subtitle Edit's «Untitled»), and a subtitle opened later keeps the video.
 */
@Stable
class SubtitleEditor(private val ctx: Context, private val scope: CoroutineScope, private val settings: Settings) {
    var open by mutableStateOf(false); private set
    var name by mutableStateOf(""); private set
    /** 3.0.36: the subtitle's format, and what the format keeps beyond its lines (a WebVTT file's STYLE; an ASS script's fonts and pictures). */
    var format by mutableStateOf(SubFormat.SUBRIP); private set
    private var header: String? = null
    private var footer by mutableStateOf<String?>(null)
    /** 3.0.59: what an ASS script has before its lines: its information and its styles. Null in the other formats, which have none. */
    var head by mutableStateOf<AssHead?>(null); private set
    /** The film's own size, points across and down, as it is shown; null: no film, or it is not known yet. */
    var film by mutableStateOf<Pair<Int, Int>?>(null); private set
    /** The head this app has made for the lines, as long as nothing of it was changed: it takes the film's measure once that is known. */
    private var made: AssHead? = null
    fun filmIs(size: Pair<Int, Int>) {
        if (film == size) return
        film = size
        if (made != null && head === made && cues.none { '{' in it.e.text }) toScript()
    }
    private fun toScript() {
        made = AssHead.fresh(name, film?.first ?: 0, film?.second ?: 0, asShown()); head = made
        // a line a tag of its own puts on another row ({\an8}: the upper lines of an extraction) stands the usual distance from that edge
        for (k in cues.indices) {
            val e = cues[k].e; if ("\\a" !in e.text) continue
            val s = styleOf(e); val own = e.info?.marginV?.trim()?.toIntOrNull() ?: 0
            val to = s.marginAt(com.abdulrahman.hardsubocr.core.AssLine.align(TagLine.parse(e.text), s), own, playRes.second)
            if (to != own) cues[k] = cues[k].copy(e = e.copy(info = (e.info ?: CueInfo()).copy(marginV = "$to")))
        }
    }
    /** What was just opened, or begun, is worked on as the start page has it: a SubRip subtitle as a script, where styles and tags are wanted. */
    private fun workAs() {
        if (settings.editorAss && format == SubFormat.SUBRIP) {
            val d = SubFormats.convert(doc(), SubFormat.ASSA)
            for (k in cues.indices) d.entries.getOrNull(k)?.let { if (cues[k].e != it) cues[k] = cues[k].copy(e = it) }
            formatIs(SubFormat.ASSA, d.header, d.footer)
            toScript()
        }
        fitAll()
    }

    // ------------------------------------------------------------------ the times of a script (3.0.62)
    //
    // The format has hundredths of a second. A line in it has here the very times its file will have, so that what is seen, what is drawn on
    // the film and what is saved are one; the thousandths it came with are kept beside them ([Cue.exact]), for the format that has them.

    /** When the film's frames are shown, where they come evenly: a line stays on its own as its times become hundredths ([AssTime.fit]). */
    private var frames: AssTime.Frames? = null
    /**
     * Those the lines' own times tell ([AssTime.Frames.of]). 3.0.64: they go before the film's: what is known of a film's is its rate, and one
     * of 23.98 taken for 23.976 is a whole frame out after four minutes.
     */
    private var told: AssTime.Frames? = null
    private fun Cue.fit(): Cue {
        if (format != SubFormat.ASSA) return this
        val by = told ?: frames
        val a = AssTime.fit(e.startMs, by)
        // (however short, it is there)
        val b = AssTime.fit(e.endMs, by).let { if (it <= a && e.endMs > e.startMs) a + 10 else it }
        if (a == e.startMs && b == e.endMs) return this
        val was = precise
        return copy(e = e.copy(startMs = a, endMs = b), exact = Exact(was.startMs, was.endMs, a, b))
    }
    private fun fitAll() {
        if (format != SubFormat.ASSA) return
        told = AssTime.Frames.of(cues.map { it.precise.startMs }, cues.map { it.precise.endMs })
        for (k in cues.indices) cues[k].let { c -> val f = c.fit(); if (f !== c) cues[k] = f }
    }
    /** The film's frames are known by now. A script that is in its file already stays as it is there. */
    fun framesAre(f: AssTime.Frames) {
        frames = f
        if (format != SubFormat.ASSA || uri != null && uriFormat == SubFormat.ASSA) return
        for (k in cues.indices) cues[k].let { c -> if (c.exact != null) { val now = Cue(c.id, c.precise).fit(); if (now.e != c.e) cues[k] = now } }
    }
    /** A time taken from a frame of the film, for a line: in a script the hundredth it is in, never one after the frame. */
    fun onFrame(ms: Long): Long = if (format == SubFormat.ASSA) ms.coerceAtLeast(0) / 10 * 10 else ms
    /** A time as the file has it. */
    fun time(ms: Long): String = if (format == SubFormat.ASSA) AssTime.text(ms) else Timestamps.srt(ms)

    private fun formatIs(f: SubFormat, h: String?, foot: String?) {
        format = f; footer = foot
        header = if (f == SubFormat.ASSA) null else h
        head = if (f != SubFormat.ASSA) null else if (h != null && h.contains("[V4+ Styles]")) AssHead.parse(h) else AssHead.usual(name)
    }
    /**
     * 3.0.36: Subtitle Edit's encodings of the open file: [readEnc] what its text was read in (null: not
     * read from a file), [readHow] how that was found, [saveEnc] what it is saved in (SE's «Encoding» on
     * the toolbar), and the file's bytes, to read it again in another encoding.
     */
    var readEnc by mutableStateOf<TextEnc?>(null); private set
    var readHow by mutableStateOf(EncHow.DETECTED); private set
    var saveEnc by mutableStateOf(TextEnc.Utf8WithBom); private set
    private var source: ByteArray? = null
    private var sourceName: String = ""
    val canReread: Boolean get() = source != null
    /** The encoding a new file or one written by the app is saved in: UTF-8, its BOM from the settings. */
    private fun defaultUtf8() = if (settings.bom) TextEnc.Utf8WithBom else TextEnc.Utf8WithoutBom

    /**
     * SubtitleOpen's choice of the toolbar's encoding: UTF-8 with or without BOM as the file has it, or
     * the code page it was read in; «Auto convert to UTF-8 on open»: UTF-8, its BOM from the settings.
     */
    private fun saveEncFor(read: TextEnc, bytes: ByteArray): TextEnc = when {
        settings.autoConvertToUtf8 -> defaultUtf8()
        read.isUtf8 -> if (SeEncoding.hasUtf8Bom(bytes)) TextEnc.Utf8WithBom else TextEnc.Utf8WithoutBom
        else -> read
    }

    /** The file's name as shown: the name and the format's extension. */
    val fileName: String get() = name + format.ext
    /** The file it saves to; null: «save as» first. */
    var uri by mutableStateOf<Uri?>(null); private set
    /** 3.0.59: the format the file at [uri] is in: a subtitle that has another one by now is not written into it. */
    private var uriFormat = SubFormat.SUBRIP
    private fun fileIs(u: Uri?) { uri = u; uriFormat = format }
    /** The job result it came from (its card is kept in step on saving). */
    var jobIndex by mutableStateOf<Int?>(null); private set
    var folderForSave: FolderRef? = null; private set
    val cues = mutableStateListOf<Cue>()
    var imagesFolder by mutableStateOf<FolderRef?>(null); private set
    var pics by mutableStateOf<List<EditorPic>>(emptyList()); private set
    var picsLoading by mutableStateOf(false); private set
    var dirty by mutableStateOf(false); private set
    /** 3.0.38: «Right-to-left mode», off by default ([Settings.editorRtl]): off, lines as players lay them out. */
    var rtlMode by mutableStateOf(settings.editorRtl)
    /** What was found on opening (shown under the title until put away). */
    var openNote by mutableStateOf<String?>(null)
    var selected by mutableStateOf<Int?>(null)
    var canUndo by mutableStateOf(false); private set
    var canRedo by mutableStateOf(false); private set

    private var nextId = 1L
    /** 3.0.54: counts the subtitles opened: what was found for one of them is not of the next ([AutoSyncModel]). */
    var document by androidx.compose.runtime.mutableIntStateOf(0); private set
    /** The subtitle as it was: 3.0.59, its format and its styles too. */
    private class Snap(val cues: List<Cue>, val selected: Int?, val format: SubFormat, val header: String?, val footer: String?, val head: AssHead?)
    private fun snap() = Snap(cues.toList(), selected, format, header, footer, head)
    private val undo = ArrayDeque<Snap>()
    private val redo = ArrayDeque<Snap>()
    /** What is being changed: the cue typed into, a slider under a finger. As long as it is the same, all of it is one undo step. */
    private var typing: Any? = null

    private fun cuesOf(list: List<SubEntry>) = list.map { Cue(nextId++, it) }

    private fun reset(entries: List<SubEntry>, keepVideo: Boolean = false) {
        picsJob?.cancel(); picsJob = null; picsLoading = false
        marked.clear(); marking = false; findHit = null
        if (!keepVideo) { video = null; videoName = null; playheadMs = null; fullscreen = false; film = null; frames = null }
        formatIs(SubFormat.SUBRIP, null, null)
        filmTrack = null
        source = null; sourceName = ""; readEnc = null; readHow = EncHow.DETECTED; saveEnc = defaultUtf8()
        syncPoints.clear()
        cues.clear(); cues.addAll(cuesOf(entries))
        undo.clear(); redo.clear(); typing = null
        canUndo = false; canRedo = false
        dirty = false; selected = null; openNote = null
        pics = emptyList(); spans = emptyList(); imagesFolder = null
        open = true
        document++
    }

    // ------------------------------------------------------------------ opening

    /** A job's result: its cues as its file has them, its file, its pictures (unless they were deleted). */
    fun openResult(index: Int, o: com.abdulrahman.hardsubocr.job.JobOutput) {
        val mode = settings.rtlMode
        val texts = Rtl.forSubtitle(o.entries.map { it.text }, mode)
        reset(o.entries.mapIndexed { k, e -> e.copy(text = texts[k]) })
        name = o.name; fileIs(o.uri); jobIndex = index; folderForSave = o.folderForSave
        readEnc = defaultUtf8(); readHow = EncHow.WRITTEN
        openNote = noteOf(texts)
        workAs()
        // (the first is that of its lines; the texts of the picture beside it come with it)
        if (!o.imagesDeleted) o.images.firstOrNull()?.let { linkImages(it) }
    }

    /**
     * A subtitle file (SubRip, Advanced Sub Station Alpha or WebVTT), its text as it is in the file. A
     * video already in the editor stays (3.0.36: a video can be opened first).
     */
    fun openFile(target: Uri, onError: (String) -> Unit) {
        scope.launch {
            // 3.0.62: a film, with its subtitles inside it: never read as text, however large it is
            val films = onFilm
            if (films != null && withContext(Dispatchers.IO) { runCatching { FilmSubs.isFilm(Saf.readHead(ctx, target, 16)) }.getOrDefault(false) }) { films(target); return@launch }
            val read = withContext(Dispatchers.IO) {
                runCatching {
                    runCatching { Saf.persist(ctx, target, write = true) }
                    val display = Saf.displayName(ctx, target)
                    val bytes = Saf.readBytes(ctx, target)
                    // LanguageAutoDetect.GetEncodingFromFile, then the text in it (FileUtil.ReadAllTextShared)
                    val enc = SeEncoding.detect(bytes)
                    Opened(SubFormats.load(SeEncoding.read(bytes, enc), display), display, bytes, enc)
                }
            }
            read.onFailure { onError(if (it is SubFormats.Unsupported) it.message ?: "" else "تعذر فتح الملف: ${it.message}") }
            val got = read.getOrNull() ?: return@launch
            if (got.doc.entries.isEmpty() && got.doc.format != SubFormat.ASSA) { onError("لا توجد ترجمات يمكن قراءتها في هذا الملف"); return@launch }
            show(got, target)
        }
    }

    private fun show(got: Opened, target: Uri) {
        val doc = got.doc; val display = got.display
        reset(doc.entries, keepVideo = open && video != null)
        name = display.substringBeforeLast('.').ifEmpty { display }
        formatIs(doc.format, doc.header, doc.footer)
        source = got.bytes; sourceName = display
        readEnc = got.enc; readHow = if (got.enc.isUtf8 && SeEncoding.hasUtf8Bom(got.bytes) || got.enc.codePage in BOM_PAGES && hasBom(got.bytes)) EncHow.BOM else EncHow.DETECTED
        saveEnc = saveEncFor(got.enc, got.bytes)
        fileIs(target); jobIndex = null; folderForSave = null
        // what the file holds, as it is: the marks of «Fix RTL via Unicode tags» cannot be seen in its text
        openNote = noteOf(doc.entries.map { it.text })
        workAs()
    }

    /** 3.0.62: the subtitle [track] of the film [target], as a file with it would be opened; it has no file yet. The film comes with it. */
    fun openFromFilm(doc: SubDoc, target: Uri, display: String, track: Int) {
        reset(doc.entries, keepVideo = open && video == target)
        name = display.substringBeforeLast('.').ifEmpty { display }
        formatIs(doc.format, doc.header, doc.footer)
        readEnc = defaultUtf8(); readHow = EncHow.WRITTEN
        fileIs(null); jobIndex = null; folderForSave = null
        openNote = noteOf(doc.entries.map { it.text })
        workAs()
        if (video != target) linkVideo(target, display)
        filmTrack = track
    }
    /** Of the subtitles inside the film, the one that is open. */
    var filmTrack by mutableStateOf<Int?>(null); private set
    /** A film was chosen where a subtitle's file was asked for: who opens the one inside it ([FilmSubs]). */
    var onFilm: ((Uri) -> Unit)? = null

    /** The names of the fonts the script is written in: its styles', and those of single words. */
    fun fontsUsed(): Set<String> {
        val out = styles.mapTo(HashSet()) { it.font }
        for (c in cues) if (c.e.text.contains("\\fn")) FONT_TAG.findAll(c.e.text).forEach { out.add(it.groupValues[1].trim()) }
        return out.also { it.remove("") }
    }
    private val FONT_TAG = Regex("\\\\fn([^\\\\}]*)")

    private class Opened(val doc: SubDoc, val display: String, val bytes: ByteArray, val enc: TextEnc)

    private val BOM_PAGES = setOf(1200, 1201, 12000, 12001, 65000)
    private fun hasBom(b: ByteArray): Boolean {
        fun u(i: Int) = if (i < b.size) b[i].toInt() and 0xFF else -1
        return u(0) == 0xFF && u(1) == 0xFE || u(0) == 0xFE && u(1) == 0xFF || u(0) == 0 && u(1) == 0 && u(2) == 0xFE && u(3) == 0xFF || u(0) == 0x2B && u(1) == 0x2F && u(2) == 0x76
    }

    /** ManualChosenEncoding's preview of the open file in [enc]. */
    fun previewIn(enc: TextEnc): String = source?.let { SeEncoding.preview(it, enc, 20_000) } ?: ""

    /**
     * 3.0.36: Subtitle Edit's «Import subtitle with manually chosen encoding…» for the open file: its
     * bytes read again in [enc] (the edits since it was opened are lost, as on opening it again; the
     * video and the pictures stay).
     */
    fun rereadIn(enc: TextEnc, onError: (String) -> Unit): Boolean {
        val bytes = source ?: return false
        val doc = runCatching { SubFormats.load(SeEncoding.read(bytes, enc), sourceName) }.getOrElse {
            onError(if (it is SubFormats.Unsupported) it.message ?: "" else "تعذرت قراءة الملف بهذا الترميز: ${it.message}"); return false
        }
        if (doc.entries.isEmpty() && doc.format != SubFormat.ASSA) { onError("لا توجد ترجمات يمكن قراءتها بهذا الترميز"); return false }
        marked.clear(); marking = false; findHit = null
        syncPoints.clear()
        cues.clear(); cues.addAll(cuesOf(doc.entries))
        undo.clear(); redo.clear(); typing = null
        canUndo = false; canRedo = false
        selected = null
        formatIs(doc.format, doc.header, doc.footer)
        readEnc = enc; readHow = EncHow.MANUAL
        saveEnc = saveEncFor(enc, bytes)
        openNote = noteOf(doc.entries.map { it.text })
        workAs()
        dirty = false
        return true
    }

    /** Subtitle Edit's «Encoding» on the toolbar: what the file is saved in. */
    fun saveIn(enc: TextEnc) {
        if (enc == saveEnc) return
        saveEnc = enc
        dirty = true
    }

    /** Letters of the subtitle the encoding it is saved in cannot hold (written «?»). */
    fun unmappable(enc: TextEnc = saveEnc): Int = SeEncoding.unmappable(SubFormats.text(doc(), name, false), enc)

    /** 3.0.36: a video alone, for a new subtitle (Subtitle Edit's «Untitled» with a video): lines are added at the video's place. */
    fun openVideoOnly(target: Uri, display: String? = null) {
        reset(emptyList())
        name = "بلا عنوان"; fileIs(null); jobIndex = null; folderForSave = null
        workAs()
        linkVideo(target, display)
    }

    private fun noteOf(texts: List<String>): String? =
        if (texts.any { t -> t.any { it == Rtl.RLE || it == Rtl.PDF } }) "تتضمّن بعض الأسطر علامات اتجاه يونيكود خفية، وتُحفظ كما هي مع الملف." else null

    private var picsJob: kotlinx.coroutines.Job? = null

    /** The folder of the subtitle's pictures: each named by its times (VideoSubFinder's names). 3.0.60: with those of the picture's own texts, of the same extraction. */
    fun linkImages(folder: FolderRef) {
        picsJob?.cancel()
        imagesFolder = folder
        picsLoading = true
        picsJob = scope.launch {
            val list = withContext(Dispatchers.IO) {
                val of = runCatching { com.abdulrahman.hardsubocr.data.Extractions.inside(ctx, folder) }.getOrNull()
                fun texts(from: FolderRef) = runCatching { Saf.listImages(ctx, from) }.getOrDefault(emptyList()).mapNotNull { d -> Timestamps.parseVsfName(d.name)?.let { t -> EditorPic(t.first, t.second, d.uri, d.name, if (of?.lines != null) Regions.Place.MIDDLE else Regions.Place.BOTTOM) } }
                runCatching {
                    val images = if (of != null && of.lines == null) emptyList() else Saf.listImages(ctx, of?.lines ?: folder)
                    // 3.0.51: pictures of several regions of the video: which are the top one's
                    val places = images.mapNotNull { Timestamps.parseVsfPlace(it.name) }.distinct()
                    val tops = if (places.size in 2..Regions.MAX) places.filterIndexed { n, _ -> Regions.atTop(places, n) } else emptyList()
                    images.mapNotNull { d ->
                        val t = Timestamps.parseVsfName(d.name) ?: return@mapNotNull null
                        EditorPic(t.first, t.second, d.uri, d.name, if (tops.isNotEmpty() && Timestamps.parseVsfPlace(d.name) in tops) Regions.Place.TOP else Regions.Place.BOTTOM)
                    }.plus(of?.texts?.let { texts(it) }.orEmpty()).sortedBy { it.startMs }
                }.getOrDefault(emptyList())
            }
            pics = list
            spans = list.map { it.startMs to it.endMs }
            twoPlaces = list.map { it.place }.distinct().size > 1
            picsLoading = false
        }
    }

    /** Detaches the linked subtitle images folder and clears cached picture spans. */
    fun unlinkImages() {
        picsJob?.cancel()
        picsJob = null
        imagesFolder = null
        pics = emptyList()
        spans = emptyList()
        picsLoading = false
    }

    private var spans: List<Pair<Long, Long>> = emptyList()
    private var twoPlaces = false

    /** The picture of a cue: the one that shares the most time with it. */
    fun picFor(e: SubEntry): EditorPic? {
        // 3.0.51: with a region at the top, two pictures may share a line's time: its own has its times, and its place
        if (twoPlaces) {
            val place = Regions.placeOf(e.text)
            pics.filter { it.startMs < e.endMs && it.endMs > e.startMs }.maxByOrNull { p ->
                val both = minOf(p.endMs, e.endMs) - maxOf(p.startMs, e.startMs)
                both.toFloat() / (maxOf(p.endMs, e.endMs) - minOf(p.startMs, e.startMs)) + if (p.place == place) 0.25f else 0f
            }?.let { return it }
        }
        val i = SubEdit.bestOverlap(e.startMs, e.endMs, spans)
        return pics.getOrNull(i)
    }

    /** The file is shut. Its page goes as it is, lines and film, and what it held goes after it ([gone]): it is never seen emptied. */
    fun close() {
        picsJob?.cancel(); picsJob = null; picsLoading = false
        open = false; dirty = false; fullscreen = false
    }
    /** The page of the file that was shut is not there any more. */
    fun gone() {
        if (open) return
        marked.clear(); marking = false; findHit = null
        video = null; videoName = null; playheadMs = null; film = null
        formatIs(SubFormat.SUBRIP, null, null)
        cues.clear(); pics = emptyList(); spans = emptyList(); imagesFolder = null
        undo.clear(); redo.clear(); canUndo = false; canRedo = false; selected = null
    }

    // ------------------------------------------------------------------ editing

    private fun entries() = cues.map { it.e }

    private fun push() {
        undo.addLast(snap())
        if (undo.size > 200) undo.removeFirst()
        redo.clear()
        canUndo = true; canRedo = false
    }

    /** A new list of cues for the old: cues whose entry is unchanged keep their ids. */
    private fun replace(next: List<SubEntry>, select: Int?) {
        push(); typing = null
        val old = cues.toList()
        val used = HashSet<Long>()
        val out = ArrayList<Cue>(next.size)
        // the same entry at the same place keeps its id; then the same entry anywhere
        for ((k, e) in next.withIndex()) {
            val same = old.getOrNull(k)?.takeIf { it.e == e && it.id !in used }
                ?: old.firstOrNull { it.e == e && it.id !in used }
            val c = same ?: Cue(nextId++, e).fit()
            used.add(c.id); out.add(c)
        }
        cues.clear(); cues.addAll(out)
        selected = select?.coerceIn(0, (cues.size - 1).coerceAtLeast(0))?.takeIf { cues.isNotEmpty() }
        dirty = true
    }

    fun setText(i: Int, text: String) {
        val c = cues.getOrNull(i) ?: return
        if (c.e.text == text) return
        if (typing != c.id) { push(); typing = c.id }
        cues[i] = c.copy(e = c.e.copy(text = text))
        dirty = true
    }

    /** Updates cue timestamps in place without changing cue IDs (keeps UI focus, step choice, marks, and sync points steady). */
    private fun retimeInPlace(next: List<SubEntry>, select: Int?) {
        if (next.size != cues.size) {
            replace(next, select)
            return
        }
        val nextSel = select?.coerceIn(0, (cues.size - 1).coerceAtLeast(0))?.takeIf { cues.isNotEmpty() }
        val to = cues.mapIndexed { k, c -> if (c.e == next[k]) c else c.copy(e = next[k]).fit() }
        if (cues.indices.none { cues[it].e != to[it].e }) {
            selected = nextSel
            return
        }
        push(); typing = null
        for (k in cues.indices) if (cues[k].e != to[k].e) cues[k] = to[k]
        selected = nextSel
        dirty = true
    }

    fun setTimes(i: Int, startMs: Long, endMs: Long) = retimeInPlace(SubEdit.retime(entries(), i, startMs, endMs), i)
    fun setStartKeepDuration(i: Int, startMs: Long) = retimeInPlace(SubEdit.setStartKeepDuration(entries(), i, startMs), i)
    fun setDuration(i: Int, durationMs: Long) = retimeInPlace(SubEdit.setDuration(entries(), i, durationMs), i)
    fun nudge(i: Int, startBy: Long, endBy: Long) {
        val e = cues.getOrNull(i)?.e ?: return
        setTimes(i, e.startMs + startBy, e.endMs + endBy)
    }

    /** The cue's times set to its picture's. */
    fun timesFromPicture(i: Int) {
        val e = cues.getOrNull(i)?.e ?: return
        val p = picFor(e) ?: return
        setTimes(i, p.startMs, p.endMs)
    }

    private fun toolOn(tool: RtlTool, t: String) = when (tool) {
        RtlTool.REVERSE -> Rtl.reverseStartEnd(t)
        RtlTool.EMBED -> Rtl.embed(t)
        RtlTool.REMOVE -> Rtl.removeControl(t)
    }

    /** A right-to-left tool on the cue [i], or on every cue when [i] is null (Subtitle Edit's, by hand: no guard). */
    fun rtlTool(i: Int?, tool: RtlTool) {
        setTexts(cues.mapIndexed { k, c -> if (i == null || k == i) toolOn(tool, c.e.text) else c.e.text })
    }

    // ------------------------------------------------------------------ several lines (3.0.28)

    /**
     * The cues picked by hand (Subtitle Edit's selected lines), by id: the right-to-left tools run on
     * them as Subtitle Edit's «… (selected lines)» commands do — every one of them, no condition.
     */
    val marked = mutableStateListOf<Long>()
    var marking by mutableStateOf(false); private set

    fun isMarked(i: Int) = cues.getOrNull(i)?.id?.let { it in marked } == true

    fun startMarking(i: Int) {
        marked.clear(); cues.getOrNull(i)?.let { marked.add(it.id) }
        marking = true; selected = null
    }

    fun toggleMark(i: Int) {
        val id = cues.getOrNull(i)?.id ?: return
        if (id in marked) marked.remove(id) else marked.add(id)
    }

    fun markAll() { marked.clear(); marked.addAll(cues.map { it.id }); marking = true; selected = null }
    fun markNone() { marked.clear() }
    /** These lines are the ones picked. */
    fun markOnly(lines: List<Int>) { marked.clear(); marked.addAll(lines.mapNotNull { cues.getOrNull(it)?.id }); marking = true; selected = null }
    fun endMarking() { marked.clear(); marking = false }

    fun rtlToolMarked(tool: RtlTool) {
        val ids = marked.toHashSet()
        setTexts(cues.map { c -> if (c.id in ids) toolOn(tool, c.e.text) else c.e.text })
    }

    fun deleteMarked() {
        val ids = marked.toHashSet()
        if (ids.isEmpty()) return
        replace(cues.filter { it.id !in ids }.map { it.e }, null)
        endMarking()
    }

    // ------------------------------------------------------------------ texts of every cue (3.0.28)

    fun texts(): List<String> = cues.map { it.e.text }

    /** What is searched and replaced: the words, as they are shown. Of a script the tags are no part of them, unless they are shown as written. */
    private val wordsOnly: Boolean get() = head != null && !rawTags
    fun words(): List<String> = if (!wordsOnly) texts() else cues.map { com.abdulrahman.hardsubocr.core.TagLine.plain(it.e.text) }
    /** [words] made others, the tags staying with the letters they are of. */
    fun setWords(words: List<String>, joinLast: Boolean = false) =
        setTexts(if (!wordsOnly) words else words.mapIndexed { k, w -> cues.getOrNull(k)?.e?.text?.let { com.abdulrahman.hardsubocr.core.TagLine.parse(it).reworded(w).toString() } ?: w }, joinLast)

    /**
     * New texts for the same cues — their ids, so the marks, kept — as one undo step, or as part of
     * the last one ([joinLast]: the second pass of «replace all», as in Subtitle Edit).
     */
    fun setTexts(texts: List<String>, joinLast: Boolean = false) {
        if (texts.size != cues.size || cues.indices.none { cues[it].e.text != texts[it] }) return
        if (!joinLast || undo.isEmpty()) push()
        typing = null
        for (k in cues.indices) if (cues[k].e.text != texts[k]) cues[k] = cues[k].copy(e = cues[k].e.copy(text = texts[k]))
        dirty = true
    }

    /** The ticked fixes of a multiple replace, each where its line still reads as it did: one undo step. */
    fun applyFixes(fixes: List<com.abdulrahman.hardsubocr.core.MultiReplace.Fix>): Int {
        val t = words().toMutableList()
        var n = 0
        for (f in fixes) if (f.index in t.indices && t[f.index] == f.before) { t[f.index] = f.after; n++ }
        setWords(t)
        return n
    }

    // ------------------------------------------------------------------ the video (3.0.28)

    /** The video the subtitle is checked against in the player (Subtitle Edit's video). */
    var video by mutableStateOf<Uri?>(null); private set
    var videoName by mutableStateOf<String?>(null); private set

    fun linkVideo(target: Uri, display: String? = null) {
        runCatching { Saf.persist(ctx, target, write = false) }
        video = target; frames = null
        videoName = display ?: runCatching { Saf.displayName(ctx, target) }.getOrNull()
    }

    fun unlinkVideo() { video = null; videoName = null; playheadMs = null; fullscreen = false; frames = null }

    /** 3.0.29: where the video is now (the finger's place while it drags the seek bar); null with no video. */
    var playheadMs by mutableStateOf<Long?>(null)
    /** 3.0.29: the video fills the screen. */
    var fullscreen by mutableStateOf(false)
    /** 3.0.56: made once for the lines as they are, whatever the film does. */
    private val index by androidx.compose.runtime.derivedStateOf { com.abdulrahman.hardsubocr.core.CueIndex(cues.map { it.e }) }

    /** 3.0.29: the line on the video now, as Subtitle Edit marks the current line while it plays. */
    val playing: Int? by androidx.compose.runtime.derivedStateOf { playheadMs?.let { index.one(it) } }

    /** 3.0.51: every line on the video now, in the file's order: two characters talking at once ([playing] is one of them). */
    val showing: List<Int> by androidx.compose.runtime.derivedStateOf { playheadMs?.let { index.at(it) } ?: emptyList() }

    /** The lines on the screen at some time from [fromMs] to [toMs], in the order they begin. */
    fun within(fromMs: Long, toMs: Long): List<Int> = index.within(fromMs, toMs)

    /** 3.0.59: the beginning or the end of a line that is nearest to [ms], and no farther than [within]: the line, whether it is its beginning, and when. */
    fun edgeNear(ms: Long, within: Long): Triple<Int, Boolean, Long>? {
        var best: Triple<Int, Boolean, Long>? = null
        fun off(e: Triple<Int, Boolean, Long>) = kotlin.math.abs(e.third - ms) * 2 - if (e.first == selected) 1 else 0
        for (k in within(ms - within, ms + within)) {
            val e = cues.getOrNull(k)?.e ?: continue
            for (x in listOf(Triple(k, true, e.startMs), Triple(k, false, e.endMs))) if (kotlin.math.abs(x.third - ms) <= within && (best == null || off(x) < off(best!!))) best = x
        }
        return best
    }
    /** How far the film is from it, in words. */
    fun beside(ms: Long): String? = edgeNear(ms, 999)?.let { (k, begins, at) ->
        val what = "${if (begins) "بداية" else "نهاية"} السطر ${k + 1}"
        val by = com.abdulrahman.hardsubocr.ui.Words.ltr("%.3f".format(java.util.Locale.US, kotlin.math.abs(ms - at) / 1000.0))
        if (ms == at) what else "${if (ms > at) "بعد" else "قبل"} $what بـ $by ث"
    }

    /** 3.0.29: the line before or after the video's place (to go there): the next one that starts after it, or the one before. */
    fun neighbourCue(forward: Boolean): Int? {
        val ms = playheadMs ?: return null
        return if (forward) index.after(ms + 30) else index.before(ms - 250)
    }

    /** Subtitle Edit's «set start» / «set end» / «set start and offset the rest» / «set end and go to next» at the video's place. */
    fun setStartAt(i: Int, ms: Long) = retimeInPlace(SubEdit.setStartAt(entries(), i, onFrame(ms)), i)
    fun setEndAt(i: Int, ms: Long) = retimeInPlace(SubEdit.setEndAt(entries(), i, onFrame(ms)), i)

    /** Sets cue [i]'s start to [ms] and shifts cue [i] + all following cues by the exact same delta; returns deltaMs. */
    fun setStartAndOffsetRest(i: Int, ms: Long): Long {
        val e = cues.getOrNull(i)?.e ?: return 0L
        val target = onFrame(ms).coerceAtLeast(0)
        val delta = target - e.startMs
        if (delta == 0L) return 0L
        retimeAll(SubEdit.setStartAndOffsetRest(entries(), i, target))
        return delta
    }

    /** Sets cue [i]'s end to [ms] and advances selection to the next cue (Subtitle Edit's SetEndAndGoToNext). */
    fun setEndAndGoToNext(i: Int, ms: Long) {
        val nextSel = if (i + 1 < cues.size) i + 1 else i
        retimeInPlace(SubEdit.setEndAt(entries(), i, onFrame(ms)), nextSel)
    }

    /** The match the find and replace stands on (its line opens with the match lit). */
    var findHit by mutableStateOf<com.abdulrahman.hardsubocr.core.FindReplace.Found?>(null)

    /** 3.0.36: Subtitle Edit's «insert new subtitle at video position»: the new line is chosen to type into. */
    fun insertAt(ms: Long) {
        val (idx, list) = SubEdit.insertAt(entries(), onFrame(ms))
        replace(list, idx)
    }

    // ------------------------------------------------------------------ synchronization (3.0.36)

    /** New times for every line from one of Subtitle Edit's sync tools: one undo step (the line chosen stays chosen). */
    fun retimeAll(list: List<SubEntry>) {
        if (list.size != cues.size || list == entries()) return
        val to = cues.mapIndexed { k, c -> if (c.e == list[k]) c else c.copy(e = list[k]).fit() }
        if (cues.indices.none { cues[it].e != to[it].e }) return
        push(); typing = null
        for (k in cues.indices) if (cues[k].e != to[k].e) cues[k] = to[k]
        dirty = true
    }

    /** 3.0.36: Subtitle Edit's sync points: a line (by its id, so it follows the line) and where it really starts on the video. */
    data class SyncPoint(val cueId: Long, val videoMs: Long)
    val syncPoints = mutableStateListOf<SyncPoint>()

    /**
     * The line [i] starts at [videoMs] (Subtitle Edit v5.5.0-rc6 PointSyncViewModel.SetSyncPoint):
     * a line has at most one sync point, and two points on lines with the exact same start time
     * cannot define a speed factor, so the newer point replaces any existing point on the same line
     * or sharing its original start time.
     */
    fun setSyncPoint(i: Int, videoMs: Long) {
        val cue = cues.getOrNull(i) ?: return
        val startMs = cue.e.startMs
        val sameStartIds = cues.filter { it.e.startMs == startMs }.map { it.id }.toHashSet()
        syncPoints.removeAll { it.cueId == cue.id || it.cueId in sameStartIds }
        syncPoints.add(SyncPoint(cue.id, videoMs.coerceAtLeast(0)))
    }

    fun removeSyncPoint(cueId: Long) {
        syncPoints.removeAll { it.cueId == cueId }
    }

    /** The points as indexes of the lines now (a point whose line was deleted is dropped). */
    fun syncPointsNow(): List<com.abdulrahman.hardsubocr.core.SyncTools.SyncPoint> {
        val at = HashMap<Long, Int>(cues.size)
        cues.forEachIndexed { k, c -> at[c.id] = k }
        return syncPoints.mapNotNull { p -> at[p.cueId]?.let { com.abdulrahman.hardsubocr.core.SyncTools.SyncPoint(it, p.videoMs) } }.sortedBy { it.index }
    }

    /** The selected lines' indexes, in order (the picked lines, else the line open). */
    fun selection(): List<Int> {
        if (marking && marked.isNotEmpty()) {
            val ids = marked.toHashSet()
            return cues.indices.filter { cues[it].id in ids }
        }
        return listOfNotNull(selected)
    }

    // (of a script, how a line looks goes with its words: [AssCut])
    private fun styled(name: String) = head?.styles?.lastOrNull { it.name == name }
    fun mergeNext(i: Int) {
        val all = entries()
        val a = all.getOrNull(i); val b = all.getOrNull(i + 1)
        if (head == null || a == null || b == null) return replace(SubEdit.mergeNext(all, i), i)
        replace(all.toMutableList().also { it[i] = com.abdulrahman.hardsubocr.core.AssCut.merge(a, b, styleOf(a), styleOf(b), ::styled); it.removeAt(i + 1) }, i)
    }
    /** At [at] in its text as it is written, or where it is best. */
    fun split(i: Int, at: Int? = null) {
        val all = entries()
        val e = all.getOrNull(i)
        if (head == null || e == null) return replace(SubEdit.split(all, i, at), i)
        fun mark(c: Char) = c == Rtl.RLE || c == Rtl.PDF
        val letter = at?.let { a -> com.abdulrahman.hardsubocr.core.TagLine.letters(e.text.filterNot(::mark), a - e.text.take(a).count(::mark)) }
        val (x, y) = com.abdulrahman.hardsubocr.core.AssCut.split(e, letter, styleOf(e), ::styled) ?: return
        replace(all.toMutableList().also { it[i] = x; it.add(i + 1, y) }, i)
    }
    /** Its words on two lines as evenly as they go, or on one. */
    fun broken(e: SubEntry): String = if (head == null) SubEdit.autoBreak(e.text) else com.abdulrahman.hardsubocr.core.AssCut.broken(e.text) { SubEdit.autoBreak(it) }
    private fun unbroken(e: SubEntry): String = if (head == null) SubEdit.unbreak(e.text) else com.abdulrahman.hardsubocr.core.AssCut.broken(e.text) { SubEdit.unbreak(it) }
    fun insertBefore(i: Int) = replace(SubEdit.insertBefore(entries(), i), i)
    fun insertAfter(i: Int) = replace(SubEdit.insertAfter(entries(), i), i + 1)
    fun delete(i: Int) = replace(SubEdit.delete(entries(), i), if (i >= cues.size - 1) i - 1 else i)

    fun autoBreak(i: Int) {
        val c = cues.getOrNull(i) ?: return
        val next = broken(c.e)
        if (next != c.e.text) {
            push(); typing = null
            cues[i] = c.copy(e = c.e.copy(text = next))
            dirty = true
        }
    }

    fun unbreak(i: Int) {
        val c = cues.getOrNull(i) ?: return
        val next = unbroken(c.e)
        if (next != c.e.text) {
            push(); typing = null
            cues[i] = c.copy(e = c.e.copy(text = next))
            dirty = true
        }
    }

    private fun back(s: Snap) {
        // (only the lines that differ, so that those that do not stay as they are on the screen)
        if (s.cues.size == cues.size && s.cues.indices.all { s.cues[it].id == cues[it].id }) { for (k in cues.indices) if (cues[k] != s.cues[k]) cues[k] = s.cues[k] }
        else { cues.clear(); cues.addAll(s.cues) }
        selected = s.selected
        format = s.format; header = s.header; footer = s.footer; head = s.head
        typing = null; dirty = true
    }

    fun undo() {
        val s = undo.removeLastOrNull() ?: return
        redo.addLast(snap())
        back(s)
        canUndo = undo.isNotEmpty(); canRedo = true
    }

    fun redo() {
        val s = redo.removeLastOrNull() ?: return
        undo.addLast(snap())
        back(s)
        canUndo = true; canRedo = redo.isNotEmpty()
    }

    // ------------------------------------------------------------------ styles and tags (3.0.59)

    val styles: List<AssStyle> get() = head?.styles ?: emptyList()
    /** The script's own measure, which the places and sizes of its lines are in. */
    val playRes: Pair<Int, Int> get() = head?.playRes ?: (384 to 288)

    /** The name a line's style is written by: its own, where there is one of that name; else the one it is written in ([Assa.toText]). */
    fun styleName(e: SubEntry): String {
        val own = e.info?.extra
        val all = styles
        return when {
            own.isNullOrEmpty() -> all.firstOrNull()?.name ?: "Default"
            all.any { it.name == own } -> own
            else -> "Default"
        }
    }
    fun styleOf(e: SubEntry): AssStyle = head?.style(styleName(e)) ?: styles.firstOrNull() ?: AssStyle()
    /** How many lines have each style. */
    val styleUses: Map<String, Int> by androidx.compose.runtime.derivedStateOf { if (head == null) emptyMap() else cues.groupingBy { styleName(it.e) }.eachCount() }

    /** The tags are shown as they are written, not as signs ([Settings.editorRawTags]). */
    var rawTags by mutableStateOf(settings.editorRawTags); private set
    fun showRawTags(on: Boolean) { rawTags = on; settings.editorRawTags = on }

    /** A change that goes on: [key] is the same for as long as it is one. */
    private fun step(key: Any?) {
        if (key == null || typing != key) push()
        typing = key
        dirty = true
    }

    /** The styles of the file made [next], and its lines given to [moved] of them (a style's name, and the one it goes to). */
    fun restyle(next: List<AssStyle>, moved: Map<String, String> = emptyMap(), key: Any? = null) {
        val h = head ?: return
        val to = h.withStyles(next)
        if (to === h && moved.isEmpty()) return
        val names = cues.map { styleName(it.e) }
        step(key)
        head = to
        if (moved.isNotEmpty()) for (k in cues.indices) {
            val e = cues[k].e
            val text = if ("\\r" !in e.text) e.text else TagLine.parse(e.text).renamed(moved)
            val style = moved[names[k]]
            if (style != null || text != e.text) cues[k] = cues[k].copy(e = e.copy(text = text, info = if (style == null) e.info else (e.info ?: CueInfo()).copy(extra = style)))
        }
    }

    /** The style [name] as [to]: its lines go with it when its name is another. */
    fun editStyle(name: String, to: AssStyle, key: Any? = null) {
        val at = styles.indexOfLast { it.name == name }
        if (at < 0 || styles[at] == to) return
        restyle(styles.toMutableList().apply { this[at] = to }, if (to.name != name) mapOf(name to to.name) else emptyMap(), key)
    }

    /** The lines [lines] in the style [name]. */
    fun assign(lines: List<Int>, name: String) {
        val those = lines.filter { it in cues.indices && styleName(cues[it].e) != name }
        if (those.isEmpty() || head == null) return
        step(null)
        for (k in those) cues[k] = cues[k].let { c -> c.copy(e = c.e.copy(info = (c.e.info ?: CueInfo()).copy(extra = name))) }
    }

    /** The texts of [lines] made what [f] makes of them (which line, its text, all of it), as one step with what was done before by the same [key]. */
    fun retag(lines: List<Int>, key: Any? = null, f: (Int, TagLine, SubEntry) -> TagLine) {
        val next = lines.filter { it in cues.indices }.mapNotNull { k ->
            val e = cues[k].e
            f(k, TagLine.parse(e.text), e).toString().takeIf { it != e.text }?.let { k to it }
        }
        if (next.isEmpty()) return
        step(key)
        for ((k, t) in next) cues[k] = cues[k].let { it.copy(e = it.e.copy(text = t)) }
    }

    /** What a script keeps of a line beside its text and its style: its layer, its own margins, whether it is only a note. */
    fun reinfo(lines: List<Int>, key: Any? = null, f: (CueInfo) -> CueInfo) {
        val next = lines.filter { it in cues.indices }.mapNotNull { k -> val was = cues[k].e.info ?: CueInfo(); f(was).takeIf { it != was }?.let { k to it } }
        if (next.isEmpty()) return
        step(key)
        for ((k, i) in next) cues[k] = cues[k].let { it.copy(e = it.e.copy(info = i)) }
    }

    /** 3.0.63: what HYDRA would make of some lines, by the line's id: it is seen on the film, and written nowhere yet. */
    var trial by mutableStateOf<Map<Long, List<SubEntry>>?>(null)

    /** 3.0.63: in place of each of these lines, by its id, what was made of it, as one step. The first keeps the line's place among those picked; where there are more lines than there were, all that came of them are the ones picked. */
    fun remake(by: Map<Long, List<SubEntry>>) {
        if (cues.none { it.id in by }) return
        push(); typing = null; dirty = true
        val open = selected?.let { cues.getOrNull(it)?.id }
        if (by.values.all { it.size == 1 }) { for (k in cues.indices) by[cues[k].id]?.let { cues[k] = cues[k].copy(e = it[0]).fit() }; return }
        val made = ArrayList<Long>(); val out = ArrayList<Cue>(cues.size + by.values.sumOf { it.size })
        for (c in cues) by[c.id].let { n -> if (n == null) out += c else n.forEachIndexed { k, e -> out += (if (k == 0) c.copy(e = e) else Cue(nextId++, e)).fit().also { made += it.id } } }
        cues.clear(); cues.addAll(out)
        if (marking) marked.addAll(made.filter { it !in marked })
        else if (made.size > 1) { marked.clear(); marked.addAll(made); marking = true; selected = null }
        else selected = open?.let { id -> cues.indexOfFirst { it.id == id } }?.takeIf { it >= 0 }
    }

    // ------------------------------------------------------------------ a line that is in no file (3.0.64)

    /** This one holds [lines] and nothing else, in the styles, the measures and the fonts of [of]: to try something on, apart from its file. */
    fun exampleOf(of: SubtitleEditor, lines: List<SubEntry>) {
        reset(lines)
        name = of.name; format = SubFormat.ASSA
        dressedAs(of)
        frames = of.frames; told = of.told
        for (k in cues.indices) cues[k] = cues[k].fit()
        if (cues.size == 1) selected = 0 else if (cues.size > 1) { marked.addAll(cues.map { it.id }); marking = true }
    }
    /** What its lines look like is as [of] has it by now. */
    fun dressedAs(of: SubtitleEditor) { if (head !== of.head) head = of.head; if (footer !== of.footer) footer = of.footer; film = of.film }

    /** [lines] put among the others where their times are, as one step: they are the ones worked on then. */
    fun takeIn(lines: List<SubEntry>) {
        if (lines.isEmpty()) return
        push(); typing = null; dirty = true
        val at = cues.indexOfFirst { it.e.startMs > lines[0].startMs }.let { if (it < 0) cues.size else it }
        val made = lines.map { Cue(nextId++, it).fit() }
        cues.addAll(at, made)
        marked.clear(); marking = made.size > 1
        if (marking) { marked.addAll(made.map { it.id }); selected = null } else selected = at
    }

    /** 3.0.60: [lines] put at [n] of the number pad (null: where their styles have them), as one step: the tag, and how far from the edge it is ([marginAt]). */
    fun align(lines: List<Int>, n: Int?) {
        val key = Any()
        retag(lines, key) { _, l, e -> com.abdulrahman.hardsubocr.core.AssLine.aligned(l, n, styleOf(e)) }
        for ((s, those) in lines.filter { it in cues.indices }.groupBy { styleOf(cues[it].e) }) reinfo(those, key) { i ->
            val own = i.marginV?.trim()?.toIntOrNull() ?: 0
            val to = s.marginAt(n ?: s.alignment, own, playRes.second)
            if (to == own) i else i.copy(marginV = "$to")
        }
    }

    /** 3.0.59: these fonts, a name and what is in the file, put into the script; those of the same names there go. */
    fun attach(fonts: List<Pair<String, ByteArray>>, gone: (String, ByteArray) -> Boolean) {
        if (head == null) return
        val to = com.abdulrahman.hardsubocr.core.AssFonts.with(footer, fonts, gone)
        if (to == footer) return
        step(null)
        footer = to
    }

    /** The script's information and its measures changed together. */
    fun rehead(to: AssHead, entries: List<SubEntry>? = null) {
        if (head == null) return
        step(null)
        head = to
        if (entries != null && entries.size == cues.size) for (k in cues.indices) if (cues[k].e != entries[k]) cues[k] = cues[k].copy(e = entries[k])
    }

    /** The script as it is saved, but for the fonts inside it ([footer]): what is drawn on the film. */
    fun script(lines: List<SubEntry> = entries()): String = SubFormats.toText(SubDoc(SubFormat.ASSA, head?.toString(), null, lines), name)
    /** What is after the lines of a script: its fonts and pictures, as they are written there. */
    val after: String? get() = footer

    /** What each cue may need a look at (no text, no Arabic, very short, overlapping, more than two lines). */
    private val allFlags by androidx.compose.runtime.derivedStateOf {
        val l = cues.map { it.e }
        val arabic = SubEdit.arabic(l)
        l.indices.map { SubEdit.flags(l, it, arabic) }
    }

    fun flags(i: Int): Set<SubEdit.Flag> = allFlags.getOrElse(i) { emptySet() }

    // ------------------------------------------------------------------ saving

    internal fun docForTest() = doc()
    private fun doc() = SubDoc(format, if (format == SubFormat.ASSA) head?.toString() else header, footer, entries())

    /** The file as its format writes it, in [saveEnc]; line endings from the subtitle file settings. */
    fun bytes(): ByteArray = SubFormats.bytes(doc(), name, saveEnc, settings.crlf)

    /**
     * 3.0.36: the subtitle in another format, as Subtitle Edit's format change does (the old format's
     * own tags made SubRip's, then the new format's): one undo step.
     */
    fun convertTo(to: SubFormat) {
        if (to == format) return
        // (3.0.62: out of a script its lines have their thousandths again)
        val d = SubFormats.convert(doc().let { if (format == SubFormat.ASSA) SubDoc(it.format, it.header, it.footer, cues.map(Cue::precise)) else it }, to)
        push(); typing = null
        // (the lines are the same ones: what is open or picked stays)
        if (d.entries.size != cues.size) { cues.clear(); cues.addAll(cuesOf(d.entries)); selected = selected?.takeIf { it < cues.size } }
        else for (k in cues.indices) if (cues[k].e != d.entries[k] || cues[k].exact != null) cues[k] = Cue(cues[k].id, d.entries[k])
        formatIs(to, d.header, d.footer)
        // 3.0.59: a script of the film's own measure, in a style that shows the lines as the player has shown them until now
        if (to == SubFormat.ASSA) toScript()
        fitAll()
        dirty = true
    }

    /** The style of the lines as the app's own player shows those of a subtitle that has no styles: as large, as high, and with the same border. */
    private fun asShown(): AssStyle {
        val h = film?.second?.takeIf { it > 0 } ?: 1080
        return AssStyle.usual(settings.playerSubSize.toDouble() * h, h, Math.round((1 - settings.playerSubY) * h).coerceAtLeast(0))
    }

    /** Writes the file it came from. False when there is none to write, or it is in another format (a «save as» is needed). */
    fun save(onSaved: (Uri, List<SubEntry>) -> Unit, onError: (String) -> Unit): Boolean {
        val target = uri.takeIf { uriFormat == format }
        val data = bytes()
        val written = when {
            target != null && Saf.overwrite(ctx, target, data) -> target
            folderForSave != null -> runCatching { Saf.writeFile(ctx, folderForSave!!, fileName, format.mime, data, true) }.getOrNull()
            else -> null
        }
        if (written == null) return false
        fileIs(written); dirty = false
        onSaved(written, entries())
        return true
    }

    fun saveAs(target: Uri, onSaved: (Uri, List<SubEntry>) -> Unit, onError: (String) -> Unit) {
        if (Saf.overwrite(ctx, target, bytes())) {
            fileIs(target); dirty = false
            name = Saf.displayName(ctx, target).let { n -> if (n.endsWith(format.ext, true)) n.dropLast(format.ext.length) else n.substringBeforeLast('.').ifEmpty { n } }
            onSaved(target, entries())
        } else onError("تعذر الحفظ في الملف المختار")
    }

    // ------------------------------------------------------------------ for the screenshots

    /** A file's bytes opened as [openFile] opens them (for the screenshots and tests). */
    internal fun openBytesForTest(display: String, bytes: ByteArray) {
        val enc = SeEncoding.detect(bytes)
        show(Opened(SubFormats.load(SeEncoding.read(bytes, enc), display), display, bytes, enc), Uri.parse("content://sample/$display"))
    }

    internal fun previewForTest(name: String, entries: List<SubEntry>, pictures: List<EditorPic>, select: Int?) {
        reset(entries)
        this.name = name; fileIs(Uri.parse("content://sample/$name.srt"))
        pics = pictures; spans = pictures.map { it.startMs to it.endMs }
        selected = select
    }
}

/**
 * The subtitle pictures, decoded no wider than asked and kept while there is room (a 24 MB cache:
 * some hundred pictures of a subtitle strip).
 */
object PictureLoader {
    private val cache = object : LruCache<String, ImageBitmap>(24 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap): Int = (value.width * value.height * 4 / 1024).coerceAtLeast(1)
    }

    /** For the screenshots: pictures drawn in place of files. */
    internal val fixed = HashMap<Uri, ImageBitmap>()

    fun cached(uri: Uri, width: Int): ImageBitmap? = fixed[uri] ?: cache.get("$uri@$width")

    suspend fun load(ctx: Context, uri: Uri, width: Int): ImageBitmap? {
        fixed[uri]?.let { return it }
        val key = "$uri@$width"
        cache.get(key)?.let { return it }
        return withContext(Dispatchers.IO) {
            runCatching {
                val cr = ctx.contentResolver
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                var sample = 1
                while (bounds.outWidth / (sample * 2) >= width) sample *= 2
                val opts = BitmapFactory.Options().apply { inSampleSize = sample }
                // (on its way to the screen's memory while it is not yet drawn: its first frame has nothing to wait for)
                cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }?.also { it.prepareToDraw() }?.asImageBitmap()
            }.getOrNull()?.also { cache.put(key, it) }
        }
    }
}
