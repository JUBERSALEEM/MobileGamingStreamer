package com.jubersaleem.mobilegamingstreamer

/** Single palette contract for Compose, scene hosts and floating Android views.
 * No secondary lavender fallback is allowed to repaint Neu outside the main activity.
 */
internal fun resolveStudioPalette(studio: StudioPalette, dark: Boolean, material: MgsMaterial): MgsPalette {
    val base = studio.palette(dark)
    val finish = when (material) {
        MgsMaterial.CLAY -> referenceClayPalette(base, studio)
        MgsMaterial.NEUMORPHISM -> referenceNeuPalette(base, studio)
        MgsMaterial.GLASS, MgsMaterial.HYBRID ->
            if (studio == StudioPalette.DEFAULT) glassReferencePalette(base) else base
    }
    return finish.withMaterial(material)
}
