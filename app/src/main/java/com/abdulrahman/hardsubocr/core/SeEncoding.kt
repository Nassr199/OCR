package com.abdulrahman.hardsubocr.core

import java.nio.CharBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/**
 * 3.0.36: one of Subtitle Edit's text encodings (libse TextEncoding): «UTF-8 with BOM», «UTF-8 without
 * BOM», or a code page shown as .NET names it, «1256: Arabic (Windows)» — here in Arabic. [names]: the
 * Java names of the code page, the first one this phone has is used.
 */
class TextEnc private constructor(
    val codePage: Int,
    private val names: List<String>,
    /** .NET's EncodingName, as Subtitle Edit shows it. */
    val englishName: String,
    val arabicName: String,
    /** True: UTF-8 with its BOM; false: UTF-8 without; null: a code page. */
    val utf8Bom: Boolean?
) {
    val isUtf8: Boolean get() = utf8Bom != null

    /** The name in the lists: Subtitle Edit's DisplayName («UTF-8 with BOM», «1256: Arabic (Windows)»), in Arabic. */
    val title: String
        get() = when (utf8Bom) {
            true -> "UTF-8 مع BOM"
            false -> "UTF-8 بدون BOM"
            null -> "$codePage: $arabicName"
        }

    /** The key it is remembered by: Subtitle Edit's DisplayName in English («UTF-8 with BOM», «1256: Arabic (Windows)»). */
    val key: String
        get() = when (utf8Bom) {
            true -> UTF8_WITH_BOM
            false -> UTF8_WITHOUT_BOM
            null -> "$codePage: $englishName"
        }

    /** The Java charset, null when this phone has none of its names. */
    val charset: Charset? by lazy {
        if (isUtf8) Charsets.UTF_8 else names.firstNotNullOfOrNull { n -> runCatching { if (Charset.isSupported(n)) Charset.forName(n) else null }.getOrNull() }
    }

    /** The name Java gives it (shown small under the name). */
    val javaName: String get() = charset?.name() ?: names.first()

    override fun equals(other: Any?): Boolean = other is TextEnc && other.codePage == codePage && other.utf8Bom == utf8Bom
    override fun hashCode(): Int = codePage * 31 + (utf8Bom?.hashCode() ?: 0)
    override fun toString(): String = key

    companion object {
        const val UTF8_WITH_BOM = "UTF-8 with BOM"
        const val UTF8_WITHOUT_BOM = "UTF-8 without BOM"

        val Utf8WithBom = TextEnc(65001, listOf("UTF-8"), "Unicode (UTF-8)", "يونيكود (UTF-8)", true)
        val Utf8WithoutBom = TextEnc(65001, listOf("UTF-8"), "Unicode (UTF-8)", "يونيكود (UTF-8)", false)

        private fun cp(codePage: Int, english: String, arabic: String, vararg names: String) = TextEnc(codePage, names.toList(), english, arabic, null)

        /**
         * The code pages of .NET's Encoding.GetEncodings() (with the code-pages provider) that
         * EncodingHelper.GetEncodings keeps: 874 and up, not EBCDIC, not UTF-8 — the ones Java can name.
         */
        private val CODE_PAGES = listOf(
            cp(874, "Thai (Windows)", "التايلندية (Windows)", "windows-874", "x-windows-874", "TIS-620"),
            cp(932, "Japanese (Shift-JIS)", "اليابانية (Shift-JIS)", "windows-31j", "Shift_JIS"),
            cp(936, "Chinese Simplified (GB2312)", "الصينية المبسطة (GB2312)", "GBK", "GB2312"),
            cp(949, "Korean", "الكورية", "x-windows-949", "windows-949", "EUC-KR"),
            cp(950, "Chinese Traditional (Big5)", "الصينية التقليدية (Big5)", "x-windows-950", "windows-950", "Big5"),
            cp(1200, "Unicode", "يونيكود (UTF-16 LE)", "UTF-16LE"),
            cp(1201, "Unicode (Big-Endian)", "يونيكود (UTF-16 BE)", "UTF-16BE"),
            cp(1250, "Central European (Windows)", "أوروبا الوسطى (Windows)", "windows-1250"),
            cp(1251, "Cyrillic (Windows)", "السيريلية (Windows)", "windows-1251"),
            cp(1252, "Western European (Windows)", "أوروبا الغربية (Windows)", "windows-1252"),
            cp(1253, "Greek (Windows)", "اليونانية (Windows)", "windows-1253"),
            cp(1254, "Turkish (Windows)", "التركية (Windows)", "windows-1254"),
            cp(1255, "Hebrew (Windows)", "العبرية (Windows)", "windows-1255"),
            cp(1256, "Arabic (Windows)", "العربية (Windows)", "windows-1256"),
            cp(1257, "Baltic (Windows)", "البلطيقية (Windows)", "windows-1257"),
            cp(1258, "Vietnamese (Windows)", "الفيتنامية (Windows)", "windows-1258"),
            cp(1361, "Korean (Johab)", "الكورية (Johab)", "x-Johab", "Johab"),
            cp(10000, "Western European (Mac)", "أوروبا الغربية (Mac)", "x-MacRoman", "macintosh"),
            cp(10004, "Arabic (Mac)", "العربية (Mac)", "x-MacArabic", "x-mac-arabic"),
            cp(10005, "Hebrew (Mac)", "العبرية (Mac)", "x-MacHebrew", "x-mac-hebrew"),
            cp(10006, "Greek (Mac)", "اليونانية (Mac)", "x-MacGreek", "x-mac-greek"),
            cp(10007, "Cyrillic (Mac)", "السيريلية (Mac)", "x-MacCyrillic", "x-mac-cyrillic"),
            cp(10029, "Central European (Mac)", "أوروبا الوسطى (Mac)", "x-MacCentralEurope", "x-mac-centraleurroman"),
            cp(10079, "Icelandic (Mac)", "الآيسلندية (Mac)", "x-MacIceland", "x-mac-icelandic"),
            cp(10081, "Turkish (Mac)", "التركية (Mac)", "x-MacTurkish", "x-mac-turkish"),
            cp(12000, "Unicode (UTF-32)", "يونيكود (UTF-32 LE)", "UTF-32LE"),
            cp(12001, "Unicode (UTF-32 Big-Endian)", "يونيكود (UTF-32 BE)", "UTF-32BE"),
            cp(20127, "US-ASCII", "US-ASCII", "US-ASCII"),
            cp(20866, "Cyrillic (KOI8-R)", "السيريلية (KOI8-R)", "KOI8-R"),
            cp(21866, "Cyrillic (KOI8-U)", "السيريلية (KOI8-U)", "KOI8-U"),
            cp(28591, "Western European (ISO)", "أوروبا الغربية (ISO)", "ISO-8859-1"),
            cp(28592, "Central European (ISO)", "أوروبا الوسطى (ISO)", "ISO-8859-2"),
            cp(28593, "Latin 3 (ISO)", "اللاتينية 3 (ISO)", "ISO-8859-3"),
            cp(28594, "Baltic (ISO)", "البلطيقية (ISO)", "ISO-8859-4"),
            cp(28595, "Cyrillic (ISO)", "السيريلية (ISO)", "ISO-8859-5"),
            cp(28596, "Arabic (ISO)", "العربية (ISO)", "ISO-8859-6"),
            cp(28597, "Greek (ISO)", "اليونانية (ISO)", "ISO-8859-7"),
            cp(28598, "Hebrew (ISO-Visual)", "العبرية (ISO)", "ISO-8859-8"),
            cp(28599, "Turkish (ISO)", "التركية (ISO)", "ISO-8859-9"),
            cp(28603, "Estonian (ISO)", "الإستونية (ISO)", "ISO-8859-13"),
            cp(28605, "Latin 9 (ISO)", "اللاتينية 9 (ISO)", "ISO-8859-15"),
            cp(50220, "Japanese (JIS)", "اليابانية (JIS)", "ISO-2022-JP"),
            cp(50225, "Korean (ISO)", "الكورية (ISO)", "ISO-2022-KR"),
            cp(51932, "Japanese (EUC)", "اليابانية (EUC)", "EUC-JP"),
            cp(51949, "Korean (EUC)", "الكورية (EUC)", "EUC-KR"),
            cp(52936, "Chinese Simplified (HZ)", "الصينية المبسطة (HZ)", "HZ-GB-2312", "HZ"),
            cp(54936, "Chinese Simplified (GB18030)", "الصينية المبسطة (GB18030)", "GB18030"),
            cp(65000, "Unicode (UTF-7)", "يونيكود (UTF-7)", "UTF-7")
        )

        /** EncodingHelper.GetEncodings: UTF-8 with BOM, UTF-8 without, then the code pages (only those this phone can read). */
        val all: List<TextEnc> by lazy { listOf(Utf8WithBom, Utf8WithoutBom) + CODE_PAGES.filter { it.charset != null } }

        fun ofCodePage(codePage: Int): TextEnc? = if (codePage == 65001) Utf8WithBom else CODE_PAGES.firstOrNull { it.codePage == codePage && it.charset != null }

        fun ofKey(key: String?): TextEnc? = all.firstOrNull { it.key == key }
    }
}

