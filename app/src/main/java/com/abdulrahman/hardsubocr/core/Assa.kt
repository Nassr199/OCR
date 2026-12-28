package com.abdulrahman.hardsubocr.core

import java.util.Locale

/**
 * 3.0.36: Advanced Sub Station Alpha (.ass) as Subtitle Edit reads and writes it — libse
 * SubtitleFormats/AdvancedSubStationAlpha.cs (Subtitle Edit 5, source of 2026-12-07), ported method
 * by method, each named after the one it follows:
 *
 * - [isMine] / [load]: the header kept whole (script info, styles), every «Dialogue:» / «Comment:»
 *   event by the «Format:» line of its section, the fonts and graphics kept as the footer;
 * - [toText]: the header as it was read (Subtitle Edit's default one for a subtitle that has none),
 *   one event per line, times in centiseconds;
 * - [formatText]: SubRip's <i> <b> <u> <font> as override tags, on writing a text that has a tag;
 * - [removeNativeFormatting]: override tags as SubRip's, on changing to another format.
 *
 * Line breaks inside a text are "\n" here (Subtitle Edit's Environment.NewLine); what is written to a
 * file gets the file's own line endings afterwards.
 */
object Assa {
    const val NAME = "Advanced Sub Station Alpha"
    private const val NL = "\n"

    /** SsaStyle.DefaultAssStyleFormat. */
    const val STYLE_FORMAT =
        "Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding"

    /** new SsaStyle().ToRawAss(): Arial 20, white on a black outline of 1 with a shadow of 1, bottom centre, margins of 10. */
    const val DEFAULT_STYLE = "Style: Default,Arial,20,&H00FFFFFF,&H0000FFFF,&H00000000,&H00000000,0,0,0,0,100,100,0,0,1,1,1,2,10,10,10,1"

    const val EVENTS_FORMAT = "Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text"

    /** ToText's HeaderTemplate, with Subtitle Edit's default settings (PlayDepth and ScaledBorderAndShadow shown). */
    fun headerTemplate(title: String): String =
        "[Script Info]$NL" +
            "; This is an Advanced Sub Station Alpha v4+ script.$NL" +
            "Title: $title$NL" +
            "ScriptType: v4.00+$NL" +
            "PlayDepth: 0$NL" +
            "ScaledBorderAndShadow: Yes$NL" +
            NL +
            "[V4+ Styles]$NL" +
            STYLE_FORMAT + NL +
            DEFAULT_STYLE + NL +
            NL +
            "[Events]$NL" +
            EVENTS_FORMAT

    /** What [load] gives: the paragraphs, the header and footer, and how many event lines could not be read. */
    class Loaded(val header: String?, val footer: String?, val entries: List<SubEntry>, val errorCount: Int)

    // ------------------------------------------------------------------ IsMine

    /** SubStationAlpha.HasEvents: an «[Events]» line or an event line somewhere. */
    fun hasEvents(lines: List<String>): Boolean = lines.any { line ->
        val t = line.trim()
        t.startsWith("dialog:", true) || t.startsWith("dialogue:", true) || t.startsWith("comment:", true) || t.equals("[events]", true)
    }

    /**
     * AdvancedSubStationAlpha.IsMine: a file with events that is not Sub Station Alpha v4 (no
     * «[V4+ Styles]» and not named .ass without «[V4 Styles]») and whose events can be read; or a
     * script of styles alone, with no line yet.
     */
    fun isMine(lines: List<String>, fileName: String): Boolean {
        if (!hasEvents(lines)) return false
        val all = lines.joinToString(NL)
        if (fileName.isNotEmpty() && fileName.endsWith(".ass", true) && !all.contains("[V4 Styles]")) {
            // an .ass file is read as ASSA
        } else if (!all.contains("[V4+ Styles]")) {
            // Sub Station Alpha v4 takes it when it can read it (the same events reader)
            val ssa = load(lines)
            if (ssa.entries.size > ssa.errorCount) return false
        }
        val l = load(lines)
        if (l.entries.size > l.errorCount) return true
        return l.entries.isEmpty() && l.errorCount == 0 && isStylesOnlyScript(lines)
    }

    /** True for a file Subtitle Edit gives to Sub Station Alpha v4 (.ssa), which this app does not write. */
    fun isOldSsa(lines: List<String>, fileName: String): Boolean {
        if (!hasEvents(lines)) return false
        val all = lines.joinToString(NL)
        if (fileName.isNotEmpty() && fileName.endsWith(".ass", true) && !all.contains("[V4 Styles]")) return false
        if (all.contains("[V4+ Styles]")) return false
        val ssa = load(lines)
        return ssa.entries.size > ssa.errorCount
    }

