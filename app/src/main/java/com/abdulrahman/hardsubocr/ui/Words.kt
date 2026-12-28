package com.abdulrahman.hardsubocr.ui

import java.util.Locale
import kotlin.math.abs

/**
 * 3.0.54: how the interface writes counts, names, times and languages, in one place, so that a sentence reads the same on
 * every page: numbers with their Arabic plural, a name or a time in its own direction whatever stands around it.
 */
internal object Words {
    /** So many bytes: «412 KB»، «3.2 MB». */
    fun size(b: Long): String = ltr(if (b < 1024 * 1024) "${(b + 1023) / 1024} KB" else "%.1f MB".format(java.util.Locale.US, b / 1048576.0))

    /** [n] of something: «سطر واحد»، «سطران»، «5 أسطر»، «23 سطرًا»، «100 سطر». */
    fun count(n: Int, one: String, two: String, few: String, many: String, hundred: String): String {
        val r = abs(n) % 100
        return when {
            n == 1 -> one
            n == 2 -> two
            r in 3..10 -> "${num(n)} $few"
            r in 11..99 -> "${num(n)} $many"
            else -> "${num(n)} $hundred"
        }
    }

    fun num(n: Int): String = String.format(Locale.US, "%,d", n)

    fun lines(n: Int) = if (n == 0) "لا أسطر" else count(n, "سطر واحد", "سطران", "أسطر", "سطرًا", "سطر")
    /** After «من» and the like. */
    fun ofLines(n: Int) = if (n == 2) "سطرين" else lines(n)
    fun pictures(n: Int) = if (n == 0) "بلا صور" else count(n, "صورة واحدة", "صورتان", "صور", "صورة", "صورة")
    /** After «في» and the like, or as what is done: «قراءة 5 صور». */
    fun ofPictures(n: Int) = count(n, "صورة واحدة", "صورتين", "صور", "صورة", "صورة")
    fun ofPoints(n: Int) = count(n, "نقطة واحدة", "نقطتين", "نقاط", "نقطة", "نقطة")
    fun parts(n: Int) = count(n, "جزء واحد", "جزآن", "أجزاء", "جزءًا", "جزء")

    /** A part of a sentence that keeps its own direction: a name, a code, whatever it begins with. */
    fun apart(s: String): String = "\u2068$s\u2069"

    /** Read from left to right: times, versions, file kinds. */
    fun ltr(s: String): String = "\u2066$s\u2069"

    private val ARABIC = Regex("[\\u0590-\\u08FF\\uFB1D-\\uFDFF\\uFE70-\\uFEFC]")

    /**
     * A file's whole name. The kind of an Arabic name is written after it, «الحلقة 12 (SRT)»: joined to it, «.srt» runs into the
     * name's last number whichever way it is read.
     */
    fun file(name: String): String {
        val dot = name.lastIndexOf('.')
        if (dot <= 0 || name.length - dot > 7 || !ARABIC.containsMatchIn(name)) return apart(name)
        return apart(name.substring(0, dot)) + " " + ltr("(" + name.substring(dot + 1).uppercase(Locale.ROOT) + ")")
    }

    /** Without its kind, for a title. */
    fun title(name: String): String {
        val dot = name.lastIndexOf('.')
        return if (dot > 0 && name.length - dot <= 6 && name.substring(dot + 1).all { it.isLetterOrDigit() && it.code < 128 } && name.substring(dot + 1).any { it.isLetter() }) name.substring(0, dot) else name
    }

    /** «0:12:04.310»: a time a person reads, not a file. */
    fun clock(ms: Long, tenths: Boolean = false): String {
        val a = abs(ms)
        val s = a / 1000
        val t = if (tenths) String.format(Locale.US, ".%d", a % 1000 / 100) else ""
        return ltr((if (ms < 0) "−" else "") + if (s >= 3600) String.format(Locale.US, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) + t else String.format(Locale.US, "%d:%02d", s / 60, s % 60) + t)
    }

    /** How much later (+) or earlier (−): «+12.350 ث», «−2:05.200». */
    fun moved(ms: Long): String {
        val a = abs(ms)
        val sign = if (ms < 0) "−" else if (ms > 0) "+" else ""
        if (a < 60_000) return ltr(sign + String.format(Locale.US, "%.3f", a / 1000.0)) + " ث"
        val s = a / 1000
        return ltr(sign + (if (s >= 3600) String.format(Locale.US, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) else String.format(Locale.US, "%d:%02d", s / 60, s % 60)) + String.format(Locale.US, ".%03d", a % 1000))
    }

    fun seconds(ms: Long, digits: Int = 1): String = String.format(Locale.US, "%.${digits}f", ms / 1000.0) + "\u00A0ث"

    /** Three-letter codes to the two-letter ones the system names: the usual ones, and the older set films still carry. */
    private val TWO: Map<String, String> by lazy {
        val m = HashMap<String, String>()
        for (l in Locale.getISOLanguages()) runCatching { Locale(l).isO3Language }.getOrNull()?.takeIf { it.isNotEmpty() }?.let { m[it] = l }
        m.putAll(mapOf("fre" to "fr", "ger" to "de", "dut" to "nl", "chi" to "zh", "cze" to "cs", "gre" to "el", "per" to "fa", "rum" to "ro", "slo" to "sk", "alb" to "sq", "arm" to "hy", "baq" to "eu", "bur" to "my", "geo" to "ka", "ice" to "is", "mac" to "mk", "may" to "ms", "tib" to "bo", "wel" to "cy"))
        m
    }

    /** A language by the code a film's file gives («ara», «eng», «pt-BR»…), in Arabic; the code itself when it is not known. */
    fun language(code: String): String {
        if (code.isBlank()) return "لغة غير محددة"
        val c = code.trim().replace('_', '-')
        val l = Locale.forLanguageTag(TWO[c.lowercase(Locale.ROOT)] ?: c)
        val shown = l.getDisplayLanguage(Locale("ar"))
        return if (shown.isBlank() || shown.equals(l.language, true)) ltr(code) else shown + (l.country.takeIf { it.isNotEmpty() }?.let { " (${l.getDisplayCountry(Locale("ar"))})" } ?: "")
    }
}
