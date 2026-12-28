package com.abdulrahman.hardsubocr.core

/**
 * 3.0.58: which films are read through FFmpeg ([Film]) and not by the phone itself, and what their pictures are called.
 *
 * The phone reads what it can, as it always did: MP4, Matroska and WebM with a picture it has a decoder for. FFmpeg reads the
 * files Android has no reader for, above all those of old works: AVI, WMV, RealMedia, FLV, OGM.
 */
object FilmKind {
    /** How much of a file's beginning [foreign] looks at. */
    const val HEAD = 16

    /**
     * A file of a kind Android has no reader of its own for, by its first bytes. (Some makers add one to their phones, each with
     * its own idea of when a frame of an AVI is shown: these are read the same way on every phone.)
     */
    fun foreign(head: ByteArray): Boolean {
        fun at(k: Int, what: String) = head.size >= k + what.length && what.indices.all { head[k + it].toInt() and 0xFF == what[it].code }
        return at(0, "RIFF") && at(8, "AVI ") ||
            at(0, "\u0030\u0026\u00B2\u0075\u008E\u0066\u00CF\u0011") ||   // Windows Media (ASF)
            at(0, ".RMF") || at(0, "FLV\u0001") || at(0, "OggS")
    }

    /** What Android names the picture's codec, of the old ones: their decoder on a phone, where it has one, is often for a part of them alone. */
    val OLD = setOf("video/mp4v-es", "video/3gpp", "video/mpeg", "video/mpeg2", "video/wvc1", "video/x-ms-wmv", "video/divx", "video/divx3", "video/x-vnd.on2.vp6", "video/mjpeg")

    /** The profile an H.264 picture is of, from the head the file has for it («csd-0»); 0: not told. */
    fun profile(csd: ByteArray): Int {
        for (k in 0..minOf(csd.size - 5, 16)) if (csd[k] == 0.toByte() && csd[k + 1] == 0.toByte() && csd[k + 2] == 1.toByte() && csd[k + 3].toInt() and 0x1F == 7) return csd[k + 4].toInt() and 0xFF
        return 0
    }

    /** H.264 of ten bits, or with all its colours: no phone's decoder was made for these. */
    fun beyond(profile: Int): Boolean = profile == 110 || profile == 122 || profile == 244 || profile == 44

    /** What people know a picture's codec by, from FFmpeg's name for it and the four letters its file has. */
    fun name(codec: String, letters: String): String {
        val four = letters.uppercase(java.util.Locale.ROOT)
        return when (codec) {
            "mpeg4" -> when (four) { "XVID", "XVIX" -> "XviD"; "DIVX" -> "DivX"; "DX50" -> "DivX 5"; "3IV2", "3IVX" -> "3ivx"; else -> "MPEG-4" }
            "msmpeg4v3" -> if (four.startsWith("DIV") || four.isEmpty()) "DivX 3" else "MS-MPEG-4 V3"
            "msmpeg4v2" -> "MS-MPEG-4 V2"
            "msmpeg4v1" -> "MS-MPEG-4 V1"
            "wmv1" -> "WMV 7"; "wmv2" -> "WMV 8"; "wmv3" -> "WMV 9"; "vc1" -> "VC-1"
            "rv10" -> "RealVideo"; "rv20" -> "RealVideo G2"; "rv30" -> "RealVideo 8"; "rv40" -> "RealVideo 9"; "rv60" -> "RealVideo 11"
            "h264" -> "H.264"; "hevc" -> "H.265"; "av1" -> "AV1"; "vp8" -> "VP8"; "vp9" -> "VP9"
            "vp6", "vp6f", "vp6a" -> "VP6"; "vp5" -> "VP5"; "vp3" -> "VP3"; "theora" -> "Theora"
            "mpeg1video" -> "MPEG-1"; "mpeg2video" -> "MPEG-2"
            "h263", "h263p", "h263i" -> "H.263"; "flv1" -> "Sorenson Spark"
            "svq1", "svq3" -> "Sorenson Video"; "cinepak" -> "Cinepak"; "indeo2", "indeo3", "indeo4", "indeo5" -> "Indeo"
            "mjpeg", "mjpegb" -> "Motion JPEG"; "dvvideo" -> "DV"; "huffyuv", "ffvhuff" -> "HuffYUV"; "utvideo" -> "Ut Video"; "lagarith" -> "Lagarith"
            else -> codec.uppercase(java.util.Locale.ROOT)
        }
    }
}
