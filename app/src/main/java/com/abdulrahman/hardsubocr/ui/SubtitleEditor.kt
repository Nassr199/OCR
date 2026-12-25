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
import com.abdulrahman.hardsubocr.core.Regions
import com.abdulrahman.hardsubocr.core.Rtl
import com.abdulrahman.hardsubocr.core.SeEncoding
import com.abdulrahman.hardsubocr.core.SubDoc
import com.abdulrahman.hardsubocr.core.SubEdit
import com.abdulrahman.hardsubocr.core.SubEntry
import com.abdulrahman.hardsubocr.core.SubFormat
import com.abdulrahman.hardsubocr.core.SubFormats
import com.abdulrahman.hardsubocr.core.TextEnc
import com.abdulrahman.hardsubocr.core.Timestamps
import com.abdulrahman.hardsubocr.data.FolderRef
import com.abdulrahman.hardsubocr.data.Saf
import com.abdulrahman.hardsubocr.data.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One cue of the editor; [id] stays with it through edits, so the list animates what moved. */
data class Cue(val id: Long, val e: SubEntry)

/** One subtitle picture of the linked folder: its times (from its name) and where it is; [top]: of a region at the top of the video. */
data class EditorPic(val startMs: Long, val endMs: Long, val uri: Uri, val name: String, val top: Boolean = false)

