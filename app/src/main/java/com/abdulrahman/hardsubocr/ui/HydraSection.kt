package com.abdulrahman.hardsubocr.ui

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abdulrahman.hardsubocr.core.AssLine
import com.abdulrahman.hardsubocr.core.CueInfo
import com.abdulrahman.hardsubocr.core.SubDoc
import com.abdulrahman.hardsubocr.core.SubEntry
import com.abdulrahman.hardsubocr.core.SubFormat
import com.abdulrahman.hardsubocr.core.SubFormats
import com.abdulrahman.hardsubocr.core.TagLine
import com.abdulrahman.hardsubocr.core.WrittenLine
import com.abdulrahman.hardsubocr.data.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// ============================================================================ HYDRA's own page (3.0.64)
//
// In Aegisub HYDRA is a window over the script: what it has done is seen after the window is shut. Here it is a page with the film on it.
// What is worked on is the open line, or those picked, or an example of one's own, a line that is in no file: it is moved with a finger,
// written, played over and over, and what HYDRA would make of it is on the picture while nothing is written yet. All that its window has
// is in the parts under the film ([HydraParts]); the tools its tags are chosen with are the editor's own, out of their buttons.

/** What the page works on, and by what: the lines of the file, or the example. */
@Stable
internal class HydraWork(private val ctx: Context, private val scope: CoroutineScope, private val s: Settings, private val file: TagPanel) {
    /** The panel of the example's tags, with the example in it; null: none was asked for yet. */
    var own by mutableStateOf<TagPanel?>(null); private set
    val ownStyles = StylePicker()
    /** The example is worked on. */
    var tries by mutableStateOf(false); private set
    val panel: TagPanel get() = own.let { o -> if (tries && o != null) o else file }
    val desk: HydraDesk get() = panel.hydra
    val hands: LineHands get() = panel.hands
    val ed: SubtitleEditor get() = hands.ed

    /** A line is played over and over. */
    var again by mutableStateOf(s.hydraAgain); private set
    fun again(on: Boolean) { again = on; s.hydraAgain = on }

    private var read = false
    /** The page opens, the film at [at] ms: with what its tools were set to last, and a line to work on. */
    fun opens(at: Long) {
        if (!read) { read = true; file.hydra.restores(s.hydraLast) }
        file.shut()
        val ed = file.hands.ed
        if (file.hands.lines.isEmpty()) near(ed, at)?.let { ed.endMarking(); ed.selected = it }
        if (file.hands.lines.isEmpty()) tries(true, at) else if (tries) tries(true, at)
    }
    fun leaves() { s.hydraLast = desk.kept(); own?.shut(); own?.let { s.hydraWords = it.hands.ed.cues.firstOrNull()?.let { c -> TagLine.plain(c.e.text).trim() } ?: s.hydraWords } }

    /** From the lines of the file to the example, or back to them: what was set on the one is there for the other. */
    fun tries(on: Boolean, at: Long) {
        val of = file.hands.ed
        if (on) {
            val p = own ?: TagPanel(LineHands(SubtitleEditor(ctx, scope, s)), example = true).also { own = it }
            if (!tries) p.hydra.takes(file.hydra)
            val e = p.hands.ed; val was = e.cues.map { it.e }
            val names = of.styles.map { it.name }
            if (was.isEmpty()) example(p, at)
            // (it is where the film is, and looks as the file's lines do by now)
            else if (at !in was.minOf { it.startMs } until was.maxOf { it.endMs }) {
                val by = at - was.minOf { it.startMs }
                e.exampleOf(of, was.map { l -> l.copy(startMs = l.startMs + by, endMs = l.endMs + by, info = (l.info ?: CueInfo()).let { i -> if (i.extra in names) i else i.copy(extra = names.firstOrNull()) }) })
            } else e.dressedAs(of)
        } else own?.let { if (tries) file.hydra.takes(it.hydra) }
        tries = on
    }

