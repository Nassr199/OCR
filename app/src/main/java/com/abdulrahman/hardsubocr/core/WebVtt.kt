package com.abdulrahman.hardsubocr.core

import java.util.Locale
import kotlin.math.abs

/**
 * 3.0.36: WebVTT (.vtt — what the streaming services serve) as Subtitle Edit reads and writes it:
 * libse SubtitleFormats/WebVTT.cs (Subtitle Edit 5, source of 2026-12-07), ported method by method,
 * each named after the one it follows, with Subtitle Edit's default settings (X-TIMESTAMP-MAP used,
 * a time scale of 90000, lines of the same text not merged, its nine cue positions).
 *
 * - [load]: the header kept (the WEBVTT line, STYLE, REGION and the notes before the first cue), each
 *   cue's times (with or without hours), its settings kept raw ([CueInfo.style]) and as an alignment
 *   tag ({\an8}) before its text, its region; cues of the same times at the same height made one;
 * - [toText]: the header, each cue with its settings (the raw ones while its alignment is unchanged),
 *   SubRip's <font color> as colour classes, what is not a tag escaped;
 * - [removeNativeFormatting]: on changing to another format, the classes of <c.…> as <i>, <b> and
 *   <font color> by the header's STYLE blocks, the voice, ruby and time tags removed.
 *
 * With [AutoCaptions] (WebVttAutoCaptionsCleaner): YouTube's rolling auto-captions made one cue per line.
 */
object WebVtt {
    const val NAME = "WebVTT"
    private const val NL = "\n"

    private val TIME_CODES = Regex("^-?\\d+:-?\\d+:-?\\d+\\.-?\\d+\\s*-->\\s*-?\\d+:-?\\d+:-?\\d+\\.-?\\d+")
    private val TIME_CODES_MIDDLE = Regex("^-?\\d+:-?\\d+\\.-?\\d+\\s*-->\\s*-?\\d+:-?\\d+:-?\\d+\\.-?\\d+")
    private val TIME_CODES_SHORT = Regex("^-?\\d+:-?\\d+\\.-?\\d+\\s*-->\\s*-?\\d+:-?\\d+\\.-?\\d+")
    private val TIME_CODES_END_SHORT = Regex("^-?\\d+:-?\\d+:-?\\d+\\.-?\\d+\\s*-->\\s*-?\\d+:-?\\d+\\.-?\\d+")
    private val SHORT_ARROW = Regex("-->\\s*")
    private val REMOVE_C_TAGS = Regex("</?c([a-zA-Z._\\-\\d%#]*)>")
    private val REMOVE_TIME_CODES = Regex("<\\d+:\\d+:\\d+\\.\\d+>")
    private val TAGS_PLUS_WHITE_SPACE = Regex("(\\{\\\\an\\d\\})[\\s\\r\\n]+")
    private val CUE_LINE = Regex("::cue\\(([a-zA-Z._\\-\\d%#]*)\\)\\s*\\{")

    /** DefaultColorClasses, in Subtitle Edit's order. */
    val DEFAULT_COLOR_CLASSES: Map<String, Int> = linkedMapOf(
        "white" to 0xFFFFFF, "lime" to 0x00FF00, "cyan" to 0x00FFFF, "red" to 0xFF0000, "yellow" to 0xFFFF00,
        "green" to 0x00FF00, "magenta" to 0xFF00FF, "blue" to 0x0000FF, "black" to 0x000000
    )

    private val KNOWN_LANGUAGES = setOf("arabic", "hebrew", "simplifiedchinese", "traditionalchinese", "thai", "korean", "Japanese", "hungarian", "czech", "vietnamese")

    /** SubtitleSettings.WebVttCueAn1 … WebVttCueAn9 (index 0 unused). */
    private val CUE_AN = arrayOf("", "position:20%", "", "position:80%", "position:20% line:50%", "line:50%", "position:80% line:50%", "position:20% line:20%", "line:20%", "position:80% line:20%")

    private const val TIMESCALE = 90000L

    class Loaded(val header: String?, val entries: List<SubEntry>, val errorCount: Int)

    // ------------------------------------------------------------------ LoadSubtitle

    private class P(var start: Long, var end: Long) {
        var text = ""
        var style: String? = null
        var region: String? = null
    }

