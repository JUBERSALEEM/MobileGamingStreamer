package com.jubersaleem.mobilegamingstreamer.overlay

import android.content.Context
import android.graphics.Typeface
import androidx.core.content.res.ResourcesCompat
import com.jubersaleem.mobilegamingstreamer.R

/** Match Compose's bundled Inter without fetching fonts or retaining an Activity.
 * Resolve when constructing a window, never on a metric refresh/frame callback.
 */
internal class OverlayTypography(context: Context) {
    private val family = runCatching { ResourcesCompat.getFont(context, R.font.inter) }
        .getOrNull() ?: Typeface.DEFAULT
    val regular: Typeface = Typeface.create(family, Typeface.NORMAL)
    val bold: Typeface = Typeface.create(family, Typeface.BOLD)
}
