package com.abdulrahman.hardsubocr.core

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import java.util.Locale

/**
 * 3.0.36: what a line carries beyond its times and its text — the fields of libse's Paragraph that
 * the formats read and write back: an ASSA event's style ([extra]), actor, margins, effect, layer and
 * whether it is a comment; a WebVTT cue's settings as written ([style]) and its region.
 */
data class CueInfo(
    val extra: String? = null,
    val actor: String? = null,
    val marginL: String? = null,
    val marginR: String? = null,
    val marginV: String? = null,
    val effect: String? = null,
    val layer: Int = 0,
    val isComment: Boolean = false,
    val style: String? = null,
    val region: String? = null
)

/** The subtitle formats the editor opens and saves (Subtitle Edit's names). */
enum class SubFormat(val title: String, val ext: String, val mime: String) {
    SUBRIP("SubRip", ".srt", "application/x-subrip"),
    ASSA(Assa.NAME, ".ass", "application/octet-stream"),
    WEBVTT(WebVtt.NAME, ".vtt", "text/vtt");

    companion object {
        fun ofName(name: String): SubFormat? = entries.firstOrNull { name.endsWith(it.ext, ignoreCase = true) }
            ?: if (name.endsWith(".webvtt", true)) WEBVTT else null
    }
}

/** A subtitle as its format holds it: libse's Subtitle (Header, Footer, Paragraphs) with the format it is in. */
class SubDoc(val format: SubFormat, val header: String?, val footer: String?, val entries: List<SubEntry>)

/**
 * 3.0.36: opening, saving and changing format, as Subtitle Edit does:
 *
 * - [load]: the file's own extension is tried first, then SubRip, Advanced Sub Station Alpha, WebVTT —
 *   each by its own IsMine;
 * - [convert]: MainViewModel's format change — the old format's RemoveNativeFormatting, then for
 *   Advanced Sub Station Alpha its FormatText on every text and its default header;
 * - [toText] / [bytes]: the format's ToText, then the file's line endings and BOM (the app's
 *   «subtitle file» settings).
 */
object SubFormats {
    class Unsupported(message: String) : Exception(message)