    /** WebVTT.LoadSubtitle. */
    fun load(lines: List<String>): Loaded {
        var errorCount = 0
        val paragraphs = ArrayList<P>()
        var p: P? = null
        var positionInfo = ""
        var hadEmptyLine = false
        var numbers = 0
        var addSeconds = 0.0
        var noteOn = false
        var styleOn = false
        var regionOn = false
        val header = StringBuilder()
        header.append("WEBVTT").append(NL)
        header.append(NL)
        for (index in lines.indices) {
            val line = lines[index]
            var next = ""
            var isNextTimeCode = false
            if (index < lines.size - 1) {
                next = lines[index + 1]
                isNextTimeCode = next.contains("-->")
            }
            if (index == 0 && line.startsWith("WEBVTT")) {
                header.setLength(0)
                header.append(line).append(NL)
                header.append(NL)
                continue
            }
            if (index > 0 && lines[index - 1].isEmpty() && (line == "NOTE" || line.startsWith("NOTE "))) {
                noteOn = true
                if (paragraphs.isEmpty()) { header.append(NL); header.append(NL) }
            } else if ((line == "STYLE" || line.startsWith("STYLE ")) && paragraphs.isEmpty()) {
                styleOn = true
                header.append(NL); header.append(NL)
            } else if ((line == "REGION" || line.startsWith("REGION ")) && paragraphs.isEmpty()) {
                regionOn = true
                header.append(NL); header.append(NL)
            }
            if (styleOn && line.isNotEmpty()) { header.append(line).append(NL); continue }
            if (regionOn && line.isNotEmpty()) { header.append(line).append(NL); continue }
            if (noteOn && line.isNotEmpty()) {
                if (paragraphs.isEmpty()) header.append(line).append(NL)
                continue
            }
            if (index > 1) {
                if (line.startsWith("X-TIMESTAMP-MAP=", true) && line.indexOf("MPEGTS:", ignoreCase = true) > 0) {
                    addSeconds = xTimeStampSeconds(line)
                    continue
                }
                if (line == "WEBVTT") continue // badly formatted web vtt file
            }
            noteOn = false
            styleOn = false
            regionOn = false
            var s = line
            val isTimeCode = line.contains("-->")
            if (isTimeCode && TIME_CODES_MIDDLE.containsMatchIn(s)) s = "00:$s" // start is without hours, end is with hours
            if (isTimeCode && TIME_CODES_SHORT.containsMatchIn(s)) s = "00:" + SHORT_ARROW.replaceFirst(s, "--> 00:")
            if (isTimeCode && TIME_CODES_END_SHORT.containsMatchIn(s)) s = SHORT_ARROW.replaceFirst(s, "--> 00:") // start has hours, end is without hours
            val cur = p
            if (isNextTimeCode && isNumber(s) && cur != null && cur.text.isNotEmpty()) {
                numbers++
            } else if (index == 1 && s.startsWith("X-TIMESTAMP-MAP=", true) && s.indexOf("MPEGTS:", ignoreCase = true) > 0) {
                addSeconds = xTimeStampSeconds(s)
            } else if (isTimeCode && TIME_CODES.containsMatchIn(s.trimStart())) {
                if (cur != null) {
                    cur.text = cur.text.trimEnd()
                    paragraphs.add(cur)
                }
                p = try {
                    val parts = s.trimStart().replace("-->", "@").split('@').filter { it.isNotEmpty() }
                    val np = P(timeCodeFromString(parts[0]), timeCodeFromString(parts[1]))
                    np.start += (addSeconds * 1000).toLong()
                    np.end += (addSeconds * 1000).toLong()
                    positionInfo = positionInfo(s)
                    np.style = positionInfoRaw(s)
                    np.region = region(s)
                    np
                } catch (e: RuntimeException) {
                    errorCount++
                    null
                }
                hadEmptyLine = false
            } else if (cur != null && hadEmptyLine &&
                (TIME_CODES_MIDDLE.containsMatchIn(next) || TIME_CODES_SHORT.containsMatchIn(next) || TIME_CODES_END_SHORT.containsMatchIn(next) || TIME_CODES.containsMatchIn(next))
            ) {
                // can both be number or an "identifier" which can be text
                numbers++
            } else if (cur != null) {
                val text = positionInfo + line.trim()
                if (text.isEmpty()) hadEmptyLine = true
                cur.text += text + NL
                positionInfo = ""
            }
        }
        p?.let { it.text = it.text.trimEnd(); paragraphs.add(it) }

        if (paragraphs.size > 3 && numbers >= paragraphs.size - 1 && lines[0] == "WEBVTT FILE") {
            // Subtitle Edit hands this to «WebVTT File with#» (cue numbers kept); read here as plain WebVTT
        }
        for (q in paragraphs) {
            q.text = escapeDecodeText(q.text)
            q.text = removeWeirdRepeatingHeader(q.text)
        }
        // YouTube's auto-generated captions (per-word time codes, rolling up) as one cue per spoken line
        if (AutoCaptions.isAutoCaptions(paragraphs)) AutoCaptions.clean(paragraphs)
        // consecutive cues of identical times are rows of one subtitle — where they sit together on the screen
        var i = paragraphs.size - 2
        while (i >= 0) {
            val current = paragraphs[i]
            val nextP = paragraphs[i + 1]
            if (current.start == nextP.start && current.end == nextP.end && current.region == nextP.region && isSameVerticalPlacement(current.style, nextP.style)) {
                if (current.text != nextP.text) current.text = current.text + NL + nextP.text
                paragraphs.removeAt(i + 1)
            }
            i--
        }
        val h = header.toString().replace(NL + NL, NL).trim()
        return Loaded(
            header = h.ifEmpty { null },
            entries = paragraphs.map { q -> SubEntry(q.start, q.end, q.text, CueInfo(style = q.style?.ifEmpty { null }, region = q.region?.ifEmpty { null }).takeIf { it != CueInfo() }) },
            errorCount = errorCount
        )
    }

