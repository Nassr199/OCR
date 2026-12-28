package com.abdulrahman.hardsubocr.data

import android.content.Context
import com.abdulrahman.hardsubocr.core.AiProfile
import com.abdulrahman.hardsubocr.core.CleanMode
import com.abdulrahman.hardsubocr.core.EngineKind
import com.abdulrahman.hardsubocr.core.GeminiEngine
import com.abdulrahman.hardsubocr.core.LlmNative
import com.abdulrahman.hardsubocr.core.LocalAccel
import com.abdulrahman.hardsubocr.core.LocalModel
import com.abdulrahman.hardsubocr.core.LocalPromptMode
import com.abdulrahman.hardsubocr.core.LocalRuntime
import com.abdulrahman.hardsubocr.core.MergeMode
import com.abdulrahman.hardsubocr.core.OpenRouterEngine
import com.abdulrahman.hardsubocr.core.ReadingWay
import com.abdulrahman.hardsubocr.core.Regions
import com.abdulrahman.hardsubocr.core.ScanParams
import com.abdulrahman.hardsubocr.core.SubLang
import com.abdulrahman.hardsubocr.core.SubStyle
import com.abdulrahman.hardsubocr.core.ThinkingLevel
import com.abdulrahman.hardsubocr.core.VisionEngine
import com.abdulrahman.hardsubocr.core.isClassicOcr

enum class SourceMode { IMAGE, FOLDER, MULTI, VIDEO }

/** AUTO = the behaviour of the Windows program that originally used this engine. */
enum class Choice { AUTO, PRO, STRICT_OR_PRECISE, NONE }

/** Video: only save the subtitle images (VideoSubFinder-style), or save them and read them too. */
enum class VideoMode { FRAMES_ONLY, FRAMES_AND_TEXT }

/** Image enhancement before sending (v2.6 prepare_image_for_ocr): the switch in the AI engine panel. */
enum class EnhanceChoice { AUTO, ON, OFF }

/** Normalised (0..1) subtitle region of the video frame. */
data class RoiRect(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    fun normalized(): RoiRect {
        val l = minOf(left, right).coerceIn(0f, 1f)
        val r = maxOf(left, right).coerceIn(0f, 1f)
        val t = minOf(top, bottom).coerceIn(0f, 1f)
        val b = maxOf(top, bottom).coerceIn(0f, 1f)
        return if (r - l < 0.02f || b - t < 0.02f) DEFAULT else RoiRect(l, t, r, b)
    }

    fun span() = Regions.Span(top, bottom)

    companion object {
        val DEFAULT = RoiRect(0.02f, 0.70f, 0.98f, 0.98f)
    }
}

/** 3.0.14: what becomes of a full extraction's subtitle images once its SRT is saved. */
enum class ImagesAfter { ASK, KEEP, DELETE }

/** 3.0.29: the subtitle on the editor's video by default: 6.5 % of the height, its foot at 94 %. */
const val PLAYER_SUB_SIZE = 0.065f
const val PLAYER_SUB_Y = 0.94f

class Settings(context: Context) {
    private val sp = context.getSharedPreferences("hardsubocr_settings", Context.MODE_PRIVATE)

    private fun str(k: String, d: String) = sp.getString(k, d) ?: d
    private fun put(k: String, v: String?) = sp.edit().putString(k, v).apply()
    private fun putInt(k: String, v: Int) = sp.edit().putInt(k, v).apply()
    private fun putBool(k: String, v: Boolean) = sp.edit().putBoolean(k, v).apply()
    private fun putFloat(k: String, v: Float) = sp.edit().putFloat(k, v).apply()
    private inline fun <reified T : Enum<T>> enumOf(k: String, d: T): T =
        runCatching { enumValueOf<T>(str(k, d.name)) }.getOrDefault(d)