    private fun isStylesOnlyScript(lines: List<String>): Boolean {
        var section = ""
        var hasScriptInfo = false
        var hasStyle = false
        var hasEventsFormat = false
        for (line in lines) {
            val s = line.trim()
            if (s.startsWith('[') && s.endsWith(']')) {
                section = s.lowercase(Locale.ROOT)
                hasScriptInfo = hasScriptInfo || section == "[script info]"
            } else if (section == "[v4+ styles]" && s.startsWith("Style:", true)) hasStyle = true
            else if (section == "[events]" && s.startsWith("Format:", true)) hasEventsFormat = true
        }
        return hasScriptInfo && hasStyle && hasEventsFormat
    }

    // ------------------------------------------------------------------ LoadSubtitle

    /** AdvancedSubStationAlpha.LoadSubtitle. */
    fun load(lines: List<String>): Loaded {
        var errorCount = 0
        var eventsStarted = false
        var fontsStarted = false
        var graphicsStarted = false
        val out = ArrayList<SubEntry>()
        var indexLayer = 0
        var indexStart = 1
        var indexEnd = 2
        var indexStyle = 3
        var indexActor = -1
        var indexName = 4
        var indexMarginL = 5
        var indexMarginR = 6
        var indexMarginV = 7
        var indexEffect = 8
        var indexText = 9
        var textIsTrailing = true
        var errorChars = 0
        val header = StringBuilder()
        val footer = StringBuilder()
        val textBuilder = StringBuilder()
        loop@ for (line in lines) {
            val trimmedLine = line.trim()
            if (line.isBlank() || trimmedLine.startsWith(';')) {
                // nothing
            } else if (trimmedLine.startsWith("dialog:", true) || trimmedLine.startsWith("dialogue:", true) || trimmedLine.startsWith("comment:", true)) {
                eventsStarted = true
                fontsStarted = false
                graphicsStarted = false
            }
            if (!eventsStarted && !fontsStarted && !graphicsStarted && !trimmedLine.equals("[fonts]", true) && !trimmedLine.equals("[graphics]", true)) {
                header.append(line).append(NL)
            }
            if (trimmedLine.equals("[events]", true)) {
                if (header.toString().indexOf(NL + "[events]", ignoreCase = true) < 0) {
                    val h = header.toString().trimEnd()
                    header.setLength(0)
                    header.append(h).append(NL)
                    header.append(NL)
                    header.append("[Events]").append(NL)
                }
                eventsStarted = true
                fontsStarted = false
                graphicsStarted = false
            } else if (trimmedLine.equals("[fonts]", true)) {
                eventsStarted = false
                fontsStarted = true
                graphicsStarted = false
                footer.append(NL)
                footer.append("[Fonts]").append(NL)
            } else if (trimmedLine.equals("[graphics]", true)) {
                eventsStarted = false
                fontsStarted = false
                graphicsStarted = true
                footer.append(NL)
                footer.append("[Graphics]").append(NL)
            } else if (trimmedLine.equals("[Aegisub Extradata]", true)) {
                eventsStarted = false
                fontsStarted = false
                graphicsStarted = true
                footer.append(NL)
                footer.append("[Aegisub Extradata]").append(NL)
            } else if (fontsStarted) {
                footer.append(line).append(NL)
            } else if (graphicsStarted) {
                footer.append(line).append(NL)
            } else if (eventsStarted) {
                if (line.length > 10 && trimmedLine.startsWith("format:", true)) {
                    indexLayer = -1
                    indexStart = -1
                    indexEnd = -1
                    indexStyle = -1
                    indexActor = -1
                    indexName = -1
                    indexMarginL = -1
                    indexMarginR = -1
                    indexMarginV = -1
                    indexEffect = -1
                    indexText = -1
                    val format = (if (trimmedLine.length >= 8) trimmedLine.substring(8) else "").lowercase(Locale.ROOT).split(',')
                    for (i in format.indices) {
                        when (format[i].trim()) {
                            "start" -> indexStart = i
                            "end" -> indexEnd = i
                            "text" -> indexText = i
                            "style" -> indexStyle = i
                            "actor" -> indexActor = i
                            "name" -> indexName = i
                            "marginl" -> indexMarginL = i
                            "marginr" -> indexMarginR = i
                            "marginv" -> indexMarginV = i
                            "effect" -> indexEffect = i
                            "layer" -> indexLayer = i
                        }
                    }
                    textIsTrailing = indexText >= 0 &&
                        indexText > indexLayer && indexText > indexStart && indexText > indexEnd &&
                        indexText > indexStyle && indexText > indexActor && indexText > indexName &&
                        indexText > indexMarginL && indexText > indexMarginR && indexText > indexMarginV &&
                        indexText > indexEffect
                } else if (trimmedLine.isNotEmpty()) {
                    textBuilder.setLength(0)
                    var start = ""
                    var end = ""
                    var style = ""
                    var actor = ""
                    var marginL = ""
                    var marginR = ""
                    var marginV = ""
                    var effect = ""
                    var layer = 0
                    val fields = when {
                        trimmedLine.startsWith("dialog:", true) -> if (line.length >= 7) line.substring(7) else ""
                        trimmedLine.startsWith("dialogue:", true) -> if (line.length >= 9) line.substring(9) else ""
                        else -> line
                    }
                    var text: String? = null
                    var fieldStart = 0
                    var i = 0
                    while (true) {
                        val comma = fields.indexOf(',', fieldStart)
                        val fieldEnd = if (comma < 0) fields.length else comma
                        if (textIsTrailing && i == indexText) {
                            text = fields.substring(fieldStart)
                            break
                        }
                        val field = fields.substring(fieldStart, fieldEnd)
                        if (i == indexStart) start = field.trim()
                        else if (i == indexEnd) end = field.trim()
                        else if (i == indexStyle) style = field.trim()
                        else if (i == indexActor && indexName == -1) actor = field.trim()
                        else if (i == indexName) actor = field.trim()
                        else if (i == indexMarginL) marginL = field.trim()
                        else if (i == indexMarginR) marginR = field.trim()
                        else if (i == indexMarginV) marginV = field.trim()
                        else if (i == indexEffect) effect = field.trim()
                        else if (i == indexLayer) {
                            layer = if (field.contains("Comment:")) field.replace("Comment:", "").trim().toIntOrNull() ?: 0
                            else field.trim().toIntOrNull() ?: 0
                        } else if (i == indexText) textBuilder.append(field)
                        else if (i > indexText) textBuilder.append(',').append(field)
                        if (comma < 0) break
                        fieldStart = fieldEnd + 1
                        i++
                    }
                    if (text == null) text = textBuilder.toString()
                    try {
                        val s = timeCodeFromString(start)
                        val e = timeCodeFromString(end)
                        val info = CueInfo(
                            extra = style.ifEmpty { null },
                            actor = actor.ifEmpty { null },
                            marginL = marginL.ifEmpty { null },
                            marginR = marginR.ifEmpty { null },
                            marginV = marginV.ifEmpty { null },
                            effect = effect.ifEmpty { null },
                            layer = layer,
                            isComment = trimmedLine.startsWith("comment:", true)
                        )
                        // (3.0.59: a soft break is a space to a player unless the script says otherwise, and stays what it is; Subtitle Edit makes it a hard one)
                        out.add(SubEntry(s, e, text.replace("\\N", NL), info))
                    } catch (ex: RuntimeException) {
                        errorCount++
                        if (errorChars < 2000) errorChars += line.length + 40
                        else if (out.isEmpty()) break@loop
                    }
                }
            }
        }
        return Loaded(
            header = if (header.isNotEmpty()) header.toString() else null,
            footer = if (footer.isNotEmpty()) footer.toString().trim() else null,
            entries = out,
            errorCount = errorCount
        )
    }