    /** WebVttAutoCaptionsCleaner. */
    private object AutoCaptions {
        private val WORD_TIME_CODE = Regex("<\\d+:\\d+:\\d+\\.\\d+>")
        private val C_TAG = Regex("</?c[^>]*>")
        private val POSITION_TAG = Regex("^\\{\\\\an\\d\\}")
        private const val MAX_BRIDGE_MS = 100

        fun isAutoCaptions(ps: List<P>): Boolean {
            if (ps.size < 4) return false
            var withWordTimeCodes = 0
            var bridges = 0
            for (p in ps) {
                if (WORD_TIME_CODE.containsMatchIn(p.text)) withWordTimeCodes++
                else if (p.end - p.start <= MAX_BRIDGE_MS) bridges++
            }
            return withWordTimeCodes >= 3 && bridges >= 2 && withWordTimeCodes * 4 >= ps.size
        }

        fun clean(ps: MutableList<P>) {
            val cleaned = ArrayList<P>(ps.size)
            var previousLines = listOf<String>()
            for (p in ps) {
                val lines = plainLines(p.text)
                val newLines = lines.filter { it !in previousLines }
                // what this cue showed: the next carries exactly these lines over as its top lines
                previousLines = lines
                if (newLines.isEmpty()) continue
                p.text = newLines.joinToString(NL)
                p.style = "" // the raw "align:start position:0%" the position tag came from
                cleaned.add(p)
            }
            ps.clear(); ps.addAll(cleaned)
        }

        private fun plainLines(text: String): List<String> {
            if (text.isEmpty()) return emptyList()
            var stripped = WORD_TIME_CODE.replace(text, "")
            stripped = C_TAG.replace(stripped, "")
            return SeRegex.splitToLines(stripped).map { POSITION_TAG.replace(it, "").trim() }.filter { it.isNotEmpty() }
        }
    }

    /** GetTimeCodeFromString: hh:mm:ss.mmm (what follows the end time on its line is ignored). */
    internal fun timeCodeFromString(time: String): Long {
        val t = time.trim().split(':', '.', ' ')
        return t[0].toInt() * 3_600_000L + t[1].toInt() * 60_000L + t[2].toInt() * 1000L + t[3].toInt()
    }

    /** Utilities.IsNumber: digits (currency and percent signs around them trimmed), or digits x digits. */
    internal fun isNumber(input: String): Boolean {
        var s = input.trim('$', '£', '¥', '%', '*')
        if (s.isNotEmpty() && s.last() == '\n') s = s.dropLast(1)
        if (s.isEmpty()) return false
        var separator = -1
        for (k in s.indices) {
            if (Character.isDigit(s[k])) continue
            if (s[k] == 'x' && separator < 0) { separator = k; continue }
            return false
        }
        return separator < 0 || (separator > 0 && separator < s.length - 1)
    }

    private fun removeWeirdRepeatingHeader(input: String): String {
        var text = fixExtraSpaces(input)
        if (text.contains(NL + "WEBVTT")) {
            if (text.trimEnd().endsWith('}') && text.contains("STYLE")) text = text.substring(0, text.indexOf(NL + "WEBVTT")).trim()
        } else if (text.trimEnd().endsWith(NL + "WEBVTT")) {
            text = text.substring(0, text.lastIndexOf(NL + "WEBVTT")).trim()
        } else if (text.contains(NL + "STYLE" + NL)) {
            if (text.trimEnd().endsWith("}")) text = text.substring(0, text.indexOf(NL + "STYLE" + NL)).trim()
        }
        return text
    }

