package com.abdulrahman.hardsubocr.core

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 3.0.59: a style of an Advanced Sub Station Alpha script, with the fields, the defaults, the limits and the writing of
 * Aegisub 3.5.1 (src/ass_style.cpp; BSD, © Rodrigo Braz Monteiro). The colours are as the format has them: 0xAABBGGRR, and
 * the alpha the other way round from everybody's: 0 opaque, 255 not seen at all ([AssColor]).
 */
data class AssStyle(
    val name: String = "Default",
    val font: String = "Arial",
    val size: Double = 48.0,
    val primary: Int = 0x00FFFFFF,
    val secondary: Int = 0x000000FF,
    val outline: Int = 0x00000000,
    val shadow: Int = 0x00000000,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val underline: Boolean = false,
    val strikeout: Boolean = false,
    val scaleX: Double = 100.0,
    val scaleY: Double = 100.0,
    val spacing: Double = 0.0,
    val angle: Double = 0.0,
    val border: Int = OUTLINE,
    val outlineWidth: Double = 2.0,
    val shadowDepth: Double = 2.0,
    /** By the number pad: 1 to 3 at the bottom, 4 to 6 in the middle, 7 to 9 at the top. */
    val alignment: Int = 2,
    val marginL: Int = 10,
    val marginR: Int = 10,
    val marginV: Int = 10,
    /** The font's character set; [AUTO_DIRECTION]: the direction of a line by its own letters (libass alone knows it). */
    val encoding: Int = 1
) {
    /** The «Style:» line. */
    override fun toString(): String = buildString(160) {
        append("Style: ").append(clean(name)).append(',').append(clean(font)).append(',').append(number(size))
        for (c in intArrayOf(primary, secondary, outline, shadow)) append(',').append(AssColor.style(c))
        for (f in booleanArrayOf(bold, italic, underline, strikeout)) append(',').append(if (f) "-1" else "0")
        for (d in doubleArrayOf(scaleX, scaleY, spacing, angle)) append(',').append(number(d))
        append(',').append(border).append(',').append(number(outlineWidth)).append(',').append(number(shadowDepth))
        for (n in intArrayOf(alignment, marginL, marginR, marginV, encoding)) append(',').append(n)
    }

    companion object {
        const val FORMAT = Assa.STYLE_FORMAT
        /** [border]: a border and a shadow; a box behind the text; one box behind the whole line, of the shadow's colour (libass alone). */
        const val OUTLINE = 1
        const val BOX = 3
        const val SHADOW_BOX = 4
        const val AUTO_DIRECTION = -1

        val MARGINS = -9999..99999

        /** A comma ends a field: it cannot be written in one. */
        fun clean(text: String): String = text.replace(',', ';').replace('\n', ' ').replace('\r', ' ').trim()

        /** The character sets a style can say its font is in, as Aegisub lists them (AssStyle::GetEncodings). */
        val ENCODINGS = listOf(AUTO_DIRECTION, 0, 1, 2, 77, 128, 129, 130, 134, 136, 161, 162, 163, 177, 178, 186, 204, 222, 238, 255)

        /** The order of the fields where a script does not say it. */
        private val FIELDS = FORMAT.substringAfter(':').split(',').map { it.trim().lowercase(Locale.ROOT) }

        /** The names of a «Format:» line's fields. */
        fun fields(line: String): List<String>? =
            if (!line.trimStart().startsWith("format:", true)) null else line.substringAfter(':').split(',').map { it.trim().lowercase(Locale.ROOT) }

        /**
         * A «Style:» line, its fields in the order of [fields] (the script's own «Format:»); what is missing or cannot be read has the
         * default. Null: not a style.
         */
        fun parse(line: String, fields: List<String>? = null, ssa: Boolean = false): AssStyle? {
            val t = line.trim()
            if (!t.startsWith("style:", true)) return null
            val v = t.substring(6).split(',').map { it.trim() }
            val at = HashMap<String, String>()
            for ((k, f) in (fields ?: FIELDS).withIndex()) v.getOrNull(k)?.let { at[f] = it }
            val name = at["name"]?.trimStart('*')?.trim() ?: return null
            val d = AssStyle()
            fun num(f: String, or: Double) = at[f]?.toDoubleOrNull()?.takeIf { it.isFinite() } ?: or
            fun int(f: String, or: Int) = at[f]?.let { it.toIntOrNull() ?: it.toDoubleOrNull()?.takeIf(Double::isFinite)?.toInt() } ?: or
            fun flag(f: String) = int(f, 0) != 0
            fun color(or: Int, vararg f: String) = f.firstNotNullOfOrNull { at[it] }?.let(AssColor::parse) ?: or
            val align = int("alignment", 2)
            return AssStyle(
                name = name, font = at["fontname"]?.ifEmpty { null } ?: d.font, size = num("fontsize", d.size),
                primary = color(d.primary, "primarycolour", "primarycolor"), secondary = color(d.secondary, "secondarycolour", "secondarycolor"),
                // (the older format has the colour of the border in its back colour; its third one nobody reads: Aegisub, libass)
                outline = if (ssa) color(d.outline, "backcolour", "backcolor") else color(d.outline, "outlinecolour", "outlinecolor"), shadow = color(d.shadow, "backcolour", "backcolor"),
                bold = flag("bold"), italic = flag("italic"), underline = flag("underline"), strikeout = flag("strikeout"),
                scaleX = num("scalex", 100.0), scaleY = num("scaley", 100.0), spacing = num("spacing", 0.0), angle = num("angle", 0.0),
                border = int("borderstyle", OUTLINE), outlineWidth = num("outline", d.outlineWidth), shadowDepth = num("shadow", d.shadowDepth),
                alignment = if (ssa) fromSsa(align) else align.takeIf { it in 1..9 } ?: 2,
                marginL = int("marginl", 0).coerceIn(MARGINS), marginR = int("marginr", 0).coerceIn(MARGINS), marginV = int("marginv", 0).coerceIn(MARGINS),
                encoding = int("encoding", 1)
            )
        }

        /** The alignment of the older format ({\a…}, a «[V4 Styles]» section) by the number pad: AssStyle::SsaToAss. */
        fun fromSsa(a: Int): Int = when (a) { 1 -> 1; 2 -> 2; 3 -> 3; 5 -> 7; 6 -> 8; 7 -> 9; 9 -> 4; 10 -> 5; 11 -> 6; else -> 2 }

        /** A number as C's %g has it: six figures, no zeros after them. */
        fun number(d: Double): String {
            if (!d.isFinite() || d == 0.0) return "0"
            return BigDecimal(d).round(MathContext(6, RoundingMode.HALF_EVEN)).stripTrailingZeros().toPlainString()
        }

        /** A number of a tag: no more than [places] after the point, no zeros after them (float_to_string). */
        fun short(d: Double, places: Int = 3): String {
            if (!d.isFinite()) return "0"
            val s = BigDecimal(d).setScale(places, RoundingMode.HALF_EVEN).stripTrailingZeros().toPlainString()
            return if (s == "-0") "0" else s
        }
    }
}

