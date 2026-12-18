package org.junit

import kotlin.reflect.KClass

/**
 * Minimal JUnit4 surface for the local JVM harness: @Test plus the
 * Assert members the repo's pure tests use. Message-first overloads
 * included; delta overloads for floats. Anything else is a compile
 * error by design (add it here if a test needs it).
 */
@Target(AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
annotation class Test(val expected: KClass<out Throwable> = None::class) {
    /** Matches JUnit 4's no-exception expectation sentinel. */
    class None : Throwable()
}

/** Runs before every @Test method in the class (JUnit4 semantics). */
@Target(AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
annotation class Before

/** Runs after every @Test method in the class (JUnit4 semantics). */
@Target(AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
annotation class After

object Assert {
    @JvmStatic fun assertArrayEquals(expected: ByteArray, actual: ByteArray) {
        if (!expected.contentEquals(actual)) throw AssertionError("byte arrays differ")
    }
    @JvmStatic fun assertArrayEquals(expected: FloatArray, actual: FloatArray, delta: Float) {
        assertEquals(expected.size, actual.size)
        expected.indices.forEach { assertEquals("index $it", expected[it], actual[it], delta) }
    }

    @JvmStatic fun assertEquals(expected: Any?, actual: Any?) {
        if (expected != actual) throw AssertionError("expected <$expected> but was <$actual>")
    }

    @JvmStatic fun assertEquals(message: String, expected: Any?, actual: Any?) {
        if (expected != actual) {
            throw AssertionError("$message expected <$expected> but was <$actual>")
        }
    }

    @JvmStatic fun assertEquals(expected: Double, actual: Double, delta: Double) {
        if (!(kotlin.math.abs(expected - actual) <= delta)) {
            throw AssertionError("expected <$expected> but was <$actual> (delta $delta)")
        }
    }

    @JvmStatic fun assertEquals(message: String, expected: Double, actual: Double, delta: Double) {
        if (!(kotlin.math.abs(expected - actual) <= delta)) {
            throw AssertionError("$message expected <$expected> but was <$actual> (delta $delta)")
        }
    }

    @JvmStatic fun assertEquals(expected: Float, actual: Float, delta: Float) {
        if (!(kotlin.math.abs(expected - actual) <= delta)) {
            throw AssertionError("expected <$expected> but was <$actual> (delta $delta)")
        }
    }

    @JvmStatic fun assertEquals(message: String, expected: Float, actual: Float, delta: Float) {
        if (!(kotlin.math.abs(expected - actual) <= delta)) {
            throw AssertionError("$message expected <$expected> but was <$actual> (delta $delta)")
        }
    }

    @JvmStatic fun assertTrue(condition: Boolean) {
        if (!condition) throw AssertionError("expected true")
    }

    @JvmStatic fun assertTrue(message: String, condition: Boolean) {
        if (!condition) throw AssertionError(message)
    }

    @JvmStatic fun assertFalse(condition: Boolean) {
        if (condition) throw AssertionError("expected false")
    }

    @JvmStatic fun assertFalse(message: String, condition: Boolean) {
        if (condition) throw AssertionError(message)
    }

    @JvmStatic fun assertNull(actual: Any?) {
        if (actual != null) throw AssertionError("expected null but was <$actual>")
    }

    @JvmStatic fun assertNull(message: String, actual: Any?) {
        if (actual != null) throw AssertionError("$message expected null but was <$actual>")
    }

    @JvmStatic fun assertNotNull(actual: Any?) {
        if (actual == null) throw AssertionError("expected non-null")
    }

    @JvmStatic fun assertNotNull(message: String, actual: Any?) {
        if (actual == null) throw AssertionError("$message expected non-null")
    }

    @JvmStatic fun fail(message: String): Nothing = throw AssertionError(message)

    @JvmStatic fun assertNotEquals(expected: Any?, actual: Any?) {
        if (expected == actual) throw AssertionError("expected not equal but both were <$actual>")
    }

    @JvmStatic fun assertSame(expected: Any?, actual: Any?) {
        if (expected !== actual) throw AssertionError("expected identical but were distinct")
    }

    @JvmStatic fun assertNotSame(unexpected: Any?, actual: Any?) {
        if (unexpected === actual) throw AssertionError("expected distinct but were identical")
    }

    @JvmStatic fun assertNotEquals(message: String, expected: Any?, actual: Any?) {
        if (expected == actual) throw AssertionError("$message: expected not equal but both were <$actual>")
    }
}