    /** StringExtensions.FixExtraSpaces: leading spaces kept; a later run of spaces is one space, or none beside a line break. */
    internal fun fixExtraSpaces(s: String): String {
        if (s.isEmpty()) return s
        val len = s.length
        var first = 0
        while (first < len && s[first] == ' ') first++
        val sb = StringBuilder(len)
        sb.append(s, 0, first)
        var k = first
        while (k < len) {
            if (s[k] != ' ') { sb.append(s[k]); k++; continue }
            val runStart = k
            while (k < len && s[k] == ' ') k++
            val before = s[runStart - 1]
            val removeAll = before == '\n' || before == '\r' || (k < len && (s[k] == '\n' || s[k] == '\r'))
            if (!removeAll) sb.append(' ')
        }
        return sb.toString()
    }

    /** GetXTimeStampSeconds: X-TIMESTAMP-MAP=LOCAL:00:00:00.000,MPEGTS:900000 → the seconds to add to every cue. */
    private fun xTimeStampSeconds(input: String): Double {
        val s = input.replace(" ", "")
        var subtractSeconds = 0.0
        var startIndex = s.indexOf("LOCAL:", ignoreCase = true)
        val localSb = StringBuilder()
        var k = startIndex + 6
        while (k < s.length) {
            val ch = s[k]
            if (Character.isDigit(ch) || ch == ':' || ch == '.') localSb.append(ch) else break
            k++
        }
        var parts = localSb.toString().split(':', '.')
        if (parts.size == 3) parts = ("00:$localSb").split(':', '.')
        if (parts.size == 4) {
            subtractSeconds = try {
                (parts[0].toInt() * 3_600_000L + parts[1].toInt() * 60_000L + parts[2].toInt() * 1000L + parts[3].toInt()) / 1000.0
            } catch (e: NumberFormatException) { throw IllegalArgumentException(e) }
        }
        startIndex = s.indexOf("MPEGTS:", ignoreCase = true)
        val tsSb = StringBuilder()
        k = startIndex + 7
        while (k < s.length) {
            val ch = s[k]
            if (ch in '0'..'9') tsSb.append(ch) else break
            k++
        }
        val number = tsSb.toString().toLongOrNull()
        if (tsSb.isNotEmpty() && number != null) {
            val seconds = number.toDouble() / TIMESCALE - subtractSeconds
            if (seconds > 0 && seconds < 90000) return seconds // max 25 hours - or wrong timescale
        }
        return 0.0
    }

    // ------------------------------------------------------------------ cue settings

    private const val ASSUMED_ROW_COUNT = 16.0
    private const val SAME_VERTICAL_MAX_PERCENT_APART = 15.0

    private fun isSameVerticalPlacement(a: String?, b: String?): Boolean {
        val p1 = verticalPositionPercent(a) ?: return true
        val p2 = verticalPositionPercent(b) ?: return true
        return abs(p1 - p2) <= SAME_VERTICAL_MAX_PERCENT_APART
    }

    private val DECIMAL = Regex("^(\\d+\\.?\\d*|\\.\\d+)$")
    private val SIGNED_DECIMAL = Regex("^[+-]?(\\d+\\.?\\d*|\\.\\d+)$")

    /** double.TryParse(…, AllowDecimalPoint, Invariant). */
    private fun dec(s: String): Double? = if (DECIMAL.matches(s)) s.toDoubleOrNull() else null

    private fun verticalPositionPercent(s: String?): Double? {
        var line = getTag(s, "line:")
        if (line.isNullOrEmpty()) return null
        line = line.trim()
        val comma = line.indexOf(',')
        if (comma >= 0) line = line.substring(0, comma).trimEnd()
        if (line.endsWith('%')) return dec(line.trimEnd('%'))
        if (!SIGNED_DECIMAL.matches(line)) return null
        val lineNumber = line.toDoubleOrNull() ?: return null
        return (if (lineNumber < 0) ASSUMED_ROW_COUNT + lineNumber else lineNumber) * 100.0 / ASSUMED_ROW_COUNT
    }