    // 3.0.29: the subtitle drawn on the editor's video — its size (a share of the video's height) and
    // where it sits (the middle of its bottom edge, as shares of the video's width and height) — and how
    // much of the screen the video takes in the editor (upright, and beside the lines on a wide screen)
    var playerSubSize: Float
        get() = sp.getFloat("player_sub_size", PLAYER_SUB_SIZE)
        set(v) = putFloat("player_sub_size", v)
    var playerSubX: Float
        get() = sp.getFloat("player_sub_x", 0.5f)
        set(v) = putFloat("player_sub_x", v)
    var playerSubY: Float
        get() = sp.getFloat("player_sub_y", PLAYER_SUB_Y)
        set(v) = putFloat("player_sub_y", v)
    var editorVideoShare: Float
        get() = sp.getFloat("editor_video_share", 0.34f)
        set(v) = putFloat("editor_video_share", v)
    /** 3.0.54: how much of a wide screen the list of lines takes beside the open one. */
    var editorListShare: Float
        get() = sp.getFloat("editor_list_share", 0.5f)
        set(v) = putFloat("editor_list_share", v)
    var editorVideoSide: Float
        get() = sp.getFloat("editor_video_side", 0.5f)
        set(v) = putFloat("editor_video_side", v)

    var engine: EngineKind
        get() = enumOf("engine", EngineKind.LENS)
        set(v) = put("engine", v.name)

    var geminiKey: String
        get() = SecureStore.decrypt(sp.getString("gemini_key", null))
        set(v) = put("gemini_key", SecureStore.encrypt(v.trim()))

    var openRouterKey: String
        get() = SecureStore.decrypt(sp.getString("openrouter_key", null))
        set(v) = put("openrouter_key", SecureStore.encrypt(v.trim()))

    /** Google Cloud API key with Cloud Vision API enabled. */
    var visionKey: String
        get() = SecureStore.decrypt(sp.getString("vision_key", null))
        set(v) = put("vision_key", SecureStore.encrypt(v.trim()))

    /** Google Vision reading: DOCUMENT_TEXT_DETECTION (true, default) or TEXT_DETECTION. */
    var visionDocument: Boolean
        get() = sp.getBoolean("vision_document", true)
        set(v) = putBool("vision_document", v)

    /**
     * 3.0.52: what the engine is given: the subtitle's letters told from the scene first, or the picture as it is. One choice
     * for Google Lens and Vision (their reading gains by it), one for the AI engines (the picture, unless chosen).
     */
    var readingClassic: ReadingWay
        get() = enumOf("reading_classic", ReadingWay.LETTERS)
        set(v) = put("reading_classic", v.name)
    var readingAi: ReadingWay
        get() = enumOf("reading_ai", ReadingWay.PICTURE)
        set(v) = put("reading_ai", v.name)
    fun readingFor(kind: EngineKind): ReadingWay = when {
        subLang != SubLang.ARABIC || kind == EngineKind.LOCAL -> ReadingWay.PICTURE
        kind.isClassicOcr -> readingClassic
        else -> readingAi
    }

    /**
     * Google Lens / Vision text shape: as on screen (lines, dialogue dashes, punctuation, tashkeel). 3.0.48: the
     * one-line choice without tashkeel (the PRO program's cleaning) is gone — the text is kept as it is drawn.
     */
    var classicOneLine: Boolean
        get() = false
        @Suppress("UNUSED_PARAMETER") set(v) = Unit

    /**
     * Google Vision OCR model: "" = Google's default (builtin/stable), or "builtin/weekly" — 3.0.52: the first choice, for
     * whoever has not chosen (795 lines of two episodes: 775 read letter for letter, 768 by the default; 7 stops missed, not 26).
     */
    var visionModel: String
        get() = str("vision_model", VisionEngine.NEWEST)
        set(v) = put("vision_model", v.trim())

    // 3.0.46: local models (core/LocalModels.kt) — the models brought in (their files are in the app's models
    // folder, LocalModelStore), the one chosen, and where it runs
    var localModels: List<LocalModel>
        get() = LocalModel.listFromJson(sp.getString("local_models", null))
        set(v) = put("local_models", LocalModel.listToJson(v))

    var localModelId: String
        get() = str("local_model", "")
        set(v) = put("local_model", v)

