package com.abdulrahman.hardsubocr.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.abdulrahman.hardsubocr.data.Settings
import com.abdulrahman.hardsubocr.ui.theme.Appearance
import com.abdulrahman.hardsubocr.ui.theme.Design
import com.abdulrahman.hardsubocr.ui.theme.ThemeMode
import com.abdulrahman.hardsubocr.ui.theme.swashTitle
import kotlin.math.max

/**
 * 3.0.26: the appearance page. 3.0.29, redone: the mode as two phones side by side — light and dark,
 * each drawn in the chosen look, the one in use ticked under it — and «automatic» to follow the phone,
 * as iOS lays it out; the look as four colour orbs (its primary, secondary and tertiary), and under
 * them the app's own parts in that look, live. A choice takes effect at once, the whole app crossfading.
 */
@Composable
internal fun AppearancePage(s: Settings) {
    val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
    val inUseDark = Appearance.dark(systemDark)
    val auto = Appearance.mode == ThemeMode.SYSTEM
    // 3.0.29: three: light, dark, and the night's true black (OLED)
    val inUse = when { !inUseDark -> 0; Appearance.black -> 2; else -> 1 }
    fun choose(k: Int) {
        val black = k == 2
        Appearance.black = black; s.themeBlack = black
        // «automatic» stays on for a dark choice (it decides which dark the night has); light turns it off
        val m = when { k == 0 -> ThemeMode.LIGHT; auto -> ThemeMode.SYSTEM; else -> ThemeMode.DARK }
        Appearance.mode = m; s.themeMode = m
    }
    SettingsCard("الوضع") {
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)) {
            listOf("فاتح", "داكن", "ليلي").forEachIndexed { k, label ->
                PhoneChoice(
                    design = Appearance.design, dark = k > 0, black = k == 2, label = label,
                    selected = inUse == k, dim = auto && k != 0,
                    modifier = Modifier.weight(1f, fill = false).width(112.dp)
                ) { choose(k) }
            }
        }
        Spacer(Modifier.height(6.dp))
        val night = if (Appearance.black) "الأسود الليلي" else "داكن"
        SwitchRow("تلقائي", if (auto) "يتبع الجوال: فاتح في النهار و$night في الليل" else "ثابت على ما اخترته فوق", auto) { on ->
            val m = if (on) ThemeMode.SYSTEM else if (inUseDark) ThemeMode.DARK else ThemeMode.LIGHT
            Appearance.mode = m; s.themeMode = m
        }
        if (Appearance.black) Hint("الليلي أسود حقيقي: الخلفية سوداء تمامًا (تُطفأ نقاطها في شاشات OLED) والبطاقات أعلى منها بدرجة، بألوان التصميم نفسها.", Modifier.padding(top = 6.dp, start = 4.dp))
    }
    SettingsCard("التصميم") {
        // 3.0.36: the orbs sized to the row: on a narrow screen (or a large display size) the five did not
        // fit, the last was squeezed, and its round ring drawn on a narrow box came out as a capsule
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            val slot = minOf(66.dp, maxWidth / Design.entries.size)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                Design.entries.forEach { d ->
                    DesignOrb(d, d == Appearance.design, inUseDark, slot) { Appearance.design = d; s.design = d }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        androidx.compose.animation.AnimatedContent(
            Triple(Appearance.design, inUseDark, Appearance.black), transitionSpec = { Motion.fadeThrough() }, label = "lookPreview"
        ) { (d, dark, black) -> LookPreview(d, dark, black) }
        Hint("ألوان الحالة (جاهز، يعمل، خطأ) واحدة في كل التصاميم لأنها تحمل معنى.", Modifier.padding(top = 10.dp, start = 4.dp))
    }
    // 3.0.39: the liquid glass, live: the bar's glass over the look's colours, to touch; how clear it is;
    // whether a touch lets light in; and the glow behind the pages that the glass bends
    SettingsCard("الزجاج السائل") {
        GlassStage(Modifier.fillMaxWidth().padding(top = 4.dp))
        Spacer(Modifier.height(12.dp))
        Segmented(
            com.abdulrahman.hardsubocr.ui.theme.GlassClarity.entries.map { it to it.title },
            Appearance.clarity
        ) { Appearance.clarity = it; s.glassClarity = it }
        Hint(Appearance.clarity.note, Modifier.padding(top = 6.dp, start = 4.dp))
        Spacer(Modifier.height(6.dp))
        SwitchRow("ضوء اللمس", "يدخل الضوء إلى الزجاج من حيث تلمسه، ثم يخبو وينتشر", Appearance.touchLight) {
            Appearance.touchLight = it; s.glassTouchLight = it
        }
    }
    SettingsCard("هالة الخلفية") {
        Segmented(
            com.abdulrahman.hardsubocr.ui.theme.Aura.entries.map { it to it.title },
            Appearance.aura
        ) { Appearance.aura = it; s.aura = it }
        Hint(
            when (Appearance.aura) {
                com.abdulrahman.hardsubocr.ui.theme.Aura.NONE -> "خلفية بلون واحد، بلا توهج."
                com.abdulrahman.hardsubocr.ui.theme.Aura.SOFT -> "توهّج خفيف بلوني التصميم في زاويتين."
                com.abdulrahman.hardsubocr.ui.theme.Aura.VIVID -> "ثلاثة توهّجات بألوان التصميم الثلاثة، يحنيها زجاج الشريط حين تمر تحته."
            },
            Modifier.padding(top = 6.dp, start = 4.dp)
        )
    }
    SettingsCard("سلاسة الحركة") { ScreenRateCard(s) }
}

