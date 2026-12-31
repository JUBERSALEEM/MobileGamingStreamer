package com.jubersaleem.mobilegamingstreamer.capture

/**
 * The presenter handle understood by the retirement coordinator. The presenter is
 * the pipeline's EGL window worker (IsolatedEncoderSurface); its thread owns the
 * EGL window, context and textures and proves its cleanup itself. The coordinator
 * only joins it and asserts it completed — it never performs EGL work on its own.
 */
internal interface RetireablePresenter {
    fun awaitCompletion()
}