    /** The chosen model, if it is still there. */
    val localModel: LocalModel?
        get() = localModelId.let { id -> localModels.firstOrNull { it.id == id } }

    var localRuntime: LocalRuntime
        get() = enumOf("local_runtime", if (LlmNative.available) LocalRuntime.DEVICE else LocalRuntime.SERVER)
        set(v) = put("local_runtime", v.name)

    /** A server of the user's: its address (http://192.168.1.5:8080), the model's name there, an optional key. */
    /** 3.0.47: where the phone's model computes (LocalAccel). */
    var localAccel: LocalAccel
        get() = enumOf("local_accel", LocalAccel.AUTO)
        set(v) = put("local_accel", v.name)

    /** 3.0.47: the GPU or NPU ended the model's process once: AUTO keeps to the CPU until the user picks a device again. */
    var localAccelFailed: Boolean
        get() = sp.getBoolean("local_accel_failed", false)
        set(v) = putBool("local_accel_failed", v)

    /** A model download handed to the system's download manager (LocalModelStore.Download), until it is in. */
    var localDownload: String?
        get() = sp.getString("local_download", null)
        set(v) = put("local_download", v)

    /** Local models' «التحقق المزدوج»: withdrawn with the AI engines' in 3.0.47 (always off). */
    var localCrossCheck: Boolean
        get() = false
        set(@Suppress("UNUSED_PARAMETER") v) {}

    var localServerUrl: String
        get() = str("local_server_url", "")
        set(v) = put("local_server_url", v.trim())

    var localServerModel: String
        get() = str("local_server_model", "")
        set(v) = put("local_server_model", v.trim())

    var localServerKey: String
        get() = SecureStore.decrypt(sp.getString("local_server_key", null))
        set(v) = put("local_server_key", SecureStore.encrypt(v.trim()))

    /** On a server: which known model it is (its own instructions), or "" for another model (the AI engines' instruction). */
    var localServerPreset: String
        get() = str("local_server_preset", "")
        set(v) = put("local_server_preset", v)

    var localServerPrompt: LocalPromptMode
        get() = enumOf("local_server_prompt", LocalPromptMode.AS_WRITTEN)
        set(v) = put("local_server_prompt", v.name)

    var localServerCustom: String
        get() = str("local_server_custom", "")
        set(v) = put("local_server_custom", v)

    var geminiModel: String
        get() = str("gemini_model", GeminiEngine.DEFAULT_MODEL).ifBlank { GeminiEngine.DEFAULT_MODEL }
        set(v) = put("gemini_model", v.trim())

    var openRouterModel: String
        get() = str("openrouter_model", OpenRouterEngine.DEFAULT_MODEL)
        set(v) = put("openrouter_model", v.trim())

    /**
     * Thinking level of Gemini and OpenRouter (the same for both). Default «minimal» — the fastest; a model
     * without it (Gemini 4, 3.8 Flash) is raised to «low» automatically. 2.7.8 had dropped «minimal» and
     * read a saved one as «low»; 2.7.9 gives it back as it was saved.
     */
    var thinking: ThinkingLevel
        get() = enumOf("thinking", ThinkingLevel.MINIMAL)
        set(v) = put("thinking", v.name)

    var workersLens: Int
        get() = sp.getInt("workers_lens", 4)
        set(v) = putInt("workers_lens", v)

    var workersAi: Int
        get() = sp.getInt("workers_ai", 4)
        set(v) = putInt("workers_ai", v)

    var retries: Int
        get() = sp.getInt("retries", 6)
        set(v) = putInt("retries", v)

    var mergeChoice: Choice
        get() = enumOf("merge_choice", Choice.AUTO)
        set(v) = put("merge_choice", v.name)

    /**
     * Text form of Gemini AND OpenRouter — one setting, so the same model reads the same way through
     * either. Default V26 (ocr_windows_v2.6.py); 2.7.8's «EXACT» no longer exists and reads as V26.
     */
    var aiProfile: AiProfile
        get() = enumOf("ai_style", AiProfile.V26)
        set(v) = put("ai_style", v.name)