/**
 * 3.0.45: the screen's refresh rate (ScreenRate.kt): the request, on or off; the display's top rate and its rate
 * now; and a measure of the frames the app itself draws in a second while something moves (a line drawn across
 * the card for a second and a half, each frame counted) — what the eye sees, on this phone.
 */
@Composable
private fun ScreenRateCard(s: Settings) {
    val scheme = MaterialTheme.colorScheme
    val view = androidx.compose.ui.platform.LocalView.current
    var readAt by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val top = androidx.compose.runtime.remember(view, readAt) { view.display?.let { ScreenRate.fastest(it).refreshRate } }
    val now = androidx.compose.runtime.remember(view, readAt) { view.display?.refreshRate }
    // the mode changes a moment after the window asks: read again then
    androidx.compose.runtime.LaunchedEffect(Appearance.highRefresh) {
        kotlinx.coroutines.delay(600)
        readAt++
    }
    SwitchRow(
        "أعلى معدل تحديث للشاشة",
        "يطلب التطبيق أعلى معدل تدعمه شاشتك ما دام ظاهرًا، فيبقى التمرير والانتقال بسلاسة شاشتك كاملة، حتى وفيديو مفتوح في المحرر. يستهلك بطارية أكثر قليلًا. أطفئه ليقرر الجوال بنفسه كما كان.",
        Appearance.highRefresh
    ) { Appearance.highRefresh = it; s.highRefresh = it }
    Spacer(Modifier.height(8.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StatTile("أعلى ما تدعمه الشاشة", top?.let { "${kotlin.math.round(it).toInt()} هرتز" } ?: "—", scheme.primary, Modifier.weight(1f))
        StatTile("معدل الشاشة الآن", now?.let { "${kotlin.math.round(it).toInt()} هرتز" } ?: "—", scheme.primary, Modifier.weight(1f))
    }
    Spacer(Modifier.height(10.dp))
    var measuring by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var measured by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<Float?>(null) }
    val sweep = androidx.compose.runtime.remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    androidx.compose.runtime.LaunchedEffect(measuring) {
        if (!measuring) return@LaunchedEffect
        val start = androidx.compose.runtime.withFrameNanos { it }
        var frames = 0
        var last = start
        while (last - start < 1_500_000_000L) {
            last = androidx.compose.runtime.withFrameNanos { it }
            frames++
            sweep.floatValue = ((last - start) / 1_500_000_000f).coerceIn(0f, 1f)
        }
        measured = if (last > start) frames * 1_000_000_000f / (last - start) else null
        sweep.floatValue = 0f
        readAt++
        measuring = false
    }
    // the moving line the measure draws (and counts): each frame a new picture, as a scroll is
    Box(
        Modifier
            .fillMaxWidth()
            .height(4.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(scheme.outlineVariant.copy(alpha = 0.35f))
            .drawBehind {
                val f = sweep.floatValue
                if (f > 0f) drawRect(scheme.primary, size = Size(size.width * f, size.height))
            }
    )
    Spacer(Modifier.height(10.dp))
    LiquidButton(
        onClick = { measured = null; measuring = true },
        enabled = !measuring,
        material = GlassMaterial.Clear,
        modifier = Modifier.fillMaxWidth()
    ) { Text(if (measuring) "جارٍ القياس…" else "قياس الإطارات أثناء الحركة") }
    val m = measured
    Hint(
        if (m != null) "رسم التطبيق ${kotlin.math.round(m).toInt()} إطارًا في الثانية أثناء الحركة على هذا الجوال" +
            (if (top != null && m < top * 0.85f) " — أقل من معدل الشاشة: الجوال لم يعطِ التطبيق معدله الأعلى (توفير الطاقة أو إعداد معدل التحديث في الجوال)." else ".")
        else "يقيس ما يراه المستخدم فعلًا: عدد الإطارات التي يرسمها التطبيق في الثانية أثناء الحركة.",
        Modifier.padding(top = 6.dp, start = 4.dp)
    )
}

/**
 * 3.0.39: the bar's glass, live, over a page in the look's colours: the kit's clear glass of the tabs
 * and its tinted main button, as clear as chosen; a touch lights them where it lands, the button swells.
 */
@Composable
private fun GlassStage(modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    val dark = isDarkScheme()
    val bar = remember { GlassTouch() }
    val button = remember { GlassTouch() }
    GlassTouchClock(bar, small = false)
    GlassTouchClock(button, small = true)
    val barParts = rememberGlassParts()
    val buttonParts = rememberGlassParts(needsSoft = false, needsWide = false)
    val clarity = Appearance.clarity
    val page = scheme.background
    val colours = listOf(scheme.primary, scheme.secondary, scheme.tertiary, scheme.primaryContainer, scheme.secondaryContainer)
    val ink = scheme.onSurface.copy(alpha = if (dark) 0.42f else 0.34f)
    val stage: androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit = {
        drawRect(page)
        // the look's colours in slanted bands, and lines of text over them, as a page under the bar
        rotate(-16f, Offset(size.width / 2f, size.height / 2f)) {
            val band = size.width * 0.13f
            for (i in -2..9) {
                drawRect(colours[((i % colours.size) + colours.size) % colours.size].copy(alpha = 0.9f), Offset(i * band * 1.55f, -size.height), Size(band, size.height * 3f))
            }
        }
        val line = 7.dp.toPx()
        val gap = 15.dp.toPx()
        var y = 16.dp.toPx()
        var k = 0
        while (y < size.height - 8.dp.toPx()) {
            val w = size.width * (0.42f + 0.38f * ((k * 37) % 10) / 10f)
            drawRoundRect(ink, Offset(size.width - 18.dp.toPx() - w, y), Size(w, line), CornerRadius(line / 2f))
            y += gap
            k++
        }
    }
    BoxWithConstraints(
        modifier
            .height(150.dp)
            .clip(RoundedCornerShape(22.dp))
    ) {
        val density = androidx.compose.ui.platform.LocalDensity.current
        val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
        val barH = 56.dp
        val gapW = 10.dp
        val barW = minOf(maxWidth - 40.dp - barH - gapW, 250.dp)
        val groupW = barW + gapW + barH
        val wPx = with(density) { maxWidth.toPx() }
        val hPx = with(density) { maxHeight.toPx() }
        val barHPx = with(density) { barH.toPx() }
        val barWPx = with(density) { barW.toPx() }
        val gapPx = with(density) { gapW.toPx() }
        val groupPx = barWPx + gapPx + barHPx
        // the bar at the start (the right in Arabic), the button after it, both in the middle
        val startX = (wPx - groupPx) / 2f
        val barC = Offset(if (rtl) wPx - startX - barWPx / 2f else startX + barWPx / 2f, hPx / 2f)
        val btnC = Offset(if (rtl) startX + barHPx / 2f else wPx - startX - barHPx / 2f, hPx / 2f)
        Box(
            Modifier
                .fillMaxSize()
                .drawBehind {
                    stage()
                    drawKitGlass(barParts, barC, Size(barWPx / 2f, barHPx / 2f), barHPx / DESIGN_HEIGHT,
                        buttonGlass(0f, page, clarity.tint, clarity.frost), page, dark, touch = bar) { stage() }
                    // Resting tab highlight pill inside the preview bar (matches the live bottom bar).
                    val pillW = (barWPx - 12.dp.toPx()) / 3f
                    val pillH = barHPx - 8.dp.toPx()
                    val firstTabX = if (rtl) barC.x + barWPx / 2f - 6.dp.toPx() - pillW / 2f
                    else barC.x - barWPx / 2f + 6.dp.toPx() + pillW / 2f
                    drawRoundRect(
                        GlassTokens.highlight(dark),
                        Offset(firstTabX - pillW / 2f, barC.y - pillH / 2f),
                        Size(pillW, pillH),
                        CornerRadius(pillH / 2f)
                    )
                    val k = 1f + 0.08f * button.press
                    val kr = barHPx / 2f * 1.08f * 1.15f
                    drawKitGlass(buttonParts, btnC, Size(barHPx / 2f * k, barHPx / 2f * k), barHPx / DESIGN_HEIGHT,
                        tintedGlass(button.press, scheme.primary), page, dark, touch = button, small = true,
                        room = androidx.compose.ui.geometry.Rect(btnC.x - kr, btnC.y - kr, btnC.x + kr, btnC.y + kr),
                        roomOptics = tintedGlass(1f, scheme.primary))
                }
                .stageTouch(barC, barWPx, barHPx, btnC, bar, button)
        )
        // the bar's icons over its glass, and the button's
        Row(
            Modifier.align(Alignment.Center).width(groupW).height(barH),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(Modifier.width(barW), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                listOf(AppIcons.Subtitles, AppIcons.EditNote, AppIcons.Tune).forEachIndexed { i, icon ->
                    Icon(icon, null, Modifier.size(24.dp), tint = if (i == 0) scheme.primary else scheme.onSurface)
                }
            }
            Spacer(Modifier.width(gapW))
            Box(Modifier.size(barH), contentAlignment = Alignment.Center) {
                Icon(AppIcons.Play, null, Modifier.size(24.dp), tint = scheme.onPrimary)
            }
        }
    }
}

/** The stage's touch: surface LIGHT on the bar, button GLOW + LIGHT on the button, fixed where the press lands. */
private fun Modifier.stageTouch(barC: Offset, barW: Float, barH: Float, btnC: Offset, bar: GlassTouch, button: GlassTouch): Modifier =
    this.pointerInput(barC, btnC, barW, barH) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val onButton = (down.position - btnC).getDistance() <= barH / 2f + 4f
            val onBar = kotlin.math.abs(down.position.x - barC.x) <= barW / 2f && kotlin.math.abs(down.position.y - barC.y) <= barH / 2f
            val t = when { onButton -> button; onBar -> bar; else -> null } ?: return@awaitEachGesture
            val c = if (onButton) btnC else barC
            if (onButton) t.buttonDown(down.position - c) else t.surfaceDown(down.position - c)
            try {
                while (true) {
                    val ch = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                    if (!ch.pressed) break
                }
            } finally {
                t.up()
            }
        }
    }