    /** GetTimeCodeFromString: 0:00:01.23 (two digits: centiseconds; three: ms; one: tenths; more: the first two as centiseconds). */
    internal fun timeCodeFromString(time: String): Long {
        fun cut(s: String): Int = s.indexOfFirst { it == ':' || it == '.' }
        val i1 = cut(time)
        if (i1 < 0) throw IllegalArgumentException("Invalid ASSA time code: $time")
        val afterHours = time.substring(i1 + 1)
        val i2 = cut(afterHours)
        if (i2 < 0) throw IllegalArgumentException("Invalid ASSA time code: $time")
        val afterMinutes = afterHours.substring(i2 + 1)
        val i3 = cut(afterMinutes)
        if (i3 < 0) throw IllegalArgumentException("Invalid ASSA time code: $time")
        val afterSeconds = afterMinutes.substring(i3 + 1)
        val i4 = cut(afterSeconds)
        val lastPart = (if (i4 < 0) afterSeconds else afterSeconds.substring(0, i4)).trim()
        val ms = when {
            lastPart.length == 2 -> lastPart.toInt() * 10
            lastPart.length == 3 -> lastPart.toInt()
            lastPart.length > 3 -> lastPart.substring(0, 2).toInt() * 10
            lastPart.length == 1 -> lastPart.toInt() * 100
            else -> 0
        }
        val h = time.substring(0, i1).trim().toInt()
        val m = afterHours.substring(0, i2).trim().toInt()
        val s = afterMinutes.substring(0, i3).trim().toInt()
        return h * 3_600_000L + m * 60_000L + s * 1000L + ms
    }

