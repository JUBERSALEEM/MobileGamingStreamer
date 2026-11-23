package com.jubersaleem.mobilegamingstreamer.chat

import com.jubersaleem.mobilegamingstreamer.chat.JsonLite.arr
import com.jubersaleem.mobilegamingstreamer.chat.JsonLite.bool
import com.jubersaleem.mobilegamingstreamer.chat.JsonLite.num
import com.jubersaleem.mobilegamingstreamer.chat.JsonLite.obj
import com.jubersaleem.mobilegamingstreamer.chat.JsonLite.str
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * L2 JsonLite: the dependency-free reader providers stand on.
 * Strictness is the contract — malformed input yields null (retry),
 * never a partial value (corrupt state) and never a throw.
 */
class JsonLiteTest {

    @Test
    fun primitivesAndNesting() {
        val root = JsonLite.parse(
            "{\"s\":\"hi\",\"n\":42,\"neg\":-7,\"f\":1.5,\"e\":1e3," +
                "\"t\":true,\"x\":false,\"z\":null," +
                "\"o\":{\"k\":\"v\"},\"a\":[1,\"two\",{\"three\":3}]}"
        )!!
        assertEquals("hi", root.str("s"))
        assertEquals(42, root.num("n")!!.asInt())
        assertEquals(-7L, root.num("neg")!!.asLong())
        assertEquals(true, root.bool("t"))
        assertEquals(false, root.bool("x"))
        assertEquals("v", root.obj("o")!!.str("k"))
        val arr = root.arr("a")!!
        assertEquals(3, arr.size)
        assertEquals(1, (arr[0] as JsonLite.Value.Num).asInt())
        assertEquals("two", (arr[1] as JsonLite.Value.Str).text)
    }

    @Test
    fun escapesAndSurrogatePairs() {
        val root = JsonLite.parse(
            "{\"q\":\"a\\\"b\\\\c\\/d\",\"nl\":\"x\\ny\\tz\",\"uni\":\"\\u00e9\\uD83D\\uDE00\"}"
        )!!
        assertEquals("a\"b\\c/d", root.str("q"))
        assertEquals("x\ny\tz", root.str("nl"))
        assertEquals("é\uD83D\uDE00", root.str("uni"))
    }

    @Test
    fun malformedYieldsNullNeverThrows() {
        for (bad in listOf(
            "",
            "{",
            "{\"a\":}",
            "{\"a\":1,}",
            "{\"a\" 1}",
            "[1,]",
            "\"unterminated",
            "{\"a\":\"bad\\escape\"}",
            "{\"a\":\"bad\\u12\"}",
            "{\"a\":\"bad\\uZZZZ\"}",
            "{\"a\":01}",
            "{\"a\":1.}",
            "{\"a\":tru}",
            "{\"a\":1} trailing",
            "{\"a\":\"raw\nnewline\"}"
        )) {
            assertNull("input: $bad", JsonLite.parse(bad))
        }
    }

    @Test
    fun deepNestingRefused() {
        val deep = "[".repeat(JsonLite.MAX_DEPTH + 8) + "]".repeat(JsonLite.MAX_DEPTH + 8)
        assertNull(JsonLite.parse(deep))
        val ok = "[".repeat(8) + "]".repeat(8)
        assertTrue(JsonLite.parse(ok) is JsonLite.Value.Arr)
    }

    @Test
    fun accessorsNullOnMismatch() {
        val root = JsonLite.parse("{\"s\":\"x\",\"n\":1,\"o\":{},\"a\":[]}")!!
        assertNull(root.str("missing"))
        assertNull(root.str("n"))
        assertNull(root.num("s"))
        assertNull(root.arr("o"))
        assertNull(root.bool("s"))
        assertNull(root.bool("n"))
        // Generic lookup returns any value type (no mismatch).
        assertTrue(root.obj("s") is JsonLite.Value.Str)
        assertTrue(root.obj("a") is JsonLite.Value.Arr)
        assertNull(root.obj("missing"))
    }
}