/** The colours of a script: 0xAABBGGRR, the alpha 0 where they are opaque. */
object AssColor {
    /** &HAABBGGRR, &HBBGGRR&, H…, or a plain number, as the format's readers take it. */
    fun parse(text: String): Int? {
        val t = text.trim().trim('&')
        val hex = t.startsWith("H", true) || t.startsWith("0x", true)
        val body = if (t.startsWith("0x", true)) t.substring(2) else if (hex) t.substring(1) else t
        val digits = body.trimEnd('&').let { b -> b.takeWhile { c -> if (hex) Character.digit(c, 16) >= 0 else c.isDigit() || c == '-' } }
        if (digits.isEmpty()) return null
        return if (hex) digits.takeLast(8).toLongOrNull(16)?.toInt() else digits.toLongOrNull()?.toInt()
    }

    /** What follows a tag of a colour or an alpha: &H…&, any of it left out. */
    fun parseTag(text: String): Int? {
        val t = text.trim().dropWhile { it == '&' || it == 'H' || it == 'h' }.takeWhile { Character.digit(it, 16) >= 0 }
        return if (t.isEmpty()) null else t.takeLast(8).toLongOrNull(16)?.toInt()
    }

    fun alpha(c: Int): Int = c ushr 24
    fun red(c: Int): Int = c and 0xFF
    fun green(c: Int): Int = c shr 8 and 0xFF
    fun blue(c: Int): Int = c shr 16 and 0xFF
    fun of(r: Int, g: Int, b: Int, a: Int = 0): Int = a.coerceIn(0, 255) shl 24 or (b.coerceIn(0, 255) shl 16) or (g.coerceIn(0, 255) shl 8) or r.coerceIn(0, 255)
    fun withAlpha(c: Int, a: Int): Int = c and 0x00FFFFFF or (a.coerceIn(0, 255) shl 24)

