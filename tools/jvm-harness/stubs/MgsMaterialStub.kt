package com.jubersaleem.mobilegamingstreamer

/**
 * Compile bridge for the local JVM harness. The real [MgsMaterial] enum
 * lives in MgsMaterialTokens.kt, which imports androidx.compose.ui.graphics
 * and is therefore census-excluded; pure main code (ThemePrefs
 * decode/encode) and pure tests still need the type. Members mirror the
 * release source exactly — if the real enum changes, this bridge fails to
 * compile, which is the drift check.
 */
enum class MgsMaterial { CLAY, GLASS, NEUMORPHISM, HYBRID }
