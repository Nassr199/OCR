package com.abdulrahman.hardsubocr.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abdulrahman.hardsubocr.core.AssClip
import com.abdulrahman.hardsubocr.core.AssLine
import com.abdulrahman.hardsubocr.core.AssMove
import com.abdulrahman.hardsubocr.core.AssPoint
import com.abdulrahman.hardsubocr.core.AssProp
import com.abdulrahman.hardsubocr.core.TagLine
import com.abdulrahman.hardsubocr.ui.theme.Amber
import com.abdulrahman.hardsubocr.ui.theme.Label
import com.abdulrahman.hardsubocr.ui.theme.LabelSet
import com.abdulrahman.hardsubocr.ui.theme.ink
import com.abdulrahman.hardsubocr.ui.theme.rememberLabels

// ============================================================================ the tools of the tags (3.0.59)
//
// One panel, out of whatever asks for it: the bar under a line's text, a tag's own chip, the toolbar of the lines picked. The film
// stays as it is beside it, seen and touched: a tool that works on the place of the letters is used on the picture itself, and its
// numbers here say what the finger has made of them.

/** Its name, as its author and all who use it write it. */
internal const val HYDRA = "HYDRA"

/** The tools of the tags, each a small page of one panel. */
internal enum class TagPage(val title: String) {
    ALL("الوسوم"), FONT("الخط"), FONTS("اختيار الخط"), COLORS("الألوان"), EDGES("الحد والظل"), PLACE("الموضع"), TURN("الدوران"), FADE("التلاشي"), CLIP("الاقتصاص"),
    CHANGE("التحوّل"), KARAOKE("كاريوكي"), LINE("خصائص السطر"), RAW("نص الوسوم"),
    HYDRA_PLACE("موضع الوسوم"), HYDRA_LINE("السطر"), HYDRA_ONLY("الأسطر المقصودة");

    /** One of HYDRA's own (3.0.63): out of its page ([HydraSection]). */
    val hydra: Boolean get() = this >= HYDRA_PLACE

    companion object {
        /** The tool a tag is set with. */
        fun of(tag: String): TagPage = when (tag) {
            "fn", "fs", "fsp", "fscx", "fscy", "fsc", "b", "i", "u", "s" -> FONT
            "c", "1c", "2c", "3c", "4c", "alpha", "1a", "2a", "3a", "4a" -> COLORS
            "bord", "xbord", "ybord", "shad", "xshad", "yshad", "blur", "be" -> EDGES
            "an", "a", "pos", "move" -> PLACE
            "frz", "fr", "frx", "fry", "fax", "fay", "org" -> TURN
            "fad", "fade" -> FADE
            "clip", "iclip" -> CLIP
            "t" -> CHANGE
            "k", "K", "kf", "ko", "kt" -> KARAOKE
            else -> RAW
        }
    }
}

@Stable
internal class TagPanel(val hands: LineHands, example: Boolean = false) {
    val anchor = PopupAnchor()
    var open by mutableStateOf(false); private set
    var page by mutableStateOf(TagPage.ALL)
    /** Where it began: back from there shuts it. */
    var root by mutableStateOf(TagPage.ALL); private set
    /** Which of the four colours. */
    var color by mutableIntStateOf(0)
    /** The colour is being taken from the film. */
    var picking by mutableStateOf(false)
    /** The tool sets what the letters come to at the end of a change. */
    var ends by mutableStateOf(false)
    /** 3.0.63: the tool sets what HYDRA is to put into the lines. */
    var tray by mutableStateOf(false)
    val hydra = HydraDesk(hands, example)
    /** 3.0.64: HYDRA's page is open, and these are its tools: with none of them open a finger on the film moves the line. */
    var stage by mutableStateOf(false)
    /** The hands it works with. */
    val now: LineHands get() = if (ends) hands.end else hands

    /** Out of what lies at [at] in the window, with what is drawn on it; [row]: a row rather than a round button. [tray]: the tool lays by what it sets, for HYDRA. */
    fun show(to: TagPage, at: Rect?, face: PopupFace?, row: Boolean = false, tray: Boolean = false) {
        if (at != null) anchor.at = at
        anchor.face = face; anchor.row = if (row) ROW_CORNER else null
        root = to; page = to; picking = false; ends = false; this.tray = tray
        hands.startsChange(0)
        open = true
    }
    fun shut() { open = false; picking = false }

    /** What a finger on the film does now. */
    val on: OnPicture get() = if (!open || page.hydra) rest else if (tray) (if (page == TagPage.COLORS && picking) OnPicture.PICK else rest) else when (page) {
        TagPage.PLACE -> OnPicture.PLACE
        TagPage.TURN -> OnPicture.TURN
        TagPage.CLIP -> OnPicture.CLIP
        TagPage.COLORS -> if (picking) OnPicture.PICK else OnPicture.NOTHING
        else -> OnPicture.NOTHING
    }

    /** And while no tool has the film to itself. */
    private val rest: OnPicture get() = if (!stage) OnPicture.NOTHING else if (hydra.way == HydraWay.SPECIAL && hydra.special?.strokes != null) OnPicture.DRAW else OnPicture.PLACE

    /** The tools that have set something in the lines meant. */
    val marks: Set<TagPage> by derivedStateOf {
        val l = hands.line
        l.places.flatMap { k -> l.groups(k).flatMap { g -> g.tags.orEmpty().filter { it.name.isNotEmpty() }.map { TagPage.of(it.name) } } }.toSet()
    }
}

/** A tool of the change's end: a page of its own, though the same tool has one for the line itself. */
private data class AtEnd(val page: TagPage)