    /** GetPositionInfo: a cue's position and line as one of the nine alignments ({\an7} …), or nothing for the bottom centre. */
    internal fun positionInfo(s: String?): String {
        val pos = getTag(s, "position:")
        var line = getTag(s, "line:")
        var hAlignLeft = false
        var hAlignRight = false
        var vAlignTop = false
        var vAlignMiddle = false
        if (!pos.isNullOrEmpty() && pos.endsWith('%')) dec(pos.trimEnd('%'))?.let { number ->
            if (number < 25) hAlignLeft = true else if (number > 75) hAlignRight = true
        }
        if (!line.isNullOrEmpty()) {
            line = line.trim()
            if (line.endsWith('%')) {
                dec(line.trimEnd('%'))?.let { number ->
                    if (number < 25) vAlignTop = true else if (number < 75) vAlignMiddle = true
                }
            } else {
                dec(line)?.let { number ->
                    if (number >= 0 && number <= 7) vAlignTop = true // positive numbers indicate top down
                    else if (number > 7 && number < 11) vAlignMiddle = true
                }
            }
        }
        if (hAlignLeft) return if (vAlignTop) "{\\an7}" else if (vAlignMiddle) "{\\an4}" else "{\\an1}"
        if (hAlignRight) return if (vAlignTop) "{\\an9}" else if (vAlignMiddle) "{\\an6}" else "{\\an3}"
        if (vAlignTop) return "{\\an8}"
        if (vAlignMiddle) return "{\\an5}"
        return ""
    }

    /** GetPositionInfoRaw: the cue's settings as written, from the first of line: align: position: size:. */
    internal fun positionInfoRaw(s: String): String {
        val list = listOf("line:", "align:", "position:", "size:").map { s.indexOf(it) }.filter { it >= 0 }
        if (list.isEmpty()) return ""
        return s.substring(list.min())
    }

    internal fun region(s: String): String? = getTag(s, "region:")

    internal fun removeCueSetting(s: String, tag: String): String {
        if (s.isEmpty()) return s
        val pos = s.indexOf(tag)
        if (pos < 0) return s
        val end = s.indexOf(' ', pos)
        val result = if (end < 0) s.substring(0, pos) else s.removeRange(pos, end + 1)
        return result.trim()
    }

    private fun getTag(s: String?, tag: String): String? {
        if (s == null) return null
        val pos = s.indexOf(tag)
        if (pos >= 0) {
            var v = s.substring(pos + tag.length).trim()
            var end = v.indexOf("%,")
            if (end >= 0) v = v.substring(0, end + 1)
            end = v.indexOf(' ')
            if (end >= 0) v = v.substring(0, end)
            return v
        }
        return null
    }

    // ------------------------------------------------------------------ ToText

    private fun time(ms: Long): String {
        val t = ms.coerceAtLeast(0)
        return String.format(Locale.ROOT, "%02d:%02d:%02d.%03d", t / 3_600_000, t / 60_000 % 60, t / 1000 % 60, t % 1000)
    }

    /** WebVTT.ToText. */
    fun toText(header: String?, entries: List<SubEntry>): String {
        val sb = StringBuilder()
        val own = header != null && header.startsWith("WEBVTT")
        if (own) sb.append(header!!.trim()).append(NL) else sb.append("WEBVTT").append(NL)
        sb.append(NL)
        for (p in entries) {
            var positionInfo = positionInfoFromAssTag(p)
            if (own) {
                val region = p.info?.region
                if (!region.isNullOrEmpty()) positionInfo = " region:$region $positionInfo".replace("  ", " ").trimEnd()
            }
            sb.append(time(p.startMs)).append(" --> ").append(time(p.endMs)).append(positionInfo).append(NL)
            sb.append(formatText(p.text)).append(NL)
            sb.append(NL)
        }
        return sb.toString().trim()
    }

    /** GetPositionInfoFromAssTag: the cue settings of a line, by the alignment tag its text begins with. */
    internal fun positionInfoFromAssTag(p: SubEntry): String {
        var positionInfo = CUE_AN[2]
        var currentTag: String? = null
        for (n in intArrayOf(1, 3, 4, 5, 6, 7, 8, 9)) {
            if (p.text.startsWith("{\\an$n")) { positionInfo = CUE_AN[n]; currentTag = "{\\an$n}"; break }
        }
        // the raw settings read from the file are exact; they are written again while the alignment is as it was read
        val style = p.info?.style
        if (!style.isNullOrEmpty() && positionInfoRaw(style).isNotEmpty() && positionInfo(style) == (currentTag ?: "")) {
            positionInfo = removeCueSetting(style, "region:").trim()
        }
        return (" $positionInfo").trimEnd()
    }

    /** WebVTT.FormatText: the text of a cue as written. */
    internal fun formatText(input: String): String {
        var text = Assa.removeSsaTags(input)
        text = removeRecursiveLineBreaks(text)
        text = colorHtmlToWebVtt(text)
        text = escapeEncodeText(text)
        return text
    }