    /** For the screen: 0xAARRGGBB, 255 opaque. */
    fun toArgb(c: Int): Int = (255 - alpha(c)) shl 24 or (red(c) shl 16) or (green(c) shl 8) or blue(c)
    fun fromArgb(c: Int): Int = of(c shr 16 and 0xFF, c shr 8 and 0xFF, c and 0xFF, 255 - (c ushr 24))

    fun style(c: Int): String = "&H%08X".format(Locale.ROOT, c)
    /** For a tag of a colour: &HBBGGRR&. */
    fun tag(c: Int): String = "&H%06X&".format(Locale.ROOT, c and 0x00FFFFFF)
    fun alphaTag(a: Int): String = "&H%02X&".format(Locale.ROOT, a.coerceIn(0, 255))

    /** #RRGGBB, as everybody writes a colour. */
    fun hex(c: Int): String = "%02X%02X%02X".format(Locale.ROOT, red(c), green(c), blue(c))
    /** RRGGBB with or without its #, or RGB; the alpha of [was] stays. Null: not a colour (yet). */
    fun fromHex(text: String, was: Int = 0): Int? {
        val t = text.trim().trimStart('#')
        if (t.any { Character.digit(it, 16) < 0 }) return null
        val d = when (t.length) { 6 -> t; 3 -> t.map { "$it$it" }.joinToString(""); else -> return null }.toInt(16)
        return of(d shr 16, d shr 8 and 0xFF, d and 0xFF, alpha(was))
    }
}

/**
 * What an ASS script has before its lines: its information, its styles and whatever else is there, kept as it was written.
 * Only what is changed is written anew.
 */
class AssHead private constructor(private val lines: List<Line>) {
    /** [style]: of a «Style:» line. */
    private class Line(val text: String, val style: AssStyle? = null)

    val styles: List<AssStyle> = lines.mapNotNull { it.style }

    /** The style of that name; of two the last, as the players take it; else one that differs in large and small letters alone. */
    fun style(name: String): AssStyle? = styles.lastOrNull { it.name == name } ?: styles.lastOrNull { it.name.equals(name, true) }

    /** A key of «[Script Info]». */
    fun info(key: String): String? {
        var here = false
        for (l in lines) {
            val t = l.text.trim()
            if (t.startsWith('[')) { here = t.equals(INFO, true); continue }
            if (here && !t.startsWith(';') && !t.startsWith("!:")) {
                val colon = t.indexOf(':')
                if (colon > 0 && t.substring(0, colon).trim().equals(key, true)) return t.substring(colon + 1).trim()
            }
        }
        return null
    }

    private fun whole(key: String): Int = info(key)?.let { v -> Regex("^-?\\d+").find(v)?.value?.toIntOrNull() } ?: 0

    /** The script's own resolution, what is not said worked out as the players do it (libass: 384×288 when nothing is). */
    val playRes: Pair<Int, Int> get() {
        val x = whole("PlayResX"); val y = whole("PlayResY")
        return when {
            x <= 0 && y <= 0 -> 384 to 288
            y <= 0 && x == 1280 -> x to 1024
            y <= 0 -> x to maxOf(1, x * 3 / 4)
            x <= 0 && y == 1024 -> 1280 to y
            x <= 0 -> maxOf(1, y * 4 / 3) to y
            else -> x to y
        }
    }
    /** The script says its resolution itself. */
    val hasPlayRes: Boolean get() = whole("PlayResX") > 0 && whole("PlayResY") > 0
    val layoutRes: Pair<Int, Int>? get() = (whole("LayoutResX") to whole("LayoutResY")).takeIf { it.first > 0 && it.second > 0 }