/** What lies on a button of a plate as the panel grows out of it: its icon, which goes to the place of the way back; [starts]: of a row ([PopupAnchor.row]), how far the middle of its icon is from where it begins. */
internal class IconFace(private val icon: Painter, private val side: Dp, private val starts: Dp? = null) : PopupFace {
    override fun androidx.compose.ui.graphics.drawscope.DrawScope.draw(g: Grown, a: Rect, press: Float, t: Float, ink: Color, rows: PopupRows.Seen?) {
        val gone = 1f - smoothstep(0.26f, 0.56f, t)
        if (gone <= 0.004f) return
        val home = if (starts == null) a.center.x else if (layoutDirection == LayoutDirection.Rtl) a.right - starts.toPx() else a.left + starts.toPx()
        val to = rows?.icon(PopupRows.HEAD) ?: Offset(home, a.center.y)
        // (over a row it is on its own place for as long as the row's own is seen through the glass: never two of them side by side)
        val way = if (starts == null) smoothstep(0.02f, 0.52f, t) else smoothstep(0.22f, 0.58f, t)
        val s = side.toPx()
        val c = Offset(lerpF(home, to.x, way).coerceIn(g.rect.left + s / 2, maxOf(g.rect.left + s / 2, g.rect.right - s / 2)), lerpF(a.center.y, to.y, way).coerceIn(g.rect.top + s / 2, maxOf(g.rect.top + s / 2, g.rect.bottom - s / 2)))
        translate(c.x - s / 2, c.y - s / 2) { with(icon) { draw(Size(s, s), alpha = ink.alpha * gone, colorFilter = ColorFilter.tint(ink.copy(alpha = 1f))) } }
    }
}

/** The film the tools work on. */
internal class ToolFilm(val player: MpvPlayer, val hand: TimeHand) {
    fun play(ed: SubtitleEditor, i: Int) { val e = ed.cues.getOrNull(i)?.e ?: return; hand.plays(); player.playSpan(e.startMs, e.endMs) }
}

/** [onHydra]: to HYDRA's page; null: this is open on that page, which shows the line itself. */
@Composable
internal fun TagsPopup(vm: MainViewModel, panel: TagPanel, ui: EditorPlayerUi, film: ToolFilm?, onHydra: (() -> Unit)?, onAddFont: () -> Unit) {
    val hands = panel.hands
    val ed = hands.ed
    val seen = film != null || onHydra == null
    val chrome = LocalChrome.current
    val across = if (chrome.wide && !chrome.short) 372.dp else 348.dp
    val back = {
        if (panel.ends) { panel.ends = false; panel.picking = false; panel.page = TagPage.CHANGE }
        else if (panel.page == panel.root) panel.shut()
        else { panel.picking = false; panel.page = if (panel.page == TagPage.FONTS && panel.root != TagPage.FONT) TagPage.FONT else panel.root }
    }
    val path = remember(panel.page, panel.root, panel.ends, panel.tray) {
        when {
            panel.ends -> listOf(panel.root, TagPage.CHANGE, AtEnd(panel.page)).distinct()
            panel.tray -> listOf(InTray(panel.root), InTray(panel.page)).distinct()
            panel.page == panel.root -> listOf(panel.root)
            panel.page == TagPage.FONTS && panel.root != TagPage.FONT -> listOf(panel.root, TagPage.FONT, TagPage.FONTS)
            else -> listOf(panel.root, panel.page)
        }
    }
    // (read here, so that whatever of the panel it hangs on is heard of: read in the effect alone, the dropper was lit and the film knew
    // nothing of it, and a touch there played the film)
    val on = panel.on
    SideEffect { hands.on = on }
    // nothing to set any more: the line is shut, its format is another
    LaunchedEffect(panel) { androidx.compose.runtime.snapshotFlow { hands.lines.isEmpty() || ed.head == null }.collect { if (it) panel.shut() } }
    // what is worked on is there to be seen: the film goes to where the line is
    val i = hands.lines.firstOrNull()
    LaunchedEffect(panel.open, i) {
        if (!panel.open || film == null || i == null || !film.player.loaded) return@LaunchedEffect
        val e = ed.cues.getOrNull(i)?.e ?: return@LaunchedEffect
        // (there and not still fading, or already)
        val (comes, goes) = AssLine.fade(hands.line) ?: (0 to 0)
        val a = e.startMs + comes.coerceAtLeast(0); val b = e.endMs - goes.coerceAtLeast(0)
        val now = film.hand.shown / 1000
        if (now < a || now >= maxOf(b, a + 1)) film.hand.goToLine(if (a >= b) (e.startMs + e.endMs) / 2 else a)
    }
    // what the letters come to is seen where they have come to it
    val till = if (panel.ends) hands.change.t2 else -1
    LaunchedEffect(panel.open, i, till) {
        if (!panel.open || till < 0 || film == null || i == null || !film.player.loaded) return@LaunchedEffect
        val e = ed.cues.getOrNull(i)?.e ?: return@LaunchedEffect
        film.hand.goToLine(e.startMs + stillSeen(hands, (e.endMs - e.startMs).toInt(), till))
    }
    val trail = remember(panel) { PanelTrail(panel.anchor) }
    GlassPopup(
        visible = panel.open, anchor = panel.anchor, onDismiss = panel::shut,
        look = remember(seen, ui, chrome.start, across) { PopupLook(title = "الوسوم", dims = if (!seen) 0.16f else 0f, through = if (!seen) null else { { ui.kept() } }, clear = chrome.start) { room -> across.coerceAtMost(room.width) } }
    ) {
        BackHandler(enabled = panel.open && (panel.page != panel.root || panel.ends)) { back() }
        val scroll = rememberScrollState()
        Column {
        // with no film the line is seen on the panel itself, and the tools work on it there
        if (!seen) LineStage(vm, panel, panel.open, Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 12.dp))
        PanelPages(trail, path, { across }) { p ->
            val ends = p is AtEnd
            val tray = p is InTray
            val page = when (p) { is AtEnd -> p.page; is InTray -> p.page; else -> p as TagPage }
            val with = if (ends) hands.end else if (tray) hands.tray else hands
            val go: (TagPage) -> Unit = { to -> trail.leave(p, to); panel.page = to }
            val end: @Composable () -> Unit = { ToolEnds(ed, film, i, plays = page == TagPage.PLACE || page == TagPage.FADE || page == TagPage.CHANGE || page == TagPage.KARAOKE) }
            when (page) {
                TagPage.ALL -> AllTags(panel, scroll, film, i, onHydra?.let { h -> { panel.shut(); h() } }, go)
                TagPage.FONTS -> ToolPage(page.title, back, scrolls = false) { FontList(vm.fonts, with.font, ed.styles.map { it.font }, shown = panel.open && panel.page == TagPage.FONTS, seen = { trail.sees(p) }, onAddFont) { with.font(it) } }
                else -> ToolPage(page.title, back, end = end, of = if (ends) "في نهاية التحوّل" else if (tray || page.hydra) HYDRA else null, foot = if (tray || page.hydra) { { HydraFoot(vm, panel.hydra) } } else null) {
                    when (page) {
                        TagPage.HYDRA_PLACE -> HydraPlacePage(panel.hydra)
                        TagPage.HYDRA_LINE -> HydraLinePage(panel.hydra)
                        TagPage.HYDRA_ONLY -> HydraOnlyPage(panel.hydra)
                        TagPage.FONT -> FontTags(with, if (ends || tray) null else vm.fonts, vm::attachFont) { go(TagPage.FONTS) }
                        TagPage.COLORS -> ColorTags(vm, panel, with, film)
                        TagPage.EDGES -> EdgeTags(with, apart = tray)
                        TagPage.PLACE -> PlaceTags(hands, film)
                        TagPage.TURN -> TurnTags(with, center = !ends && !tray)
                        TagPage.CHANGE -> ChangeTags(hands, film) { to -> trail.leave(p, AtEnd(to)); panel.page = to; panel.ends = true }
                        TagPage.KARAOKE -> KaraokeTags(hands, film, i)
                        TagPage.FADE -> FadeTags(hands, film)
                        TagPage.CLIP -> ClipTags(hands)
                        TagPage.LINE -> LineFields(hands)
                        TagPage.RAW -> RawTags(hands)
                        TagPage.ALL, TagPage.FONTS -> {}
                    }
                }
            }
        }
        }
        LaunchedEffect(panel.open, path) { if (!panel.open) { kotlinx.coroutines.delay(460); scroll.scrollTo(0); trail.only(path) } }
    }
}