    /** An example made anew, at [at]: in the style of the open line, or of the one that is there, and with its words or one's own. */
    fun example(p: TagPanel, at: Long, words: String = s.hydraWords.trim()) {
        val of = file.hands.ed
        val like = (file.hands.lines.firstOrNull() ?: near(of, at))?.let { of.cues.getOrNull(it)?.e }
        val text = words.ifEmpty { like?.let { TagLine.plain(it.text).trim() }.orEmpty() }.ifEmpty { "نص المثال" }
        p.hands.ed.exampleOf(of, listOf(SubEntry(at, at + EXAMPLE_MS, text.replace("\n", "\\N"), CueInfo(extra = like?.let(of::styleName) ?: of.styles.firstOrNull()?.name ?: "Default"))))
        p.hydra.which = 0
    }

    private fun near(ed: SubtitleEditor, at: Long): Int? = ed.cues.indices.minByOrNull { k -> val e = ed.cues[k].e; if (at in e.startMs until e.endMs) 0L else minOf(kotlin.math.abs(e.startMs - at), kotlin.math.abs(e.endMs - at)) + 1 }

    private companion object { const val EXAMPLE_MS = 4_000L }
}

/** The line on the page's film, as it is played: by the film, or by a clock of its own where there is none. */
@Stable
internal class LinePlay(private val work: HydraWork, val film: ToolFilm?) {
    val index: Int? get() = work.desk.shown
    val line: SubEntry? get() = index?.let { work.ed.cues.getOrNull(it)?.e }
    val long: Int get() = line?.let { (it.endMs - it.startMs).toInt() }?.coerceAtLeast(1) ?: 1

    /** Where it is, ms from its beginning. */
    val now: Int get() = if (film != null) ((film.hand.shown / 1000) - (line?.startMs ?: 0L)).coerceIn(-1_000_000L, 1_000_000L).toInt() else clock
    val plays: Boolean get() = if (film != null) !film.player.paused else runs
    val ready: Boolean get() = line != null && (film == null || film.player.loaded)

    // its own clock
    var clock by mutableIntStateOf(0)
    var runs by mutableStateOf(false)
    /** From where it goes on, and the turn it is in: counted, so that one begun anew is another. */
    var from = 0
    var turn by mutableIntStateOf(0)

    /** It was stopped, or put, somewhere within it: it goes on from there. */
    private var within = false
    /** Where it stood before it was played: it comes back there when it is over. */
    private var back = 0

    /** Where it is there whole: come, and not going yet. */
    private val rest: Int get() {
        val (comes, goes) = AssLine.fade(TagLine.parse(line?.text ?: "")) ?: (0 to 0); val a = comes.coerceAtLeast(0); val b = long - goes.coerceAtLeast(0)
        return if (a >= b) long / 2 else a
    }

    /** From its beginning to its end. */
    fun replay() {
        val e = line ?: return
        if (!plays) back = now.takeIf { it in 0 until long } ?: rest
        within = false
        if (film != null) { film.hand.plays(); film.player.playSpan(e.startMs, e.endMs, { work.again }, ::over) } else { from = 0; runs = true; turn++ }
    }
    /** Stopped where it is; or on from where it was stopped, or else from its beginning. */
    fun toggle() {
        val e = line ?: return
        if (plays) { within = true; if (film != null) film.player.pause() else runs = false }
        else if (within && now in 0 until long - 1) { if (film != null) { film.hand.plays(); film.player.goesOnTo(e.startMs, e.endMs, { work.again }, ::over) } else { from = now; runs = true; turn++ } }
        else replay()
    }
    /** It has come to its end by itself. */
    fun over() { within = false; if (film != null) go(back) else { runs = false; clock = back.coerceIn(0, long - 1) } }

    private fun go(ms: Int) { val e = line ?: return; film?.hand?.goToLine(e.startMs + ms.coerceIn(0, long - 1)) }
    /** To [ms] of it, under a finger. */
    fun put(ms: Int) {
        if (plays) toggle()
        within = ms > 0; back = ms
        if (film != null) go(ms) else clock = ms.coerceIn(0, long - 1)
    }
    /** Another line is there: seen whole. */
    fun comes() { within = false; if (film == null) { runs = false; clock = rest } else if (film.player.loaded && now !in rest until long) { if (plays) film.player.pause(); go(rest) } }
}