    /** NormalizeNewLines: \N and \n are line breaks. */
    fun normalizeNewLines(text: String): String = text.replace("\\N", NL).replace("\\n", NL)

    // ------------------------------------------------------------------ ToText

    /** GetStylesFromHeader: the names of the «Style:» lines. */
    fun stylesFromHeader(header: String): List<String> {
        val list = ArrayList<String>()
        for (line in SeRegex.splitToLines(header)) {
            if (line.startsWith("style:", true)) {
                val end = line.indexOf(',')
                if (end > 0) list.add(line.substring(6, end).trim())
            }
        }
        return list
    }

    /** Utilities.IsInteger (int.TryParse). */
    private fun isInteger(s: String): Boolean = s.trim().toIntOrNull() != null

    /** AdvancedSubStationAlpha.ToText, for a subtitle whose header is ASSA's own or none. */
    fun toText(header: String?, footer: String?, entries: List<SubEntry>, title: String): String {
        val sb = StringBuilder((header?.length ?: 1024) + entries.size * 100)
        val isValidAssHeader = !header.isNullOrEmpty() && header.contains("[V4+ Styles]")
        val styles: List<String>
        if (isValidAssHeader) {
            sb.append(header!!.trim()).append(NL)
            val eventsIndex = header.lastIndexOf("[Events]")
            if (eventsIndex < 0 || header.indexOf(EVENTS_FORMAT, eventsIndex) < 0) sb.append(EVENTS_FORMAT).append(NL)
            styles = stylesFromHeader(header)
        } else {
            val template = headerTemplate(title)
            sb.append(template).append(NL)
            styles = stylesFromHeader(template)
        }
        val styleSet = styles.toHashSet()
        val hasDefaultStyle = "Default" in styleSet
        for (p in entries) {
            val info = p.info
            val extra = info?.extra
            var style = "Default"
            if (!extra.isNullOrEmpty() && isValidAssHeader && extra in styleSet) style = extra
            else if (styles.isNotEmpty() && !hasDefaultStyle && extra != null && extra in styleSet) style = extra
            else if (styles.isNotEmpty() && extra.isNullOrEmpty()) style = styles[0]
            val actor = info?.actor.orEmpty()
            val marginL = info?.marginL?.takeIf { it.isNotEmpty() && isInteger(it) } ?: "0"
            val marginR = info?.marginR?.takeIf { it.isNotEmpty() && isInteger(it) } ?: "0"
            val marginV = info?.marginV?.takeIf { it.isNotEmpty() && isInteger(it) } ?: "0"
            val effect = info?.effect.orEmpty().let { if (it.indexOf(',') >= 0) it.replace(',', ';') else it }
            sb.append(if (info?.isComment == true) "Comment: " else "Dialogue: ")
            sb.append(info?.layer ?: 0).append(',')
            appendTimeCode(sb, p.startMs).append(',')
            appendTimeCode(sb, p.endMs).append(',')
            sb.append(style).append(',')
            sb.append(actor).append(',')
            sb.append(marginL).append(',')
            sb.append(marginR).append(',')
            sb.append(marginV).append(',')
            sb.append(effect).append(',')
            if (p.text.contains('<')) sb.append(formatText(p.text.replace(NL, "\\N")))
            else sb.append(p.text.replace(NL, "\\N"))
            sb.append(NL)
        }
        if (!footer.isNullOrEmpty() && (footer.contains("[Fonts]$NL") || footer.contains("[Graphics]$NL") || footer.contains("[Aegisub Extradata]$NL"))) {
            sb.append(NL)
            sb.append(footer).append(NL)
        }
        return sb.toString().trim() + NL
    }