    /** The same head with [key] set to [value]; null: without it. */
    fun withInfo(key: String, value: String?): AssHead {
        val out = lines.toMutableList()
        var from = -1; var to = -1
        for ((k, l) in lines.withIndex()) {
            val t = l.text.trim()
            if (t.equals(INFO, true)) { from = k; to = k + 1; continue }
            if (from < 0) continue
            if (t.startsWith('[')) break
            val colon = t.indexOf(':')
            if (!t.startsWith(';') && colon > 0 && t.substring(0, colon).trim().equals(key, true)) {
                if (value == null) out.removeAt(k) else out[k] = Line("$key: $value")
                return AssHead(out)
            }
            if (t.isNotEmpty()) to = k + 1
        }
        if (value == null) return this
        if (from < 0) { out.add(0, Line(INFO)); out.add(1, Line("$key: $value")); out.add(2, Line("")) } else out.add(to, Line("$key: $value"))
        return AssHead(out)
    }

    /** The same head with these styles, in this order; a style that was there as it is keeps its line as it was written. */
    fun withStyles(next: List<AssStyle>): AssHead {
        if (next == styles) return this
        val first = lines.indexOfFirst { it.style != null }
        val section = lines.indexOfFirst { it.text.trim().equals(STYLES, true) }
        // a script whose styles have another order of fields: all of them are written in the usual one
        val format = lines.indexOfFirst { it.text.trimStart().startsWith("format:", true) && AssStyle.fields(it.text)?.contains("fontname") == true }
        val usual = format >= 0 && AssStyle.fields(lines[format].text) == AssStyle.fields(AssStyle.FORMAT)
        val kept = if (usual) lines.filter { it.style != null }.toMutableList() else mutableListOf()
        val made = next.map { s -> kept.firstOrNull { it.style == s }?.also { kept.remove(it) } ?: Line(s.toString(), s) }
        val out = ArrayList<Line>()
        when {
            first >= 0 -> for ((k, l) in lines.withIndex()) {
                if (k == format && !usual) out.add(Line(AssStyle.FORMAT)) else if (l.style == null) out.add(l)
                if (k == first) out.addAll(made)
            }
            section >= 0 -> {
                val at = if (format > section) format else section
                for ((k, l) in lines.withIndex()) {
                    out.add(if (k == format && !usual) Line(AssStyle.FORMAT) else l)
                    if (k == at) { if (format < section) out.add(Line(AssStyle.FORMAT)); out.addAll(made) }
                }
            }
            else -> {
                val events = lines.indexOfFirst { it.text.trim().equals(EVENTS, true) }.let { if (it < 0) lines.size else it }
                out.addAll(lines.subList(0, events))
                if (out.isNotEmpty() && out.last().text.isNotBlank()) out.add(Line(""))
                out.add(Line(STYLES)); out.add(Line(AssStyle.FORMAT)); out.addAll(made); out.add(Line(""))
                out.addAll(lines.subList(events, lines.size))
            }
        }
        return AssHead(out)
    }

    override fun toString(): String = lines.joinToString("\n") { it.text }

    companion object {
        private const val INFO = "[Script Info]"
        private const val STYLES = "[V4+ Styles]"
        private const val EVENTS = "[Events]"

        fun parse(text: String): AssHead {
            val out = ArrayList<Line>()
            var here = false
            var fields: List<String>? = null
            for (l in text.replace("\r\n", "\n").replace('\r', '\n').split('\n')) {
                val t = l.trim()
                if (t.startsWith('[')) here = t.equals(STYLES, true)
                else if (here && t.startsWith("format:", true)) fields = AssStyle.fields(t)
                out.add(Line(l, if (here) AssStyle.parse(l, fields) else null))
            }
            return AssHead(out)
        }

        /** Of a subtitle that has none: what Subtitle Edit writes for it, as it is written. */
        fun usual(title: String): AssHead = parse(Assa.headerTemplate(title))

        /**
         * Of a subtitle that comes to have styles in this app, over a film [w] by [h] points (0: not known): its resolution is the
         * film's, and [style] is measured by it. «YCbCr Matrix: None»: the colours are shown as they are chosen.
         */
        fun fresh(title: String, w: Int, h: Int, style: AssStyle): AssHead {
            val (x, y) = if (w > 0 && h > 0) w to h else 1920 to 1080
            return parse(
                "[Script Info]\n; This is an Advanced Sub Station Alpha v4+ script.\nTitle: ${title.replace('\n', ' ')}\nScriptType: v4.00+\nWrapStyle: 0\n" +
                    "ScaledBorderAndShadow: yes\nYCbCr Matrix: None\nPlayResX: $x\nPlayResY: $y\n\n[V4+ Styles]\n${AssStyle.FORMAT}\n$style\n\n[Events]\n${Assa.EVENTS_FORMAT}"
            )
        }

        const val COPY = " - نسخة"
        /** A name no style has yet: [name], or «name - نسخة», «name - نسخة (2)»… */
        fun free(name: String, taken: (String) -> Boolean): String {
            if (!taken(name)) return name
            val copy = "$name$COPY"
            if (!taken(copy)) return copy
            var k = 2
            while (taken("$copy ($k)")) k++
            return "$copy ($k)"
        }
    }
}