@Composable
internal fun HydraSection(vm: MainViewModel, work: HydraWork, slot: PlayerSlot?, film: ToolFilm?, play: LinePlay, ui: EditorPlayerUi, onAddFont: () -> Unit, onClose: () -> Unit) {
    val chrome = LocalChrome.current
    val scope = rememberCoroutineScope()
    val desk = work.desk; val hands = work.hands; val ed = work.ed
    val open = LocalPageOpen.current && LocalTabShown.current
    val root = remember { arrayOfNulls<LayoutCoordinates>(1) }
    val at: () -> Long = { vm.editor.playheadMs ?: play.line?.startMs ?: 0L }

    HydraWorks(vm, desk, open)
    DisposableEffect(work.panel, open) { val p = work.panel; p.stage = open; onDispose { p.stage = false } }
    // the line is there to be seen, whenever another one is meant
    val loaded = film?.player?.loaded
    LaunchedEffect(play, play.index, work.tries, loaded, open) { if (open) play.comes() }
    if (film == null) OwnClock(play, work, ui, root, open)

    val head: @Composable () -> Unit = {
        Row(Modifier.fillMaxWidth().padding(top = chrome.top + 4.dp, start = 8.dp, end = 12.dp, bottom = 4.dp).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "رجوع") }
            Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
                Text(HYDRA, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Hint(Words.file(vm.editor.fileName), maxLines = 1)
            }
            GlassPlate {
                PlateButton(AppIcons.Undo, "تراجع", ed.canUndo) { ed.undo() }
                PlateButton(AppIcons.Redo, "إعادة", ed.canRedo) { ed.redo() }
            }
            Spacer(Modifier.width(8.dp))
            More(vm, work, at) { scope.launch { it() } }
        }
    }
    val stage: @Composable (Modifier) -> Unit = { mod ->
        if (film != null) FilmSpot(slot, mod, { root[0] }, { ui.stage }) { ui.stage = it }
        else GreyStage(vm, work, play, { root[0] }, ui, mod)
    }
    val deck: @Composable (Boolean) -> Unit = { compact ->
        Box(Modifier.fillMaxWidth().onPlaced { ui.stageDeck = it }.glassCard(RoundedCornerShape(20.dp)).padding(horizontal = if (compact) 6.dp else 8.dp, vertical = 4.dp)) { LineDeck(work, play, ui, compact) }
    }
    val tabs: @Composable () -> Unit = { Segmented(HydraWay.entries.map { it to it.title }, desk.way, small = true) { desk.way = it } }
    val line: @Composable () -> Unit = { LineCard(vm, work, play, at) }
    // (a tablet on its side has room for the line under the film)
    val apart = chrome.twoPane && !chrome.short
    val parts: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!apart) line()
            HydraParts(desk, { play.now }) { o -> work.panel.show(o.page, o.at, o.face, o.row, o.tray) }
            if (!apart) ResultCard(desk, ed)
        }
    }
    val foot: @Composable (Modifier) -> Unit = { mod ->
        // (what goes by under it is not to be read through its words)
        val fill = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.92f)
        GlassPlate(mod.fillMaxWidth().drawBehind { drawRoundRect(fill, cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2f)) }, high = FOOT) { HydraFoot(vm, desk, play.index) }
    }
    val scroll = rememberScrollState()
    LaunchedEffect(open) { if (open) scroll.scrollTo(0) }
    // what is under the film: the four ways, and under them their parts, which go on under the foot to the end of the screen
    val under: @Composable (Modifier, androidx.compose.ui.unit.Dp, Boolean) -> Unit = { mod, bottom, footed ->
        Column(mod.imePadding()) {
            tabs()
            Box(Modifier.weight(1f).fillMaxWidth()) {
                Column(Modifier.fillMaxSize().softTop(10.dp) { scroll.value / 40f }.verticalScroll(scroll).padding(top = 10.dp, bottom = 12.dp + if (footed) bottom + FOOT + 6.dp else 0.dp)) { parts() }
                // (there as soon as there is something to put into the lines, or to say of why there is not)
                val m = desk.made
                androidx.compose.animation.AnimatedVisibility(
                    footed && (desk.isDone || m != null && (m.by.isNotEmpty() || m.why != null || !m.picked.isNullOrEmpty())), Modifier.align(Alignment.BottomCenter).padding(bottom = bottom + 2.dp),
                    enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.slideInVertically { it / 2 }, exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.slideOutVertically { it / 2 }
                ) { foot(Modifier) }
            }
        }
    }

    Panels(vm, work, ui, film, onAddFont)
    Box(Modifier.fillMaxSize().onPlaced { root[0] = it }) {
        if (chrome.wide && chrome.short || apart) Row(Modifier.fillMaxSize().padding(start = chrome.start)) {
            Column(Modifier.weight(if (chrome.short) 0.5f else 0.42f).fillMaxHeight()) {
                head()
                under(Modifier.weight(1f).fillMaxWidth().padding(start = 14.dp, end = 6.dp), chrome.bottom, true)
            }
            if (chrome.short) Column(Modifier.weight(0.5f).fillMaxHeight().padding(top = chrome.top + 4.dp, start = 8.dp, end = 12.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                stage(Modifier.weight(1f).fillMaxWidth())
                deck(true)
            } else BoxWithConstraints(Modifier.weight(0.58f).fillMaxHeight().padding(top = chrome.top + 8.dp, start = 8.dp, end = 14.dp)) {
                val most = maxHeight * 0.56f
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    stage(Modifier.fillMaxWidth().heightIn(max = most))
                    deck(false)
                    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).imePadding().padding(top = 4.dp, bottom = chrome.bottom), verticalArrangement = Arrangement.spacedBy(12.dp)) { line(); ResultCard(desk, ed) }
                }
            }
        } else BoxWithConstraints(Modifier.fillMaxSize().padding(start = chrome.start), contentAlignment = Alignment.TopCenter) {
            val small = maxHeight < 700.dp
            val most = maxHeight * if (small) 0.27f else 0.36f
            val writes = WindowInsets.ime.getBottom(LocalDensity.current) > 0
            Column(Modifier.widthIn(max = COLUMN_MAX).fillMaxSize()) {
                head()
                stage(Modifier.fillMaxWidth().padding(horizontal = 12.dp).heightIn(max = most))
                Spacer(Modifier.height(6.dp))
                Box(Modifier.padding(horizontal = 12.dp)) { deck(small) }
                Spacer(Modifier.height(8.dp))
                // (beside a keyboard there is no room for the foot, and nothing is put into the lines while one writes)
                under(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 14.dp), chrome.bottom, !writes)
            }
        }
    }
}

