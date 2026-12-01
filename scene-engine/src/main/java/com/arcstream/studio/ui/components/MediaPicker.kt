package com.arcstream.studio.ui.components

import android.content.Context
import java.io.File
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember

/**
 * Real media import.
 *
 * Uses the **system photo picker** (`PickVisualMedia`), which is the interface Android documents for
 * letting a person choose their own photo or video: it needs no storage permission at all, it shows
 * the user's own gallery, and it returns a content Uri that stays readable for the lifetime of the
 * grant. That is the whole import contract — no custom gallery, no guessing at paths.
 *
 * The only thing read from the file is its **aspect ratio**, so the source can be fitted into the
 * canvas without stretching it. The picture itself is displayed from its Uri, never copied.
 */
@Composable
internal fun rememberMediaPicker(
    /** Called only when the user actually chose something; a dismissal is not a pick. */
    onPicked: (uri: String, aspect: Float, isVideo: Boolean) -> Unit,
    /** Called when the picker was dismissed without a choice, so a flow can stop waiting. */
    onCancelled: () -> Unit = {}
): (MediaRequest) -> Unit {
    val context = androidx.compose.ui.platform.LocalContext.current
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri == null) {
            // Dismissing the gallery is an answer too: nothing was chosen, so a flow waiting on the
            // pick must be told, not left to assume.
            onCancelled()
            return@rememberLauncherForActivityResult
        }
        val isVideo = context.contentResolver.getType(uri)?.startsWith("video") == true
        val aspect = mediaAspect(context, uri) ?: (16f / 9f)
        onPicked(uri.toString(), aspect, isVideo)
    }

    return remember(launcher) {
        { mediaRequest ->
            launcher.launch(
                PickVisualMediaRequest(
                    when (mediaRequest) {
                        MediaRequest.IMAGE -> ActivityResultContracts.PickVisualMedia.ImageOnly
                        MediaRequest.VIDEO -> ActivityResultContracts.PickVisualMedia.VideoOnly
                        MediaRequest.ANY -> ActivityResultContracts.PickVisualMedia.ImageAndVideo
                    }
                )
            )
        }
    }
}

/**
 * What a gallery launch is allowed to return.
 *
 * The add chain knows the kind before it opens the gallery, so "Image" cannot come back with a video
 * in it — which used to be possible, and turned a deliberate choice into a surprise.
 */
internal enum class MediaRequest { IMAGE, VIDEO, ANY }

/** Reads the media's own aspect ratio without decoding the whole file. */
internal fun mediaAspect(context: Context, uri: Uri): Float? = runCatching {
    if (context.contentResolver.getType(uri)?.startsWith("video") == true) {
        // Dimensions from the container; no frame is decoded.
        val retriever = android.media.MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            val w = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toFloatOrNull()
            val h = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toFloatOrNull()
            // Rotation is not applied to the reported width/height, so a portrait phone clip comes
            // back landscape. Read the rotation and swap to match what the viewer will see.
            val rotation = retriever
                .extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                ?.toIntOrNull() ?: 0
            if (w != null && h != null && w > 0 && h > 0) {
                return@runCatching if (rotation == 90 || rotation == 270) h / w else w / h
            }
        } finally {
            runCatching { retriever.release() }
        }
        return@runCatching null
    }

    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    if (options.outWidth > 0 && options.outHeight > 0) {
        options.outWidth.toFloat() / options.outHeight.toFloat()
    } else {
        null
    }
}.getOrNull()

/**
 * Keeps picked media alive.
 *
 * The system picker grants read access to the chosen file for the calling activity only. That is the
 * right permission model, and it is also why an imported image would disappear from the scene the
 * next time the app starts: the Uri is still stored, but nobody can read it any more.
 *
 * So the file is copied once, at pick time, into the app's own files directory, and the scene is
 * pointed at that copy. The copy is small (it is the original bytes, not a re-encode), it belongs to
 * the app for as long as the app exists, and it cannot be revoked by the gallery.
 */
internal object MediaFiles {

    private const val DIR = "scene_media"

    /**
     * Copies [uri] into app storage and returns the file's own Uri, or null if it could not be read.
     *
     * [referenced] is every media Uri the scenes still use. Anything else in the directory is dropped
     * in the same pass, so the copies stay bounded by the number of sources rather than the number of
     * times the picker was opened.
     */
    fun adopt(context: Context, uri: String, isVideo: Boolean, referenced: Set<String>): String? = runCatching {
        val source = Uri.parse(uri)
        // Already ours: nothing to copy, and copying would duplicate on every re-pick.
        if (source.scheme == "file" && source.path?.contains("/$DIR/") == true) return uri

        val dir = File(context.filesDir, DIR).apply { mkdirs() }
        // Older copies first, then the new one is written: the new file is not a candidate for
        // deletion, and the directory never holds more than the scenes need.
        purgeOrphans(context, referenced + uri)
        val extension = if (isVideo) "mp4" else "img"
        val target = File(dir, "media_${System.currentTimeMillis()}_$extension")

        context.contentResolver.openInputStream(source)?.use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        } ?: return null

        // A zero-byte copy is a failed copy; dropping it prevents a broken source later.
        if (target.length() == 0L) {
            target.delete()
            return null
        }
        Uri.fromFile(target).toString()
    }.getOrNull()

    /**
     * Deletes media no scene refers to any more.
     *
     * Without this the directory grows by one full-size file for every pick, forever. Removal has to
     * be explicit because the model stores Uris as strings and cannot know when one becomes garbage.
     */
    fun purgeOrphans(context: Context, referenced: Set<String>) {
        runCatching {
            val dir = File(context.filesDir, DIR)
            if (!dir.isDirectory) return
            val keep = referenced.mapNotNull { runCatching { Uri.parse(it).path }.getOrNull() }.toSet()
            dir.listFiles()?.forEach { file ->
                if (file.absolutePath !in keep) file.delete()
            }
        }
    }
}