    var enhanceChoice: EnhanceChoice
        get() = enumOf("enhance_choice", EnhanceChoice.AUTO)
        set(v) = put("enhance_choice", v.name)


    /** Last crash/error report shown on the next start (for screenshots). */
    var lastErrorReport: String?
        get() = sp.getString("last_error_report", null)
        set(v) = put("last_error_report", v)

    /** 3.0.48: removing every mark from the subtitle is gone — the text is kept as it is drawn. */
    var stripDiacritics: Boolean
        get() = false
        @Suppress("UNUSED_PARAMETER") set(v) = Unit

    var bom: Boolean
        get() = sp.getBoolean("bom", true)
        set(v) = putBool("bom", v)

    var crlf: Boolean
        get() = sp.getBoolean("crlf", false)
        set(v) = putBool("crlf", v)

    /** 3.0.55: the time strip has been held open once: how is no longer told. */
    var knowsFineTime: Boolean
        get() = sp.getBoolean("knows_fine_time", false)
        set(v) = sp.edit().putBoolean("knows_fine_time", v).apply()

    /** 3.0.56: how many times the editor's player has told what a finger that stays on the picture does; many, once it has been done. */
    var heldFilmTold: Int
        get() = sp.getInt("held_film_told", 0)
        set(v) = sp.edit().putInt("held_film_told", v).apply()

    /** 3.0.59: a finger held on the film has gone deeper than its frames: how is no longer told. */
    var knowsDepth: Boolean
        get() = sp.getBoolean("knows_depth", false)
        set(v) = sp.edit().putBoolean("knows_depth", v).apply()

    /** 3.0.59: the tags of a script's lines are shown as they are written, in the list and in the field, rather than as signs. */
    var editorRawTags: Boolean
        get() = sp.getBoolean("editor_raw_tags", false)
        set(v) = putBool("editor_raw_tags", v)

    /** 3.0.59: the storage of styles that is open. */
    var styleStorage: String
        get() = sp.getString("style_storage", null) ?: ""
        set(v) = sp.edit().putString("style_storage", v).apply()

    /** 3.0.59: what a style is previewed with: words of one's own (empty: a line of the file), on the film's picture or on a colour (0xRRGGBB). */
    var stylePreviewText: String
        get() = sp.getString("style_preview_text", null) ?: ""
        set(v) = sp.edit().putString("style_preview_text", v).apply()
    var stylePreviewFilm: Boolean
        get() = sp.getBoolean("style_preview_film", true)
        set(v) = putBool("style_preview_film", v)
    var stylePreviewColor: Int
        get() = sp.getInt("style_preview_color", 0x7D99B0)
        set(v) = sp.edit().putInt("style_preview_color", v).apply()

    /** 3.0.59: what a subtitle is worked on as: its text and its times alone (SRT), or with styles and tags (ASS): what is new, read from a film or in an SRT file opens as one. */
    var editorAss: Boolean
        get() = sp.getBoolean("editor_ass", false)
        set(v) = putBool("editor_ass", v)

    /** 3.0.59: the colours used last in the styles and the tags, as a script writes them, the newest first. */
    var assColors: String
        get() = sp.getString("ass_colors", null) ?: ""
        set(v) = sp.edit().putString("ass_colors", v).apply()

    /** 3.0.56: the job's log stands open under its card, or folded up to its title. */
    var logOpen: Boolean
        get() = sp.getBoolean("log_open", true)
        set(v) = putBool("log_open", v)

    var overwrite: Boolean
        get() = sp.getBoolean("overwrite", true)
        set(v) = putBool("overwrite", v)

    /**
     * 3.0.26: Subtitle Edit's right-to-left fix in the SRT ([com.abdulrahman.hardsubocr.core.Rtl]). Who had
     * 3.0.13's mark on (U+202B before each Arabic line) keeps it as «Fix RTL via Unicode tags».
     */
    /** 3.0.26: light or dark ([com.abdulrahman.hardsubocr.ui.theme.ThemeMode]) and the look ([com.abdulrahman.hardsubocr.ui.theme.Design]). */
    var themeMode: com.abdulrahman.hardsubocr.ui.theme.ThemeMode
        get() = enumOf("theme_mode", com.abdulrahman.hardsubocr.ui.theme.ThemeMode.SYSTEM)
        set(v) = put("theme_mode", v.name)