/** The last moment, ms from the line's beginning, at which it is still seen and [till] (0: its end) is as good as come. */
private fun stillSeen(hands: LineHands, long: Int, till: Int): Int {
    val goes = AssLine.fade(hands.line)?.second ?: 0
    return minOf(if (till <= 0) long else till, long - goes, long).minus(1).coerceAtLeast(0)
}

/** The open line as players draw it, on a grey of the film's shape: where there is no film to see it on. A touch plays it from its beginning to its end. */
@Composable
private fun LineStage(vm: MainViewModel, panel: TagPanel, shown: Boolean, modifier: Modifier) {
    val hands = panel.now
    val ed = hands.ed
    val (rx, ry) = ed.playRes
    val screen = rememberAssScreen(vm.fonts)
    val e = hands.first
    var plays by remember { mutableStateOf(false) }
    var at by remember { mutableIntStateOf(-1) }
    val long = e?.let { (it.endMs - it.startMs).toInt() } ?: 1
    // (still, it is seen whole: neither coming nor going)
    val fade = AssLine.fade(hands.line) ?: (0 to 0)
    val rest = if (panel.ends) stillSeen(hands, long, hands.change.t2) else (fade.first + minOf(300, long / 2)).coerceIn(0, maxOf(0, long - 1))
    // (what HYDRA would make of it, while its pages are open)
    val those = ed.trial?.let { t -> hands.lines.firstOrNull()?.let { ed.cues.getOrNull(it)?.id }?.let(t::get) } ?: listOfNotNull(e)
    if (screen != null) LaunchedEffect(screen, those, ed.head) {
        val head = ed.head
        screen.script(ed.after) { com.abdulrahman.hardsubocr.core.SubFormats.toText(com.abdulrahman.hardsubocr.core.SubDoc(com.abdulrahman.hardsubocr.core.SubFormat.ASSA, head?.toString(), null, those.filter { drawable(it, hands.style, ry, hands::named) }), "") }
    }
    LaunchedEffect(plays, shown) {
        if (!shown) plays = false
        if (!plays) { at = -1; return@LaunchedEffect }
        val from = androidx.compose.runtime.withFrameMillis { it }
        while (true) { val t = (androidx.compose.runtime.withFrameMillis { it } - from).toInt(); if (t >= long) break; at = t }
        plays = false
    }
    val high = if (LocalChrome.current.short) 130.dp else 190.dp
    Box(modifier, contentAlignment = Alignment.Center) {
        Box(Modifier.heightIn(max = high).aspectRatio(rx.toFloat() / ry).clip(RoundedCornerShape(16.dp)).drawBehind { drawRect(FILM_GREY) }) {
            if (screen != null && e != null) {
                SideEffect { screen.goesOn(plays, 16) }
                AssLines(screen, Modifier.matchParentSize()) { e.startMs + if (at >= 0) at else rest }
                if (hands.on == OnPicture.NOTHING || hands.on == OnPicture.PICK) Box(Modifier.matchParentSize().tapped("معاينة السطر", 16.dp) { plays = !plays })
                else HandsOnPicture(screen, hands, Modifier.matchParentSize(), { plays = !plays }, { if (at >= 0) at else rest }) { null }
            }
        }
    }
}

/** The film with its controls: seen whole while a panel is open, and its controls too where there is room for both. */
internal fun EditorPlayerUi.kept(): Kept? {
    val film = lies ?: return null
    val deck = (if (onStage) stageDeck else place.deck)?.takeIf { it.isAttached }?.let { Rect(it.localToRoot(Offset.Zero), Size(it.size.width.toFloat(), it.size.height.toFloat())) }
    val all = if (deck == null) film else Rect(minOf(film.left, deck.left), minOf(film.top, deck.top), maxOf(film.right, deck.right), maxOf(film.bottom, deck.bottom))
    return Kept(film, all)
}

