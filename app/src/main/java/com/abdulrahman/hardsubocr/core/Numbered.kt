package com.abdulrahman.hardsubocr.core

/** 3.0.60: names that are told apart by a number: «الاسم»، «الاسم (2)»، «الاسم (3)». */
object Numbered {
    /** The name for one more of [name] beside [there]: itself while there is none, and after that the number after the highest there is — one deleted since leaves its number free for no other. */
    fun next(name: String, there: Collection<String>): String {
        val most = there.maxOfOrNull { numberOf(name, it) } ?: 0
        return if (most == 0) name else "$name (${most + 1})"
    }

    /** Which of [name] the one called [other] is: 1 for itself, 0 when it is none. */
    fun numberOf(name: String, other: String): Int = when {
        other.equals(name, ignoreCase = true) -> 1
        other.length > name.length + 3 && other.startsWith("$name (", ignoreCase = true) && other.endsWith(")") ->
            other.substring(name.length + 2, other.length - 1).takeIf { d -> d.length in 1..6 && d.all { it in '0'..'9' } }?.toInt() ?: 0
        else -> 0
    }

    /** [name] without what a file's name may not hold (the systems a memory card is read by do not agree: the strictest is followed). */
    fun fit(name: String): String = name.map { if (it in "\\/:*?\"<>|" || it < ' ') '_' else it }.joinToString("").trim().trimEnd('.').take(120).ifBlank { "_" }
}