private val FOOT = 54.dp

/** What opens out of the page's buttons, over the page: the tools of the tags, and the styles. */
@Composable
private fun Panels(vm: MainViewModel, work: HydraWork, ui: EditorPlayerUi, film: ToolFilm?, onAddFont: () -> Unit) {
    androidx.compose.runtime.key(work.panel) {
        TagsPopup(vm, work.panel, ui, film, onHydra = null, onAddFont)
        StylesPopup(vm, ui, hasFilm = true, picker = if (work.tries) work.ownStyles else vm.stylePicker, hands = work.hands, onManage = null)
    }
}

// ---------------------------------------------------------------------------- what is on it

/** Its time, and what plays it: from its beginning, on from where it was stopped, over and over; to the line before it, and the one after. */
@Composable
private fun LineDeck(work: HydraWork, play: LinePlay, ui: EditorPlayerUi, compact: Boolean) {
    val scheme = MaterialTheme.colorScheme
    val film = play.film
    val ed = work.ed; val hands = work.hands; val desk = work.desk
    val m = if (compact) DeckMetrics.Tight else DeckMetrics.Regular
    val side = if (m == DeckMetrics.Tight) 46.dp else 54.dp
    val ink = scheme.onSurface
    val speeds = rememberPopupAnchor()
    val long = play.long
    // the changes in time of what is on the picture: the line as it is, or as it would be
    val seen = play.index?.let { ed.cues.getOrNull(it) }?.let { c -> ed.trial?.get(c.id)?.firstOrNull() ?: c.e }
    val parts = remember(seen?.text, long) { if (seen == null || "\\t" !in seen.text) emptyList() else TagLine.parse(seen.text).changes().map { it.what.let { t -> if (t.t1 == 0 && t.t2 == 0) 0..long else t.t1.coerceIn(0, long)..t.t2.coerceIn(0, long) } }.filter { it.first <= it.last }.distinct().take(40) }
    val lines = hands.lines
    fun turn(by: Int) { if (ed.marking) desk.which = (desk.which.coerceIn(0, lines.lastIndex.coerceAtLeast(0)) + by).coerceIn(0, lines.lastIndex.coerceAtLeast(0)) else ed.selected?.let { k -> if (k + by in ed.cues.indices) ed.selected = k + by } }
    val k: Int = if (ed.marking) desk.which else ed.selected ?: 0
    val first = k <= 0; val last = k >= (if (ed.marking) lines.lastIndex else ed.cues.lastIndex)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val wide = maxWidth
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Column(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    RunningClock({ play.now.coerceIn(0, long) * 1000L }, scheme.primary, m.clock, bare = true)
                    Spacer(Modifier.width(7.dp))
                    LineBar(long, { play.now }, parts, compact, Modifier.weight(1f), high = m.bar) { play.put(it) }
                    Spacer(Modifier.width(7.dp))
                    Text(
                        String.format(java.util.Locale.US, "%.3f", long / 1000.0), color = ink.copy(alpha = 0.55f), maxLines = 1, softWrap = false,
                        style = TextStyle(fontSize = m.clock * 0.94f, fontWeight = FontWeight.Medium, fontFamily = MaterialTheme.typography.labelLarge.fontFamily, fontFeatureSettings = "tnum")
                    )
                }
                Row(Modifier.fillMaxWidth().height(m.row), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(side), contentAlignment = Alignment.CenterStart) { if (film != null) SpeedButton(film.player, speeds, m, light = false, across = wide, enabled = !film.hand.fine) { ui.speedOpen = it } }
                    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(m.gap, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
                        DeckButton(AppIcons.LineBack, "السطر السابق", m, ink, !first, repeats = true, every = 170) { turn(-1) }
                        DeckButton(AppIcons.Replay, "التشغيل من بداية السطر", m, ink, play.ready) { play.replay() }
                        Box(Modifier.padding(horizontal = if (m == DeckMetrics.Tight) 2.dp else 4.dp)) { LinePlayButton(play, m) }
                        DeckButton(AppIcons.Repeat, if (work.again) "إيقاف التكرار" else "تكرار السطر", m, if (work.again) scheme.primary else ink.copy(alpha = 0.55f), play.ready) { work.again(!work.again) }
                        DeckButton(AppIcons.LineNext, "السطر التالي", m, ink, !last, repeats = true, every = 170) { turn(1) }
                    }
                    Spacer(Modifier.width(side))
                }
            }
        }
    }
}