/** At the end of a tool's head: the last step taken back, and the line played. */
@Composable
private fun ToolEnds(ed: SubtitleEditor, film: ToolFilm?, i: Int?, plays: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { ed.undo() }, enabled = ed.canUndo, modifier = Modifier.size(38.dp)) { Icon(AppIcons.Undo, "تراجع", Modifier.size(20.dp)) }
        if (plays && film != null && i != null) IconButton(onClick = { film.play(ed, i) }, enabled = film.player.loaded, modifier = Modifier.size(38.dp)) { Icon(AppIcons.Play, "معاينة السطر", Modifier.size(20.dp)) }
    }
}

// ---------------------------------------------------------------------------- all of them

@Composable
private fun AllTags(panel: TagPanel, scroll: ScrollState, film: ToolFilm?, i: Int?, onHydra: (() -> Unit)?, onGo: (TagPage) -> Unit) {
    val hands = panel.hands
    val ed = hands.ed
    val scheme = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxWidth()) {
    // (under a film, on a small phone, there may be less room than they would take: they come closer first, all of them seen at once)
    val each = ((maxHeight - 120.dp) / TOOLS.size).coerceIn(46.dp, TOOL_HIGH)
    Column(Modifier.fillMaxWidth().verticalScroll(scroll).padding(8.dp)) {
        // what they work on
        Row(Modifier.fillMaxWidth().height(38.dp).padding(start = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            val words = hands.words
            Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                if (words != null) {
                    Label("المحدد", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = scheme.primary)
                    Spacer(Modifier.width(6.dp))
                    Text(Words.apart(words.replace('\n', ' ')), Modifier.weight(1f, fill = false), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    IconButton(onClick = { hands.wholeLine() }, modifier = Modifier.size(30.dp)) { Icon(Icons.Filled.Close, "السطر كله", Modifier.size(15.dp), tint = scheme.onSurfaceVariant) }
                } else Label(if (hands.lines.size > 1) Words.lines(hands.lines.size) else "السطر كله", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = scheme.primary)
            }
            ToolEnds(ed, film, i, plays = true)
        }
        val names = rememberLabels(TOOLS.flatMap { r -> r.map { it.second } }, 12.sp, FontWeight.Medium)
        for ((k, row) in TOOLS.withIndex()) {
            if (k > 0) Spacer(Modifier.height(6.dp))
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for ((icon, name, what) in row) when (what) {
                    is AssProp -> TagTool(icon, name, names, on = hands.over(what).let { it != null && it != 0.0 }, high = each) { hands.flag(what) }
                    is TagPage -> TagTool(icon, name, names, on = null, marked = what in panel.marks, to = what, high = each) { onGo(what) }
                    else -> TagTool(icon, name, names, on = null, enabled = hands.hasTags, high = each) { hands.bare() }
                }
            }
        }
        if (onHydra != null) { Spacer(Modifier.height(4.dp)); PanelRow(EditorTool(AppIcons.Hydra, HYDRA, value = "تدرّج وتحوّل ووظائف للوحات", opens = ToolOpens.PAGE)) { onHydra() } }
    }
    }
}
private val TOOL_HIGH = 58.dp

private val TOOLS: List<List<Triple<ImageVector, String, Any?>>> = listOf(
    listOf(Triple(AppIcons.Bold, "عريض", AssProp.BOLD), Triple(AppIcons.Italic, "مائل", AssProp.ITALIC), Triple(AppIcons.Underline, "تسطير", AssProp.UNDERLINE), Triple(AppIcons.Strikeout, "يتوسطه خط", AssProp.STRIKEOUT)),
    listOf(Triple(AppIcons.Font, "الخط", TagPage.FONT), Triple(AppIcons.Palette, "الألوان", TagPage.COLORS), Triple(AppIcons.Edges, "الحد والظل", TagPage.EDGES), Triple(AppIcons.Place, "الموضع", TagPage.PLACE)),
    listOf(Triple(AppIcons.Turn, "الدوران", TagPage.TURN), Triple(AppIcons.Fade, "التلاشي", TagPage.FADE), Triple(AppIcons.Clip, "الاقتصاص", TagPage.CLIP), Triple(AppIcons.Change, "التحوّل", TagPage.CHANGE)),
    listOf(Triple(AppIcons.Mic, "كاريوكي", TagPage.KARAOKE), Triple(AppIcons.Layers, "خصائص السطر", TagPage.LINE), Triple(AppIcons.Braces, "نص الوسوم", TagPage.RAW), Triple(AppIcons.NoTags, "إزالة الوسوم", null))
)