    /** StringExtensions.RemoveRecursiveLineBreaks: no empty line inside a text. */
    internal fun removeRecursiveLineBreaks(input: String): String {
        val sb = StringBuilder(input.length)
        var lastBreak = false
        // (Subtitle Edit scans from the end; with "\n" alone as the break the result is the same from the start)
        for (c in input) {
            if (c == '\n') { if (lastBreak) continue; sb.append(c); lastBreak = true } else { sb.append(c); lastBreak = false }
        }
        return sb.toString()
    }

    private val HTML_COLOR = Regex("<font color=\"[a-z]*\">")
    private val HTML_COLOR2 = Regex("<font color=[a-z]*>")
    private val HTML_COLOR3 = Regex("<font color=\"#[ABCDEFabcdef\\d]*\">")
    private val HTML_COLOR4 = Regex("<font color=\"[A-Za-z]*\">")

    private fun trimQuotes(s: String) = s.trim('"').trim('\'')

    /** ColorHtmlToWebVtt: <font color="red"> → <c.red>, <font color="#ff0000"> → <c.red> (a default class near it) or <c.colorff0000>. */
    internal fun colorHtmlToWebVtt(text: String): String {
        var res = text.replace("</font>", "</c>")
        if (res.indexOf("<font") < 0) return res
        repeat(2) {
            var m = HTML_COLOR.find(res)
            while (m != null) {
                val fontString = trimQuotes("<c." + m.value.substring(13, m.value.length - 2) + ">")
                res = res.replaceRange(m.range, fontString)
                m = HTML_COLOR.find(res, minOf(m.range.first + fontString.length, res.length))
            }
            m = HTML_COLOR2.find(res)
            while (m != null) {
                val fontString = trimQuotes("<c." + m.value.substring(12, m.value.length - 1) + ">")
                res = res.replaceRange(m.range, fontString)
                m = HTML_COLOR2.find(res, minOf(m.range.first + fontString.length, res.length))
            }
            m = HTML_COLOR3.find(res)
            while (m != null) {
                val tag = m.value.substring(14, m.value.length - 2)
                var fontString = "<c.color$tag>"
                closeColor(tag)?.let { fontString = "<c.$it>" }
                fontString = trimQuotes(fontString)
                res = res.replaceRange(m.range, fontString)
                m = HTML_COLOR3.find(res, minOf(m.range.first + fontString.length, res.length))
            }
            m = HTML_COLOR4.find(res)
            while (m != null) {
                val colorName = m.value.substring(13, m.value.length - 2)
                val c = SeColor.fromString(colorName)
                // Utilities.ColorToHexWithTransparency: rrggbbaa
                val tag = "." + String.format(Locale.ROOT, "%02x%02x%02x%02x", (c shr 16) and 0xFF, (c shr 8) and 0xFF, c and 0xFF, (c ushr 24) and 0xFF)
                var fontString = "<c$tag>"
                // as in Subtitle Edit, the eight digits are read back by ColorTranslator.FromHtml (aarrggbb)
                closeColor(tag)?.let { fontString = "<c.$it>" }
                fontString = trimQuotes(fontString)
                res = res.replaceRange(m.range, fontString)
                m = HTML_COLOR4.find(res, minOf(m.range.first + fontString.length, res.length))
            }
        }
        return res
    }

    /** GetCloseColor: the default colour class within 25 of the colour on every channel. */
    private fun closeColor(tag: String): String? {
        val c = try { SeColor.fromHtml("#" + tag.trim('#', '.')) } catch (e: IllegalArgumentException) { return null }
        val r = (c shr 16) and 0xFF
        val g = (c shr 8) and 0xFF
        val b = c and 0xFF
        for ((name, v) in DEFAULT_COLOR_CLASSES) {
            if (abs(((v shr 16) and 0xFF) - r) <= 25 && abs(((v shr 8) and 0xFF) - g) <= 25 && abs((v and 0xFF) - b) <= 25) return name
        }
        return null
    }

