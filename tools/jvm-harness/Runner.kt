import java.io.File
import java.lang.reflect.InvocationTargetException

/**
 * Minimal JUnit runner for the local JVM harness. Scans the compiled
 * test-classes dir for *Test classes, runs every @Test method on a
 * fresh instance, and prints FAIL lines plus a summary. Usage:
 * RunnerKt <test-classes-dir>. Exit code 1 when anything failed.
 */
fun main(args: Array<String>) {
    val root = File(args.firstOrNull() ?: error("usage: RunnerKt <test-classes-dir>"))
    val classes = root.walkTopDown()
        .filter { it.isFile && it.name.endsWith("Test.class") && !it.name.contains('$') }
        .map { it.relativeTo(root).path.removeSuffix(".class").replace('/', '.') }
        .sorted()
        .toList()
    println("test classes: ${classes.size}")
    var passed = 0
    var failed = 0
    for (name in classes) {
        val cls = try {
            Class.forName(name)
        } catch (e: Throwable) {
            failed++
            println("FAIL $name.<init>: $e")
            continue
        }
        if (cls.isInterface || java.lang.reflect.Modifier.isAbstract(cls.modifiers)) continue
        val methods = cls.declaredMethods
            .filter { it.isAnnotationPresent(org.junit.Test::class.java) }
            .sortedBy { it.name }
        for (method in methods) {
            var instance: Any? = null
            try {
                instance = cls.getDeclaredConstructor().newInstance()
                for (setup in cls.declaredMethods.filter { it.isAnnotationPresent(org.junit.Before::class.java) }) {
                    setup.isAccessible = true
                    setup.invoke(instance)
                }
                method.isAccessible = true
                val expected = method.getAnnotation(org.junit.Test::class.java).expected.java
                var thrown: Throwable? = null
                try {
                    method.invoke(instance)
                } catch (e: InvocationTargetException) {
                    thrown = e.targetException
                }
                if (expected == org.junit.Test.None::class.java) {
                    if (thrown != null) throw InvocationTargetException(thrown)
                } else if (thrown == null) {
                    throw AssertionError("expected ${expected.name} but no exception was thrown")
                } else if (!expected.isInstance(thrown)) {
                    throw InvocationTargetException(thrown)
                }
                passed++
            } catch (e: InvocationTargetException) {
                failed++
                val cause = e.targetException
                val frame = cause.stackTrace.firstOrNull { it.className == name }
                val where = if (frame != null) " @ $name(${frame.fileName}:${frame.lineNumber})" else ""
                println("FAIL $name.${method.name}: $cause$where")
            } catch (e: Throwable) {
                failed++
                println("FAIL $name.${method.name}: $e")
            } finally {
                val created = instance
                if (created != null) {
                    for (teardown in cls.declaredMethods.filter { it.isAnnotationPresent(org.junit.After::class.java) }) {
                        try {
                            teardown.isAccessible = true
                            teardown.invoke(created)
                        } catch (e: Throwable) {
                            failed++
                            println("FAIL $name.<after ${teardown.name}>: ${e.cause ?: e}")
                        }
                    }
                }
            }
        }
    }
    println("=== $passed passed, $failed failed ===")
    if (failed > 0) kotlin.system.exitProcess(1)
}