/** A tool of the tags: its icon over its name; [on]: what is set at a touch is set; [marked]: something of it is in the line. */
@Composable
internal fun RowScope.TagTool(
    icon: ImageVector, name: String, names: LabelSet, on: Boolean?, marked: Boolean = false, enabled: Boolean = true, to: Any? = null, high: Dp = TOOL_HIGH,
    /** Where it is in the window, for what opens out of it. */ onPlace: ((Rect) -> Unit)? = null, onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val src = remember { MutableInteractionSource() }
    val haptic = LocalHapticFeedback.current
    // what its icon and its name leave above and below them
    val air = ((high - 44.dp) / 2).coerceIn(1.dp, 7.dp)
    val lit by animateFloatAsState(if (on == true) 1f else 0f, Motion.quick(), label = "tagOn")
    val ink = lerp(LocalContentColor.current, scheme.primary, lit)
    MadeAtTheTouch(src, to)
    Column(
        Modifier
            .weight(1f)
            .then(if (onPlace == null) Modifier else Modifier.onGloballyPositioned { if (it.isAttached) onPlace(it.boundsInRoot()) })
            .pressScale(src)
            .drawBehind { if (lit > 0f) drawRoundRect(scheme.primary.copy(alpha = 0.17f * lit), cornerRadius = CornerRadius(17.dp.toPx())) }
            .panelPress(src, 17.dp, rest = 0.055f)
            .clickable(interactionSource = src, indication = null, enabled = enabled, role = if (on == null) Role.Button else Role.Switch) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); onClick() }
            .then(if (on == null) Modifier else Modifier.semantics { toggleableState = if (on) ToggleableState.On else ToggleableState.Off })
            .alpha(if (enabled) 1f else 0.38f)
            .heightIn(min = high)
            .fillMaxHeight()
            .padding(horizontal = 3.dp, vertical = air),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.rowGoes(to).size(21.dp), tint = ink)
            if (marked) Box(Modifier.size(34.dp, 21.dp).drawBehind { drawCircle(scheme.primary, 2.6.dp.toPx(), Offset(size.width - 2.6.dp.toPx(), 3.dp.toPx())) })
        }
        Spacer(Modifier.height(if (high < 54.dp) 2.dp else 5.dp))
        val wide = if (to == null) 0f else remember(names, name) { names.wide(name) }
        // (one line each, all of one size; two only where the phone's text is set large)
        Label(name, Modifier.rowSays(to, 12f, wide) { names.scale }, color = ink, fontSize = 12.sp, fontWeight = FontWeight.Medium, align = TextAlign.Center, lines = if (LocalDensity.current.fontScale > 1.16f) 2 else 1, among = names)
    }
}

// ---------------------------------------------------------------------------- the letters

/** A number of the letters, by its wheel. */
@Composable
private fun PropRow(hands: LineHands, p: AssProp, name: String, names: LabelSet?, step: Double, range: ClosedFloatingPointRange<Double>, unit: String = "", places: Int = 2, each: Dp = 7.dp, major: Int = 10, wide: Dp = 84.dp) =
    RulerRow(name, names, hands.over(p), step, range, hands::holds, { hands.number(p, it, held = true) }, rest = hands.rest(p), unit = unit, places = places, each = each, major = major, wide = wide) { hands.asStyle(listOf(p)) }

@Composable
private fun FontTags(hands: LineHands, fonts: com.abdulrahman.hardsubocr.data.FontShelf?, onAttach: (String, Boolean) -> Unit, onFonts: () -> Unit) {
    if (fonts != null) FontRow(hands.font, fonts, TagPage.FONTS, onAttach, onOpen = onFonts)
    val names = rememberLabels(remember { listOf("الحجم", "التباعد", "التحجيم الأفقي", "التحجيم الرأسي") }, 13.sp, FontWeight.Medium)
    Column(Modifier.fillMaxWidth()) {
        PropRow(hands, AssProp.SIZE, "الحجم", names, 1.0, 1.0..2000.0, wide = 104.dp)
        PropRow(hands, AssProp.SCALE_X, "التحجيم الأفقي", names, 1.0, 1.0..2000.0, unit = "%", wide = 104.dp)
        PropRow(hands, AssProp.SCALE_Y, "التحجيم الرأسي", names, 1.0, 1.0..2000.0, unit = "%", wide = 104.dp)
        PropRow(hands, AssProp.SPACING, "التباعد", names, 0.5, -200.0..500.0, wide = 104.dp)
    }
}

@Composable
private fun ColorTags(vm: MainViewModel, panel: TagPanel, hands: LineHands, film: ToolFilm?) {
    val k = panel.color
    ColorTabs(AssWords.COLORS, (0..3).map { hands.colorOver(it) }, k) { panel.color = it }
    val now = hands.colorOver(k) ?: hands.look.color(k)
    val used = remember(vm.editor.head, vm.usedColors) { (vm.usedColors + vm.editor.styles.flatMap { listOf(it.primary, it.outline, it.shadow, it.secondary) }).distinct().take(24) }
    SideEffect { hands.picks = { c -> hands.holds(); hands.color(k, com.abdulrahman.hardsubocr.core.AssColor.withAlpha(c, com.abdulrahman.hardsubocr.core.AssColor.alpha(now)), held = true); vm.colorUsed(c); panel.picking = false } }
    ColorPicker(
        now, used, onHold = hands::holds, onColor = { hands.color(k, it, held = true) },
        // (a colour is taken from a picture that stands still)
        film = if (film == null) null else FromFilm(panel.picking) { panel.picking = !panel.picking; if (panel.picking && !film.player.paused) film.player.pause() }
    )
    // (kept among those used before once it has been left as it is for a while)
    LaunchedEffect(now, panel.open) { if (panel.open && hands.over(AssProp.COLORS[k]) != hands.rest(AssProp.COLORS[k])) { kotlinx.coroutines.delay(1_200); vm.colorUsed(now) } }
}