    /**
     * AppendTimeCode: h:mm:ss.cc. Subtitle Edit rounds the milliseconds to the nearest hundredth; 3.0.59: they are cut down to it. A line
     * begins on a frame, and a player shows it from the first frame that is not before its time: 12:22.867 written 12:22.87 came a frame
     * late, and one that ends there stayed a frame too long. Up to 9 ms earlier no other frame is reached.
     */
    internal fun appendTimeCode(sb: StringBuilder, totalMs: Long): StringBuilder {
        val t = totalMs.coerceAtLeast(0)
        val fragment = t % 1000 / 10
        val h = t / 3_600_000
        val m = t / 60_000 % 60
        val s = t / 1000 % 60
        sb.append(h).append(':')
        if (m < 10) sb.append('0')
        sb.append(m).append(':')
        if (s < 10) sb.append('0')
        sb.append(s).append('.')
        if (fragment < 10) sb.append('0')
        sb.append(fragment)
        return sb
    }

    // ------------------------------------------------------------------ FormatText (SubRip tags → override tags)

    /** AdvancedSubStationAlpha.FormatText. */
    fun formatText(input: String): String {
        var text = input
        if (!text.contains('<')) return text
        text = text.replace("<i>", "{\\i1}")
        text = text.replace("</i>", "{\\i0}")
        text = text.replace("<u>", "{\\u1}")
        text = text.replace("</u>", "{\\u0}")
        text = text.replace("<b>", "{\\b1}")
        text = text.replace("</b>", "{\\b0}")
        var count = 0
        while (text.contains("<font ") && count < 100) {
            val start = text.indexOf("<font ")
            val end = text.indexOf('>', start)
            if (end > 0) {
                var fontTag = text.substring(start + 5, end + 1)
                text = text.removeRange(start, end + 1)
                val indexOfEndFont = text.indexOf("</font>", start)
                if (indexOfEndFont > 0) {
                    text = text.removeRange(indexOfEndFont, indexOfEndFont + 7)
                    if (indexOfEndFont < text.length) {
                        if (fontTag.contains(" size=")) text = insert(text, indexOfEndFont, "{\\fs}")
                        if (fontTag.contains(" face=")) text = insert(text, indexOfEndFont, "{\\fn}")
                        if (fontTag.contains(" color=")) text = insert(text, indexOfEndFont, "{\\c}")
                    }
                }
                val t = arrayOf(text)
                fontTag = formatTag(t, start, fontTag, "face=\"", "fn", "}")
                fontTag = formatTag(t, start, fontTag, "face='", "fn", "}")
                fontTag = formatTag(t, start, fontTag, "face=", "fn", "}")
                fontTag = formatTag(t, start, fontTag, "size=\"", "fs", "}")
                fontTag = formatTag(t, start, fontTag, "size='", "fs", "}")
                fontTag = formatTag(t, start, fontTag, "size=", "fs", "}")
                fontTag = formatTag(t, start, fontTag, "color=\"", "c&H", "&}")
                fontTag = formatTag(t, start, fontTag, "color='", "c&H", "&}")
                formatTag(t, start, fontTag, "color=", "c&H", "&}")
                text = t[0]
            }
            count++
        }
        text = text.replace("{\\c}", "@___@@").replace("}{", "").replace("@___@@", "{\\c}").replace("{\\c}{\\c&", "{\\c&")
        while (text.endsWith("{\\c}")) text = text.substring(0, text.length - 4)
        while (text.contains("\\fs\\fs")) text = text.replace("\\fs\\fs", "\\fs")
        while (text.contains("\\fn\\fn")) text = text.replace("\\fn\\fn", "\\fn")
        while (text.contains("\\c\\c&H")) text = text.replace("\\c\\c&H", "\\c&H")
        return text
    }

    private fun insert(s: String, at: Int, what: String): String = s.substring(0, at) + what + s.substring(at)