/**
 * 3.0.36: Subtitle Edit's reading and writing of a subtitle file's text:
 * - [detect]: LanguageAutoDetect.GetEncodingFromFile — the byte order mark; UTF-16 without one
 *   (GetUtf16WithoutByteOrderMark); UTF-8 (IsUtf8, to the last byte); then the ANSI code page from the
 *   bytes (DetectAnsiEncoding). Of DetectAnsiEncoding its Arabic-script steps are here, word for word:
 *   LooksLikeArabicScriptInWindows1256, then the Arabic, Persian and Urdu words read as 1256 against the
 *   Hebrew words read as 1255. Its steps for other languages (Cyrillic, Greek, CJK, Central European,
 *   Baltic, Turkish, Western…) and UTF.Unknown's guess are not: such a file reads as Windows-1252, the
 *   code page Subtitle Edit falls back to, and its encoding is chosen by hand ([preview]).
 * - [read]: FileUtil.ReadAllTextShared (the BOM of the encoding read with is dropped).
 * - [preview]: ManualChosenEncoding's preview (the first 100,000 bytes, NUL shown as a space).
 * - [write]: File.WriteAllText with the encoding: UTF-8 with or without its BOM; UTF-16/32 with
 *   theirs; a code page writes «?» for a letter it does not have.
 */
