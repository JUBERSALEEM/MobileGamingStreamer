package com.jubersaleem.mobilegamingstreamer.overlay

import com.jubersaleem.mobilegamingstreamer.chat.ChatCardPolicy
import com.jubersaleem.mobilegamingstreamer.chat.ChatProviderId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression coverage for the Android card-view reordering defect.
 *
 * Android's `ViewGroup.addView(child, index)` throws
 * `IllegalStateException("The specified child already has a parent...")`
 * when `child.getParent() != null` — including when the parent is the same
 * ViewGroup. [FakeCardHost] reproduces that exact contract on the JVM so the
 * failure is observable without an emulator.
 */
class OverlayChatCardsReconcilerTest {

    private class FakeCardView(var key: String?) {
        var parent: FakeCardHost? = null
        var bindCount = 0
    }

    private class FakeCardHost : CardViewHost<FakeCardView> {
        private val children = ArrayList<FakeCardView>()
        var createCount = 0
        var addCount = 0
        var removeCount = 0

        override val childCount: Int get() = children.size
        override fun childAt(index: Int): FakeCardView = children[index]
        override fun tagOf(view: FakeCardView): String? = view.key
        /** Mirrors `ViewGroup.indexOfChild`: -1 when unattached. */
        override fun indexOf(view: FakeCardView): Int =
            children.indexOfFirst { it === view }
        override fun removeViewAt(index: Int) {
            val removed = children.removeAt(index)
            removed.parent = null
            removeCount++
        }
        /** Mirrors Android `ViewGroup.addView(View, int)`. */
        override fun addView(view: FakeCardView, index: Int) {
            if (view.parent != null) {
                throw IllegalStateException(
                    "The specified child already has a parent. " +
                        "You must call removeView() on the child's parent first."
                )
            }
            if (index < 0 || index > children.size) {
                throw IndexOutOfBoundsException("index=$index, childCount=${children.size}")
            }
            children.add(index, view)
            view.parent = this
            addCount++
        }
        override fun createView(card: ChatCardPolicy.Card): FakeCardView {
            createCount++
            return FakeCardView(card.key)
        }
        override fun bind(view: FakeCardView, card: ChatCardPolicy.Card) {
            view.key = card.key
            view.bindCount++
        }

        fun keys(): List<String?> = children.map { it.key }
        fun views(): List<FakeCardView> = children.toList()
        fun resetCounts() {
            createCount = 0
            addCount = 0
            removeCount = 0
        }
    }

    private fun card(key: String, text: String = "msg $key", atMs: Long = 1_000L) =
        ChatCardPolicy.Card(key, "YT", "Ann", text, atMs)

    private fun window(vararg keys: String): List<ChatCardPolicy.Card> =
        keys.map { card(it) }

    private fun seed(host: FakeCardHost, vararg keys: String) {
        OverlayChatCardsReconciler.reconcile(host, window(*keys))
        host.resetCounts()
    }

    @Test
    fun baselineReorderWithoutDetachThrowsLikeAndroidViewGroup() {
        val host = FakeCardHost()
        seed(host, "a", "b", "c")
        val c = host.views()[2]
        val failure = try {
            // The exact prior branch:
            //   if (view.parent !== box || box.getChildAt(index) !== view) box.addView(view, index)
            if (host.indexOf(c) != 0) host.addView(c, 0)
            null
        } catch (e: IllegalStateException) {
            e
        }
        assertNotNull(
            "Android ViewGroup.addView() must reject an already-attached child",
            failure
        )
        assertTrue(failure!!.message!!.contains("already has a parent"))
        assertEquals(listOf("a", "b", "c"), host.keys())
    }

    @Test
    fun fixedReconcilerReordersExistingViewsWithoutRecreatingThem() {
        val host = FakeCardHost()
        seed(host, "a", "b", "c")
        val original = host.views().associateBy { it.key }

        OverlayChatCardsReconciler.reconcile(host, window("c", "a", "b"))
        assertEquals(listOf("c", "a", "b"), host.keys())
        assertEquals(0, host.createCount)
        assertSame(original["a"], host.childAt(1))
        assertSame(original["b"], host.childAt(2))
        assertSame(original["c"], host.childAt(0))

        host.resetCounts()
        OverlayChatCardsReconciler.reconcile(host, window("b", "c", "a"))
        assertEquals(listOf("b", "c", "a"), host.keys())
        assertEquals(0, host.createCount)
        assertSame(original["a"], host.childAt(2))
        assertSame(original["b"], host.childAt(0))
        assertSame(original["c"], host.childAt(1))
    }

    @Test
    fun insertionAndExpiryPreserveExactOrderAndReuse() {
        val host = FakeCardHost()
        seed(host, "a", "b", "c")
        val originalB = host.childAt(1)
        val originalC = host.childAt(2)

        OverlayChatCardsReconciler.reconcile(host, window("b", "c", "d"))
        assertEquals(listOf("b", "c", "d"), host.keys())
        assertEquals(1, host.createCount)
        assertSame(originalB, host.childAt(0))
        assertSame(originalC, host.childAt(1))

        host.resetCounts()
        OverlayChatCardsReconciler.reconcile(host, window("c", "d", "e"))
        assertEquals(listOf("c", "d", "e"), host.keys())
        assertEquals(1, host.createCount)
        assertEquals(3, host.childCount)
    }

