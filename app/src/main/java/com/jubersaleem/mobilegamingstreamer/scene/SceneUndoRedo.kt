package com.jubersaleem.mobilegamingstreamer.scene

/**
 * Scene-editor undo/redo (master prompt phase 2; OBS/Streamlabs both treat
 * an edit history as the basic safety net).
 *
 * Contract (pinned by unit tests):
 *  - [commit] pushes the PRE-edit scene state; a fresh commit clears the
 *    redo stack (a new branch of history invalidates the old futures).
 *  - [undo] swaps the current state with the most recent past state;
 *    [redo] is its exact inverse. Round-trips restore the original.
 *  - The history is BOUNDED ([DEFAULT_CAPACITY]); the oldest past state
 *    evicts first, so long editing sessions cannot grow memory.
 *  - Undo on an empty past stack returns null (the caller keeps the
 *    current state); the engine never mutates the caller's scene itself.
 *
 * Snapshot = the immutable [StreamScene] value itself (data class — cheap,
 * no re-encode, no string allocation per keystroke).
 *
 * Pure Kotlin with no Android dependencies.
 */
class SceneUndoRedo(private val capacity: Int = DEFAULT_CAPACITY) {

    private val past = ArrayDeque<StreamScene>()
    private val future = ArrayDeque<StreamScene>()

    /** True when [undo] has a state to restore. */
    fun canUndo(): Boolean = past.isNotEmpty()

    /** True when [redo] has a state to restore. */
    fun canRedo(): Boolean = future.isNotEmpty()

    /**
     * Record the state BEFORE a committed edit. Call once per completed
     * user action (not per frame, not per keystroke).
     */
    fun commit(preEdit: StreamScene) {
        past.addLast(preEdit)
        while (past.size > capacity) past.removeFirst()
        future.clear()
    }

    /**
     * Restore the most recent past state. Returns null when nothing to
     * undo (caller keeps [current] unchanged).
     */
    fun undo(current: StreamScene): StreamScene? {
        val restored = past.removeLastOrNull() ?: return null
        future.addLast(current)
        return restored
    }

    /**
     * Re-apply the most recently undone state. Returns null when nothing
     * to redo (caller keeps [current] unchanged).
     */
    fun redo(current: StreamScene): StreamScene? {
        val restored = future.removeLastOrNull() ?: return null
        past.addLast(current)
        return restored
    }

    /** Drops all history (scene replaced/deleted; nothing to undo). */
    fun clear() {
        past.clear()
        future.clear()
    }

    companion object {
        /** Bounded history: plenty of edits, tiny memory (scenes are small). */
        const val DEFAULT_CAPACITY = 25
    }
}
