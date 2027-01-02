package com.abdulrahman.hardsubocr.core

import java.io.EOFException
import java.io.IOException
import java.io.InputStream

/**
 * 3.0.46: the header of a GGUF file (llama.cpp's model format), read before a file is taken in as a local model:
 * whether it is a GGUF at all, a language model or a vision file (a "projector", architecture `clip`), its
 * architecture, name and quantization, and whether its chat template has a thinking block. Only the header is read
 * (a few hundred KB at most; the vocabulary's long arrays are stepped over), never the weights.
 *
 * Format (little-endian): "GGUF", version (u32, 2 or 3), tensor count (u64), key count (u64), then each key: a
 * string (u64 length + UTF-8), a type (u32) and its value. Strings and arrays carry their own lengths.
 */
object Gguf {

    class Header(val version: Int, val tensorCount: Long, val values: Map<String, Any>) {
        val architecture: String? get() = values["general.architecture"] as? String
        val name: String? get() = (values["general.name"] as? String)?.takeIf { it.isNotBlank() }
        val sizeLabel: String? get() = (values["general.size_label"] as? String)?.takeIf { it.isNotBlank() }
        val fileType: Int? get() = (values["general.file_type"] as? Number)?.toInt()
        val chatTemplate: String? get() = values["tokenizer.chat_template"] as? String

        /** A vision file (mmproj): llama.cpp's `clip` architecture, or keys of a vision encoder. */
        val isVisionProjector: Boolean
            get() = architecture == "clip" || values["clip.has_vision_encoder"] == true || values.containsKey("clip.projector_type")

        val projectorType: String? get() = values["clip.projector_type"] as? String

        /** "Q4_K_M", "F16"…, from general.file_type (vision files often carry none). */
        val quantization: String? get() = fileType?.let { quantName(it) }

        /** A chat template with a thinking block (Qwen3 / Qwen3.5 and their fine-tunes). */
        val thinks: Boolean get() = chatTemplate?.contains("<think>") == true
    }

    /** Thrown for anything that is not a readable GGUF header. */
    class NotGguf(message: String) : IOException(message)

    private const val MAGIC = 0x46554747 // "GGUF" read as a little-endian u32

    /** Keys kept (the rest of the header is read past): what the app shows and checks. */
    private fun keep(key: String): Boolean =
        key.startsWith("general.") || key == "tokenizer.chat_template" || key.startsWith("clip.") ||
            key.endsWith(".block_count") || key.endsWith(".context_length")

    /** Reads the header from [input] (left positioned after it). [maxKeys]: a sanity limit against damaged files. */
    fun read(input: InputStream, maxKeys: Long = 100_000): Header {
        val r = Reader(input)
        val magic = try { r.u32() } catch (e: EOFException) { throw NotGguf("الملف فارغ") }
        if (magic != MAGIC) throw NotGguf("ليس ملف GGUF")
        val version = r.u32()
        if (version < 2 || version > 3) throw NotGguf("إصدار GGUF غير مدعوم ($version)")
        val tensors = r.u64()
        val keys = r.u64()
        if (tensors < 0 || keys < 0 || keys > maxKeys) throw NotGguf("ترويسة GGUF تالفة")
        val values = LinkedHashMap<String, Any>()
        for (i in 0 until keys) {
            val key = r.string(64 * 1024)
            val type = r.u32()
            if (keep(key)) {
                val v = r.value(type, keepArrays = false)
                if (v != null) values[key] = v
            } else {
                r.skipValue(type)
            }
        }
        return Header(version, tensors, values)
    }

