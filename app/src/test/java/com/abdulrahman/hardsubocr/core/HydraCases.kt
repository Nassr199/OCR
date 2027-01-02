package com.abdulrahman.hardsubocr.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

/**
 * Lines given to the original HYDRA 6.1 (ua.HYDRA.lua, run by LuaJIT as Aegisub runs it), what its window was filled in with, and
 * what it made of them; and the same asked of [Hydra].
 */
internal object HydraCases {
    private fun JsonObject.s(k: String) = this[k]?.jsonPrimitive?.contentOrNull
    private fun JsonObject.d(k: String, or: Double = 0.0) = this[k]?.jsonPrimitive?.doubleOrNull ?: or
    private fun JsonObject.on(k: String) = this[k]?.jsonPrimitive?.booleanOrNull == true
    private fun style(o: JsonObject): AssStyle {
        fun c(k: String, or: Int) = o.s(k)?.trim('&', 'H')?.toLong(16)?.toInt() ?: or
        return AssStyle(name = o.s("name")!!, size = o.d("fontsize", 48.0), primary = c("color1", 0xFFFFFF), secondary = 0xFF, outline = c("color3", 0), shadow = c("color4", 0), bold = o.on("bold"), italic = o.on("italic"), underline = o.on("underline"),
            scaleX = o.d("scale_x", 100.0), spacing = o.d("spacing"), angle = o.d("angle"), outlineWidth = o.d("outline", 2.0), shadowDepth = o.d("shadow", 2.0), alignment = o.d("align", 2.0).toInt(),
            marginL = o.d("margin_l", 10.0).toInt(), marginR = o.d("margin_r", 10.0).toInt(), marginV = o.d("margin_t", 10.0).toInt())
    }
    private fun line(o: JsonObject): SubEntry = SubEntry(o["start_time"]!!.jsonPrimitive.double().toLong(), o["end_time"]!!.jsonPrimitive.double().toLong(), o.s("text")!!, CueInfo(
        extra = o.s("style"), actor = o.s("actor"), effect = o.s("effect"), layer = o.d("layer").toInt(), marginL = o.s("margin_l"), marginR = o.s("margin_r"), marginV = o.s("margin_t")))
    private fun JsonPrimitive.double() = content.toDouble()

    private val PLACES = mapOf("before last char." to Hydra.Place.BEFORE_LAST, "in the middle" to Hydra.Place.SHARE, "custom pattern" to Hydra.Place.PATTERN, "section" to Hydra.Place.SECTION, "every char." to Hydra.Place.EVERY_LETTER,
        "every word" to Hydra.Place.EVERY_WORD, "text position" to Hydra.Place.POSITION, "replace {•}" to Hydra.Place.BELL, "replace {~}" to Hydra.Place.WAVE, "replace \\N" to Hydra.Place.BREAK)
    private val SPECIAL = listOf("clean up tags", "sort tags in set order", "fscx -> fscy", "fscy -> fscx", "convert clip <-> iclip", "convert clip to drawing", "convert drawing to clip", "size transform from clip", "create shadow from clip",
        "shad -> xshad+yshad", "create 3D effect from shadow", "convert strikeout to selected", "move colour tag to first block", "back and forth transform", "chequerboard clip", "select overlaps", "split line in 3 parts").zip(Hydra.Special.entries).toMap()

    fun ask(r: JsonObject): Hydra.Ask {
        val v = HashMap<String, Double>(); for ((k, t) in Hydra.VALUES.map { (if (it == "fsp") "spac" else it) to it }) if (r.on(k + "1")) v[t] = r.d(k + "2")
        val col = HashMap<Int, Int>(); val alp = HashMap<Int, Int>()
        for (c in 1..4) { if (r.on("k$c")) r.s("c$c")!!.let { h -> col[c] = AssColor.fromHex(h.substring(1, 7))!! and 0xFFFFFF }; if (r.on("arf$c")) alp[c] = r.s("alph$c")!!.toInt(16) }
        if (r.on("arfa")) alp[0] = r.s("alpha")!!.toInt(16)
        val pres = r.s("tagpres"); val at = r.s("linetext"); val part = pres?.let { Regex("(\\d)/(\\d) of text").find(it) }
        val gt = r.s("gtype")
        return Hydra.Ask(
            Hydra.Tags(v, col, alp, listOf("italix" to 'i', "bolt" to 'b', "under" to 'u', "strike" to 's').filter { r.on(it.first) }.map { it.second }.toSet(), if (r.on("an1")) r.s("an2")!!.toInt() else null,
                if (r.on("fade")) r.d("fadin") to r.d("fadout") else null, r.on("glo"), r.on("q2"), r.s("moretags") ?: ""),
            Hydra.Only(r.s("applay")?.toIntOrNull(), r.s("applst"), r.s("applac")?.takeIf { it != "All Actors" }, r.s("applef")?.takeIf { it != "All Effects" }, r.s("appltx") ?: "", r.on("exc")),
            if (part != null) Hydra.Place.SHARE else PLACES[pres] ?: if (at != null && '*' in at) Hydra.Place.MARK else Hydra.Place.START, at ?: "", part?.let { it.groupValues[1].toDouble() / it.groupValues[2].toDouble() } ?: 0.5,
            r.d("add"), r.d("trin"), r.d("trout"), r.on("tend"), r.d("accel", 1.0), when (r.s("tmode")) { "add2first" -> Hydra.Mode.FIRST; "add2all" -> Hydra.Mode.ALL; "all tag blocks" -> Hydra.Mode.BLOCKS; else -> Hydra.Mode.NORMAL }, r.d("int"), r.on("relative"),
            when (gt) { "vertical" -> Hydra.Gradient.VERTICAL; "horizontal" -> Hydra.Gradient.HORIZONTAL; "by line" -> Hydra.Gradient.LINES; else -> Hydra.Gradient.LETTERS }, r.d("stripe", 2.0), r.on("middle"), r.on("hsl"), r.on("short"), r.on("last"),
            letters = if (gt == "by character") at?.toIntOrNull() ?: 1 else 1, fromRight = false)
    }