/** A phone in the look, light or dark, its name and a round mark under it (ticked when in use). */
@Composable
private fun PhoneChoice(design: Design, dark: Boolean, black: Boolean, label: String, selected: Boolean, dim: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = remember(design, dark, black) { design.scheme(dark).let { if (black) com.abdulrahman.hardsubocr.ui.theme.night(it) else it } }
    val app = MaterialTheme.colorScheme
    val src = remember { MutableInteractionSource() }
    val lift by animateFloatAsState(if (selected) 1f else 0f, Motion.soft(), label = "phoneLift")
    val ring by animateColorAsState(if (selected) app.primary else app.outlineVariant.copy(alpha = 0.6f), Motion.quick(), label = "phoneRing")
    Column(
        modifier
            .pressScale(src)
            .selectable(selected = selected && !dim, interactionSource = src, indication = null, role = Role.RadioButton, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(0.56f)
                .graphicsLayer { val k = 1f + 0.03f * lift; scaleX = k; scaleY = k }
                .clip(RoundedCornerShape(22.dp))
                .border(2.dp + 1.dp * lift, ring, RoundedCornerShape(22.dp))
                .padding(4.dp)
                .clip(RoundedCornerShape(18.dp))
                .drawBehind { drawPhone(c) }
        )
        Spacer(Modifier.height(10.dp))
        Text(swashTitle(label), style = MaterialTheme.typography.titleSmall, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
        Spacer(Modifier.height(6.dp))
        // the round mark: filled and ticked when this one is in use (faint while «automatic» chooses)
        Box(
            Modifier
                .size(24.dp)
                .clip(CircleShape)
                .background(if (selected) app.primary.copy(alpha = if (dim) 0.45f else 1f) else Color.Transparent)
                .border(2.dp, if (selected) Color.Transparent else app.outline, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            if (selected) Icon(Icons.Filled.Check, null, Modifier.size(16.dp), tint = app.onPrimary)
        }
    }
}

/** A look as a colour orb (its primary over its secondary and tertiary), its name under it. */
@Composable
private fun DesignOrb(d: Design, selected: Boolean, dark: Boolean, slot: androidx.compose.ui.unit.Dp = 66.dp, onClick: () -> Unit) {
    // every size in proportion to the slot (66 dp when there is room): the ring stays round at any width
    val k = slot / 66.dp
    val c = remember(d, dark) { d.scheme(dark) }
    val app = MaterialTheme.colorScheme
    val src = remember { MutableInteractionSource() }
    val lift by animateFloatAsState(if (selected) 1f else 0f, Motion.soft(), label = "orbLift")
    Column(
        Modifier
            .width(slot)
            .pressScale(src)
            .selectable(selected = selected, interactionSource = src, indication = null, role = Role.RadioButton, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(Modifier.size(58.dp * k), contentAlignment = Alignment.Center) {
            Box(
                Modifier
                    .size(58.dp * k)
                    .border(2.5.dp, app.primary.copy(alpha = lift), CircleShape)
            )
            Box(
                Modifier
                    .size((46.dp - 4.dp * lift) * k)
                    .clip(CircleShape)
                    .drawBehind {
                        val r = size.minDimension / 2
                        val o = Offset(size.width / 2, size.height / 2)
                        drawRect(c.surfaceContainerHigh)
                        drawArc(c.primary, 180f, 180f, true, Offset.Zero, size)
                        drawArc(c.secondary, 90f, 90f, true, Offset.Zero, size)
                        drawArc(c.tertiary, 0f, 90f, true, Offset.Zero, size)
                        drawCircle(Color.White.copy(alpha = 0.18f), r, o, style = Stroke(1.dp.toPx()))
                    },
                contentAlignment = Alignment.Center
            ) {
                if (selected) {
                    Box(
                        Modifier
                            .size(22.dp * k)
                            .graphicsLayer { scaleX = lift; scaleY = lift; alpha = lift }
                            .background(c.onPrimary.copy(alpha = 0.92f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) { Icon(Icons.Filled.Check, null, Modifier.size(15.dp * k), tint = c.primary) }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(swashTitle(d.title), style = MaterialTheme.typography.labelLarge, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium)
        Text(d.note.substringAfter(": ").substringBefore(" و"), fontSize = 10.sp, color = app.onSurfaceVariant, maxLines = 1)
    }
}

/** The app's own parts in a look: its glow, a card with a title, a progress line, a chip and a button. */
@Composable
private fun LookPreview(d: Design, dark: Boolean, black: Boolean) {
    val c = remember(d, dark, black) { d.scheme(dark).let { if (dark && black) com.abdulrahman.hardsubocr.ui.theme.night(it) else it } }
    MaterialTheme(colorScheme = c) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .drawBehind {
                    drawRect(c.background)
                    val r = size.maxDimension * 0.7f
                    drawCircle(Brush.radialGradient(listOf(c.primary.copy(alpha = if (dark) 0.26f else 0.18f), Color.Transparent), Offset(size.width * 0.9f, 0f), r), r, Offset(size.width * 0.9f, 0f))
                    drawCircle(Brush.radialGradient(listOf(c.secondary.copy(alpha = 0.14f), Color.Transparent), Offset(0f, size.height), r * 0.8f), r * 0.8f, Offset(0f, size.height))
                }
                .border(1.dp, c.outlineVariant.copy(alpha = 0.5f), RoundedCornerShape(24.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(36.dp).background(Brush.linearGradient(listOf(c.primaryContainer, c.surfaceContainerLowest)), RoundedCornerShape(11.dp)), contentAlignment = Alignment.Center) {
                    Icon(AppIcons.Subtitles, null, Modifier.size(20.dp), tint = c.primary)
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("الحلقة 12", color = c.onBackground, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text("612 ترجمة • جاهز", color = c.onSurfaceVariant, fontSize = 12.sp)
                }
                Text(
                    "Lens", color = c.onSecondaryContainer, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.background(c.secondaryContainer, RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 3.dp)
                )
            }
            Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)).background(c.surfaceContainerHighest)) {
                Box(Modifier.fillMaxWidth(0.68f).fillMaxSize().clip(RoundedCornerShape(50)).background(Brush.horizontalGradient(listOf(c.primary, c.tertiary))))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    Modifier.weight(1f).height(40.dp).background(c.primary, RoundedCornerShape(50)),
                    contentAlignment = Alignment.Center
                ) { Text("اختيار فيديو", color = c.onPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp) }
                Box(
                    Modifier.height(40.dp).border(1.dp, c.outline, RoundedCornerShape(50)).padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center
                ) { Text("منطقة الترجمة", color = c.primary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp) }
            }
        }
    }
}

/** A small phone in the look: its glow, header, the ready card, two lines, and the glass bar with its lens. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawPhone(c: ColorScheme) {
    val w = size.width
    val h = size.height
    val dark = c.background.luminance() < 0.5f
    val u = w / 100f
    drawRect(c.background)
    val r = max(w, h)
    drawCircle(Brush.radialGradient(listOf(c.primary.copy(alpha = if (dark) 0.26f else 0.2f), Color.Transparent), Offset(w * 0.9f, 0f), r * 0.55f), r * 0.55f, Offset(w * 0.9f, 0f))
    drawCircle(Brush.radialGradient(listOf(c.secondary.copy(alpha = 0.13f), Color.Transparent), Offset(0f, h * 0.8f), r * 0.5f), r * 0.5f, Offset(0f, h * 0.8f))
    // the status bar's island
    drawRoundRect(Color.Black.copy(alpha = if (dark) 0.8f else 0.85f), Offset(w * 0.38f, 3.5f * u), Size(w * 0.24f, 5.5f * u), CornerRadius(3 * u))
    // the header: the title and the mark
    drawRoundRect(c.onBackground.copy(alpha = 0.88f), Offset(w * 0.30f, 15 * u), Size(w * 0.44f, 5.5f * u), CornerRadius(3 * u))
    drawRoundRect(c.onSurfaceVariant.copy(alpha = 0.5f), Offset(w * 0.42f, 23 * u), Size(w * 0.32f, 3.2f * u), CornerRadius(2 * u))
    drawRoundRect(Brush.linearGradient(listOf(c.primaryContainer, c.surfaceContainerLowest)), Offset(w * 0.79f, 13 * u), Size(14 * u, 14 * u), CornerRadius(4 * u))
    // the ready card, its button
    val card = Offset(7 * u, 33 * u)
    val cardSize = Size(w - 14 * u, 50 * u)
    drawRoundRect(Brush.linearGradient(listOf(c.primaryContainer.copy(alpha = if (dark) 0.6f else 0.75f), c.surfaceContainer)), card, cardSize, CornerRadius(9 * u))
    drawRoundRect(c.primary.copy(alpha = 0.4f), card, cardSize, CornerRadius(9 * u), style = Stroke(0.6f * u))
    drawRoundRect(c.onSurface.copy(alpha = 0.75f), Offset(card.x + cardSize.width * 0.45f, card.y + 8 * u), Size(cardSize.width * 0.45f, 4 * u), CornerRadius(2 * u))
    drawRoundRect(c.onSurfaceVariant.copy(alpha = 0.45f), Offset(card.x + cardSize.width * 0.2f, card.y + 16 * u), Size(cardSize.width * 0.7f, 2.6f * u), CornerRadius(1.3f * u))
    drawRoundRect(c.onSurfaceVariant.copy(alpha = 0.45f), Offset(card.x + cardSize.width * 0.35f, card.y + 21 * u), Size(cardSize.width * 0.55f, 2.6f * u), CornerRadius(1.3f * u))
    drawRoundRect(c.primary, Offset(card.x + 5 * u, card.y + cardSize.height - 17 * u), Size(cardSize.width - 10 * u, 11 * u), CornerRadius(5.5f * u))
    // two lines of the list
    for (k in 0..1) {
        val y = 89 * u + k * 22 * u
        drawRoundRect(c.surfaceContainerHigh.copy(alpha = 0.9f), Offset(7 * u, y), Size(w - 14 * u, 18 * u), CornerRadius(6 * u))
        drawCircle(c.primary.copy(alpha = 0.85f), 3.2f * u, Offset(w - 14 * u, y + 9 * u))
        drawRoundRect(c.onSurface.copy(alpha = 0.55f), Offset(w * 0.3f, y + 7.5f * u), Size(w * 0.5f, 3 * u), CornerRadius(1.5f * u))
    }
    // the glass bar with its lens over the first tab (right to left), and the start button
    val bh = 13 * u
    val by = h - 7 * u - bh
    val bw = w * 0.62f
    val bx = w - 6 * u - bw
    drawRoundRect(c.surfaceContainerHighest.copy(alpha = if (dark) 0.8f else 0.85f), Offset(bx, by), Size(bw, bh), CornerRadius(bh / 2))
    drawRoundRect(Color.White.copy(alpha = if (dark) 0.2f else 0.9f), Offset(bx, by), Size(bw, bh), CornerRadius(bh / 2), style = Stroke(0.5f * u))
    drawRoundRect(c.primary.copy(alpha = 0.22f), Offset(bx + bw - 2 * u - w * 0.17f, by + 1.5f * u), Size(w * 0.17f, bh - 3 * u), CornerRadius((bh - 3 * u) / 2))
    for (k in 0..3) drawCircle(if (k == 0) c.primary else c.onSurfaceVariant.copy(alpha = 0.6f), 1.8f * u, Offset(bx + bw - 2 * u - w * 0.085f - k * (bw - 4 * u) / 4.1f, by + bh / 2))
    drawCircle(c.primary, bh * 0.62f, Offset(6 * u + bh * 0.62f, by + bh / 2))
}