/**
 * A script's first style, in a script [high] points high: letters [em] high, drawn as the player of this app draws them, and where it
 * has them: [foot] from the lower edge. (Whoever has set them up there, over the film's own lines, say, has them there here too.)
 */
fun AssStyle.Companion.usual(em: Double, high: Int, foot: Int = foot(high)) = AssStyle(
    // (a size here is a letter's whole height, from the top of the highest to the foot of the lowest: 1.117 of an em in Arial)
    size = Math.round(em * 1.117).toDouble(), bold = true, outlineWidth = Math.round(em * 0.065 * 10) / 10.0, shadowDepth = Math.round(em * 0.055 * 10) / 10.0,
    shadow = AssColor.of(0, 0, 0, 0x73), secondary = 0x0000FFFF, marginL = side(high), marginR = side(high), marginV = foot
)
private fun side(high: Int) = Math.round(high * 0.055).toInt()
private fun foot(high: Int) = Math.round(high * 0.06).toInt()

/**
 * 3.0.60: the style with its lines at [n] of the number pad, in a script [high] points high. Its margins are its own and stay — but for
 * the one its lines have because the player's were set up ([usual]), which is a distance from the lower edge: until 3.0.59 a line put to
 * the top stood as far from that, hardly over the middle. From another edge it is the usual one; back on the row the style had when its
 * page was opened ([was]) it is that style's again.
 */
fun AssStyle.at(n: Int, high: Int, was: AssStyle? = null): AssStyle = when {
    was != null && was.raised(high) && marginV == foot(high) && row(n) == row(was.alignment) -> copy(alignment = n, marginV = was.marginV)
    raised(high) && row(n) != row(alignment) -> copy(alignment = n, marginV = foot(high))
    else -> copy(alignment = n)
}
private fun AssStyle.raised(high: Int) = marginL == marginR && marginL == side(high) && marginV > high / 8
private fun row(n: Int) = (n - 1) / 3

/** The vertical margin of a line of this style that a tag of its own puts at [n], [own] what it has of its own now (0: its style's): as [at] has it, there and back. */
fun AssStyle.marginAt(n: Int, own: Int, high: Int): Int = when {
    !raised(high) -> own
    row(n) != row(alignment) -> if (own == 0) foot(high) else own
    else -> if (own == foot(high)) 0 else own
}

/** The measures of a style for a script of another resolution (resolution_resampler.cpp, resample_style); [ry]: up and down, [rx]: across. */
fun AssStyle.scaled(rx: Double, ry: Double): AssStyle = if (rx == 1.0 && ry == 1.0) this else copy(
    size = (size * ry).let { if (it >= 20) it.roundToInt().toDouble() else Math.round(it * 10) / 10.0 },
    outlineWidth = Math.round(outlineWidth * ry * 100) / 100.0, shadowDepth = Math.round(shadowDepth * ry * 100) / 100.0,
    spacing = Math.round(spacing * ry * 100) / 100.0,
    marginL = (marginL * rx).roundToInt(), marginR = (marginR * rx).roundToInt(), marginV = (marginV * ry).roundToInt()
)

