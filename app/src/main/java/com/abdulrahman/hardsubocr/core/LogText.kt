package com.abdulrahman.hardsubocr.core

/**
 * 3.0.54: a line of the job's log as a person reads it: what happened, when in the film, and the text. The log itself (and the
 * report made of it) keeps the picture's own name, «0_12_04_310__0_12_06_120», which inside an Arabic line was shown turned round.
 */
object LogText {
    enum class Kind { READ, KEPT, EMPTY, AGAIN, FAILED, PICTURE, WARN, NOTE }

    /** [at]: where in the film (ms), when the line says; [name]: the picture's name, when it does not say a time. */
    class Row(val kind: Kind, val at: Long?, val name: String?, val text: String)

    private val NAME = Regex("""^(\d+)_(\d\d)_(\d\d)_(\d{3})(?:_\S*)?""")
    private val SPAN = Regex("""^(\d\d):(\d\d):(\d\d)[,.](\d{3})\s*→\s*(\d\d):(\d\d):(\d\d)[,.](\d{3})\s*""")
    private val MARKS = listOf("✓", "♻", "○", "↻", "✖", "🖼", "⚠")
    /** Any other sign a line begins with: only the text is shown, beside the app's own mark. */
    private val SIGN = Regex("""^[\p{So}\u2139\uFE0F]+\s*""")

    private fun kindOf(mark: String?): Kind = when (mark) { "✓" -> Kind.READ; "♻" -> Kind.KEPT; "○" -> Kind.EMPTY; "↻" -> Kind.AGAIN; "✖" -> Kind.FAILED; "⚠" -> Kind.WARN; else -> Kind.NOTE }

    private fun ms(g: List<String>, k: Int): Long = ((g[k].toLong() * 60 + g[k + 1].toLong()) * 60 + g[k + 2].toLong()) * 1000 + g[k + 3].toLong()

    fun of(line: String): Row {
        val mark = MARKS.firstOrNull { line.startsWith(it) }
        val rest = (if (mark == null) SIGN.replace(line, "") else line.substring(mark.length)).trimStart('\uFE0F', ' ').replace(" ⏎ ", " / ").replace("⏎", " / ")
        if (mark == "🖼") SPAN.find(rest)?.let { m ->
            val a = ms(m.groupValues, 1)
            val b = ms(m.groupValues, 5)
            val more = rest.substring(m.range.last + 1).trim().removeSurrounding("(", ")")
            return Row(Kind.PICTURE, a, null, listOfNotNull("صورة سطر", String.format(java.util.Locale.US, "%.1f ث", (b - a) / 1000.0), more.ifEmpty { null }).joinToString(" • "))
        }
        val read = rest.indexOf("  ←  ")
        val said = rest.indexOf("  —  ")
        val cut = if (read >= 0) read else said
        if (cut > 0 && (mark == "✓" || mark == "♻" || mark == "○" || mark == "↻" || mark == "✖")) {
            val name = rest.substring(0, cut).trim()
            val text = rest.substring(cut + 5).trim()
            val t = NAME.find(name)
            return if (t != null) Row(kindOf(mark), ms(t.groupValues, 1), null, text) else Row(kindOf(mark), null, name, text)
        }
        // 3.0.56: any other line that begins with a picture's name («0_12_04_310__0_12_06_120: …»): when it is, and what is said of it
        if (mark != null) NAME.find(rest)?.let { t -> return Row(kindOf(mark), ms(t.groupValues, 1), null, rest.substring(t.range.last + 1).trim().trimStart(':', '—', ' ')) }
        // (a word on the whole job: «✓ … جاهز», «○ تم تجاهل …»)
        return Row(if (mark == "✓" || mark == "○") Kind.NOTE else kindOf(mark), null, null, rest)
    }

    /** What the job is doing: its stage («المرحلة 2 من 2»), the work itself, and what does it (an engine's model). */
    class Phase(val stage: String, val work: String, val by: String)

    fun phase(text: String): Phase {
        val stage = if (text.startsWith("المرحلة") && " · " in text) text.substringBefore(" · ") else ""
        var work = if (stage.isEmpty()) text else text.substringAfter(" · ")
        var by = ""
        val open = work.lastIndexOf(" (")
        if (open > 0 && work.endsWith(")")) {
            by = work.substring(open + 2, work.length - 1)
            work = work.substring(0, open)
        }
        // «استخراج الصور 64% • 41230 إطار • 612 ترجمة»: its numbers have their own places on the card
        work = work.substringBefore(" •").replace(Regex("""\s+\d+(\.\d+)?%$"""), "")
        return Phase(stage, work.trim(), by.trim().takeUnless { it.all { c -> c.isDigit() } } ?: "")
    }
}
