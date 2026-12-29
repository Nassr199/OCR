package com.abdulrahman.hardsubocr.job

import android.net.Uri
import com.abdulrahman.hardsubocr.core.AiProfile
import com.abdulrahman.hardsubocr.core.CleanMode
import com.abdulrahman.hardsubocr.core.EngineKind
import com.abdulrahman.hardsubocr.core.MergeMode
import com.abdulrahman.hardsubocr.core.SubLang
import com.abdulrahman.hardsubocr.data.VideoMode
import com.abdulrahman.hardsubocr.core.SubEntry
import com.abdulrahman.hardsubocr.core.ThinkingLevel
import com.abdulrahman.hardsubocr.data.FolderRef
import com.abdulrahman.hardsubocr.data.RoiRect

sealed class Source {
    data class Image(val uri: Uri, val name: String) : Source()
    data class Folder(val folder: FolderRef) : Source()
    data class Multi(val folders: List<FolderRef>) : Source()
    /** [more]: 3.0.51, further regions of the picture, each followed, read and merged on its own. */
    data class Video(val uri: Uri, val name: String, val roi: RoiRect, val more: List<RoiRect> = emptyList()) : Source()
}

data class JobRequest(
    val source: Source,
    val output: FolderRef?,
    val engine: EngineKind,
    val geminiKey: String,
    val openRouterKey: String,
    val visionKey: String,
    /** Google Vision: DOCUMENT_TEXT_DETECTION (true) or TEXT_DETECTION. */
    val visionDocument: Boolean = true,
    /** Google Vision OCR model ("" = builtin/stable). */
    val visionModel: String = "",
    val geminiModel: String,
    val openRouterModel: String,
    val thinking: ThinkingLevel,
    val workers: Int,
    val retries: Int,
    val cleanMode: CleanMode,
    val mergeMode: MergeMode,
    val stripDiacritics: Boolean,
    val bom: Boolean,
    val crlf: Boolean,
    val overwrite: Boolean,
    /** 3.0.26: Subtitle Edit's right-to-left fix for players that lay lines out left to right (3.0.13: U+202B). */
    val rtlMode: com.abdulrahman.hardsubocr.core.Rtl.Mode = com.abdulrahman.hardsubocr.core.Rtl.Mode.NONE,
    val resume: Boolean,
    val lensLanguage: String,
    val lensRegion: String,
    /** Video: the longest hole a line may have and still be itself (a flash, a few frames lost). */
    val bridgeMs: Long,
    val videoMode: VideoMode,
    /** 3.0.51: with several regions, the lines of the one at the top of the picture are written to show there. */
    val topAtTop: Boolean = true,
    /** 3.0.61: the texts of the picture itself are written to show in the middle of it. */
    val textsInMiddle: Boolean = true,
    /** 3.0.60: where the letters of the frames are computed. */
    val processing: com.abdulrahman.hardsubocr.core.Processing = com.abdulrahman.hardsubocr.core.Processing.AUTO,
    /** 3.0.60: dark lines on a light ground are looked for too. */
    val darkLines: Boolean = false,
    /** 3.0.61: the dialogue of the regions, the texts of the picture itself — a title's card, a sign's translation —, or both. */
    val wanted: com.abdulrahman.hardsubocr.data.Wanted = com.abdulrahman.hardsubocr.data.Wanted.DIALOGUE,
    /** «استخراج كامل»: delete the subtitle images once the SRT is saved and every image was read (3.0.13). */
    val deleteImagesAfter: Boolean = false,
    val lang: SubLang,
    val profile: AiProfile?,
    val enhance: Boolean,
    /** 3.0.52: the subtitle's letters told from the scene first, or the picture as it is. */
    val reading: com.abdulrahman.hardsubocr.core.ReadingWay = com.abdulrahman.hardsubocr.core.ReadingWay.PICTURE,
    val mediaHigh: Boolean,
    val stabilize: Boolean,
    /** 3.0.61: a picture Google Lens or Google Vision read nothing in keeps its time in the file, with a dash ([com.abdulrahman.hardsubocr.core.Unread]). */
    val markUnread: Boolean = false,
    /** Gemini/OpenRouter: the cross-check (two readings, a third when they differ). */
    val aiCrossCheck: Boolean = false,
    /** 3.0.46: the local model chosen, where it runs and, on a server, where the server is (its key is never logged). */
    val localModel: com.abdulrahman.hardsubocr.core.LocalModel? = null,
    val localRuntime: com.abdulrahman.hardsubocr.core.LocalRuntime = com.abdulrahman.hardsubocr.core.LocalRuntime.DEVICE,
    val localServerUrl: String = "",
    val localServerModel: String = "",
    val localServerKey: String = ""
)

/** One line of the live log; [id] keeps the list smooth when new lines arrive. */
data class LogLine(val id: Long, val text: String)

data class Progress(
    val title: String,
    val phase: String,
    val fraction: Float,
    val done: Int,
    val total: Int,
    val ok: Int,
    val empty: Int,
    val failed: Int,
    val cached: Int,
    val retries: Int,
    val speed: Double,
    val etaSec: Double,
    val unitIndex: Int,
    val unitCount: Int,
    val decodeFraction: Float?,
    val log: List<LogLine>,
    /** Seconds since the job started. */
    val elapsedSec: Double = 0.0,
    /** Video: frames analysed so far and analysis speed (frames per second), subtitles found. */
    val frames: Int = 0,
    val framesPerSec: Double = 0.0,
    val subtitlesFound: Int = 0,
    /** Video «استخراج كامل»: 1 = extracting the images, 2 = reading them; 0 = not staged. */
    val stage: Int = 0
) {
    companion object {
        fun starting() = Progress(
            "جاري التحضير…", "", 0f, 0, 0, 0, 0, 0, 0, 0, 0.0, Double.NaN, 0, 1, null, emptyList()
        )
    }
}

data class JobOutput(
    val name: String,
    /** Saved SRT, or null when nothing was written yet (stopped job, no output folder…). */
    val uri: Uri?,
    val entries: List<SubEntry>,
    val savedIn: String?,
    val folderForSave: FolderRef?,
    val failures: List<Pair<String, String>> = emptyList(),
    val withoutTimestamp: Int = 0,
    /** 3.0.61: the lines written with a dash, for the pictures nothing was read in. */
    val unread: Int = 0,
    val partial: Boolean = false,
    val error: String? = null,
    /** Single image without a VideoSubFinder time code: the plain OCR text. */
    val plainText: String? = null,
    /** Extra line for the result card (e.g. where the subtitle images were saved). */
    val info: String? = null,
    /** Video "images only" mode: number of subtitle images written. */
    val imagesSaved: Int = 0,
    /** 3.0.52: the folder those images are in, to be read next from the result. */
    val savedImages: FolderRef? = null,
    /** 3.0.14: «استخراج كامل»: the folders of its pictures (3.0.60: its lines', and those of the picture's own texts), offered for deleting on the result. */
    val images: List<FolderRef> = emptyList(),
    val imageCount: Int = 0,
    /** The images are gone (deleted by the setting or from the result). */
    val imagesDeleted: Boolean = false
)

sealed class JobState {
    object Idle : JobState()
    data class Running(val progress: Progress) : JobState()
    data class Done(val outputs: List<JobOutput>, val stopped: Boolean, val elapsedSec: Double, val summary: String) : JobState()
    data class Error(val message: String, val outputs: List<JobOutput>, val details: String? = null) : JobState()
}