    /** FormatTag: one attribute of a <font …> tag as an override tag put where the tag stood ([text] is the "ref string"). */
    private fun formatTag(text: Array<String>, start: Int, fontTagIn: String, tag: String, ssaTagName: String, endSsaTag: String): String {
        var fontTag = fontTagIn
        if (fontTag.contains(tag)) {
            val fontStart = fontTag.indexOf(tag)
            val from = fontStart + tag.length
            var fontEnd = fontTag.indexOfAny(charArrayOf('"', '\''), from)
            if (fontEnd < 0) fontEnd = fontTag.indexOfAny(charArrayOf(' ', '>'), from)
            if (fontEnd > 0) {
                var subTag = fontTag.substring(from, fontEnd)
                if (tag.contains("color")) {
                    val c = SeColor.fromString(subTag)
                    subTag = String.format(Locale.ROOT, "%02x%02x%02x", c and 0xFF, (c shr 8) and 0xFF, (c shr 16) and 0xFF) // bbggrr
                }
                fontTag = fontTag.removeRange(fontStart, fontEnd + 1)
                if (start < text[0].length) text[0] = insert(text[0], start, "{\\" + ssaTagName + subTag + endSsaTag)
            }
        }
        return fontTag
    }

    // ------------------------------------------------------------------ GetFormattedText (override tags → SubRip tags)

    private val UNSUPPORTED = listOf(
        "\\alpha", "\\be0", "\\be1", "\\bord", "\\blur", "\\clip", "\\fad", "\\fa", "\\fade", "\\fscx", "\\fscy", "\\fr", "\\iclip",
        "\\k", "\\K", "\\kf", "\\ko", "\\move", "\\org", "\\p", "\\pos", "\\s0", "\\s1", "\\t(", "\\xbord", "\\ybord", "\\xshad", "\\yshad"
    )

    private fun containsUnsupportedTags(text: String): Boolean {
        if (text.isEmpty() || !text.contains("{\\")) return false
        return UNSUPPORTED.any { text.contains(it) }
    }

    private val DECIMAL = Regex("^(\\d+\\.?\\d*|\\.\\d+)$")

    private class SubTags(var tagName: String) {
        var extraTags = ""
        var unknownTags = ""
        var italic = false
    }

    /** bbggrr of an override tag (&H…&) as #rrggbb. */
    private fun bgrToHtml(raw: String): String {
        var color = raw.replace("&", "").trimStart('H')
        color = color.padStart(6, '0')
        val n = color.length
        return ("#" + color.substring(0, n - 6) + color.substring(n - 2, n) + color.substring(n - 4, n - 2) + color.substring(n - 6, n - 4)).lowercase(Locale.ROOT)
    }

    /** CheckAndAddSubTags: the tags after the first one of a block — size, face, colour and italic kept, the others handed on. */
    private fun checkAndAddSubTags(t: SubTags) {
        var indexOfSplit = t.tagName.indexOf('\\')
        if (indexOfSplit > 0) {
            var rest = t.tagName.substring(indexOfSplit).trimStart('\\')
            t.tagName = t.tagName.substring(0, indexOfSplit)
            repeat(10) {
                if (rest.startsWith("fs") && rest.length > 2) {
                    indexOfSplit = rest.indexOf('\\')
                    var fontSize = rest
                    if (indexOfSplit > 0) { fontSize = rest.substring(0, indexOfSplit); rest = rest.substring(indexOfSplit).trimStart('\\') } else rest = ""
                    t.extraTags += " size=\"" + fontSize.substring(2) + "\""
                } else if (rest.startsWith("fn") && rest.length > 2) {
                    indexOfSplit = rest.indexOf('\\')
                    var fontName = rest
                    if (indexOfSplit > 0) { fontName = rest.substring(0, indexOfSplit); rest = rest.substring(indexOfSplit).trimStart('\\') } else rest = ""
                    t.extraTags += " face=\"" + fontName.substring(2) + "\""
                } else if (rest.startsWith('c') && rest.length > 2) {
                    indexOfSplit = rest.indexOf('\\')
                    var fontColor = rest
                    if (indexOfSplit > 0) { fontColor = rest.substring(0, indexOfSplit); rest = rest.substring(indexOfSplit).trimStart('\\') } else rest = ""
                    t.extraTags += " color=\"" + bgrToHtml(if (fontColor.length >= 2) fontColor.substring(2) else "") + "\""
                } else if (rest.startsWith("i1") && rest.length > 1) {
                    indexOfSplit = rest.indexOf('\\')
                    t.italic = true
                    rest = if (indexOfSplit > 0) rest.substring(indexOfSplit).trimStart('\\') else ""
                } else if (rest.isNotEmpty() && rest.contains("\\")) {
                    indexOfSplit = rest.indexOf('\\')
                    t.unknownTags += "\\" + rest.substring(0, indexOfSplit)
                    rest = rest.substring(indexOfSplit).trimStart('\\')
                } else if (rest.isNotEmpty()) {
                    t.unknownTags += "\\" + rest
                    rest = ""
                }
            }
        }
        if (t.unknownTags.isNotEmpty()) t.unknownTags = "{" + t.unknownTags + "}"
    }