    /** UTF-8 or UTF-16 by the BOM; else UTF-8 when the bytes are valid UTF-8; else Windows-1256 (Arabic). */
    fun decode(bytes: ByteArray): String {
        fun u(i: Int) = bytes[i].toInt() and 0xFF
        if (bytes.size >= 3 && u(0) == 0xEF && u(1) == 0xBB && u(2) == 0xBF) return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        if (bytes.size >= 2 && u(0) == 0xFF && u(1) == 0xFE) return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        if (bytes.size >= 2 && u(0) == 0xFE && u(1) == 0xFF) return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        return try {
            Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes)).toString()
        } catch (e: CharacterCodingException) {
            val legacy = runCatching { Charset.forName("windows-1256") }.getOrDefault(Charsets.ISO_8859_1)
            String(bytes, legacy)
        }
    }

    /** The subtitle in [text], or [Unsupported] with why it cannot be opened. */
    fun load(text: String, fileName: String): SubDoc {
        val clean = text.removePrefix("﻿")
        val lines = SeRegex.splitToLines(clean)
        val order = LinkedHashSet<SubFormat>()
        SubFormat.ofName(fileName)?.let { order.add(it) }
        order.addAll(listOf(SubFormat.SUBRIP, SubFormat.ASSA, SubFormat.WEBVTT))
        for (f in order) {
            when (f) {
                SubFormat.SUBRIP -> {
                    // SubRip.IsMine: never a file that begins with WEBVTT
                    if (lines.isNotEmpty() && lines[0].startsWith("WEBVTT", ignoreCase = true)) continue
                    val e = SrtRead.parse(clean)
                    if (e.isNotEmpty()) return SubDoc(SubFormat.SUBRIP, null, null, e)
                }
                SubFormat.ASSA -> if (Assa.isMine(lines, fileName)) {
                    val l = Assa.load(lines)
                    return SubDoc(SubFormat.ASSA, l.header?.replace("[V4 Styles]", "[V4+ Styles]"), l.footer, l.entries)
                }
                SubFormat.WEBVTT -> {
                    if (lines.none { it.contains("-->") }) continue
                    val l = WebVtt.load(lines)
                    if (l.entries.size > l.errorCount) return SubDoc(SubFormat.WEBVTT, l.header, null, l.entries)
                }
            }
        }
        if (Assa.isOldSsa(lines, fileName)) throw Unsupported("ملف Sub Station Alpha القديم (‎.ssa‎ v4) غير مدعوم؛ المدعوم Advanced Sub Station Alpha (‎.ass‎).")
        throw Unsupported("صيغة غير معروفة: المدعوم SubRip (‎.srt‎) و Advanced Sub Station Alpha (‎.ass‎) و WebVTT (‎.vtt‎).")
    }

    /** The subtitle in another format, its texts changed as Subtitle Edit changes them. */
    fun convert(doc: SubDoc, to: SubFormat): SubDoc {
        if (doc.format == to) return doc
        var entries = when (doc.format) {
            SubFormat.ASSA -> Assa.removeNativeFormatting(doc.entries)
            SubFormat.WEBVTT -> WebVtt.removeNativeFormatting(doc.header, doc.entries)
            SubFormat.SUBRIP -> doc.entries
        }
        if (to == SubFormat.ASSA) entries = entries.map { e -> Assa.formatText(e.text).let { if (it == e.text) e else e.copy(text = it) } }
        // the header is the old format's own: the new format writes its default one
        return SubDoc(to, null, null, entries)
    }

    /** The format's ToText, line breaks "\n". */
    fun toText(doc: SubDoc, title: String): String = when (doc.format) {
        SubFormat.SUBRIP -> Srt.build(doc.entries, bom = false, crlf = false)
        SubFormat.ASSA -> Assa.toText(doc.header, doc.footer, doc.entries, title)
        SubFormat.WEBVTT -> WebVtt.toText(doc.header, doc.entries)
    }

    /** The file: UTF-8, with a BOM and Windows line endings as asked. */
    fun bytes(doc: SubDoc, title: String, bom: Boolean, crlf: Boolean): ByteArray {
        if (doc.format == SubFormat.SUBRIP) return Srt.bytes(doc.entries, bom, crlf)
        var text = toText(doc, title)
        if (crlf) text = text.replace("\r\n", "\n").replace("\n", "\r\n")
        return ((if (bom) Srt.BOM else "") + text).toByteArray(Charsets.UTF_8)
    }
}

/**
 * Colours as libse reads them (HtmlUtil.GetColorFromString, ColorTranslator.FromHtml over SkiaSharp's
 * SKColor.TryParse and SKColors), as ARGB ints; and System.Net.WebUtility.HtmlDecode for the entities
 * subtitles use.
 */
object SeColor {
    private const val WHITE = 0xFFFFFFFF.toInt()

    /** HtmlUtil.GetColorFromString: rgb(…), rgba(…), #rrggbbaa, a hex colour or a name; white when it cannot be read. */
    fun fromString(s: String): Int = try {
        if (s.startsWith("rgb(", true)) {
            val arr = s.replace(" ", "").substring(4).trimEnd(')').split(',').filter { it.isNotEmpty() }
            argb(255, byte(arr[0]), byte(arr[1]), byte(arr[2]))
        } else if (s.startsWith("rgba(", true)) {
            val arr = s.replace(" ", "").substring(5).trimEnd(')').split(',').filter { it.isNotEmpty() }
            var alpha = 255
            if (arr.size == 4) arr[3].takeIf { Regex("^(\\d+\\.?\\d*|\\.\\d+)$").matches(it) }?.toFloatOrNull()?.let { f -> if (f >= 0 && f < 1) alpha = (f * 255).toInt() }
            argb(alpha, byte(arr[0]), byte(arr[1]), byte(arr[2]))
        } else if (s.length == 9 && s.startsWith("#")) {
            val alpha = s.substring(7, 9).toIntOrNull(16) ?: 255
            val c = fromHtml("#" + s.substring(1, 7))
            (c and 0x00FFFFFF) or (alpha shl 24)
        } else fromHtml(s)
    } catch (e: RuntimeException) { WHITE }