object SeEncoding {
    private val W1252: Charset by lazy { Charset.forName("windows-1252") }
    private val W1255: Charset by lazy { Charset.forName("windows-1255") }
    private val W1256: Charset by lazy { Charset.forName("windows-1256") }

    private fun u(b: ByteArray, i: Int) = b[i].toInt() and 0xFF

    /** GetEncodingFromFile (with Subtitle Edit's defaults: default encoding UTF-8, ANSI guessed). */
    fun detect(bytes: ByteArray): TextEnc {
        val utf8 = TextEnc.Utf8WithBom
        if (bytes.size < 3) return utf8
        val b = { i: Int -> if (i < bytes.size) u(bytes, i) else -1 }
        return when {
            b(0) == 0xEF && b(1) == 0xBB && b(2) == 0xBF -> TextEnc.Utf8WithBom
            b(0) == 0xFF && b(1) == 0xFE && b(2) == 0 && b(3) == 0 -> TextEnc.ofCodePage(12000) ?: utf8
            b(0) == 0xFF && b(1) == 0xFE -> TextEnc.ofCodePage(1200) ?: utf8
            b(0) == 0xFE && b(1) == 0xFF -> TextEnc.ofCodePage(1201) ?: utf8
            b(0) == 0 && b(1) == 0 && b(2) == 0xFE && b(3) == 0xFF -> TextEnc.ofCodePage(12001) ?: utf8
            b(0) == 0x2B && b(1) == 0x2F && b(2) == 0x76 && (b(3) == 0x38 || b(3) == 0x39 || b(3) == 0x2B || b(3) == 0x2F) -> TextEnc.ofCodePage(65000) ?: utf8
            bytes.size > 12 -> {
                val buffer = if (bytes.size > 500_000) bytes.copyOf(500_000) else bytes
                utf16WithoutByteOrderMark(buffer)?.let { return it }
                val (isUtf8, couldBeUtf8) = isUtf8(buffer, buffer.size < bytes.size)
                when {
                    isUtf8 -> TextEnc.Utf8WithoutBom
                    couldBeUtf8 -> TextEnc.Utf8WithoutBom // the default encoding is UTF-8: kept
                    else -> detectAnsi(buffer)
                }
            }
            else -> utf8
        }.let { if (it.isUtf8) (if (hasUtf8Bom(bytes)) TextEnc.Utf8WithBom else TextEnc.Utf8WithoutBom) else it }
    }