    private fun countTag(text: String, tag: String): Int {
        var count = 0
        var index = text.indexOf(tag)
        while (index >= 0) {
            count++
            index += tag.length
            if (index >= text.length) return count
            index = text.indexOf(tag, index)
        }
        return count
    }

    /** One of the four «font» blocks of GetFormattedText: {\fn…}, {\fs…}, {\c…}, {\1c…}. */
    private fun fontBlock(textIn: String, open: String, skip: Int, closeTag: String, attr: String, colour: Boolean, nextSame: String?): Pair<String, Boolean> {
        var text = textIn
        val start = text.indexOf(open)
        if (start < 0) return text to false
        val end = text.indexOf('}', start)
        val here = text.substring(start)
        if (end <= 0 || here.startsWith(closeTag) || (open == "{\\c" && here.startsWith("{\\clip"))) return text to false
        if (end < start + skip) return text to false
        val t = SubTags(text.substring(start + skip, end))
        checkAndAddSubTags(t)
        // float.TryParse(…, NumberStyles.AllowDecimalPoint, …): digits with at most one point, nothing else
        if (attr == "size" && !DECIMAL.matches(t.tagName)) return text to false
        val value = if (colour) bgrToHtml(t.tagName) else t.tagName
        text = text.removeRange(start, end + 1)
        text = insert(text, start, "<font $attr=\"$value\"" + t.extraTags + ">" + t.unknownTags + if (t.italic) "<i>" else "")
        if (colour) {
            val indexOfEndTag = text.indexOf(closeTag, start)
            val indexOfNextColorTag = text.indexOf(nextSame!!, start)
            if (indexOfNextColorTag > 0 && (indexOfNextColorTag < indexOfEndTag || indexOfEndTag == -1)) text = insert(text, indexOfNextColorTag, "</font>")
            else if (indexOfEndTag > 0) text = text.removeRange(indexOfEndTag, indexOfEndTag + closeTag.length).let { insert(it, indexOfEndTag, "</font>") }
            else text += "</font>"
        } else {
            val indexOfEndTag = text.indexOf(closeTag, start)
            if (indexOfEndTag > 0) text = text.removeRange(indexOfEndTag, indexOfEndTag + closeTag.length).let { insert(it, indexOfEndTag, "</font>") }
            else {
                val indexOfNextTag1 = text.indexOf(open, start)
                val indexOfNextTag2 = text.indexOf("{\\c}", start)
                if (indexOfNextTag1 > 0) text = insert(text, indexOfNextTag1, "</font>")
                else if (indexOfNextTag2 > 0 && text.indexOf("{\\", start) >= indexOfNextTag2) text = insert(text, indexOfNextTag2, "</font>")
                else text += "</font>"
            }
        }
        return text to true
    }

    /** AdvancedSubStationAlpha.GetFormattedText. */
    fun getFormattedText(input: String): String {
        var text = normalizeNewLines(input)
        val tooComplex = containsUnsupportedTags(text)
        if (!tooComplex) {
            for (i in 0 until 10) {
                var changed = false
                val italicStart = text.indexOf("{\\i1\\")
                if (italicStart >= 0) {
                    text = text.removeRange(italicStart, italicStart + 4).let { insert(it, italicStart, "<i>{") }
                    changed = true
                }
                fontBlock(text, "{\\fn", 4, "{\\fn}", "face", false, null).let { text = it.first; changed = changed || it.second }
                fontBlock(text, "{\\fs", 4, "{\\fs}", "size", false, null).let { text = it.first; changed = changed || it.second }
                fontBlock(text, "{\\c", 4, "{\\c}", "color", true, "{\\c&").let { text = it.first; changed = changed || it.second }
                fontBlock(text, "{\\1c", 5, "{\\1c}", "color", true, "{\\1c&").let { text = it.first; changed = changed || it.second }
                if (!changed) break
            }
        }
        text = text.replace("{\\i1}", "<i>")
        text = text.replace("{\\i0}", "</i>")
        text = text.replace("{\\i}", "</i>")
        if (countTag(text, "<i>") > countTag(text, "</i>")) text += "</i>"
        text = text.replace("{\\u1}", "<u>")
        text = text.replace("{\\u0}", "</u>")
        text = text.replace("{\\u}", "</u>")
        if (countTag(text, "<u>") > countTag(text, "</u>")) text += "</u>"
        text = text.replace("{\\b1}", "<b>")
        text = text.replace("{\\b0}", "</b>")
        text = text.replace("{\\b}", "</b>")
        if (countTag(text, "<b>") > countTag(text, "</b>")) text += "</b>"
        return text
    }