    private fun byte(v: String): Int = v.toInt().also { if (it !in 0..255) throw NumberFormatException(v) }
    private fun argb(a: Int, r: Int, g: Int, b: Int): Int = (a shl 24) or (r shl 16) or (g shl 8) or b

    /** ColorTranslator.FromHtml: SKColor.TryParse (#rgb, #argb, #rrggbb, #aarrggbb, the # optional), else a colour's name. */
    fun fromHtml(html: String): Int {
        val hex = html.trim().trimStart('#')
        if (html.isNotBlank() && hex.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) {
            when (hex.length) {
                3, 4 -> {
                    val d = hex.map { Character.digit(it, 16) * 17 }
                    return if (hex.length == 3) argb(255, d[0], d[1], d[2]) else argb(d[0], d[1], d[2], d[3])
                }
                6 -> return (hex.toLong(16).toInt() and 0x00FFFFFF) or (255 shl 24)
                8 -> return hex.toLong(16).toInt()
            }
        }
        return NAMED[html.lowercase(Locale.ROOT)] ?: throw IllegalArgumentException("Color '$html' not found")
    }

    /** SKColors, by name. */
    private val NAMED: Map<String, Int> = HashMap<String, Int>().apply {
        val t = "aliceblue f0f8ff antiquewhite faebd7 aqua 00ffff aquamarine 7fffd4 azure f0ffff beige f5f5dc bisque ffe4c4 black 000000 " +
            "blanchedalmond ffebcd blue 0000ff blueviolet 8a2be2 brown a52a2a burlywood deb887 cadetblue 5f9ea0 chartreuse 7fff00 chocolate d2691e " +
            "coral ff7f50 cornflowerblue 6495ed cornsilk fff8dc crimson dc143c cyan 00ffff darkblue 00008b darkcyan 008b8b darkgoldenrod b8860b " +
            "darkgray a9a9a9 darkgreen 006400 darkkhaki bdb76b darkmagenta 8b008b darkolivegreen 556b2f darkorange ff8c00 darkorchid 9932cc " +
            "darkred 8b0000 darksalmon e9967a darkseagreen 8fbc8b darkslateblue 483d8b darkslategray 2f4f4f darkturquoise 00ced1 darkviolet 9400d3 " +
            "deeppink ff1493 deepskyblue 00bfff dimgray 696969 dodgerblue 1e90ff firebrick b22222 floralwhite fffaf0 forestgreen 228b22 fuchsia ff00ff " +
            "gainsboro dcdcdc ghostwhite f8f8ff gold ffd700 goldenrod daa520 gray 808080 green 008000 greenyellow adff2f honeydew f0fff0 hotpink ff69b4 " +
            "indianred cd5c5c indigo 4b0082 ivory fffff0 khaki f0e68c lavender e6e6fa lavenderblush fff0f5 lawngreen 7cfc00 lemonchiffon fffacd " +
            "lightblue add8e6 lightcoral f08080 lightcyan e0ffff lightgoldenrodyellow fafad2 lightgray d3d3d3 lightgreen 90ee90 lightpink ffb6c1 " +
            "lightsalmon ffa07a lightseagreen 20b2aa lightskyblue 87cefa lightslategray 778899 lightsteelblue b0c4de lightyellow ffffe0 lime 00ff00 " +
            "limegreen 32cd32 linen faf0e6 magenta ff00ff maroon 800000 mediumaquamarine 66cdaa mediumblue 0000cd mediumorchid ba55d3 mediumpurple 9370db " +
            "mediumseagreen 3cb371 mediumslateblue 7b68ee mediumspringgreen 00fa9a mediumturquoise 48d1cc mediumvioletred c71585 midnightblue 191970 " +
            "mintcream f5fffa mistyrose ffe4e1 moccasin ffe4b5 navajowhite ffdead navy 000080 oldlace fdf5e6 olive 808000 olivedrab 6b8e23 orange ffa500 " +
            "orangered ff4500 orchid da70d6 palegoldenrod eee8aa palegreen 98fb98 paleturquoise afeeee palevioletred db7093 papayawhip ffefd5 " +
            "peachpuff ffdab9 peru cd853f pink ffc0cb plum dda0dd powderblue b0e0e6 purple 800080 red ff0000 rosybrown bc8f8f royalblue 4169e1 " +
            "saddlebrown 8b4513 salmon fa8072 sandybrown f4a460 seagreen 2e8b57 seashell fff5ee sienna a0522d silver c0c0c0 skyblue 87ceeb " +
            "slateblue 6a5acd slategray 708090 snow fffafa springgreen 00ff7f steelblue 4682b4 tan d2b48c teal 008080 thistle d8bfd8 tomato ff6347 " +
            "turquoise 40e0d0 violet ee82ee wheat f5deb3 white ffffff whitesmoke f5f5f5 yellow ffff00 yellowgreen 9acd32"
        val w = t.split(' ')
        for (k in w.indices step 2) put(w[k], (w[k + 1].toInt(16)) or (255 shl 24))
        put("transparent", 0x00FFFFFF)
        put("empty", 0)
    }