    var design: com.abdulrahman.hardsubocr.ui.theme.Design
        get() = enumOf("theme_design", com.abdulrahman.hardsubocr.ui.theme.Design.GRAPHITE)
        set(v) = put("theme_design", v.name)

    /** 3.0.39: the glass of the bar ([com.abdulrahman.hardsubocr.ui.theme.GlassClarity]), the light of a touch, the glow behind the pages. */
    var glassClarity: com.abdulrahman.hardsubocr.ui.theme.GlassClarity
        get() = enumOf("glass_clarity", com.abdulrahman.hardsubocr.ui.theme.GlassClarity.BALANCED)
        set(v) = put("glass_clarity", v.name)

    var glassTouchLight: Boolean
        get() = sp.getBoolean("glass_touch_light", true)
        set(v) = putBool("glass_touch_light", v)

    var aura: com.abdulrahman.hardsubocr.ui.theme.Aura
        get() = enumOf("theme_aura", com.abdulrahman.hardsubocr.ui.theme.Aura.SOFT)
        set(v) = put("theme_aura", v.name)

    /** 3.0.45: the guided setup was seen (finished or put off): it no longer opens by itself. */
    var setupDone: Boolean
        get() = sp.getBoolean("setup_done", false)
        set(v) = putBool("setup_done", v)

    /** 3.0.29: the dark is the night's true black (OLED). */
    var themeBlack: Boolean
        get() = sp.getBoolean("theme_black", false)
        set(v) = putBool("theme_black", v)

    /**
     * 3.0.36: no right-to-left fix is written into an extraction's file any more: Subtitle Edit's tools
     * are used by hand in the editor (on the lines chosen), as Subtitle Edit does. The old choice is not
     * applied (its key is left as it was).
     */
    val rtlMode: com.abdulrahman.hardsubocr.core.Rtl.Mode
        get() = com.abdulrahman.hardsubocr.core.Rtl.Mode.NONE

    /**
     * 3.0.36: Subtitle Edit's «Right-to-left mode» in the editor (Se.Settings.Appearance.RightToLeft):
     * on, the lines and the video show a line with right-to-left letters as a right-to-left reader sees
     * it (the video's subtitle through FixRtlViaUnicodeChars, as Subtitle Edit's player); off, as a
     * left-to-right layout lays it out. On by default here, the app being Arabic first.
     */
    /**
     * 3.0.38: the editor's «Right-to-left mode» (Subtitle Edit's), off by default: off, every line laid out
     * as players lay it out (from the left) — the file as it will be seen; on, an Arabic line laid out for
     * an Arabic reader, in the list and on the video. A key of its own: 3.0.36's (on by default) is not read.
     */
    var editorRtl: Boolean
        get() = sp.getBoolean("editor_rtl_view", false)
        set(v) = putBool("editor_rtl_view", v)

    /**
     * 3.0.36: Subtitle Edit's «Auto convert to UTF-8 on open»: a subtitle file in an old encoding (such as
     * 1256: Arabic (Windows)) is read in it and saved as UTF-8, with or without its BOM by [bom]. On by
     * default (Subtitle Edit: off), as the editor always saved UTF-8; off: saved in its own encoding.
     */
    var autoConvertToUtf8: Boolean
        get() = sp.getBoolean("auto_convert_utf8", true)
        set(v) = putBool("auto_convert_utf8", v)

    /** 3.0.36: Subtitle Edit's find settings (Se.Settings.Edit.Find): whole word, the kind of match, the last 10 searches. */
    var findWholeWord: Boolean
        get() = sp.getBoolean("find_whole_word", false)
        set(v) = putBool("find_whole_word", v)
    var findMode: com.abdulrahman.hardsubocr.core.FindReplace.Mode
        get() = enumOf("find_mode", com.abdulrahman.hardsubocr.core.FindReplace.Mode.CaseInsensitive)
        set(v) = put("find_mode", v.name)
    var findHistory: List<String>
        get() = sp.getString("find_history", null)?.split('\u001F')?.filter { it.isNotEmpty() } ?: emptyList()
        set(v) = put("find_history", v.joinToString("\u001F"))

