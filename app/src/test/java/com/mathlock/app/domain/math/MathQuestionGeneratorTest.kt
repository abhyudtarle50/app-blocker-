package com.mathlock.app.domain.math

import com.mathlock.app.domain.model.QuestionStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class MathQuestionGeneratorTest {

    private fun newGenerator(seed: Int = 42, maxRetries: Int = 32): MathQuestionGenerator {
        var counter = 0
        return MathQuestionGenerator(
            random = Random(seed),
            idProvider = { "q-${++counter}" },
            clock = { 1_700_000_000_000L + counter },
            maxDuplicateRetries = maxRetries
        )
    }

    @Test
    fun level1_producesValidAddOrSub_withNonNegativeSubtraction() {
        val generator = newGenerator(seed = 1)
        repeat(300) {
            val q = generator.generate(difficulty = 1)
            assertEquals(1, q.difficulty)
            assertEquals(QuestionStatus.PENDING, q.status)
            assertTrue("Unexpected op: ${q.operation}", q.operation == "ADD" || q.operation == "SUB")

            val parts = q.expression.split(" ")
            assertEquals(3, parts.size)
            val a = parts[0].toLong()
            val op = parts[1]
            val b = parts[2].toLong()
            assertTrue(a in 10..99 && b in 10..99)

            if (op == "+") {
                assertEquals(a + b, q.expectedAnswer)
            } else {
                assertEquals("-", op)
                assertTrue("Subtraction should be non-negative: ${q.expression}", a >= b)
                assertEquals(a - b, q.expectedAnswer)
                assertTrue(q.expectedAnswer >= 0L)
            }
        }
    }

    @Test
    fun level2_producesTwoDigitMultiplication() {
        val generator = newGenerator(seed = 2)
        repeat(200) {
            val q = generator.generate(difficulty = 2)
            assertEquals(2, q.difficulty)
            assertEquals("MUL", q.operation)
            val parts = q.expression.split(" × ")
            assertEquals(2, parts.size)
            val a = parts[0].toLong()
            val b = parts[1].toLong()
            assertTrue(a in 10..29 && b in 10..29)
            assertEquals(a * b, q.expectedAnswer)
        }
    }

    @Test
    fun level3_producesExactIntegerDivision_withNonZeroDivisor() {
        val generator = newGenerator(seed = 3)
        repeat(250) {
            val q = generator.generate(difficulty = 3)
            assertEquals(3, q.difficulty)
            assertEquals("DIV", q.operation)
            val parts = q.expression.split(" ÷ ")
            assertEquals(2, parts.size)
            val dividend = parts[0].toLong()
            val divisor = parts[1].toLong()
            assertTrue("Divisor must be > 0", divisor > 0L)
            assertEquals("Division must be exact: ${q.expression}", 0L, dividend % divisor)
            assertEquals(dividend / divisor, q.expectedAnswer)
        }
    }

    @Test
    fun level4_producesSupportedMixedOperations_withExactParenthesizedAnswer() {
        val generator = newGenerator(seed = 4)
        val seenOps = mutableSetOf<String>()
        repeat(300) {
            val q = generator.generate(difficulty = 4)
            assertEquals(4, q.difficulty)
            seenOps.add(q.operation)
            assertEquals(evaluateParenthesized(q.expression), q.expectedAnswer)
        }
        assertEquals(
            setOf("MIXED_MUL_ADD", "MIXED_MUL_SUB", "MIXED_DIV_MUL", "MIXED_DIV_ADD"),
            seenOps
        )
    }

    @Test
    fun level5_producesMultiStepExpressions_withExactAnswer() {
        val generator = newGenerator(seed = 5)
        val seenOps = mutableSetOf<String>()
        repeat(300) {
            val q = generator.generate(difficulty = 5)
            assertEquals(5, q.difficulty)
            seenOps.add(q.operation)
            assertEquals(evaluateParenthesized(q.expression), q.expectedAnswer)
        }
        assertEquals(setOf("MULTI_MUL_SUB", "MULTI_DIV_ADD_MUL"), seenOps)
    }

    @Test
    fun level6_producesPercentageFractionAndPower_withExactIntegerAnswers() {
        val generator = newGenerator(seed = 6)
        val seenOps = mutableSetOf<String>()
        repeat(300) {
            val q = generator.generate(difficulty = 6)
            assertEquals(6, q.difficulty)
            seenOps.add(q.operation)
            when (q.operation) {
                "PERCENTAGE" -> {
                    val match = Regex("^(\\d+)% of (\\d+)$").matchEntire(q.expression)
                        ?: throw AssertionError("Bad percentage format: ${q.expression}")
                    val p = match.groupValues[1].toLong()
                    val base = match.groupValues[2].toLong()
                    assertEquals(0L, (p * base) % 100L)
                    assertEquals((p * base) / 100L, q.expectedAnswer)
                }
                "FRACTION" -> {
                    val match = Regex("^(\\d+)/(\\d+) of (\\d+)$").matchEntire(q.expression)
                        ?: throw AssertionError("Bad fraction format: ${q.expression}")
                    val num = match.groupValues[1].toLong()
                    val den = match.groupValues[2].toLong()
                    val base = match.groupValues[3].toLong()
                    assertTrue(den > 0L)
                    assertEquals(0L, base % den)
                    assertEquals((base / den) * num, q.expectedAnswer)
                }
                "POWER" -> {
                    val squared = Regex("^(\\d+)²$").matchEntire(q.expression)
                    val cubed = Regex("^(\\d+)³$").matchEntire(q.expression)
                    when {
                        squared != null -> {
                            val base = squared.groupValues[1].toLong()
                            assertEquals(base * base, q.expectedAnswer)
                        }
                        cubed != null -> {
                            val base = cubed.groupValues[1].toLong()
                            assertEquals(base * base * base, q.expectedAnswer)
                        }
                        else -> throw AssertionError("Bad power format: ${q.expression}")
                    }
                }
                else -> throw AssertionError("Unexpected Level 6 op: ${q.operation}")
            }
        }
        assertEquals(setOf("PERCENTAGE", "FRACTION", "POWER"), seenOps)
    }

    @Test
    fun fingerprintNormalization_matchesCommutativeOperands() {
        assertEquals(
            QuestionFingerprint.commutativeBinary("MUL", 18, 14),
            QuestionFingerprint.commutativeBinary("MUL", 14, 18)
        )
        assertEquals(
            QuestionFingerprint.commutativeBinary("ADD", 29, 46),
            QuestionFingerprint.commutativeBinary("ADD", 46, 29)
        )
        assertNotEquals(
            QuestionFingerprint.orderedBinary("SUB", 46, 29),
            QuestionFingerprint.orderedBinary("SUB", 29, 46)
        )
        assertNotEquals(
            QuestionFingerprint.orderedBinary("DIV", 936, 18),
            QuestionFingerprint.orderedBinary("DIV", 18, 936)
        )
    }

    @Test
    fun generator_avoidsRecentFingerprints_andClampsDifficulty() {
        val generator = newGenerator(seed = 11)
        val first = generator.generate(difficulty = 0)
        assertEquals(1, first.difficulty)

        val clampedHigh = generator.generate(difficulty = 99)
        assertEquals(6, clampedHigh.difficulty)

        val recent = mutableSetOf<String>()
        repeat(15) {
            val q = generator.generate(difficulty = 2, recentFingerprints = recent)
            assertTrue(
                "Duplicate fingerprint produced within retry budget: ${q.fingerprint}",
                recent.add(q.fingerprint)
            )
        }
    }

    @Test
    fun generator_boundedRetryTerminatesEvenIfEveryCandidateCollides() {
        val constantSeed = object : Random() {
            override fun nextBits(bitCount: Int): Int = 0
        }
        val generator = MathQuestionGenerator(
            random = constantSeed,
            idProvider = { "fixed-id" },
            clock = { 123L },
            maxDuplicateRetries = 5
        )
        val first = generator.generate(difficulty = 2)
        val second = generator.generate(
            difficulty = 2,
            recentFingerprints = setOf(first.fingerprint)
        )
        assertEquals(first.fingerprint, second.fingerprint)
    }

    @Test
    fun generateForApp_isolatesSeedsPerPackage_andScalesDifficultyWithUnlockCount() {
        val generator = newGenerator(seed = 77)
        val qInsta = generator.generateForApp(
            baseDifficulty = 1,
            packageName = "com.instagram.android",
            appUnlockCount = 0,
            entropy = 5_000L
        )
        val qYoutube = generator.generateForApp(
            baseDifficulty = 1,
            packageName = "com.google.android.youtube",
            appUnlockCount = 0,
            entropy = 5_000L
        )
        assertNotEquals(qInsta.expression, qYoutube.expression)
        assertEquals(1, qInsta.difficulty)

        val qInstaUnlock2 = generator.generateForApp(
            baseDifficulty = 1,
            packageName = "com.instagram.android",
            appUnlockCount = 2,
            recentFingerprints = setOf(qInsta.fingerprint),
            entropy = 5_000L
        )
        assertEquals(3, qInstaUnlock2.difficulty)
        assertNotEquals(qInsta.fingerprint, qInstaUnlock2.fingerprint)
    }

    private fun evaluateParenthesized(expression: String): Long {
        val m1 = Regex("^\\((\\d+) × (\\d+)\\) \\+ (\\d+)$").matchEntire(expression)
        if (m1 != null) {
            return m1.groupValues[1].toLong() * m1.groupValues[2].toLong() + m1.groupValues[3].toLong()
        }
        val m2 = Regex("^\\((\\d+) × (\\d+)\\) - (\\d+)$").matchEntire(expression)
        if (m2 != null) {
            return m2.groupValues[1].toLong() * m2.groupValues[2].toLong() - m2.groupValues[3].toLong()
        }
        val m3 = Regex("^\\((\\d+) ÷ (\\d+)\\) × (\\d+)$").matchEntire(expression)
        if (m3 != null) {
            val dividend = m3.groupValues[1].toLong()
            val divisor = m3.groupValues[2].toLong()
            assertEquals(0L, dividend % divisor)
            return (dividend / divisor) * m3.groupValues[3].toLong()
        }
        val m4 = Regex("^\\((\\d+) ÷ (\\d+)\\) \\+ (\\d+)$").matchEntire(expression)
        if (m4 != null) {
            val dividend = m4.groupValues[1].toLong()
            val divisor = m4.groupValues[2].toLong()
            assertEquals(0L, dividend % divisor)
            return (dividend / divisor) + m4.groupValues[3].toLong()
        }
        val m5 = Regex("^\\((\\d+) ÷ (\\d+)\\) \\+ \\((\\d+) × (\\d+)\\)$").matchEntire(expression)
        if (m5 != null) {
            val dividend = m5.groupValues[1].toLong()
            val divisor = m5.groupValues[2].toLong()
            assertEquals(0L, dividend % divisor)
            return (dividend / divisor) + (m5.groupValues[3].toLong() * m5.groupValues[4].toLong())
        }
        throw AssertionError("Unsupported expression format: $expression")
    }
}