@Composable
private fun LinePlayButton(play: LinePlay, m: DeckMetrics) {
    val scheme = MaterialTheme.colorScheme
    LiquidButton(
        onClick = { play.toggle() }, enabled = play.ready, material = GlassMaterial.Tinted, tint = scheme.primary, contentColor = scheme.onPrimary, minHeight = m.play,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp), modifier = Modifier.width(m.play).height(m.play)
    ) { Icon(if (play.plays) AppIcons.Pause else AppIcons.Play, if (play.plays) "إيقاف مؤقت" else "تشغيل السطر", Modifier.width(m.playGlyph).height(m.playGlyph)) }
}

/** What is worked on: the line or those picked, or the example; its words, its tags and its look, as in the editor's open line. */
@Composable
private fun LineCard(vm: MainViewModel, work: HydraWork, play: LinePlay, at: () -> Long) {
    val of = vm.editor; val ed = work.ed; val hands = work.hands
    val own = vm.hands.lines
    val said = when { own.size > 1 -> Words.lines(own.size) + " محددة"; own.size == 1 -> "السطر ${own[0] + 1} من ${of.cues.size}"; else -> "أسطر الملف" }
    PageCard(null, null) {
        Segmented(listOf(false to said, true to "مثال"), work.tries, small = true) { on -> if (on || own.isNotEmpty()) work.tries(on, at()) }
        val i = play.index; val e = i?.let { ed.cues.getOrNull(it) }
        if (i != null && e != null) {
            LineWords(ed, i, e)
            if (!ed.rawTags) TagChips(vm, i, e.e.text, panel = work.panel)
            LookBar(vm, live = true, panel = work.panel, picker = if (work.tries) work.ownStyles else vm.stylePicker)
            if (work.tries) PanelRow(EditorTool(AppIcons.Insert, "إدراج المثال في الملف", primary = true)) { insert(vm, work) }
        }
    }
    androidx.compose.runtime.key(hands) { LaunchedEffect(hands.lines.size) { if (work.desk.which >= hands.lines.size) work.desk.which = 0 } }
}