    /** 3.0.36: Subtitle Edit's synchronization settings (SeSync), with its defaults. */
    var syncAdjustMs: Int
        get() = sp.getInt("sync_adjust_ms", 100)
        set(v) = putInt("sync_adjust_ms", v)
    var syncScope: com.abdulrahman.hardsubocr.core.SyncTools.Scope
        get() = enumOf("sync_scope", com.abdulrahman.hardsubocr.core.SyncTools.Scope.ALL)
        set(v) = put("sync_scope", v.name)
    var syncSpeedPercent: Float
        get() = sp.getFloat("sync_speed", 100f)
        set(v) = putFloat("sync_speed", v)
    var syncFrameFrom: Float
        get() = sp.getFloat("sync_frame_from", 23.976f)
        set(v) = putFloat("sync_frame_from", v)
    var syncFrameTo: Float
        get() = sp.getFloat("sync_frame_to", 25f)
        set(v) = putFloat("sync_frame_to", v)

    var resume: Boolean
        get() = sp.getBoolean("resume", true)
        set(v) = putBool("resume", v)

    /** 3.0.14: the last screen-off test (BackgroundWatch.Report.encode), "" for none. */
    var backgroundProbe: String
        get() = str("bg_probe", "")
        set(v) = put("bg_probe", v)

    /** 3.0.14: the last job the phone froze or put to sleep with the screen off (encoded report), "" for none. */
    var backgroundStall: String
        get() = str("bg_stall", "")
        set(v) = put("bg_stall", v)

    /** 3.0.13: the extraction tab's card about working with the screen off was put away. */
    var backgroundCardOff: Boolean
        get() = sp.getBoolean("bg_card_off", false)
        set(v) = putBool("bg_card_off", v)

    var lensLanguage: String
        get() = str("lens_lang", "ar")
        set(v) = put("lens_lang", v.trim().ifEmpty { "ar" })

    var lensRegion: String
        get() = str("lens_region", "US")
        set(v) = put("lens_region", v.trim().ifEmpty { "US" })

    var sourceMode: SourceMode
        get() = enumOf("source_mode", SourceMode.FOLDER)
        set(v) = put("source_mode", v.name)

    /** Persisted output folder, serialized FolderRef. */
    var outputFolder: String?
        get() = sp.getString("output_folder", null)
        set(v) = put("output_folder", v)

    // ---------------------------------------------------------------- last selections
    var lastFolder: String?
        get() = sp.getString("last_folder", null)
        set(v) = put("last_folder", v)

    var lastMulti: String?
        get() = sp.getString("last_multi", null)
        set(v) = put("last_multi", v)

    var lastVideo: String?
        get() = sp.getString("last_video", null)
        set(v) = put("last_video", v)

    var lastImage: String?
        get() = sp.getString("last_image", null)
        set(v) = put("last_image", v)

    // ---------------------------------------------------------------- video
    var roi: RoiRect
        get() = RoiRect(
            sp.getFloat("roi_l", RoiRect.DEFAULT.left), sp.getFloat("roi_t", RoiRect.DEFAULT.top),
            sp.getFloat("roi_r", RoiRect.DEFAULT.right), sp.getFloat("roi_b", RoiRect.DEFAULT.bottom)
        )
        set(v) {
            putFloat("roi_l", v.left); putFloat("roi_t", v.top); putFloat("roi_r", v.right); putFloat("roi_b", v.bottom)
        }

