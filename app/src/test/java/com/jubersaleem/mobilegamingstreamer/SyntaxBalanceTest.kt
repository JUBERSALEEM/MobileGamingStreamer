package com.jubersaleem.mobilegamingstreamer

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/**
 * Whole-tree syntax balance guard.
 *
 * The JVM harness compiles the pure-Kotlin census, but Android glue files
 * (androidx / com.pedro imports) are excluded and only compile under
 * Gradle. A dropped brace in an excluded file once hid from every local
 * check. This test walks EVERY main source and asserts that braces and
 * parentheses balance after stripping comments, strings and char literals —
 * the first signal a compiler's parser would trip on.
 *
 * Not a full parser: it cannot catch a missing brace that balances against
 * a wrongly-added one. It catches the unbalanced-edit class of mistake,
 * which is what bit us.
 */
class SyntaxBalanceTest {

    private val roots = listOf(
        File("app/src/main/java/com/jubersaleem/mobilegamingstreamer"),
        File("src/main/java/com/jubersaleem/mobilegamingstreamer")
    )

    private fun sources(): List<File> {
        val root = roots.firstOrNull { it.isDirectory }
            ?: throw AssertionError("source root not found")
        return root.walkTopDown().filter { it.isFile && it.extension == "kt" }.sorted().toList()
    }

    /**
     * Brace/paren delta after stripping comments, strings and char
     * literals. Char-by-char, so a quote inside a comment or a brace inside
     * a string can never skew the count. String templates are treated as
     * opaque: `${...}` interpolation braces are string content, not code.
     */
    private fun balance(src: String): Pair<Int, Int> {
        var braces = 0
        var parens = 0
        var i = 0
        var state = State.CODE
        while (i < src.length) {
            val c = src[i]
            when (state) {
                State.CODE -> when {
                    src.startsWith("//", i) -> state = State.LINE_COMMENT
                    src.startsWith("/*", i) -> state = State.BLOCK_COMMENT
                    src.startsWith("\"\"\"", i) -> state = State.TRIPLE_STRING
                    c == '"' -> state = State.STRING
                    c == '\'' -> state = State.CHAR
                    c == '{' -> braces++
                    c == '}' -> braces--
                    c == '(' -> parens++
                    c == ')' -> parens--
                }
                State.LINE_COMMENT -> if (c == '\n') state = State.CODE
                State.BLOCK_COMMENT -> if (src.startsWith("*/", i)) {
                    state = State.CODE
                    i++
                }
                State.TRIPLE_STRING -> if (src.startsWith("\"\"\"", i)) {
                    state = State.CODE
                    i += 2
                }
                State.STRING -> when {
                    c == '\\' -> i++
                    c == '"' -> state = State.CODE
                }
                State.CHAR -> when {
                    c == '\\' -> i++
                    c == '\'' -> state = State.CODE
                }
            }
            i++
        }
        return braces to parens
    }

    private enum class State { CODE, LINE_COMMENT, BLOCK_COMMENT, TRIPLE_STRING, STRING, CHAR }

    @Test
    fun everyMainSourceHasBalancedBracesAndParentheses() {
        val broken = sources().mapNotNull { file ->
            val (braces, parens) = balance(file.readText())
            if (braces != 0 || parens != 0) {
                "${file.name}: braces $braces, parens $parens"
            } else {
                null
            }
        }
        assertEquals("unbalanced sources", emptyList<String>(), broken)
    }
}
