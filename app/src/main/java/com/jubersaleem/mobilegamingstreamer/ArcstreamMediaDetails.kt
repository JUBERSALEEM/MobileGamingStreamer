package com.jubersaleem.mobilegamingstreamer

import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun ArcstreamMediaDetails(uri: String?, video: Boolean) {
    val context = LocalContext.current
    val detail by produceState("Reading media…", uri, video) {
        value = withContext(Dispatchers.IO) {
            try {
                require(!uri.isNullOrBlank())
                val parsed = Uri.parse(uri)
                val resolver = context.contentResolver
                val file = resolver.query(parsed, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                    if(cursor.moveToFirst()) {
                        val name = cursor.getString(0) ?: "Media"
                        val bytes = if(cursor.isNull(1)) null else cursor.getLong(1)
                        name + (bytes?.let { " · $it bytes" } ?: "")
                    } else "Media"
                } ?: "Media"
                if(video) {
                    val reader = MediaMetadataRetriever()
                    try {
                        reader.setDataSource(context, parsed)
                        val w = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH) ?: "?"
                        val h = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT) ?: "?"
                        val duration = reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
                        "$file · $w × $h" + (duration?.let { " · ${it / 1000}s" } ?: " · duration unavailable")
                    } finally { reader.release() }
                } else {
                    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    resolver.openInputStream(parsed)?.use { BitmapFactory.decodeStream(it, null, options) }
                    if(options.outWidth > 0) "$file · ${options.outWidth} × ${options.outHeight}" else "$file · image unavailable; replace the media"
                }
            } catch (_: Exception) { "Media unavailable or access revoked. Replace the media to repair this layer." }
        }
    }
    Text(detail, color = ArcstreamDesign.muted)
}
