package com.abdulrahman.hardsubocr.core

/** The language of the subtitles. */
enum class SubLang(
    val code: String,
    /** The longest hole a line may have and still be itself (ms): a flash, a few frames in which its letters were lost. Arabic's joined letters are lost more easily, and come back whole. */
    val bridgeMs: Long
) { ARABIC("ar", 440), ENGLISH("en", 360) }