    private val ENTITIES: Map<String, Int> = HashMap<String, Int>().apply {
        put("quot", 34); put("amp", 38); put("apos", 39); put("lt", 60); put("gt", 62)
        val latin1 = "nbsp iexcl cent pound curren yen brvbar sect uml copy ordf laquo not shy reg macr deg plusmn sup2 sup3 acute micro para middot " +
            "cedil sup1 ordm raquo frac14 frac12 frac34 iquest Agrave Aacute Acirc Atilde Auml Aring AElig Ccedil Egrave Eacute Ecirc Euml Igrave " +
            "Iacute Icirc Iuml ETH Ntilde Ograve Oacute Ocirc Otilde Ouml times Oslash Ugrave Uacute Ucirc Uuml Yacute THORN szlig agrave aacute " +
            "acirc atilde auml aring aelig ccedil egrave eacute ecirc euml igrave iacute icirc iuml eth ntilde ograve oacute ocirc otilde ouml " +
            "divide oslash ugrave uacute ucirc uuml yacute thorn yuml"
        latin1.split(' ').forEachIndexed { k, n -> put(n, 160 + k) }
        put("OElig", 338); put("oelig", 339); put("Scaron", 352); put("scaron", 353); put("Yuml", 376); put("circ", 710); put("tilde", 732)
        put("ensp", 8194); put("emsp", 8195); put("thinsp", 8201); put("zwnj", 8204); put("zwj", 8205); put("lrm", 8206); put("rlm", 8207)
        put("ndash", 8211); put("mdash", 8212); put("lsquo", 8216); put("rsquo", 8217); put("sbquo", 8218); put("ldquo", 8220); put("rdquo", 8221)
        put("bdquo", 8222); put("dagger", 8224); put("Dagger", 8225); put("bull", 8226); put("hellip", 8230); put("permil", 8240)
        put("lsaquo", 8249); put("rsaquo", 8250); put("euro", 8364); put("trade", 8482)
    }

    /** WebUtility.HtmlDecode: &name; (the entities above), &#123; and &#x1F;. What is not an entity stays as it is. */
    fun htmlDecode(s: String): String {
        if (s.indexOf('&') < 0) return s
        val sb = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '&') {
                val end = s.indexOf(';', i + 1)
                if (end > i + 1 && end - i <= 10) {
                    val name = s.substring(i + 1, end)
                    val code: Int? = if (name.startsWith("#")) {
                        if (name.length > 1 && (name[1] == 'x' || name[1] == 'X')) name.substring(2).toIntOrNull(16) else name.substring(1).toIntOrNull()
                    } else ENTITIES[name]
                    if (code != null && code in 1..0x10FFFF) {
                        sb.appendCodePoint(code)
                        i = end + 1
                        continue
                    }
                }
            }
            sb.append(c)
            i++
        }
        return sb.toString()
    }
}