    fun hasUtf8Bom(bytes: ByteArray): Boolean = bytes.size >= 3 && u(bytes, 0) == 0xEF && u(bytes, 1) == 0xBB && u(bytes, 2) == 0xBF

    /** GetUtf16WithoutByteOrderMark: NUL bytes in the even or the odd places only. */
    fun utf16WithoutByteOrderMark(buffer: ByteArray): TextEnc? {
        val length = buffer.size - buffer.size % 2
        if (length < 64) return null
        var evenZeros = 0
        var oddZeros = 0
        var i = 0
        while (i < length) {
            if (buffer[i].toInt() == 0) evenZeros++
            if (buffer[i + 1].toInt() == 0) oddZeros++
            i += 2
        }
        val pairs = length / 2
        if (evenZeros > pairs * 0.4 && oddZeros < pairs * 0.02) return TextEnc.ofCodePage(1201)
        if (oddZeros > pairs * 0.4 && evenZeros < pairs * 0.02) return TextEnc.ofCodePage(1200)
        return null
    }

    /**
     * IsUtf8: (is UTF-8, could be UTF-8). Not UTF-8 when a byte is not of a UTF-8 sequence, to the very end
     * ([isCutOff]: only a buffer cut from a longer file may end inside a sequence), or when no letter is
     * of more than one byte; could be when nothing is wrong.
     */
    fun isUtf8(buffer: ByteArray, isCutOff: Boolean): Pair<Boolean, Boolean> {
        var utf8Count = 0
        var i = 0
        while (i < buffer.size) {
            val b = u(buffer, i)
            if (b <= 127) { i++; continue }
            val sequenceLength = when (b) {
                in 194..223 -> 2
                in 224..239 -> 3
                in 240..244 -> 4
                else -> return false to false
            }
            if (i + sequenceLength > buffer.size && !isCutOff) return false to false
            val end = minOf(i + sequenceLength, buffer.size)
            for (j in i + 1 until end) {
                val c = u(buffer, j)
                if (c < 128 || c > 191) return false to false
            }
            if (i + sequenceLength <= buffer.size) utf8Count++
            i += sequenceLength
        }
        return (utf8Count > 0) to true
    }

    /** DetectAnsiEncoding, its Arabic-script steps (see the class); otherwise Windows-1252. */
    fun detectAnsi(buffer: ByteArray): TextEnc {
        val w1252 = TextEnc.ofCodePage(1252)!!
        return try {
            val arabic = TextEnc.ofCodePage(1256)!!
            val text1256 = String(buffer, W1256)
            if (looksLikeArabicScriptInWindows1256(text1256, buffer)) return arabic
            // (Cyrillic words are not counted here: none)
            val cyrillicCount = 0
            val wordMinCount = maxOf(1, buffer.size / 300)
            val arabicScriptCount = maxOf(Words.count(text1256, Words.ARABIC), Words.count(text1256, Words.FARSI), Words.count(text1256, Words.URDU))
            val hebrewCount = Words.count(String(buffer, W1255), Words.HEBREW)
            if (arabicScriptCount > 5 || arabicScriptCount > wordMinCount && arabicScriptCount > cyrillicCount) {
                return if (hebrewCount > arabicScriptCount) TextEnc.ofCodePage(1255)!! else arabic
            }
            if (hebrewCount > 5) return TextEnc.ofCodePage(1255)!!
            w1252
        } catch (e: Exception) {
            w1252
        }
    }