    class Case(val n: Int, val button: String, val ask: Hydra.Ask, val lines: List<SubEntry>, val got: List<SubEntry>, val picked: List<Int>, val told: String, val failed: Boolean, val special: String?)

    fun styles(json: String): Map<String, AssStyle> = Json.parseToJsonElement(json).jsonArray.map { style(it.jsonObject) }.associateBy { it.name }
    fun read(json: String, n: Int): Case {
        val o = Json.parseToJsonElement(json).jsonObject; val r = o["res"]!!.jsonObject; val g = o["got"]!!.jsonObject
        return Case(n, o.s("button")!!, ask(r), (o["lines"] as JsonArray).map { line(it.jsonObject) }, (g["lines"] as JsonArray).map { line(it.jsonObject) }, g["sel"]!!.jsonArray.map { it.jsonPrimitive.int }, g["told"]!!.jsonArray.joinToString(" | ") { it.jsonPrimitive.content }, g.s("error") != null, r.s("spec"))
    }

    fun run(c: Case, styles: Map<String, AssStyle>): Hydra.Done {
        val h = Hydra({ e -> styles[e.info?.extra ?: "Default"] ?: styles["Default"]!! }, 1280, 720)
        return when (c.button) { "Apply" -> h.apply(c.lines, c.ask); "Transform" -> h.transform(c.lines, c.ask); "Gradient" -> h.gradient(c.lines, c.ask); else -> h.special(SPECIAL[c.special]!!, c.lines, c.ask) }
    }

    /** What is written otherwise, and means the same: «-0», «\1c», an alpha with half its marks. */
    fun same(t: String): String = t.replace("\\1c&", "\\c&").replace(Regex("(\\\\[1234]a)H([0-9A-F]{2})(?=[\\\\})])"), "$1&H$2&").replace(Regex("(?<=[a-z(, ])-0(?=[\\\\}),])"), "0")

    /**
     * Where the original does not do what its manual says, or loses something, and [Hydra] does not follow it ([Hydra]'s own words tell of them).
     */
    fun astray(c: Case): Boolean {
        fun any(p: String) = Regex(p).let { r -> c.lines.any { r.containsMatchIn(it.text) } }
        return when {
            // a step between one line and none
            "nan" in c.told || c.got.any { "nan" in it.text } || c.failed && c.told.isEmpty() -> true
            c.button == "Transform" -> c.ask.relative && c.ask.mode == Hydra.Mode.BLOCKS
            // the values a line begins with, written into one that has too few letters to change over
            c.button == "Gradient" -> c.ask.gradient == Hydra.Gradient.LETTERS && c.lines.any { Hydra.nobrea(it.text).let { t -> t.length in 1..c.ask.letters } } || c.ask.gradient == Hydra.Gradient.LINES && Regex("^\\{[^}]*\\\\1c").containsMatchIn(c.lines[0].text)
            c.button == "Apply" -> false
            else -> when (c.special) {
                "convert clip to drawing" -> any("clip\\([-\\d.]+,")
                "split line in 3 parts" -> c.ask.t1 > 0
                "fscx -> fscy", "fscy -> fscx" -> any("\\\\fsc[xy]")
                "convert drawing to clip" -> c.lines.size > 1
                "create shadow from clip" -> any("\\\\[xy]shad-")
                else -> false
            }
        }
    }

    /** Null: as the original has it; else, what differs. */
    fun differs(c: Case, styles: Map<String, AssStyle>): String? {
        val d = try { run(c, styles) } catch (s: Hydra.Stop) { return if (c.failed) null else "stopped: ${s.why} (the original: ${c.told.take(80)})" }
        if (c.failed) return "the original stopped: ${c.told.take(100)}"
        if (d.picked != null) return if (d.picked == c.picked) null else "picked ${d.picked}, the original ${c.picked}"
        val a = d.lines.map { it.e }; if (a.size != c.got.size) return "${a.size} lines, the original ${c.got.size}"
        for (k in a.indices) { val x = a[k]; val y = c.got[k]
            if (same(x.text) != same(y.text)) return "line $k\n     was ${c.lines[d.lines[k].of].text}\n    here ${x.text}\n   there ${y.text}"
            if (x.startMs != y.startMs || x.endMs != y.endMs || (x.info?.layer ?: 0) != (y.info?.layer ?: 0) || (x.info?.effect ?: "") != (y.info?.effect ?: "")) return "line $k: ${x.startMs}-${x.endMs} ${x.info?.layer} ${x.info?.effect}, there ${y.startMs}-${y.endMs} ${y.info?.layer} ${y.info?.effect}"
        }
        return null
    }
}
