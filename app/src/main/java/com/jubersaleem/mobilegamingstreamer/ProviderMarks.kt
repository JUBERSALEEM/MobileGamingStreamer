package com.jubersaleem.mobilegamingstreamer

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jubersaleem.mobilegamingstreamer.destinations.RtmpProviderIdentity

/** Platform vector assets and their accessible, non-editable identity. */
internal object ProviderMarkAssets {
    fun drawable(identity: RtmpProviderIdentity): Int = when (identity) {
        RtmpProviderIdentity.YOUTUBE -> R.drawable.ic_provider_youtube
        RtmpProviderIdentity.TWITCH -> R.drawable.ic_provider_twitch
        RtmpProviderIdentity.FACEBOOK -> R.drawable.ic_provider_facebook
        RtmpProviderIdentity.TIKTOK -> R.drawable.ic_provider_tiktok
        RtmpProviderIdentity.INSTAGRAM -> R.drawable.ic_provider_instagram
        RtmpProviderIdentity.KICK -> R.drawable.ic_provider_kick
        RtmpProviderIdentity.GENERIC_RTMP -> R.drawable.ic_provider_rtmp
    }

    fun accessibleName(identity: RtmpProviderIdentity): String = when (identity) {
        RtmpProviderIdentity.YOUTUBE -> "YouTube"
        RtmpProviderIdentity.TWITCH -> "Twitch"
        RtmpProviderIdentity.FACEBOOK -> "Facebook"
        RtmpProviderIdentity.TIKTOK -> "TikTok"
        RtmpProviderIdentity.INSTAGRAM -> "Instagram"
        RtmpProviderIdentity.KICK -> "Kick"
        RtmpProviderIdentity.GENERIC_RTMP -> "Custom RTMP"
    }

    /** Brand-backed badges use a consistent contrast surface in Compose and Views. */
    fun background(identity: RtmpProviderIdentity): Int = when (identity) {
        RtmpProviderIdentity.YOUTUBE -> 0xFFFF0033.toInt()
        RtmpProviderIdentity.TWITCH -> 0xFF6441A5.toInt()
        RtmpProviderIdentity.FACEBOOK -> 0xFF0866FF.toInt()
        RtmpProviderIdentity.TIKTOK -> 0xFF111111.toInt()
        RtmpProviderIdentity.INSTAGRAM -> 0xFFCA2878.toInt()
        RtmpProviderIdentity.KICK -> 0xFF111111.toInt()
        RtmpProviderIdentity.GENERIC_RTMP -> 0xFF0284C7.toInt()
    }
}

/** Small logo badge; screen readers get the provider name, never an editable label. */
@Composable
internal fun ProviderMark(
    identity: RtmpProviderIdentity,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(Color(ProviderMarkAssets.background(identity))),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(ProviderMarkAssets.drawable(identity)),
            contentDescription = "${ProviderMarkAssets.accessibleName(identity)} destination mark",
            modifier = Modifier.fillMaxSize(0.72f),
            contentScale = ContentScale.Fit
        )
    }
}