private fun insert(vm: MainViewModel, work: HydraWork) {
    val those = work.ed.cues.map { it.e }
    if (those.isEmpty()) return
    vm.editor.takeIn(those)
    work.tries(false, those[0].startMs)
    vm.message = if (those.size == 1) "أُدرج المثال في الملف سطرًا جديدًا" else "أُدرج المثال في الملف: ${Words.lines(those.size)}"
}

/** The words of the line [i] of [ed], written over in their place, its tags signs among them ([WrittenLine]), as they are in the editor's open line. */
@Composable
private fun LineWords(ed: SubtitleEditor, i: Int, cue: Cue) {
    val scheme = MaterialTheme.colorScheme
    val raw = ed.rawTags
    val text = cue.e.text
    val signs = remember(cue.id, raw) { if (!raw) WrittenLine.Signs() else null }
    var embedded by remember(cue.id) { mutableStateOf(CueTextEdit.hasEmbedding(text)) }
    var written by remember(cue.id, raw) { mutableStateOf(WrittenLine.of(CueTextEdit.toEditable(text), signs)) }
    var field by remember(cue.id, raw) { mutableStateOf(TextFieldValue(written.text, TextRange(written.text.length))) }
    LaunchedEffect(cue.id, text, raw) {
        if (CueTextEdit.fromEditable(written.raw, embedded) == text) return@LaunchedEffect
        embedded = CueTextEdit.hasEmbedding(text)
        val next = WrittenLine.of(CueTextEdit.toEditable(text), signs)
        val at = if (next.words == written.words) next.place(written.letters(field.selection.max), after = true) else next.text.length
        field = TextFieldValue(next.text, TextRange(at.coerceAtMost(next.text.length))); written = next
    }
    val style = ed.styleOf(cue.e)
    val looks = remember { HashMap<String, SignLook>() }
    val painters = rememberPainters(written.signsAt().mapNotNull { k -> written.braces(written.text[k])?.let { looks.getOrPut(it) { signLook(it) }.icon } })
    val touches = remember { MutableInteractionSource() }
    val writes by touches.collectIsFocusedAsState()
    var laid by remember { mutableStateOf<TextLayoutResult?>(null) }
    val shape = RoundedCornerShape(15.dp)
    val rtl = readsByItself(ed, cue.e)
    BasicTextField(
        field, { v ->
            var next = written.typed(v.text)
            if (next.signsAt().isEmpty() != written.signsAt().isEmpty()) {
                val kept = AssLine.inOrder(TagLine.parse(written.raw), TagLine.parse(next.raw), style).toString()
                if (kept != next.raw) next = WrittenLine.of(kept, signs)
            }
            field = if (next.text == v.text) v else TextFieldValue(next.text, TextRange(next.place(TagLine.letters(written.rawOf(v.text), written.typedToRaw(v.text, v.selection.end)), after = true).coerceAtMost(next.text.length)))
            written = next
            ed.setText(i, CueTextEdit.fromEditable(next.raw, embedded))
        },
        Modifier.fillMaxWidth().heightIn(min = 50.dp).semantics { contentDescription = "نص السطر" }
            .border(if (writes) 2.dp else 1.dp, if (writes) scheme.primary else scheme.outline.copy(alpha = 0.6f), shape).clip(shape).padding(horizontal = 14.dp, vertical = 12.dp),
        textStyle = lineStyle(rtl).copy(color = scheme.onSurface, textDirection = if (writes || written.signsAt().isNotEmpty()) TextDirection.Content else lineStyle(rtl).textDirection),
        visualTransformation = if (raw) VisualTransformation.None else remember(written, style, scheme.primary) { SignInk(written, style, null, scheme.primary.copy(alpha = 0.26f), VisualTransformation.None) },
        onTextLayout = { laid = it }, interactionSource = touches, cursorBrush = SolidColor(scheme.primary), maxLines = 24,
        decorationBox = { inner -> Box(Modifier.fillMaxWidth().drawBehind { if (written.signsAt().isNotEmpty()) drawSigns(laid, written, { looks.getOrPut(it) { signLook(it) } }, painters, scheme.primary, scheme.onSurface) }, propagateMinConstraints = true) { inner() } }
    )
}