@Composable
private fun EdgeTags(hands: LineHands, /** A border and a shadow of two measures may be wished for here. */ apart: Boolean = false) {
    var two by remember { mutableStateOf(hands.laid.any { it.name in setOf("xbord", "ybord", "xshad", "yshad") }) }
    if (apart) Segmented(listOf(false to "بُعد واحد", true to "أفقي ورأسي"), two, small = true) { two = it }
    if (apart && two) {
        val sides = rememberLabels(remember { listOf("الحد أفقيًا", "الحد رأسيًا", "الظل أفقيًا", "الظل رأسيًا") }, 13.sp, FontWeight.Medium)
        Column(Modifier.fillMaxWidth()) {
            PropRow(hands, AssProp.BORDER_X, "الحد أفقيًا", sides, 0.1, 0.0..200.0, wide = 96.dp); PropRow(hands, AssProp.BORDER_Y, "الحد رأسيًا", sides, 0.1, 0.0..200.0, wide = 96.dp)
            PropRow(hands, AssProp.SHADOW_X, "الظل أفقيًا", sides, 0.1, -200.0..200.0, wide = 96.dp); PropRow(hands, AssProp.SHADOW_Y, "الظل رأسيًا", sides, 0.1, -200.0..200.0, wide = 96.dp)
        }
        return
    }
    val names = rememberLabels(remember { listOf("الحد", "الظل", "التمويه", "تنعيم الحواف") }, 13.sp, FontWeight.Medium)
    Column(Modifier.fillMaxWidth()) {
        fun both(p: List<AssProp>, tag: String): (Double) -> Unit = { hands.set(p, listOf(TagLine.tag(tag, it)), held = true) }
        RulerRow("الحد", names, hands.over(AssProp.BORDER_X).takeIf { it == hands.over(AssProp.BORDER_Y) }, 0.1, 0.0..200.0, hands::holds, both(AssProp.BORDER, "bord"), rest = hands.rest(AssProp.BORDER_X), places = 2) { hands.asStyle(AssProp.BORDER) }
        RulerRow("الظل", names, hands.over(AssProp.SHADOW_X).takeIf { it == hands.over(AssProp.SHADOW_Y) }, 0.1, 0.0..200.0, hands::holds, both(AssProp.SHADOW, "shad"), rest = hands.rest(AssProp.SHADOW_X), places = 2) { hands.asStyle(AssProp.SHADOW) }
        PropRow(hands, AssProp.BLUR, "التمويه", names, 0.1, 0.0..100.0)
        PropRow(hands, AssProp.EDGES, "تنعيم الحواف", names, 1.0, 0.0..127.0, places = 0)
    }
}

// ---------------------------------------------------------------------------- its place

/** Where on the picture a line is held by: nine places, as the number pad has them. */
@Composable
internal fun AlignGrid(at: Int?, modifier: Modifier = Modifier, onPick: (Int) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val ink = LocalContentColor.current
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(
            modifier.size(126.dp, 92.dp).drawBehind { drawRoundRect(ink.copy(alpha = 0.055f), cornerRadius = CornerRadius(15.dp.toPx())); drawRoundRect(ink.copy(alpha = 0.16f), cornerRadius = CornerRadius(15.dp.toPx()), style = Stroke(1.dp.toPx())) }.padding(3.dp)
        ) {
            for (row in listOf(7, 4, 1)) Row(Modifier.weight(1f).fillMaxWidth()) {
                for (n in row..row + 2) {
                    val on = n == at
                    val lit by animateFloatAsState(if (on) 1f else 0f, Motion.quick(), label = "align")
                    Box(
                        Modifier.weight(1f).height(28.dp).clip(RoundedCornerShape(12.dp))
                            .selectable(selected = on, role = Role.RadioButton) { onPick(n) }
                            .semantics { contentDescription = AssWords.ALIGN[n - 1] }
                            .drawBehind {
                                if (lit > 0f) drawRect(scheme.primary.copy(alpha = lit))
                                // two lines of words, at the side and the height they are held by
                                val c = lerp(ink.copy(alpha = 0.42f), scheme.onPrimary, lit)
                                val col = (n - 1) % 3; val lines = (n - 1) / 3
                                val x0 = 9.dp.toPx(); val x1 = size.width - x0
                                val y = when (lines) { 0 -> size.height - 11.dp.toPx(); 1 -> size.height / 2f - 2.dp.toPx(); else -> 7.5.dp.toPx() }
                                for ((k, long) in listOf(1f, 0.62f).withIndex()) {
                                    val w = (x1 - x0) * long
                                    val x = when (col) { 0 -> x0; 1 -> (size.width - w) / 2f; else -> x1 - w }
                                    drawRoundRect(c, Offset(x, y + k * 4.dp.toPx() - 1.dp.toPx()), Size(w, 2.dp.toPx()), CornerRadius(1.dp.toPx()))
                                }
                            }
                    )
                }
            }
        }
    }
}

/** A place in the script's own measure, each of its numbers written by hand at a touch. */
@Composable
private fun PointCells(name: String?, p: AssPoint, modifier: Modifier = Modifier, onPoint: (AssPoint) -> Unit) {
    val ink = LocalContentColor.current
    Row(modifier.fillMaxWidth().height(36.dp).drawBehind { drawRoundRect(ink.copy(alpha = 0.055f), cornerRadius = CornerRadius(12.dp.toPx())) }.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (name != null) Label(name, Modifier.weight(1f), fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = ink.copy(alpha = 0.72f))
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Row(if (name == null) Modifier.weight(1f) else Modifier.width(140.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("X", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = ink.copy(alpha = 0.5f))
                NumberCell("أفقي", p.x, "", 1, -100_000.0..100_000.0, Modifier.weight(1f), ink) { onPoint(p.copy(x = it)) }
                Text("Y", fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = ink.copy(alpha = 0.5f))
                NumberCell("رأسي", p.y, "", 1, -100_000.0..100_000.0, Modifier.weight(1f), ink) { onPoint(p.copy(y = it)) }
            }
        }
    }
}

