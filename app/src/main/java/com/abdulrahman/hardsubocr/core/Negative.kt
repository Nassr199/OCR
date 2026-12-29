package com.abdulrahman.hardsubocr.core

/**
 * 3.0.60: the negative of a frame: its light is dark and its dark is light. A dark line on a light ground is a light line on a
 * dark one there, and the letters engine — its outlines, its colours, its look at a line that fades in — follows it as it
 * follows any other: the same code, in Kotlin, in Rust or on the graphics processor, shown another picture.
 */
object Negative {
    // a pixel's light is 16 to 235, its colour 128 either way
    private val LIGHT = ByteArray(256) { (251 - it).coerceIn(0, 255).toByte() }
    private val COLOUR = ByteArray(256) { (256 - it).coerceIn(0, 255).toByte() }

    fun light(from: ByteArray, to: ByteArray) { for (i in from.indices) to[i] = LIGHT[from[i].toInt() and 255] }
    fun colour(from: ByteArray, to: ByteArray) { for (i in from.indices) to[i] = COLOUR[from[i].toInt() and 255] }

    /** A picture made of a negative's planes as it is seen, and the other way round. */
    fun of(argb: IntArray): IntArray = IntArray(argb.size) { argb[it] xor 0xFFFFFF }
}