/** What would be written in the line, as it is written (HYDRA's «show»): of several lines made of it, the first ones. */
@Composable
private fun ResultCard(desk: HydraDesk, ed: SubtitleEditor) {
    val id = desk.shown?.let { ed.cues.getOrNull(it)?.id }
    val made = desk.made?.by?.get(id)
    var last by remember { mutableStateOf<List<SubEntry>>(emptyList()) }
    if (made != null) last = made
    AnimatedVisibility(made != null, enter = Motion.expandIn(), exit = Motion.collapseOut()) {
        PageCard(AppIcons.Braces, if (last.size > 1) "نص السطر بعد التطبيق (${Words.lines(last.size)})" else "نص السطر بعد التطبيق") {
            for (e in last.take(3)) androidx.compose.foundation.text.selection.SelectionContainer {
                Text(e.text, Modifier.fillMaxWidth().padding(horizontal = 4.dp), fontSize = 12.5.sp, lineHeight = 18.sp, maxLines = 8, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant, style = TextStyle(textDirection = TextDirection.Ltr))
            }
            if (last.size > 3) ToolNote("و${Words.lines(last.size - 3)} أخرى مثلها.")
        }
    }
}

// ---------------------------------------------------------------------------- where there is no film

/** The line plays by a clock of its own, and its place on the page is where the tools leave room for it. */
@Composable
private fun OwnClock(play: LinePlay, work: HydraWork, ui: EditorPlayerUi, root: Array<LayoutCoordinates?>, open: Boolean) {
    DisposableEffect(ui, open) {
        if (open) { ui.onStage = true; root[0]?.takeIf { it.isAttached }?.let { ui.above = it.positionInRoot() } }
        onDispose { ui.onStage = false; play.runs = false }
    }
    LaunchedEffect(play.runs, play.turn) {
        if (!play.runs) return@LaunchedEffect
        var began = withFrameMillis { it } - play.from
        while (true) {
            val t = (withFrameMillis { it } - began).toInt()
            if (t < play.long) play.clock = t
            else if (work.again) { began += t; play.clock = 0 }
            else { play.over(); break }
        }
    }
}

