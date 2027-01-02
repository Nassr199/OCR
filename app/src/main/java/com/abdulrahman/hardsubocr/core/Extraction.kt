package com.abdulrahman.hardsubocr.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put

/**
 * 3.0.60: what is remembered of an extraction of a film: where it was saved, and what its pictures were made by. Each has a
 * folder of its own, named after the film — its subtitle, its pictures, the texts of the picture and a report —, and none is
 * written over by the next. The film's pictures are the same whenever it is scanned by the same [recipe]: read by another
 * engine, they need no second scan, and the subtitle it makes is put beside the first.
 *
 * The folders are kept as [com.abdulrahman.hardsubocr.data.FolderRef] writes itself.
 */
data class Extraction(
    /** The film: its name, its size and its length. */
    val film: String,
    /** The film's name without its ending: its files are called after it. */
    val name: String,
    /** Its regions and what was looked for in them, and which engine found the lines ([recipe]). */
    val recipe: String,
    val folder: String,
    /** The pictures of its lines, and those of the picture's own texts; null: none, or deleted since. */
    val pictures: String?, val texts: String?,
    val lines: Int, val textCount: Int,
    /** The engines its pictures were read by, in the order they did. */
    val readers: List<String>,
    val at: Long
) {
    fun json(): JsonObject = buildJsonObject {
        put("film", film); put("name", name); put("recipe", recipe); put("folder", folder)
        pictures?.let { put("pictures", it) }; texts?.let { put("texts", it) }
        put("lines", lines.toLong()); put("textCount", textCount.toLong()); put("at", at)
        put("readers", buildJsonArray { readers.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } })
    }

    companion object {
        /** Grows when the engine finds other lines, or other times, than the version before it: pictures of an older one are not offered in place of a scan. */
        const val ENGINE = 64
        /** So many are remembered. */
        const val MOST = 200
        /** The folders of its pictures, in its own: its lines', and those of the picture's own texts: the film's name and this after it. */
        const val PICTURES = "_RGBImages"; const val TEXTS = "_ScreenTexts"

        fun film(name: String, size: Long, lengthMs: Long) = "$name|$size|$lengthMs"
        /** [regions]: each one's left, top, right and bottom, in shares of the picture. */
        fun recipe(regions: List<FloatArray>, dark: Boolean, dialogue: Boolean, texts: Boolean, lang: SubLang) =
            "e$ENGINE|" + regions.joinToString("+") { r -> r.joinToString(",") { "%.4f".format(java.util.Locale.ROOT, it) } } + "|${if (dark) "dark" else ""}|${if (!texts) "" else if (dialogue) "texts" else "texts alone"}|${lang.code}"

        fun of(o: JsonObject): Extraction? = runCatching {
            fun s(k: String): String? = o[k]?.jsonPrimitive?.contentOrNull
            fun n(k: String): Long = o[k]?.jsonPrimitive?.longOrNull ?: 0L
            Extraction(s("film")!!, s("name")!!, s("recipe")!!, s("folder")!!, s("pictures"), s("texts"), n("lines").toInt(), n("textCount").toInt(),
                o["readers"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty(), n("at"))
        }.getOrNull()

        fun all(text: String): List<Extraction> = runCatching { (Json.parseToJsonElement(text) as JsonArray).mapNotNull { of(it.jsonObject) } }.getOrDefault(emptyList())
        fun text(all: List<Extraction>): String = buildJsonArray { all.forEach { add(it.json()) } }.toString()

        /** The file one more reading of an extraction's pictures is written to: the film's own name, and once there is one of that name, the engine's after it. */
        fun srtName(name: String, reader: String, there: Collection<String>): String {
            if (there.none { it.equals("$name.srt", ignoreCase = true) }) return "$name.srt"
            return Numbered.next("$name - ${Numbered.fit(reader)}", there.filter { it.endsWith(".srt", ignoreCase = true) }.map { it.dropLast(4) }) + ".srt"
        }
    }
}