@Composable
private fun PlaceTags(hands: LineHands, film: ToolFilm?) {
    val ed = hands.ed
    val l = hands.line
    val e = hands.first ?: return
    val at = hands.anchor() ?: return
    val way = AssLine.move(l)
    val kind = if (way != null) 2 else if (AssLine.pos(l) != null) 1 else 0
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        AlignGrid(AssLine.align(l, hands.style)) { n -> hands.holds(); ed.align(hands.lines, n) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Segmented(listOf(0 to "تلقائي", 1 to "ثابت", 2 to "متحرك"), kind, small = true) { k ->
                hands.holds()
                hands.whole { x, y ->
                    val own = AssLine.anchor(x, ed.styleOf(y), y.info, ed.playRes)
                    when (k) {
                        0 -> AssLine.place(x, null)
                        1 -> AssLine.place(x, own)
                        else -> { val by = ed.playRes.first * 0.18; AssLine.moves(x, AssLine.move(x) ?: AssMove(own, own.copy(x = Math.round(own.x + if (own.x < ed.playRes.first / 2.0) by else -by).toDouble()))) }
                    }
                }
            }
            if (way == null) PointCells(null, at) { p -> hands.holds(); hands.whole { x, _ -> AssLine.place(x, p) } }
            else {
                PointCells("من", way.from) { p -> hands.holds(); hands.whole { x, _ -> AssLine.move(x)?.let { AssLine.moves(x, it.copy(from = p)) } ?: x } }
                PointCells("إلى", way.to) { p -> hands.holds(); hands.whole { x, _ -> AssLine.move(x)?.let { AssLine.moves(x, it.copy(to = p)) } ?: x } }
            }
        }
    }
    if (way != null) {
        val long = (e.endMs - e.startMs).toInt().coerceAtLeast(1)
        val always = way.t1 == 0 && way.t2 == 0
        val a = if (always) 0 else way.t1; val b = if (always) long else way.t2
        fun put(from: Int, to: Int) = hands.whole(held = true) { x, _ -> AssLine.move(x)?.let { AssLine.moves(x, if (from <= 0 && to >= long) it.copy(t1 = 0, t2 = 0) else it.copy(t1 = from, t2 = to.coerceAtLeast(from))) } ?: x }
        LineSpan(SpanShape.CHANGES, long, a, b, "بداية الحركة" to "نهايتها", a to b, hands::holds, ::put, ::put, film = { film?.let { ((ed.playheadMs ?: 0L) - e.startMs).toInt() } })
    }
    ToolNote(if (film == null) null else if (way == null) "اسحب السطر على الفيديو، وبإصبعين يتغيّر حجمه وزاويته." else "اسحب بداية الحركة أو نهايتها على الفيديو، أو ما بينهما لنقلهما معًا.")
}

/** A word on how a tool is used, under it. */
@Composable
internal fun ToolNote(text: String?, warns: Boolean = false) {
    if (text != null) Text(text, Modifier.padding(horizontal = 6.dp), fontSize = 12.sp, lineHeight = 17.sp, color = if (warns) Amber.ink else MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun TurnTags(hands: LineHands, center: Boolean) {
    Segmented(listOf(false to "على الشاشة", true to "في العمق"), hands.leans, small = true) { hands.leans = it }
    Column(Modifier.fillMaxWidth()) {
        if (!hands.leans) {
            val names = rememberLabels(remember { listOf("الزاوية", "الميل الأفقي", "الميل الرأسي") }, 13.sp, FontWeight.Medium)
            PropRow(hands, AssProp.TURN_Z, "الزاوية", names, 1.0, -720.0..720.0, unit = "°", major = 15)
            PropRow(hands, AssProp.SHEAR_X, "الميل الأفقي", names, 0.05, -10.0..10.0)
            PropRow(hands, AssProp.SHEAR_Y, "الميل الرأسي", names, 0.05, -10.0..10.0)
        } else {
            val names = rememberLabels(remember { listOf("حول الأفقي", "حول الرأسي") }, 13.sp, FontWeight.Medium)
            PropRow(hands, AssProp.TURN_X, "حول الأفقي", names, 1.0, -720.0..720.0, unit = "°", major = 15)
            PropRow(hands, AssProp.TURN_Y, "حول الرأسي", names, 1.0, -720.0..720.0, unit = "°", major = 15)
        }
        val at = if (center) AssLine.origin(hands.line) else null
        if (at != null) Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { PointCells("مركز الدوران", at) { p -> hands.holds(); hands.whole { x, _ -> AssLine.turnsAt(x, p) } } }
            Back(true, "مركز الدوران: القيمة الأصلية") { hands.holds(); hands.whole { x, _ -> AssLine.turnsAt(x, null) } }
        }
    }
}

// ---------------------------------------------------------------------------- its time, and what of it is seen

@Composable
private fun FadeTags(hands: LineHands, film: ToolFilm?) {
    val e = hands.first ?: return
    val long = (e.endMs - e.startMs).toInt().coerceAtLeast(1)
    val whole = hands.line.first("fad", "fade")
    val f = AssLine.fade(hands.line) ?: (0 to 0)
    val a = f.first.coerceIn(0, long); val b = f.second.coerceIn(0, long)
    fun put(x: Int, y: Int) = hands.whole(held = true) { l, _ -> AssLine.faded(l, x, y) }
    LineSpan(
        SpanShape.FADES, long, a, (long - b).coerceAtLeast(a), "الظهور" to "الاختفاء", f, hands::holds, { x, y -> put(x, long - y) }, { x, y -> put(x, y) },
        film = { film?.let { ((hands.ed.playheadMs ?: 0L) - e.startMs).toInt() } }
    )
    if (whole != null && AssLine.fade(hands.line) == null) ToolNote("في السطر تلاشٍ متعدد المراحل (\u2066\\fade\u2069)، يُحرَّر من «نص الوسوم»، ويحلّ محله ما تضبطه هنا.", warns = true)
}

/** The tools whose values a change may lead to. */
private val CHANGED = listOf(Triple(AppIcons.Font, "الخط", TagPage.FONT), Triple(AppIcons.Palette, "الألوان", TagPage.COLORS), Triple(AppIcons.Edges, "الحد والظل", TagPage.EDGES), Triple(AppIcons.Turn, "الدوران", TagPage.TURN))

@Composable
private fun ChangeTags(hands: LineHands, film: ToolFilm?, onGo: (TagPage) -> Unit) {
    val e = hands.first ?: return
    val many = hands.changes.size
    val c = hands.change
    val new = hands.which >= many
    // which of them, and one more
    if (many > 0) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        for (k in 0 until many) NumberChip("${k + 1}", "التحوّل ${k + 1}", k == hands.which) { hands.startsChange(k) }
        NumberChip("+", "تحوّل جديد", new) { hands.startsChange(many) }
    }
    val long = (e.endMs - e.startMs).toInt().coerceAtLeast(1)
    val always = c.t1 == 0 && c.t2 == 0
    val a = if (always) 0 else c.t1.coerceIn(0, long); val b = if (always) long else c.t2.coerceIn(a, long)
    fun put(from: Int, to: Int) = hands.changed(held = true) { if (from <= 0 && to >= long) it.copy(t1 = 0, t2 = 0) else it.copy(t1 = from.coerceAtLeast(0), t2 = to.coerceAtLeast(from)) }
    LineSpan(SpanShape.CHANGES, long, a, b, "البداية" to "النهاية", a to b, hands::holds, ::put, ::put, film = { film?.let { ((hands.ed.playheadMs ?: 0L) - e.startMs).toInt() } }, accel = c.accel)
    RulerRow("التسارع", null, c.accel, 0.05, 0.05..20.0, hands::holds, { v -> hands.changed(held = true) { it.copy(accel = v) } }, rest = 1.0, places = 2, major = 20)
    val names = rememberLabels(remember { CHANGED.map { it.second } }, 12.sp, FontWeight.Medium)
    val used = c.tags.map { TagPage.of(it.name) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for ((icon, name, to) in CHANGED) TagTool(icon, name, names, on = null, marked = to in used, to = AtEnd(to)) { onGo(to) }
    }
    ToolNote("يبدأ السطر بشكله الحالي، ويصل في نهاية التحوّل إلى ما تضبطه في هذه الأدوات.")
    if (!new) PanelRow(EditorTool(Icons.Filled.Close, "إزالة التحوّل")) { hands.unchanged() }
}

