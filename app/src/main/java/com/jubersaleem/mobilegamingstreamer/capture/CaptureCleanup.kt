package com.jubersaleem.mobilegamingstreamer.capture

import java.util.concurrent.CompletableFuture

/** Keep every native cleanup barrier until ownership is transferred or retired. */
internal object CaptureCleanup {
    fun combine(previous: CompletableFuture<Unit>?, next: CompletableFuture<Unit>?): CompletableFuture<Unit>? = when {
        previous == null -> next
        next == null || previous === next -> previous
        else -> CompletableFuture.allOf(previous, next).thenApply { Unit }
    }
}
