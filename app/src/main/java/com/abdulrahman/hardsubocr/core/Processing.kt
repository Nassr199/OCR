package com.abdulrahman.hardsubocr.core

/**
 * 3.0.60: where the letters of a film's frames are computed. One choice, the same wherever it is offered, and the way chosen is
 * the way that works: until 3.0.59 there were two switches (Rust, Vulkan) that meant one thing in the settings and another in
 * the guided setup, and with both on a scan went its own way. Every way gives the same letters, to the pixel; each is checked
 * against the Kotlin code while it works.
 */
enum class Processing(val id: String, val title: String, val note: String) {
    AUTO("auto", "تلقائي", "يقيس سرعة الطرق على أول الإطارات، ثم يُكمل بأسرعها على جوالك"),
    RUST("rust", "المعالج المركزي · Rust", "كود أصلي على أنوية المعالج المركزي"),
    GPU("gpu", "المعالج الرسومي · Vulkan", "على المعالج الرسومي في جوالك"),
    KOTLIN("kotlin", "المعالج المركزي · Kotlin", "الطريقة الأساسية التي تُقارن بها الطرق الأخرى");

    companion object {
        fun of(id: String?): Processing? = entries.firstOrNull { it.id == id }

        /** What the two switches of the versions before chose. */
        fun before(rust: Boolean, gpu: Boolean): Processing = when { rust && gpu -> AUTO; rust -> RUST; gpu -> GPU; else -> KOTLIN }
    }
}