    /** 3.0.51: the regions beside [roi], in their order ("l,t,r,b;l,t,r,b"): empty = the one region, as always. */
    var moreRois: List<RoiRect>
        get() = str("roi_more", "").split(';').mapNotNull { one ->
            val v = one.split(',').mapNotNull { it.toFloatOrNull() }
            if (v.size == 4) RoiRect(v[0], v[1], v[2], v[3]).normalized() else null
        }.take(Regions.MAX - 1)
        set(v) = put("roi_more", v.joinToString(";") { "${it.left},${it.top},${it.right},${it.bottom}" })

    /** 3.0.51: with several regions, the lines of the one at the top of the picture are written to show there. */
    var topAtTop: Boolean
        get() = sp.getBoolean("roi_top_at_top", true)
        set(v) = putBool("roi_top_at_top", v)

    var subLang: SubLang
        get() = enumOf("sub_lang", SubLang.ARABIC)
        set(v) = put("sub_lang", v.name)

    // v2.1: new detector → new keys so the old 175 / 0.32 defaults are not carried over
    var brightThreshold: Int
        get() = sp.getInt("v_bright2", 150)
        set(v) = putInt("v_bright2", v)

    var contrastDelta: Int
        get() = sp.getInt("v_contrast2", 60)
        set(v) = putInt("v_contrast2", v)

    var darkText: Boolean
        get() = sp.getBoolean("v_dark", false)
        set(v) = putBool("v_dark", v)

    val subStyle: SubStyle get() = if (darkText) SubStyle.DARK else SubStyle.LIGHT

    /**
     * 3.0.20: every frame, always. Skipping frames misses short lines: a real line shown for K frames between
     * frames without it is caught from 4 frames when every frame is analysed, from 7 with every second one
     * (every frame is decoded either way: skipping saves only the analysis).
     */
    val analyzeEvery: Int get() = 1

    /**
     * 3.0.20: no piece is dropped for being short: a short piece of a line is the line, its letters decide
     * (the shortest line the detector catches is 4 frames anyway). The slider, and the 80 that 3.0.19 put
     * back without measuring anything, are gone.
     */
    val minDurationMs: Int get() = 0

    var videoMode: VideoMode
        get() = enumOf("v_mode", VideoMode.FRAMES_AND_TEXT)
        set(v) = put("v_mode", v.name)

    /**
     * 3.0.21: one engine, the subtitle followed by its own letters ([com.abdulrahman.hardsubocr.core.LetterTrack]):
     * on a whole 24-minute episode, 1 picture per line instead of 1737 pieces (859 of them no subtitle at all).
     * It looks for light letters in a dark outline: dark letters on a light band stay with «الأدق» (2.1 and its
     * evidence). «سريع» and «حساس لكل تغيير» are no longer offered.
     */
    val videoEngine: com.abdulrahman.hardsubocr.video.VideoEngine get() =
        if (darkText) com.abdulrahman.hardsubocr.video.VideoEngine.ENSEMBLE else com.abdulrahman.hardsubocr.video.VideoEngine.LETTERS

    /** Vulkan compute acceleration (Adreno…), auto-verified against the CPU. */
    var gpu: Boolean
        get() = sp.getBoolean("v_gpu", true)
        set(v) = putBool("v_gpu", v)

    /**
     * 3.0.34: the letters engine's per-frame stage in Rust (NEON on arm64), checked against the Kotlin code while
     * it scans (any difference turns it off). Off: the Kotlin code only (to compare the two on a real video).
     */
    var rust: Boolean
        get() = sp.getBoolean("v_rust", true)
        set(v) = putBool("v_rust", v)

    /** Re-join one line cut into pieces (flash, scene cut, false change): 3.0.20, always — the engine's own work. */
    val repairSplits: Boolean get() = true

    /** Background removal by combining several frames of the same subtitle. */
    /** Also save black-on-white images (VideoSubFinder TXTImages). */
    var saveClean: Boolean
        get() = sp.getBoolean("v_clean", false)
        set(v) = putBool("v_clean", v)

    /**
     * 3.0.14: the subtitle images of «استخراج كامل» once its SRT is saved: ask on the result (default),
     * keep, or delete by themselves (only when every image was read). 3.0.13's switch carries over.
     */
    var imagesAfter: ImagesAfter
        get() = if (!sp.contains("v_images_after") && sp.getBoolean("v_delete_images", false)) ImagesAfter.DELETE
        else enumOf("v_images_after", ImagesAfter.ASK)
        set(v) = put("v_images_after", v.name)