    /**
     * LooksLikeArabicScriptInWindows1256: the bytes outside ASCII, read as 1256, are nearly all Arabic,
     * Persian or Urdu letters (or ZWNJ, RLM, Arabic punctuation and marks), in runs (words), with alef
     * as common as in those languages, or a letter only Persian and Urdu write (پ چ ژ گ ک).
     */
    fun looksLikeArabicScriptInWindows1256(text1256: String, buffer: ByteArray): Boolean {
        var letters = 0
        var alef = 0
        var persianOrUrdu = 0
        var other = 0
        var highBytes = 0
        var inRun = 0
        var highRowLetters = 0
        var i = 0
        while (i < buffer.size && i < text1256.length) {
            if (u(buffer, i) < 0x80) { i++; continue }
            highBytes++
            if (i > 0 && u(buffer, i - 1) >= 0x80 || i + 1 < buffer.size && u(buffer, i + 1) >= 0x80) inRun++
            val c = text1256[i]
            if (c == 'ا') { // ا
                alef++
                letters++
            } else if (c == 'پ' || c == 'چ' || c == 'ژ' || c == 'گ' || c == 'ک') { // پ چ ژ گ ک
                persianOrUrdu++
                letters++
            } else if (c in 'ء'..'ي' || c in 'ٹ'..'ے') { // ء-ي, ٹ-ے
                letters++
                if (u(buffer, i) >= 0xE1) highRowLetters++ // ل م ن ه و ى ي ے
            } else if (c in 'ً'..'ْ' || // harakat
                c in '‌'..'‏' || // ZWNJ, ZWJ, LRM, RLM
                c == '،' || c == '؛' || c == '؟' || c == '«' || c == '»' || // ، ؛ ؟ « »
                c == '…' || c == '–' || c == '—' || c in '‘'..'”' // … – — ‘ ’ “ ”
            ) {
                // neutral
            } else {
                other++
            }
            i++
        }
        return letters >= 6 &&
            other * 20 <= letters &&
            inRun * 10 >= highBytes * 8 &&
            (persianOrUrdu > 0 || highRowLetters > 0 && alef * 20 >= letters)
    }

    /** FileUtil.ReadAllTextShared: the text in [enc]; the BOM of UTF-8 read as UTF-8, of UTF-16 LE read as UTF-16 LE, dropped. */
    fun read(bytes: ByteArray, enc: TextEnc): String {
        val cs = enc.charset ?: Charsets.UTF_8
        if (bytes.size > 3 && enc.isUtf8 && hasUtf8Bom(bytes)) return String(bytes, 3, bytes.size - 3, cs)
        if (bytes.size > 2 && enc.codePage == 1200 && u(bytes, 0) == 0xFF && u(bytes, 1) == 0xFE) return String(bytes, 2, bytes.size - 2, cs)
        return String(bytes, cs)
    }

    /** ManualChosenEncoding's preview: the first 100,000 bytes in [enc], NUL as a space. */
    fun preview(bytes: ByteArray, enc: TextEnc, max: Int = 100_000): String =
        String(bytes, 0, minOf(max, bytes.size), enc.charset ?: Charsets.UTF_8).replace('\u0000', ' ')

    /** File.WriteAllText(text, encoding): UTF-8 with or without its BOM, UTF-16/32 with their BOM, a code page as it is. */
    fun write(text: String, enc: TextEnc): ByteArray {
        val cs = enc.charset ?: Charsets.UTF_8
        val bom: ByteArray = when {
            enc.utf8Bom == true -> byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
            enc.codePage == 1200 -> byteArrayOf(0xFF.toByte(), 0xFE.toByte())
            enc.codePage == 1201 -> byteArrayOf(0xFE.toByte(), 0xFF.toByte())
            enc.codePage == 12000 -> byteArrayOf(0xFF.toByte(), 0xFE.toByte(), 0, 0)
            enc.codePage == 12001 -> byteArrayOf(0, 0, 0xFE.toByte(), 0xFF.toByte())
            else -> ByteArray(0)
        }
        val body = text.removePrefix("﻿")
        val encoder = cs.newEncoder().onMalformedInput(CodingErrorAction.REPLACE).onUnmappableCharacter(CodingErrorAction.REPLACE)
        runCatching { encoder.replaceWith("?".toByteArray(Charsets.US_ASCII)) }
        val buf = encoder.encode(CharBuffer.wrap(body))
        val out = ByteArray(bom.size + buf.remaining())
        System.arraycopy(bom, 0, out, 0, bom.size)
        buf.get(out, bom.size, buf.remaining())
        return out
    }