/** Right-to-left text direction tools applied on one line, selected lines, or the whole file ([Rtl]). */
enum class RtlTool(val title: String, val note: String, val what: String) {
    REVERSE(
        "عكس بداية السطر ونهايته", "قلب الترقيم والشرطة بين الطرفين",
        "ينقل علامات الترقيم والشرطة من أول السطر إلى آخره وبالعكس، فتظهر في موضعها الصحيح في المشغّلات التي تبدأ السطر من اليسار، وتطبيقه مرة أخرى يعيده كما كان."
    ),
    EMBED(
        "تضمين علامات اتجاه يونيكود", "توجيه السطر من اليمين لليسار",
        "يضع حول كل سطر عربي علامتي توجيه غير مرئيتين تجعلان المشغّل يبدأه من اليمين دون تغيير ترتيب الحروف."
    ),
    REMOVE(
        "إزالة علامات الاتجاه", "تنظيف محارف التحكم الخفية",
        "يزيل علامات الاتجاه الخفية من الأسطر ويعيد النص صافيًا."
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
    /** 3.0.36: the subtitle's format, and what the format keeps beyond its lines (an ASSA script's header, a WebVTT file's STYLE). */
    var format by mutableStateOf(SubFormat.SUBRIP); private set
    private var header: String? = null
    private var footer: String? = null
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
    private class Snap(val cues: List<Cue>, val selected: Int?)
    private val undo = ArrayDeque<Snap>()
    private val redo = ArrayDeque<Snap>()
    /** The cue being typed into: its typing is one undo step. */
    private var typing: Long? = null

    private fun cuesOf(list: List<SubEntry>) = list.map { Cue(nextId++, it) }

    private fun reset(entries: List<SubEntry>, keepVideo: Boolean = false) {
        picsJob?.cancel(); picsJob = null; picsLoading = false
        marked.clear(); marking = false; findHit = null
        if (!keepVideo) { video = null; videoName = null; playheadMs = null; fullscreen = false }
        format = SubFormat.SUBRIP; header = null; footer = null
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
        name = o.name; uri = o.uri; jobIndex = index; folderForSave = o.folderForSave
        readEnc = defaultUtf8(); readHow = EncHow.WRITTEN
        openNote = noteOf(texts)
        val folder = if (o.imagesDeleted) null else o.images.firstOrNull { it.name.endsWith("RGBImages") } ?: o.images.firstOrNull()
        if (folder != null) linkImages(folder)
    }

    /**
     * A subtitle file (SubRip, Advanced Sub Station Alpha or WebVTT), its text as it is in the file. A
     * video already in the editor stays (3.0.36: a video can be opened first).
     */
    fun openFile(target: Uri, onError: (String) -> Unit) {
        scope.launch {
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
        format = doc.format; header = doc.header; footer = doc.footer
        source = got.bytes; sourceName = display
        readEnc = got.enc; readHow = if (got.enc.isUtf8 && SeEncoding.hasUtf8Bom(got.bytes) || got.enc.codePage in BOM_PAGES && hasBom(got.bytes)) EncHow.BOM else EncHow.DETECTED
        saveEnc = saveEncFor(got.enc, got.bytes)
        name = display.substringBeforeLast('.').ifEmpty { display }; uri = target; jobIndex = null; folderForSave = null
        // what the file holds, as it is: the marks of «Fix RTL via Unicode tags» cannot be seen in its text
        openNote = noteOf(doc.entries.map { it.text })
    }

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
        format = doc.format; header = doc.header; footer = doc.footer
        readEnc = enc; readHow = EncHow.MANUAL
        saveEnc = saveEncFor(enc, bytes)
        openNote = noteOf(doc.entries.map { it.text })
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
        name = "بلا عنوان"; uri = null; jobIndex = null; folderForSave = null
        linkVideo(target, display)
    }

    private fun noteOf(texts: List<String>): String? =
        if (texts.any { t -> t.any { it == Rtl.RLE || it == Rtl.PDF } }) "تتضمّن بعض الأسطر علامات اتجاه يونيكود خفية، وتُحفظ كما هي مع الملف." else null

    private var picsJob: kotlinx.coroutines.Job? = null

    /** The folder of the subtitle's pictures: each named by its times (VideoSubFinder's names). */
    fun linkImages(folder: FolderRef) {
        picsJob?.cancel()
        imagesFolder = folder
        picsLoading = true
        picsJob = scope.launch {
            val list = withContext(Dispatchers.IO) {
                runCatching {
                    val images = Saf.listImages(ctx, folder)
                    // 3.0.51: pictures of several regions of the video: which are the top one's
                    val places = images.mapNotNull { Timestamps.parseVsfPlace(it.name) }.distinct()
                    val tops = if (places.size in 2..Regions.MAX) places.filterIndexed { n, _ -> Regions.atTop(places, n) } else emptyList()
                    images.mapNotNull { d ->
                        val t = Timestamps.parseVsfName(d.name) ?: return@mapNotNull null
                        EditorPic(t.first, t.second, d.uri, d.name, tops.isNotEmpty() && Timestamps.parseVsfPlace(d.name) in tops)
                    }.sortedBy { it.startMs }
                }.getOrDefault(emptyList())
            }
            pics = list
            spans = list.map { it.startMs to it.endMs }
            twoPlaces = list.any { it.top } && list.any { !it.top }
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
            val top = Regions.isTop(e.text)
            pics.filter { it.startMs < e.endMs && it.endMs > e.startMs }.maxByOrNull { p ->
                val both = minOf(p.endMs, e.endMs) - maxOf(p.startMs, e.startMs)
                both.toFloat() / (maxOf(p.endMs, e.endMs) - minOf(p.startMs, e.startMs)) + if (p.top == top) 0.25f else 0f
            }?.let { return it }
        }
        val i = SubEdit.bestOverlap(e.startMs, e.endMs, spans)
        return pics.getOrNull(i)
    }

    fun close() {
        picsJob?.cancel(); picsJob = null; picsLoading = false
        marked.clear(); marking = false; findHit = null
        video = null; videoName = null; playheadMs = null; fullscreen = false
        format = SubFormat.SUBRIP; header = null; footer = null
        open = false; cues.clear(); pics = emptyList(); spans = emptyList(); imagesFolder = null
        undo.clear(); redo.clear(); canUndo = false; canRedo = false; dirty = false; selected = null
    }

    // ------------------------------------------------------------------ editing

    private fun entries() = cues.map { it.e }

    private fun push() {
        undo.addLast(Snap(cues.toList(), selected))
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
            val c = same ?: Cue(nextId++, e)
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
        val changed = cues.indices.any { cues[it].e != next[it] }
        if (!changed) {
            selected = nextSel
            return
        }
        push(); typing = null
        for (k in cues.indices) if (cues[k].e != next[k]) cues[k] = cues[k].copy(e = next[k])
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
        val t = texts().toMutableList()
        var n = 0
        for (f in fixes) if (f.index in t.indices && t[f.index] == f.before) { t[f.index] = f.after; n++ }
        setTexts(t)
        return n
    }

    // ------------------------------------------------------------------ the video (3.0.28)

    /** The video the subtitle is checked against in the player (Subtitle Edit's video). */
    var video by mutableStateOf<Uri?>(null); private set
    var videoName by mutableStateOf<String?>(null); private set

    fun linkVideo(target: Uri, display: String? = null) {
        runCatching { Saf.persist(ctx, target, write = false) }
        video = target
        videoName = display ?: runCatching { Saf.displayName(ctx, target) }.getOrNull()
    }

    fun unlinkVideo() { video = null; videoName = null; playheadMs = null; fullscreen = false }

    /** 3.0.29: where the video is now (the finger's place while it drags the seek bar); null with no video. */
    var playheadMs by mutableStateOf<Long?>(null)
    /** 3.0.29: the video fills the screen. */
    var fullscreen by mutableStateOf(false)
    private var playHint = 0

    /** 3.0.29: the line on the video now, as Subtitle Edit marks the current line while it plays. */
    val playing: Int? by androidx.compose.runtime.derivedStateOf {
        val ms = playheadMs ?: return@derivedStateOf null
        val n = cues.size
        if (n == 0) return@derivedStateOf null
        val h = playHint.coerceIn(0, n - 1)
        var found: Int? = null
        for (k in h until minOf(n, h + 4)) { val e = cues[k].e; if (ms >= e.startMs && ms < e.endMs) { found = k; break } }
        if (found == null) for (k in 0 until n) { val e = cues[k].e; if (ms >= e.startMs && ms < e.endMs) { found = k; break } }
        if (found != null) playHint = found
        found
    }

    /** 3.0.51: every line on the video now, in the file's order: two characters talking at once ([playing] is one of them). */
    val showing: List<Int> by androidx.compose.runtime.derivedStateOf {
        val ms = playheadMs ?: return@derivedStateOf emptyList()
        cues.indices.filter { val e = cues[it].e; ms >= e.startMs && ms < e.endMs }
    }

    /** 3.0.29: the line before or after the video's place (to go there): the next one that starts after it, or the one before. */
    fun neighbourCue(forward: Boolean): Int? {
        val ms = playheadMs ?: return null
        if (cues.isEmpty()) return null
        return if (forward) cues.indices.firstOrNull { cues[it].e.startMs > ms + 30 }
        else cues.indices.lastOrNull { cues[it].e.startMs < ms - 250 }
    }

    /** Subtitle Edit's «set start» / «set end» / «set start and offset the rest» / «set end and go to next» at the video's place. */
    fun setStartAt(i: Int, ms: Long) = retimeInPlace(SubEdit.setStartAt(entries(), i, ms), i)
    fun setEndAt(i: Int, ms: Long) = retimeInPlace(SubEdit.setEndAt(entries(), i, ms), i)

    /** Sets cue [i]'s start to [ms] and shifts cue [i] + all following cues by the exact same delta; returns deltaMs. */
    fun setStartAndOffsetRest(i: Int, ms: Long): Long {
        val e = cues.getOrNull(i)?.e ?: return 0L
        val target = ms.coerceAtLeast(0)
        val delta = target - e.startMs
        if (delta == 0L) return 0L
        retimeAll(SubEdit.setStartAndOffsetRest(entries(), i, target))
        return delta
    }

    /** Sets cue [i]'s end to [ms] and advances selection to the next cue (Subtitle Edit's SetEndAndGoToNext). */
    fun setEndAndGoToNext(i: Int, ms: Long) {
        val nextSel = if (i + 1 < cues.size) i + 1 else i
        retimeInPlace(SubEdit.setEndAt(entries(), i, ms), nextSel)
    }

    /** The match the find and replace stands on (its line opens with the match lit). */
    var findHit by mutableStateOf<com.abdulrahman.hardsubocr.core.FindReplace.Found?>(null)

    /** 3.0.36: Subtitle Edit's «insert new subtitle at video position»: the new line is chosen to type into. */
    fun insertAt(ms: Long) {
        val (idx, list) = SubEdit.insertAt(entries(), ms)
        replace(list, idx)
    }

    // ------------------------------------------------------------------ synchronization (3.0.36)

    /** New times for every line from one of Subtitle Edit's sync tools: one undo step (the line chosen stays chosen). */
    fun retimeAll(list: List<SubEntry>) {
        if (list.size != cues.size || list == entries()) return
        push(); typing = null
        for (k in cues.indices) if (cues[k].e != list[k]) cues[k] = cues[k].copy(e = list[k])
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

    fun mergeNext(i: Int) = replace(SubEdit.mergeNext(entries(), i), i)
    fun split(i: Int, at: Int? = null) = replace(SubEdit.split(entries(), i, at), i)
    fun insertBefore(i: Int) = replace(SubEdit.insertBefore(entries(), i), i)
    fun insertAfter(i: Int) = replace(SubEdit.insertAfter(entries(), i), i + 1)
    fun delete(i: Int) = replace(SubEdit.delete(entries(), i), if (i >= cues.size - 1) i - 1 else i)

    fun autoBreak(i: Int) {
        val c = cues.getOrNull(i) ?: return
        val next = SubEdit.autoBreak(c.e.text)
        if (next != c.e.text) {
            push(); typing = null
            cues[i] = c.copy(e = c.e.copy(text = next))
            dirty = true
        }
    }

    fun unbreak(i: Int) {
        val c = cues.getOrNull(i) ?: return
        val next = SubEdit.unbreak(c.e.text)
        if (next != c.e.text) {
            push(); typing = null
            cues[i] = c.copy(e = c.e.copy(text = next))
            dirty = true
        }
    }

    fun undo() {
        val s = undo.removeLastOrNull() ?: return
        redo.addLast(Snap(cues.toList(), selected))
        cues.clear(); cues.addAll(s.cues); selected = s.selected
        typing = null; dirty = true
        canUndo = undo.isNotEmpty(); canRedo = true
    }

    fun redo() {
        val s = redo.removeLastOrNull() ?: return
        undo.addLast(Snap(cues.toList(), selected))
        cues.clear(); cues.addAll(s.cues); selected = s.selected
        typing = null; dirty = true
        canUndo = true; canRedo = redo.isNotEmpty()
    }

    /** What each cue may need a look at (no text, no Arabic, very short, overlapping, more than two lines). */
    private val allFlags by androidx.compose.runtime.derivedStateOf {
        val l = cues.map { it.e }
        l.indices.map { SubEdit.flags(l, it) }
    }

    fun flags(i: Int): Set<SubEdit.Flag> = allFlags.getOrElse(i) { emptySet() }

    // ------------------------------------------------------------------ saving

    private fun doc() = SubDoc(format, header, footer, entries())

    /** The file as its format writes it, in [saveEnc]; line endings from the subtitle file settings. */
    fun bytes(): ByteArray = SubFormats.bytes(doc(), name, saveEnc, settings.crlf)

    /**
     * 3.0.36: the subtitle in another format, as Subtitle Edit's format change does (the old format's
     * own tags made SubRip's, then the new format's): one undo step.
     */
    fun convertTo(to: SubFormat) {
        if (to == format) return
        val d = SubFormats.convert(doc(), to)
        push(); typing = null
        cues.clear(); cues.addAll(cuesOf(d.entries))
        selected = selected?.takeIf { it < cues.size }
        format = to; header = d.header; footer = d.footer
        dirty = true
    }

    /** Writes the file it came from. False when there is none to write (a «save as» is needed). */
    fun save(onSaved: (Uri, List<SubEntry>) -> Unit, onError: (String) -> Unit): Boolean {
        val target = uri
        val data = bytes()
        val written = when {
            target != null && Saf.overwrite(ctx, target, data) -> target
            folderForSave != null -> runCatching { Saf.writeFile(ctx, folderForSave!!, fileName, format.mime, data, true) }.getOrNull()
            else -> null
        }
        if (written == null) return false
        uri = written; dirty = false
        onSaved(written, entries())
        return true
    }

    fun saveAs(target: Uri, onSaved: (Uri, List<SubEntry>) -> Unit, onError: (String) -> Unit) {
        if (Saf.overwrite(ctx, target, bytes())) {
            uri = target; dirty = false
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
        this.name = name; uri = Uri.parse("content://sample/$name.srt")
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
                cr.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }?.asImageBitmap()
            }.getOrNull()?.also { cache.put(key, it) }
        }
    }
}