/** The line as players draw it, on a grey of the film's shape. */
@Composable
private fun GreyStage(vm: MainViewModel, work: HydraWork, play: LinePlay, page: () -> LayoutCoordinates?, ui: EditorPlayerUi, modifier: Modifier) {
    val ed = work.ed; val hands = work.panel.now
    val screen = rememberAssScreen(vm.fonts)
    val e = play.line
    val id = play.index?.let { ed.cues.getOrNull(it)?.id }
    val those = ed.trial?.let { t -> id?.let(t::get) } ?: listOfNotNull(e)
    if (screen != null) LaunchedEffect(screen, those, ed.head) {
        val head = ed.head; val high = ed.playRes.second
        screen.script(ed.after) { SubFormats.toText(SubDoc(SubFormat.ASSA, head?.toString(), null, those.filter { drawable(it, ed.styleOf(it), high, hands::named) }), "") }
    }
    val (rx, ry) = ed.playRes
    Box(modifier, contentAlignment = Alignment.Center) {
        Box(
            Modifier.aspectRatio(rx.toFloat() / ry.coerceAtLeast(1)).onPlaced { c -> page()?.takeIf { it.isAttached }?.let { p -> val o = p.localPositionOf(c, Offset.Zero); ui.stage = Rect(o.x, o.y, o.x + c.size.width, o.y + c.size.height) } }
                .clip(RoundedCornerShape(18.dp)).drawBehind { drawRect(FILM_GREY) }
        ) {
            if (screen != null && e != null) {
                SideEffect { screen.goesOn(play.plays, 16) }
                AssLines(screen, Modifier.matchParentSize()) { e.startMs + play.now }
                if (hands.on == OnPicture.NOTHING || hands.on == OnPicture.PICK) Box(Modifier.matchParentSize().tapped("معاينة السطر", 18.dp) { play.toggle() })
                else HandsOnPicture(screen, hands, Modifier.matchParentSize(), { play.toggle() }, { play.now }, plays = play.plays) { null }
            }
        }
    }
}

// ---------------------------------------------------------------------------- its menu

@Composable
private fun More(vm: MainViewModel, work: HydraWork, at: () -> Long, run: (suspend () -> Unit) -> Unit) {
    val anchor = rememberPopupAnchor()
    var open by remember { mutableStateOf(false) }
    val of = vm.editor; val desk = work.desk
    val place = remember { arrayOfNulls<Rect>(1) }
    GlassPlate(Modifier.onGloballyPositioned { if (it.isAttached) place[0] = it.boundsInRoot() }) { PlateButton(Icons.Filled.MoreVert, "خيارات") { anchor.at = place[0]; anchor.face = DotsFace; open = true } }
    GlassPopup(open, anchor, onDismiss = { open = false }, look = remember { PopupLook(title = HYDRA) { room -> 290.dp.coerceAtMost(room.width) } }) {
        Column(Modifier.fillMaxWidth().padding(8.dp)) {
            @Composable fun row(icon: ImageVector, title: String, enabled: Boolean = true, n: Int = -1, act: () -> Unit) = PanelRow(EditorTool(icon, title, enabled), row = n) { open = false; act() }
            row(AppIcons.Repeat, "تكرار آخر تطبيق", desk.repeats, 0) { run { desk.repeat(vm.fonts)?.let { vm.message = it } } }
            row(AppIcons.Replay, "إعادة الأدوات إلى البداية", !desk.isFresh, 1) { desk.fresh() }
            PanelLine()
            if (work.tries) {
                row(AppIcons.Plus, "مثال جديد من السطر") { work.own?.let { work.example(it, at(), words = "") } }
            } else {
                val name = work.hands.first?.let(of::styleName)
                row(AppIcons.Styles, "تحديد أسطر النمط كلها", name != null) { of.markOnly(of.cues.indices.filter { of.styleName(of.cues[it].e) == name }); desk.which = 0 }
                row(AppIcons.SelectLines, "تحديد كل الأسطر", of.cues.size > 1) { of.markOnly(of.cues.indices.toList()); desk.which = 0 }
                row(AppIcons.EditNote, "السطر المعروض وحده", of.marking) { val k = desk.shown; of.endMarking(); of.selected = k; desk.which = 0 }
            }
        }
    }
    BackHandler(enabled = open) { open = false }
}