    /** How many letters of [text] [enc] cannot hold (written as «?»): none for UTF. */
    fun unmappable(text: String, enc: TextEnc): Int {
        if (enc.isUtf8 || enc.codePage in setOf(1200, 1201, 12000, 12001, 54936, 65000)) return 0
        val cs = enc.charset ?: return 0
        val encoder = cs.newEncoder()
        var n = 0
        var i = 0
        val seen = HashMap<Int, Boolean>()
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val len = Character.charCount(cp)
            if (cp >= 0x80) {
                val ok = seen.getOrPut(cp) { encoder.canEncode(text.substring(i, i + len)) }
                if (!ok) n++
            }
            i += len
        }
        return n
    }

    /**
     * WordListIndex's count for these lists: how many times a word of [words] stands as a whole word in
     * the text (a word character as .NET's \b has it: letters, marks Mn, digits Nd, Pc, ZWNJ and ZWJ),
     * the entries tried in their order at each word's start, as the regex \b(a|b|…)\b did.
     */
    object Words {
        fun isWordChar(c: Char): Boolean = when (Character.getType(c).toByte()) {
            Character.UPPERCASE_LETTER, Character.LOWERCASE_LETTER, Character.TITLECASE_LETTER, Character.MODIFIER_LETTER, Character.OTHER_LETTER,
            Character.NON_SPACING_MARK, Character.DECIMAL_DIGIT_NUMBER, Character.CONNECTOR_PUNCTUATION -> true
            else -> c == '‌' || c == '‍'
        }

        fun count(text: String, words: Array<String>): Int {
            var n = 0
            var i = 0
            val len = text.length
            while (i < len) {
                if (!isWordChar(text[i]) || i > 0 && isWordChar(text[i - 1])) { i++; continue }
                var matched = -1
                for (w in words) {
                    val e = i + w.length
                    if (e <= len && text.regionMatches(i, w, 0, w.length, ignoreCase = true) && (e == len || !isWordChar(text[e]))) { matched = e; break }
                }
                if (matched > 0) { n++; i = matched } else i++
            }
            return n
        }

        /** LanguageAutoDetect.AutoDetectWordsArabic (25 entries, as in libse). */
        val ARABIC = arrayOf(
            "من", "هل", "لا", "في", "لقد", "ما", "ماذا", "يا", "هذا", "إلى", "على", "أنا",
            "أنت", "حسناً", "أيها", "كان", "كيف", "يكون", "هذه", "هذان", "الذي", "التي", "الذين", "هناك",
            "هنالك"
        )
    
        /** LanguageAutoDetect.AutoDetectWordsFarsi (163 entries, as in libse). */
        val FARSI = arrayOf(
            "این", "برای", "اون", "سیب", "کال", "رو", "خيلي", "آره", "بود", "اون", "نيست", "اينجا",
            "باشه", "سلام", "ميکني", "داري", "چيزي", "چرا", "خوبه", "که", "را", "به", "از", "با",
            "در", "است", "هست", "نیست", "نبود", "باشد", "تو", "او", "شما", "آنها", "اونها", "اینجا",
            "آنجا", "اونجا", "حالا", "الان", "امروز", "فردا", "دیروز", "همیشه", "هیچوقت", "هیچ", "چیزی", "کسی",
            "همه", "خیلی", "هنوز", "دیگه", "دیگر", "چی", "چه", "کجا", "کی", "چطور", "چقدر", "کدام",
            "بله", "نه", "خوب", "بد", "ممنون", "مرسی", "متشکرم", "لطفا", "لطفاً", "ببخشید", "متأسفم", "متاسفم",
            "خداحافظ", "آقا", "خانم", "مرد", "زن", "پسر", "دختر", "بچه", "مردم", "روز", "شب", "سال",
            "بار", "خانه", "خونه", "زندگی", "پول", "مرده", "زود", "دیر", "تنها", "درست", "البته", "واقعا",
            "واقعاً", "باید", "نباید", "میدونم", "می‌دونم", "نمیدونم", "نمی‌دونم", "می‌دانم", "نمی‌دانم", "فکر", "می‌کنم", "میکنم",
            "می‌کنی", "میکنی", "می‌کردم", "می‌خواهم", "میخوام", "می‌خوام", "می‌خواهی", "می‌خواهد", "می‌تونم", "می‌توانم", "نمی‌تونم", "گفتم",
            "گفت", "گفتی", "بگو", "ببین", "بیا", "برو", "کرد", "کردم", "کردی", "کار", "شهر", "تا",
            "یک", "یه", "دو", "داری", "دارم", "داره", "می‌کنیم", "بودی", "بودم", "بودند", "دروغ", "نگو",
            "حرف", "بزنیم", "فرصت", "بده", "پارسال", "صادق", "آرام", "کارخانه", "بسته", "رودخانه", "بالا", "بیاید",
            "جاده‌ها", "آب", "خانه‌ها", "تماشا", "می‌گفتند", "دیده", "آمدنش"
        )
    
        /** LanguageAutoDetect.AutoDetectWordsUrdu (23 entries, as in libse). */
        val URDU = arrayOf(
            "نہیں", "ایک", "ہیں", "کیا", "اور", "لئے", "ٹھیک", "ہوں", "مجھے", "تھا", "کرنے", "صرف",
            "ارے", "یہاں", "بہت", "لیکن", "ساتھ", "اپنے", "اچھا", "میرے", "چاہتا", "انہوں", "تمہیں"
        )
    
        /** LanguageAutoDetect.AutoDetectWordsHebrew (173 entries, as in libse). */
        val HEBREW = arrayOf(
            "אתה", "אולי", "הוא", "בסדר", "יודע", "טוב", "אֶת", "שֶׁל", "עַל", "הוּא", "אֲשֶׁר", "הִיא",
            "הַמְלֶט", "נָסִיךְ", "הֲלֹא", "עוֹד", "אֵין", "אֲנִי", "זֹאת", "וְלֹא", "כָּךְ", "הִנֵּה", "מְאֹד", "אֲדוֹנִי",
            "אני", "את", "היא", "אנחנו", "אתם", "הם", "הן", "זה", "זאת", "של", "על", "עם",
            "לא", "כן", "מה", "מי", "איפה", "למה", "מתי", "איך", "כמה", "יש", "אין", "היה",
            "הייתי", "היית", "יהיה", "רוצה", "יכול", "צריך", "חושב", "אומר", "אמרתי", "אמרת", "אמר", "רואה",
            "ראיתי", "בוא", "לך", "תן", "עשה", "עשיתי", "לעשות", "לדבר", "עכשיו", "היום", "מחר", "אתמול",
            "תמיד", "אף פעם", "כלום", "משהו", "מישהו", "הכל", "כל", "רק", "גם", "עוד", "כבר", "מאוד",
            "רע", "תודה", "בבקשה", "סליחה", "שלום", "אדוני", "גבירתי", "איש", "אנשים", "גבר", "אישה", "ילד",
            "ילדה", "ילדים", "יום", "לילה", "בוקר", "זמן", "שנה", "שנים", "פעם", "בית", "חיים", "אהבה",
            "כסף", "מת", "מהר", "ביחד", "לבד", "חבל", "אבל", "כי", "אם", "או", "אז", "שם",
            "פה", "כאן", "הזדמנות", "לשקר", "תשקר", "עבדתי", "מאוחר", "לומר", "מצטער", "להיות", "העיר", "שקטה",
            "המפעל", "נסגר", "הנהר", "יעלה", "הגשר", "נעלם", "הכבישים", "הוצפו", "הבתים", "המים", "הגבעה", "צפתה",
            "אמרו", "ראו", "מגיע", "ממני", "ממך", "לי", "לו", "לה", "לנו", "לכם", "להם", "אותי",
            "אותך", "אותו", "אותה", "אותנו", "שלי", "שלך", "שלו", "שלה", "שלנו", "הלילה", "תראה", "צריכים",
            "שעברה", "פעם אחת", "איש לא", "ציפה", "הייתה"
        )
    }
}