    /** EscapeEncodeText: what is not one of WebVTT's tags or an entity is escaped. */
    internal fun escapeEncodeText(input: String): String {
        if (!input.contains('<') && !input.contains('>') && !input.contains('&')) return input
        val sb = StringBuilder(input.length)
        val max = input.length
        var i = 0
        var tagOn = false
        while (i < max) {
            val ch = input[i]
            if (ch == '<') {
                fun at(v: String) = input.startsWith(v, i, ignoreCase = true)
                if (at("<i>") || at("<b>") || at("<u>") || at("<c>") || at("<v>")) {
                    sb.append(input, i, i + 3); i += 3
                } else if (at("</")) {
                    sb.append(input, i, i + 2); i += 2; tagOn = true
                } else if (at("<ruby") || at("<font") || at("<v.") || at("<v ") || at("<c.") || at("<c ") || at("<lang.") || at("<lang ")) {
                    sb.append(ch); i++; tagOn = true
                } else {
                    sb.append("&lt;"); i++
                }
            } else if (ch == '>') {
                if (tagOn) { sb.append(ch); i++; tagOn = false } else { sb.append("&gt;"); i++ }
            } else if (ch == '&') {
                fun at(v: String) = input.startsWith(v, i, ignoreCase = true)
                val left = max - i
                if (at("&lrm;") || at("&amp;") || at("&lt;") || at("&gt;") ||
                    (left > 3 && input[i + 3] == ';' && Character.isLetter(input[i + 2]) && Character.isLetter(input[i + 1])) ||
                    (left > 4 && input[i + 4] == ';' && Character.isLetter(input[i + 3]) && Character.isLetter(input[i + 2]) && Character.isLetter(input[i + 1]))
                ) {
                    sb.append(ch); i++
                } else {
                    sb.append("&amp;"); i++
                }
            } else {
                sb.append(ch); i++
            }
        }
        return sb.toString()
    }

    internal fun escapeDecodeText(input: String): String = input.replace("&gt;", ">").replace("&lt;", "<").replace("&amp;", "&")

    // ------------------------------------------------------------------ RemoveNativeFormatting

    /** WebVTT.RemoveNativeFormatting. */
    fun removeNativeFormatting(header: String?, entries: List<SubEntry>): List<SubEntry> {
        val cueStyles = cueStyles(header)
        val italicStyles = stylesWith(cueStyles, "font-style:italic;")
        val boldStyles = stylesWith(cueStyles, "font-weight:bold;")
        val skipColor = hasOnlyDefaultTextColor(entries, cueStyles)
        return entries.map { p ->
            if (!(p.text.contains('<') || p.text.contains('&'))) return@map p
            var text = p.text.replace("&rlm;", "").replace("&lrm;", "")
            text = SeColor.htmlDecode(text)
            var match = REMOVE_C_TAGS.find(text)
            while (match != null) {
                val mi = match.range.first
                var start = mi + 1
                val styles = styles(match.value)
                val hasItalic = italicStyles.any { it in styles }
                val hasBold = boldStyles.any { it in styles }
                val colorTag = if (skipColor) null else findBestColorTagOrDefault(styles, cueStyles)
                if (hasItalic) { text = insert(text, mi, "<i>"); start += 3 }
                if (hasBold) { text = insert(text, mi, "<b>"); start += 3 }
                if (colorTag != null) {
                    val fontString = trimQuotes("<font color=\"$colorTag\">")
                    text = insert(text, mi, fontString)
                    start += fontString.length
                    text = setEndTag(text, text.indexOf("<c", mi), "</font>")
                }
                if (hasItalic) text = setEndTag(text, text.indexOf("<c", mi), "</i>")
                if (hasBold) text = setEndTag(text, text.indexOf("<c", mi), "</b>")
                match = if (start <= text.length) REMOVE_C_TAGS.find(text, start) else null
            }
            text = removeTag("v", text)
            text = removeTag("rt", text)
            text = removeTag("ruby", text)
            text = removeTag("span", text)
            text = REMOVE_C_TAGS.replace(text, "").trim()
            text = REMOVE_TIME_CODES.replace(text, "").trim()
            text = TAGS_PLUS_WHITE_SPACE.replace(text, "$1")
            p.copy(text = text)
        }
    }

    private fun insert(s: String, at: Int, what: String): String = s.substring(0, at) + what + s.substring(at)

    private fun hasOnlyDefaultTextColor(entries: List<SubEntry>, cueStyles: Map<String, String>): Boolean {
        val colors = LinkedHashSet<String>()
        fun add(c: String): Boolean = colors.none { it.equals(c, true) }.also { if (it) colors.add(c) }
        for (p in entries) {
            if (!p.text.contains("<c.")) continue
            for (m in REMOVE_C_TAGS.findAll(p.text)) {
                val colorTag = findBestColorTagOrDefault(styles(m.value), cueStyles)
                if (colorTag != null && add(colorTag) && colors.size > 1) return false
            }
        }
        return colors.size == 1 && isNearWhite(colors.first())
    }

    private fun isNearWhite(color: String): Boolean = try {
        val c = DEFAULT_COLOR_CLASSES[color] ?: SeColor.fromHtml(color)
        val r = (c shr 16) and 0xFF
        val g = (c shr 8) and 0xFF
        val b = c and 0xFF
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        min >= 200 && max - min <= 16
    } catch (e: IllegalArgumentException) { false }