/** One of several things of a kind, by its number. */
@Composable
private fun NumberChip(sign: String, name: String, on: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val lit by animateFloatAsState(if (on) 1f else 0f, Motion.quick(), label = "numberChip")
    Box(
        Modifier.size(42.dp, 32.dp).tapped(name, 16.dp, restLight = 0.055f, onClick = onClick).drawBehind { if (lit > 0f) drawRoundRect(scheme.primary.copy(alpha = 0.2f * lit), cornerRadius = CornerRadius(16.dp.toPx())) },
        contentAlignment = Alignment.Center
    ) { Text(sign, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = lerp(LocalContentColor.current, scheme.primary, lit)) }
}

@Composable
private fun ClipTags(hands: LineHands) {
    val c = AssLine.clip(hands.line)
    Segmented(listOf(false to "داخل المستطيل", true to "خارج المستطيل"), c?.inverse == true, enabled = c != null, small = true) { out -> hands.holds(); hands.whole { l, _ -> AssLine.clip(l)?.let { AssLine.clipped(l, it.copy(inverse = out)) } ?: l } }
    if (c != null && c.drawing == null) {
        PointCells("الزاوية العليا", AssPoint(c.x1.toDouble(), c.y1.toDouble())) { p -> hands.holds(); hands.whole { l, _ -> AssLine.clipped(l, c.copy(x1 = p.x.toInt(), y1 = p.y.toInt())) } }
        PointCells("الزاوية السفلى", AssPoint(c.x2.toDouble(), c.y2.toDouble())) { p -> hands.holds(); hands.whole { l, _ -> AssLine.clipped(l, c.copy(x2 = p.x.toInt(), y2 = p.y.toInt())) } }
    }
    if (c == null) ToolNote("اسحب حواف المستطيل على الفيديو: لا يظهر من السطر إلا ما بداخله.")
    else {
        if (c.drawing != null) ToolNote("الاقتصاص هنا شكل مرسوم، ويُحرَّر من «نص الوسوم».")
        PanelRow(EditorTool(Icons.Filled.Close, "إزالة الاقتصاص")) { hands.holds(); hands.whole { l, _ -> AssLine.clipped(l, null) } }
    }
}

// ---------------------------------------------------------------------------- the line itself

@Composable
private fun LineFields(hands: LineHands) {
    val ed = hands.ed
    val e = hands.first ?: return
    val info = e.info ?: com.abdulrahman.hardsubocr.core.CueInfo()
    val s = hands.style
    val names = rememberLabels(remember { listOf("الطبقة", "الهامش الأيسر", "الهامش الأيمن", "الهامش الرأسي") }, 13.sp, FontWeight.Medium)
    fun own(m: String?): Int = m?.trim()?.toIntOrNull() ?: 0
    fun set(f: (com.abdulrahman.hardsubocr.core.CueInfo) -> com.abdulrahman.hardsubocr.core.CueInfo) = ed.reinfo(hands.lines, hands.key, f)
    Column(Modifier.fillMaxWidth()) {
        RulerRow("الطبقة", names, info.layer.toDouble(), 1.0, 0.0..9999.0, hands::holds, { v -> set { it.copy(layer = v.toInt()) } }, rest = 0.0, places = 0, wide = 104.dp)
        // (a line's own margin of 0 is its style's)
        RulerRow("الهامش الأيسر", names, (own(info.marginL).takeIf { it != 0 } ?: s.marginL).toDouble(), 1.0, 0.0..9999.0, hands::holds, { v -> set { it.copy(marginL = if (v.toInt() == s.marginL) "0" else "${v.toInt()}") } }, rest = s.marginL.toDouble(), places = 0, wide = 104.dp)
        RulerRow("الهامش الأيمن", names, (own(info.marginR).takeIf { it != 0 } ?: s.marginR).toDouble(), 1.0, 0.0..9999.0, hands::holds, { v -> set { it.copy(marginR = if (v.toInt() == s.marginR) "0" else "${v.toInt()}") } }, rest = s.marginR.toDouble(), places = 0, wide = 104.dp)
        RulerRow("الهامش الرأسي", names, (own(info.marginV).takeIf { it != 0 } ?: s.marginV).toDouble(), 1.0, 0.0..9999.0, hands::holds, { v -> set { it.copy(marginV = if (v.toInt() == s.marginV) "0" else "${v.toInt()}") } }, rest = s.marginV.toDouble(), places = 0, wide = 104.dp)
    }
    SwitchRow("تعليق", "سطر يبقى في الملف ولا يظهر على الفيديو", info.isComment) { on -> hands.holds(); set { it.copy(isComment = on) } }
}