    @Test
    fun removalsAndEmptyWindowsDetachAllExpiredCards() {
        val host = FakeCardHost()
        seed(host, "a", "b")
        OverlayChatCardsReconciler.reconcile(host, window("b"))
        assertEquals(listOf("b"), host.keys())
        assertEquals(1, host.childCount)
        assertEquals(1, host.removeCount)

        host.resetCounts()
        OverlayChatCardsReconciler.reconcile(host, emptyList())
        assertEquals(emptyList<String>(), host.keys())
        assertEquals(0, host.childCount)
        assertEquals(1, host.removeCount)

        host.resetCounts()
        OverlayChatCardsReconciler.reconcile(host, window("c"))
        assertEquals(listOf("c"), host.keys())
        assertEquals(1, host.createCount)
        assertEquals(1, host.childCount)
    }

    @Test
    fun duplicateMessageUpdatesRebindWithoutStructuralChurn() {
        val host = FakeCardHost()
        seed(host, "a", "b", "c")
        val viewA = host.childAt(0)
        val beforeBinds = viewA.bindCount
        val updated = listOf(card("a", "edited", 2_000L), card("b"), card("c"))

        OverlayChatCardsReconciler.reconcile(host, updated)
        assertEquals(listOf("a", "b", "c"), host.keys())
        assertEquals(0, host.createCount)
        assertEquals(0, host.addCount)
        assertEquals(0, host.removeCount)
        assertEquals(beforeBinds + 1, viewA.bindCount)
        assertSame(viewA, host.childAt(0))
    }

    @Test
    fun duplicateTaggedOrUntaggedChildrenAreCleanedUp() {
        val host = FakeCardHost()
        seed(host, "a", "b")
        // Simulate a corrupted hierarchy with a duplicate key and an untagged view.
        val extraA = FakeCardView("a").also { it.parent = host }
        val untagged = FakeCardView(null).also { it.parent = host }
        // Inject directly into the host's child list via addView with parent cleared
        // to mirror a stale view left behind by a previous structural failure.
        extraA.parent = null
        untagged.parent = null
        host.addView(extraA, host.childCount)
        host.addView(untagged, host.childCount)
        host.resetCounts()

        OverlayChatCardsReconciler.reconcile(host, window("b", "a"))
        assertEquals(listOf("b", "a"), host.keys())
        assertEquals(2, host.childCount)
        assertEquals(0, host.createCount)
        // Two stale children (duplicate key + untagged) plus one detach to
        // move b ahead of a.
        assertEquals(3, host.removeCount)
    }

    @Test
    fun rapidIncomingMessagesKeepOrderAndStayBounded() {
        val host = FakeCardHost()
        val sequence = listOf(
            listOf("m1"), listOf("m1", "m2"), listOf("m1", "m2", "m3"),
            listOf("m2", "m3", "m4"), listOf("m3", "m4", "m5"),
            listOf("m5", "m3", "m4"), listOf("m5", "m4"),
            emptyList(), listOf("m6", "m7", "m8"),
            listOf("m8", "m6", "m7"), listOf("m7", "m8", "m9"),
            listOf("m9"), emptyList(), listOf("m10", "m11"),
            listOf("m11", "m10")
        )
        for (step in sequence) {
            OverlayChatCardsReconciler.reconcile(host, window(*step.toTypedArray()))
            assertEquals("order after $step", step, host.keys())
            assertTrue("bounded child count after $step", host.childCount <= ChatCardPolicy.MAX_VISIBLE)
            assertEquals("unique views after $step", host.childCount, host.views().toSet().size)
            assertTrue("all views attached after $step", host.views().all { it.parent === host })
        }
    }

    @Test
    fun repeatedRefreshWithCorrectOrderPerformsNoStructuralWork() {
        val host = FakeCardHost()
        seed(host, "a", "b", "c")
        val before = host.views()

        OverlayChatCardsReconciler.reconcile(host, window("a", "b", "c"))
        assertEquals(0, host.createCount)
        assertEquals(0, host.addCount)
        assertEquals(0, host.removeCount)
        assertEquals(before, host.views())
    }

    @Test
    fun structuralFailuresSurfaceInsteadOfBeingSwallowed() {
        val host = FakeCardHost()
        val duplicateWindow = listOf(card("a"), card("a"))
        val failure = try {
            OverlayChatCardsReconciler.reconcile(host, duplicateWindow)
            null
        } catch (e: IllegalStateException) {
            e
        }
        assertNotNull("duplicate keys must fail loudly", failure)
        assertTrue(failure!!.message!!.contains("duplicate card key"))
        assertEquals(0, host.childCount)
    }

    @Test
    fun windowOrderMatchesPolicyVisibleWindow() {
        // Pin the policy's ordering so the reconciler target is unambiguous.
        val c1 = ChatCardPolicy.cardFor(ChatProviderId.YOUTUBE, "1", "Ann", "one", 1_000L)!!
        val c2 = ChatCardPolicy.cardFor(ChatProviderId.TWITCH, "2", "Bob", "two", 2_000L)!!
        val c3 = ChatCardPolicy.cardFor(ChatProviderId.YOUTUBE, "3", "Cat", "three", 3_000L)!!
        val expected = listOf(c1.key, c2.key, c3.key)
        assertEquals(expected, ChatCardPolicy.visible(listOf(c1, c2, c3)).map { it.key })
        val host = FakeCardHost()
        OverlayChatCardsReconciler.reconcile(host, ChatCardPolicy.visible(listOf(c1, c2, c3)))
        assertEquals(expected, host.keys())
    }
}
