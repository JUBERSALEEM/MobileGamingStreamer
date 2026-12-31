package com.jubersaleem.mobilegamingstreamer.overlay

import com.jubersaleem.mobilegamingstreamer.chat.ChatCardPolicy

/**
 * Minimal child-view host contract for [OverlayChatCardsReconciler].
 *
 * [addView] MUST reproduce Android `ViewGroup.addView(View, int)`:
 * the view is unattached (`indexOf(view) == -1`), `0 <= index <= childCount`,
 * and any violation throws rather than silently corrupting the hierarchy.
 * [removeViewAt] removes the child at that index (never detaching others).
 */
internal interface CardViewHost<V : Any> {
    val childCount: Int
    fun childAt(index: Int): V
    fun tagOf(view: V): String?
    /** -1 when the view has no parent. */
    fun indexOf(view: V): Int
    fun removeViewAt(index: Int)
    fun addView(view: V, index: Int)
    /** Inflate a fresh, unattached view whose tag is [card.key]. */
    fun createView(card: ChatCardPolicy.Card): V
    /** Update text/theme roles on a reused or freshly created view. */
    fun bind(view: V, card: ChatCardPolicy.Card)
}

/**
 * Reconcile attached card views with the visible [ChatCardPolicy] window.
 *
 * Views are reused by `Card.key`; only stale children and views whose index
 * actually changed are detached/re-inserted. Critically, Android's
 * `ViewGroup.addView(child, index)` throws `IllegalStateException` when
 * `child.getParent() != null` — even when the parent is the same ViewGroup —
 * so a reused view that needs a different index MUST be removed before it is
 * added at the new index. Structural invariants are asserted with [check]
 * instead of being swallowed, so a broken host or bad window is observable.
 *
 * Pure Kotlin (no Android types), so ordering/reuse/removal are JVM-tested.
 */
internal object OverlayChatCardsReconciler {

    fun <V : Any> reconcile(host: CardViewHost<V>, window: List<ChatCardPolicy.Card>) {
        val desiredKeys = HashSet<String>(window.size)
        for (card in window) {
            check(desiredKeys.add(card.key)) { "duplicate card key in window: ${card.key}" }
        }

        // 1. Map reusable children by key and remove stale / duplicate /
        //    untagged ones up front, from the end so indices stay valid.
        //    After this step the host holds at most one view per desired key.
        val reuse = HashMap<String, V>(host.childCount)
        val staleIndices = ArrayList<Int>()
        for (i in 0 until host.childCount) {
            val child = host.childAt(i)
            val key = host.tagOf(child)
            if (key == null || !desiredKeys.contains(key) || reuse.containsKey(key)) {
                staleIndices += i
            } else {
                reuse[key] = child
            }
        }
        for (i in staleIndices.asReversed()) host.removeViewAt(i)

        // 2. Place each desired card at its exact index. If a reused view is
        //    already attached at that index, leave it completely alone. If it
        //    is attached elsewhere, detach before addView (Android forbids
        //    adding a child that still has a parent). New views are unattached.
        for (index in window.indices) {
            val card = window[index]
            val view = reuse.remove(card.key) ?: host.createView(card)
            host.bind(view, card)
            val current = host.indexOf(view)
            if (current == index) continue
            if (current >= 0) host.removeViewAt(current)
            host.addView(view, index)
        }

        check(reuse.isEmpty()) { "unconsumed card views: ${reuse.keys}" }
        check(host.childCount == window.size) {
            "child count ${host.childCount} != window size ${window.size}"
        }
        for (index in window.indices) {
            check(host.tagOf(host.childAt(index)) == window[index].key) {
                "child order mismatch at $index"
            }
        }
    }
}
