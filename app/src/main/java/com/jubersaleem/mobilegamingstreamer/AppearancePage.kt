package com.jubersaleem.mobilegamingstreamer

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable

/** Fixed design information only. There is intentionally no theme engine or preference. */
@Composable
fun ArcstreamDesignInfoPage(onBack: () -> Unit) {
    ArcstreamPage("Appearance", onBack) {
        ArcstreamCard {
            Text("Light Sky-Blue", color = ArcstreamDesign.text)
            Text("ARCSTREAM uses a fixed claymorphic design with daylight gradients, soft raised surfaces and tactile pill controls.", color = ArcstreamDesign.muted)
        }
    }
}