    /** SetEndTag: [endTag] before the </c> that closes the <c.…> at [matchIndex]. */
    private fun setEndTag(text: String, matchIndex: Int, endTag: String): String {
        var level = 0
        var startLevel = -1
        var i = 0
        while (i < text.length - 2) {
            if (text[i] == '<') {
                if (text[i + 1] == 'c' && text[i + 2] == '.') {
                    if (i == matchIndex) startLevel = level
                    level++
                } else if (text[i + 1] == '/' && text[i + 2] == 'c') {
                    level--
                    if (startLevel == level) return insert(text, i, endTag)
                }
            }
            i++
        }
        return text + endTag
    }

    private fun stylesWith(cueStyles: Map<String, String>, searchText: String): List<String> =
        cueStyles.filter { it.value.contains(searchText, ignoreCase = true) }.keys.toList()

    /** GetCueStyles: ::cue(.name) { … } of the header's STYLE blocks, each with its content (spaces out, ended with ';'). */
    internal fun cueStyles(header: String?): Map<String, String> {
        val dic = LinkedHashMap<String, String>()
        if (header.isNullOrEmpty()) return dic
        for (match in CUE_LINE.findAll(header)) {
            val cueName = match.value.replace(" ", "").replace("::cue(", "").trimEnd('{').trimEnd(')').trimStart('.')
            val from = match.range.last + 1
            val end = header.indexOf('}', from)
            if (end > 0) {
                var content = header.substring(from, end).trim().replace(" ", "")
                if (content.isNotEmpty() && !content.endsWith(';')) content += ";"
                dic.remove(cueName)
                dic[cueName] = content
            }
        }
        return dic
    }

    private fun styles(cTag: String): List<String> = cTag.replace("<c.", "").trimEnd('>').split('.')

    private fun isHex(s: String) = s.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }

    private fun findBestColorTagOrDefault(tagsIn: List<String>, cueStyles: Map<String, String>?): String? {
        for (s in tagsIn.reversed()) {
            val l = s.lowercase(Locale.ROOT)
            if (l in DEFAULT_COLOR_CLASSES.keys) return l
            if (l.startsWith("color") && l.length > 6 && isHex(l.substring(5))) return "#" + l.substring(5) // e.g. color008000
            val css = cueStyles?.get(s)
            if (css != null) toFontColor(extractColorFromCueCss(css))?.let { return it }
        }
        return null
    }

    private fun toFontColor(cssColor: String?): String? {
        if (cssColor == null || !cssColor.startsWith("rgb", true)) return cssColor
        val start = cssColor.indexOf('(')
        if (start < 0 || !cssColor.endsWith(')')) return null
        val arr = cssColor.substring(start + 1, cssColor.length - 1).split(',')
        if (arr.size < 3 || arr.size > 4) return null
        fun byte(v: String): Int? = if (v.isNotEmpty() && v.all { it in '0'..'9' }) v.toIntOrNull()?.takeIf { it in 0..255 } else null
        val r = byte(arr[0]) ?: return null
        val g = byte(arr[1]) ?: return null
        val b = byte(arr[2]) ?: return null
        if (arr.size == 4) dec(arr[3])?.let { if (it <= 0) return null }
        return String.format(Locale.ROOT, "#%02X%02X%02X", r, g, b)
    }

    private fun extractColorFromCueCss(css: String): String? {
        if (css.isEmpty()) return null
        val colorKey = "color:"
        var idx = 0
        while (true) {
            idx = css.indexOf(colorKey, idx, ignoreCase = true)
            if (idx < 0) break
            // skip background-color: and the like
            if (idx > 0 && (Character.isLetter(css[idx - 1]) || css[idx - 1] == '-')) { idx += colorKey.length; continue }
            val start = idx + colorKey.length
            var end = css.indexOf(';', start)
            if (end < 0) end = css.length
            val value = css.substring(start, end).trim()
            if (value.isNotEmpty()) return value
            idx = end
        }
        return null
    }

    /** WebVTT.RemoveTag: the first <tag …> and every </tag>. */
    internal fun removeTag(tag: String, text: String): String {
        var res = text
        val indexOfTag = res.indexOf("<$tag ")
        if (indexOfTag >= 0) {
            val indexOfEnd = res.indexOf('>', indexOfTag)
            if (indexOfEnd > 0) {
                res = res.removeRange(indexOfTag, indexOfEnd + 1)
                res = res.replace("</$tag>", "")
            }
        }
        return res
    }
}