    fun scanParams(): ScanParams = ScanParams.preset(
        // composite = false: every subtitle image is ONE real frame (merging frames erased lines)
        subLang, subStyle, brightThreshold, contrastDelta, repairSplits, false, minDurationMs.toLong()
    )

    // ---------------------------------------------------------------- derived
    /**
     * Gemini and OpenRouter read one way (2.8.0): ocr_windows_v2.6.py's recipe ([AiProfile.V26]). The
     * text-form choice of 2.7.8–2.7.9 is gone; a value saved then ("ai_style") is no longer read.
     */
    fun profileFor(kind: EngineKind): AiProfile? = when (kind) {
        // 3.0.46: a local model reads as the AI engines do (the original picture, their cleaning and merging)
        EngineKind.GEMINI, EngineKind.OPENROUTER, EngineKind.LOCAL -> AiProfile.V26
        EngineKind.LENS, EngineKind.VISION -> null
    }

    /**
     * Lens and Vision are classic OCR, not a model that understands the picture: the cleanings written
     * for Gemini/OpenRouter (v2.6 / v2.1) never touch them. Their text keeps its shape on screen
     * (CleanMode.CLASSIC: lines, dialogue dashes, punctuation), or one line if the user asks for it;
     * and they always read the original picture (see [enhanceFor]).
     */
    fun cleanModeFor(kind: EngineKind): CleanMode = if (subLang == SubLang.ENGLISH) CleanMode.ENGLISH
    else if (kind.isClassicOcr) (if (classicOneLine) CleanMode.PRO else CleanMode.CLASSIC)
    // the AI text form chosen on the main screen decides its cleaning (2.7.9: the separate cleaning
    // override in the settings is gone — a value saved there, "clean_choice", is no longer read)
    else profileFor(kind)?.clean ?: CleanMode.PRO

    fun mergeModeFor(kind: EngineKind): MergeMode = when (mergeChoice) {
        Choice.PRO -> MergeMode.PRO
        Choice.STRICT_OR_PRECISE -> MergeMode.STRICT
        Choice.NONE -> MergeMode.NONE
        Choice.AUTO -> profileFor(kind)?.merge ?: MergeMode.PRO
    }

    /**
     * v2.6 prepares every picture for the AI (subtitle band, enlarged, grayscale, contrast, sharpen —
     * less of the scene and of watermarks, more pixels per letter). 2.8.0 always does, as v2.6: a value
     * saved by the old switch ("enhance_choice") is no longer read. Lens and Vision get the original.
     */
    fun enhanceFor(kind: EngineKind): Boolean = !kind.isClassicOcr

    /**
     * Gemini/OpenRouter: each image read from two pictures, a third deciding when they differ (AiConsensus).
     * 3.0.47: withdrawn — the user found it spoiled readings that one reading of the picture got right. Always off;
     * a saved value is no longer read.
     */
    var aiCrossCheck: Boolean
        get() = false
        set(@Suppress("UNUSED_PARAMETER") v) {}

    fun stabilizeFor(kind: EngineKind): Boolean = !kind.isClassicOcr && subLang == SubLang.ARABIC && cleanModeFor(kind) != CleanMode.PRO &&
        (profileFor(kind)?.stabilize ?: false)

    /** Lens and Vision share the "classic OCR" setting. */
    fun workersFor(kind: EngineKind): Int = when {
        kind.isClassicOcr -> workersLens
        // on the phone one model reads one picture at a time (more workers would only wait for it)
        kind == EngineKind.LOCAL && localRuntime == LocalRuntime.DEVICE -> 1
        else -> workersAi
    }

    /** Detailed on-device diagnostic log (sent by the user when something goes wrong). */
    var diagnostics: Boolean
        get() = sp.getBoolean("diag_log", true)
        set(v) = putBool("diag_log", v)
}