    // ------------------------------------------------------------------ RemoveNativeFormatting

    /** Utilities.RemoveSsaTags: {\…} blocks out, \N and \n line breaks, \h a space. */
    fun removeSsaTags(input: String): String {
        if (input.isEmpty() || input.indexOfAny(charArrayOf('{', '\\')) == -1) return input
        val sb = StringBuilder(input.length + 2)
        var i = 0
        val len = input.length
        while (i < len) {
            val c = input[i]
            if (c == '{') {
                val closingBrace = input.indexOf('}', i + 1)
                if (closingBrace != -1) {
                    if (input[i + 1] == '\\' || input.startsWith("{Kara Effector", i)) { i = closingBrace + 1; continue }
                }
            } else if (c == '\\' && i + 1 < len) {
                val next = input[i + 1]
                if (next == 'n' || next == 'N') { sb.append(NL); i += 2; continue }
                if (next == 'h') { sb.append(' '); i += 2; continue }
            }
            sb.append(c)
            i++
        }
        return sb.toString()
    }

    private val DRAW_START = Regex("\\\\p[123456789]")
    private val DRAW_END = Regex("\\{[^}]*\\\\p0(?![0-9])[^}]*\\}")

    /** RemoveDrawingTag: a drawing ({\p1} … {\p0}) out of the text. */
    fun removeDrawingTag(input: String): String {
        var s = input
        var p1Index = s.indexOf("\\p1")
        if (p1Index == -1 && s.contains("\\p")) DRAW_START.find(s)?.let { p1Index = it.range.first }
        val p0 = DRAW_END.find(s)
        val p0Index = p0?.range?.first ?: -1
        val p0Length = p0?.value?.length ?: 0
        if (p1Index > 0 && (p0Index > p1Index || p0Index == -1)) {
            val startTagIndex = s.substring(0, p1Index).lastIndexOf('{')
            if (startTagIndex >= 0) {
                s = if (p0Index > p1Index) s.removeRange(startTagIndex, p0Index + p0Length) else s.substring(0, startTagIndex)
            }
        }
        return s
    }

    private val AN = Regex("^\\{\\\\an[1-9]\\}")
    private val AN_MORE = Regex("^\\{\\\\an[1-9]\\\\")

    /**
     * AdvancedSubStationAlpha.RemoveNativeFormatting, to a format other than Sub Station Alpha: the
     * comments dropped, a drawing an empty text, <i> <b> <u> <font> for the override tags that have
     * them, the alignment ({\an8}) kept and every other block removed.
     */
    fun removeNativeFormatting(entries: List<SubEntry>): List<SubEntry> {
        val out = ArrayList<SubEntry>(entries.size)
        for (p in entries) {
            if (p.info?.isComment == true) continue
            val noTags = removeSsaTags(p.text).trim()
            if (noTags.isEmpty()) { out.add(p.copy(text = "")); continue }
            var text = normalizeNewLines(p.text)
            text = text.replace("\\h", " ")
            if (noTags.startsWith("m ")) {
                val test = noTags.substring(2).filterNot { it in "0123456789-lm ." }
                if (test.isEmpty()) { out.add(p.copy(text = "")); continue }
            }
            text = getFormattedText(text)
            text = removeDrawingTag(text)
            var indexOfBegin = text.indexOf('{')
            var pre = ""
            while (indexOfBegin >= 0 && text.indexOf('}') > indexOfBegin) {
                val s = text.substring(indexOfBegin)
                if (AN.containsMatchIn(s)) pre = s.substring(0, 6)
                else if (AN_MORE.containsMatchIn(s)) pre = s.substring(0, 5) + "}"
                val indexOfEnd = text.indexOf('}')
                text = text.removeRange(indexOfBegin, indexOfEnd + 1)
                indexOfBegin = text.indexOf('{')
            }
            out.add(p.copy(text = pre + text))
        }
        return out
    }
}