/** The styles of any file that has some: a script (of either version), or a storage of styles as Aegisub keeps them (.sty). */
class AssStylesFile(val styles: List<AssStyle>, /** The measure they are in, how high the picture is; null: the file does not say. */ val high: Int?) {
    companion object {
        fun parse(text: String): AssStylesFile {
            val clean = text.trimStart('\uFEFF')
            val out = ArrayList<AssStyle>()
            var fields: List<String>? = null
            var old = false
            for (l in clean.lineSequence()) {
                val t = l.trim()
                when {
                    t.startsWith('[') -> { old = t.equals("[V4 Styles]", true); fields = if (old) SSA else null }
                    t.startsWith("format:", true) -> AssStyle.fields(t)?.takeIf { "fontname" in it }?.let { fields = it }
                    else -> AssStyle.parse(t, fields, old)?.let(out::add)
                }
            }
            // (of two of one name the players take the last)
            return AssStylesFile(
                out.reversed().distinctBy { it.name }.reversed(),
                if (clean.contains("[Script Info]", true)) AssHead.parse(clean).playRes.second else SAID.find(clean)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it > 0 }
            )
        }
        private val SSA = "name fontname fontsize primarycolour secondarycolour tertiarycolour backcolour bold italic borderstyle outline shadow alignment marginl marginr marginv alphalevel encoding".split(' ')

        // ---------------------------------------------------------------- 3.0.62: storages taken in and given out
        //
        // Aegisub's storage (src/ass_style_storage.cpp) is a file of «Style:» lines, and nothing in it says what picture they were
        // measured on: their numbers go into any script as they are. A line that is no style it passes over, and so does Subtitle Edit: a
        // storage of this app says its measure in one.

        private val SAID = Regex("^\\s*;\\s*PlayResY:\\s*(\\d{1,5})\\s*$", RegexOption.MULTILINE)
        /** A storage as Aegisub has it in its catalog, of styles measured on a picture [high] points high. */
        fun sty(styles: List<AssStyle>, high: Int): String = "; PlayResY: $high\n" + styles.joinToString("") { "$it\n" }
        /** A script of these styles and no lines: what Aegisub's «Import from script» and Subtitle Edit take styles from. */
        fun script(title: String, styles: List<AssStyle>, w: Int, h: Int): String = AssHead.fresh(title, w, h, styles.first()).withStyles(styles).toString() + "\n"

        /** The heights films are worked on at, and that of a script that does not say its own. */
        private val USUAL = intArrayOf(288, 480, 720, 1080)
        /** A line's letters by the height of the picture: from small to large, and about the middle of what people take. */
        private val SEEN = 0.035..0.11
        private const val MIDDLE = 0.065
        /**
         * How high the picture is that styles were measured on, where their file does not say: as high as that of the script that is open
         * ([own]: the numbers stay as they are, as in Aegisub), where letters of their size are of a usual size on it; else the usual
         * height on which they are nearest to one.
         */
        fun madeFor(styles: List<AssStyle>, own: Int): Int {
            val size = styles.map { it.size * it.scaleY / 100 }.filter { it > 0 }.sorted().let { it.getOrNull(it.size / 2) } ?: return own
            if (size / own in SEEN) return own
            return USUAL.minByOrNull { kotlin.math.abs(kotlin.math.ln(size / it / MIDDLE)) }!!
        }

        /**
         * [more] beside those of [all]: one that is there as it is already is not put there twice; another of a name that is taken comes in
         * the place of the one that has it ([instead]), or under a name of its own. Two of [more] of one name stay two.
         */
        fun joined(all: List<AssStyle>, more: List<AssStyle>, instead: Boolean): List<AssStyle> {
            val had = all.mapTo(HashSet()) { it.name }
            val l = all.toMutableList()
            for (s in more) {
                if (l.any { it.copy(name = s.name) == s && (it.name == s.name || !instead && it.name.startsWith(s.name + AssHead.COPY)) }) continue
                val at = l.indexOfLast { it.name == s.name }
                if (at >= 0 && instead && had.remove(s.name)) l[at] = s
                else l.add(s.copy(name = AssHead.free(s.name) { n -> l.any { it.name == n } }))
            }
            return l
        }
    }
}