    /** llama.cpp's llama_ftype numbers → their names. */
    fun quantName(ftype: Int): String = when (ftype) {
        0 -> "F32"; 1 -> "F16"; 2 -> "Q4_0"; 3 -> "Q4_1"; 7 -> "Q8_0"; 8 -> "Q5_0"; 9 -> "Q5_1"
        10 -> "Q2_K"; 11 -> "Q3_K_S"; 12 -> "Q3_K_M"; 13 -> "Q3_K_L"; 14 -> "Q4_K_S"; 15 -> "Q4_K_M"
        16 -> "Q5_K_S"; 17 -> "Q5_K_M"; 18 -> "Q6_K"; 19 -> "IQ2_XXS"; 20 -> "IQ2_XS"; 21 -> "Q2_K_S"
        22 -> "IQ3_XS"; 23 -> "IQ3_XXS"; 24 -> "IQ1_S"; 25 -> "IQ4_NL"; 26 -> "IQ3_S"; 27 -> "IQ3_M"
        28 -> "IQ2_S"; 29 -> "IQ2_M"; 30 -> "IQ4_XS"; 31 -> "IQ1_M"; 32 -> "BF16"; 36 -> "TQ1_0"; 37 -> "TQ2_0"
        38 -> "MXFP4"
        else -> "ftype $ftype"
    }

    private class Reader(private val input: InputStream) {
        private val buf = ByteArray(8)

        private fun fill(n: Int) {
            var off = 0
            while (off < n) {
                val k = input.read(buf, off, n - off)
                if (k < 0) throw EOFException()
                off += k
            }
        }

        fun u8(): Int { fill(1); return buf[0].toInt() and 0xFF }
        fun u16(): Int { fill(2); return (buf[0].toInt() and 0xFF) or ((buf[1].toInt() and 0xFF) shl 8) }
        fun u32(): Int { fill(4); return (buf[0].toInt() and 0xFF) or ((buf[1].toInt() and 0xFF) shl 8) or ((buf[2].toInt() and 0xFF) shl 16) or ((buf[3].toInt() and 0xFF) shl 24) }
        fun u64(): Long {
            fill(8)
            var v = 0L
            for (i in 7 downTo 0) v = (v shl 8) or (buf[i].toLong() and 0xFF)
            return v
        }

        fun skip(n: Long) {
            if (n < 0) throw NotGguf("ترويسة GGUF تالفة")
            var left = n
            while (left > 0) {
                val k = input.skip(left)
                if (k > 0) { left -= k; continue }
                if (input.read() < 0) throw EOFException()
                left--
            }
        }

        fun string(limit: Int): String {
            val n = u64()
            if (n < 0 || n > limit) throw NotGguf("ترويسة GGUF تالفة (نص بطول $n)")
            val b = ByteArray(n.toInt())
            var off = 0
            while (off < b.size) {
                val k = input.read(b, off, b.size - off)
                if (k < 0) throw EOFException()
                off += k
            }
            return b.toString(Charsets.UTF_8)
        }

        private fun size(type: Int): Int = when (type) {
            0, 1, 7 -> 1; 2, 3 -> 2; 4, 5, 6 -> 4; 10, 11, 12 -> 8
            else -> -1
        }

        /** A value of [type]: numbers, booleans and strings (a chat template can be long: up to 1 MB). */
        fun value(type: Int, keepArrays: Boolean): Any? = when (type) {
            0 -> u8(); 1 -> u8().toByte().toInt(); 2 -> u16(); 3 -> u16().toShort().toInt()
            4 -> u32().toLong() and 0xFFFFFFFFL; 5 -> u32(); 6 -> Float.fromBits(u32())
            7 -> u8() != 0
            8 -> string(1 shl 20)
            9 -> if (keepArrays) null else { skipArray(); null }
            10 -> u64(); 11 -> u64(); 12 -> Double.fromBits(u64())
            else -> throw NotGguf("نوع قيمة غير معروف ($type)")
        }

        fun skipValue(type: Int) {
            when (type) {
                8 -> skip(u64())
                9 -> skipArray()
                else -> {
                    val n = size(type)
                    if (n < 0) throw NotGguf("نوع قيمة غير معروف ($type)")
                    skip(n.toLong())
                }
            }
        }

        private fun skipArray() {
            val itemType = u32()
            val count = u64()
            if (count < 0) throw NotGguf("ترويسة GGUF تالفة")
            when (itemType) {
                8 -> for (i in 0 until count) skip(u64())
                9 -> throw NotGguf("مصفوفة متداخلة غير مدعومة")
                else -> {
                    val n = size(itemType)
                    if (n < 0) throw NotGguf("نوع قيمة غير معروف ($itemType)")
                    skip(count * n)
                }
            }
        }
    }
}
