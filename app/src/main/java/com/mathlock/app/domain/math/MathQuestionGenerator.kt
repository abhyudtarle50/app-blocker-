package com.mathlock.app.domain.math

import com.mathlock.app.domain.model.MathQuestion
import com.mathlock.app.domain.model.QuestionStatus
import java.util.UUID
import kotlin.random.Random

/**
 * Generates local arithmetic questions for levels 1..6 with exact integer answers.
 *
 * Uses safe Long arithmetic and a bounded retry loop against recent fingerprints
 * so generation cannot produce overflow, divide-by-zero, or infinite loops.
 */
class MathQuestionGenerator(
    private val random: Random = Random.Default,
    private val idProvider: () -> String = { UUID.randomUUID().toString() },
    private val clock: () -> Long = { System.currentTimeMillis() },
    private val maxDuplicateRetries: Int = MAX_DUPLICATE_RETRIES
) {
    init {
        require(maxDuplicateRetries >= 0) { "maxDuplicateRetries must be >= 0" }
    }

    fun generate(
        difficulty: Int,
        recentFingerprints: Set<String> = emptySet()
    ): MathQuestion {
        val level = difficulty.coerceIn(DifficultyController.MIN_LEVEL, DifficultyController.MAX_LEVEL)

        var candidate = generateCandidate(level)
        var attempts = 0
        while (candidate.fingerprint in recentFingerprints && attempts < maxDuplicateRetries) {
            candidate = generateCandidate(level)
            attempts++
        }

        return MathQuestion(
            id = idProvider(),
            expression = candidate.expression,
            expectedAnswer = candidate.expectedAnswer,
            difficulty = level,
            operation = candidate.operation,
            createdAt = clock(),
            fingerprint = candidate.fingerprint,
            status = QuestionStatus.PENDING,
            answeredAt = null
        )
    }

    /**
     * Generates a per-package isolated question with progressive difficulty scaling
     * on each consecutive unlock (`appUnlockCount`), using a deterministic per-app seed
     * and variant template so different protected apps never share the same question path.
     *
     * Effective difficulty formula:
     *   effectiveLevel = clamp(baseDifficulty + appUnlockCount, 1..6)
     *   operandScaleBoost = min(appUnlockCount * 4, 24)
     */
    fun generateForApp(
        baseDifficulty: Int,
        packageName: String?,
        appUnlockCount: Int = 0,
        recentFingerprints: Set<String> = emptySet(),
        entropy: Long = clock()
    ): MathQuestion {
        val safeUnlocks = appUnlockCount.coerceAtLeast(0)
        val effectiveLevel = (baseDifficulty + safeUnlocks).coerceIn(
            DifficultyController.MIN_LEVEL,
            DifficultyController.MAX_LEVEL
        )
        val scaleBoost = (safeUnlocks * 4L).coerceAtMost(24L)
        val pkgHash = packageName?.hashCode()?.toLong() ?: 0L
        val appSeed = pkgHash * 31L + safeUnlocks.toLong() * 131L + entropy
        val appRng = Random(appSeed)
        val variantIndex = ((packageName?.hashCode() ?: 0) and 0x7FFFFFFF) + safeUnlocks

        var candidate = generateCandidateForApp(effectiveLevel, variantIndex, scaleBoost, appRng)
        var attempts = 0
        while (candidate.fingerprint in recentFingerprints && attempts < maxDuplicateRetries) {
            candidate = generateCandidateForApp(
                effectiveLevel,
                variantIndex + attempts + 1,
                scaleBoost,
                appRng
            )
            attempts++
        }

        return MathQuestion(
            id = idProvider(),
            expression = candidate.expression,
            expectedAnswer = candidate.expectedAnswer,
            difficulty = effectiveLevel,
            operation = candidate.operation,
            createdAt = clock(),
            fingerprint = candidate.fingerprint,
            status = QuestionStatus.PENDING,
            answeredAt = null
        )
    }

    private fun generateCandidateForApp(
        level: Int,
        variantIndex: Int,
        scaleBoost: Long,
        rng: Random
    ): GeneratedCandidate {
        return when (level) {
            1 -> {
                val a = rng.nextLong(10L + scaleBoost, 95L + scaleBoost)
                val b = rng.nextLong(10L + scaleBoost / 2L, 95L + scaleBoost)
                if (variantIndex % 2 == 0) {
                    GeneratedCandidate(
                        expression = "$a + $b",
                        expectedAnswer = Math.addExact(a, b),
                        operation = OP_ADD,
                        fingerprint = QuestionFingerprint.commutativeBinary(OP_ADD, a, b)
                    )
                } else {
                    val high = maxOf(a, b) + 10L
                    val low = minOf(a, b)
                    GeneratedCandidate(
                        expression = "$high - $low",
                        expectedAnswer = Math.subtractExact(high, low),
                        operation = OP_SUB,
                        fingerprint = QuestionFingerprint.orderedBinary(OP_SUB, high, low)
                    )
                }
            }
            2 -> {
                if (variantIndex % 2 == 0) {
                    val a = rng.nextLong(2L, 13L)
                    val b = rng.nextLong(2L, 13L)
                    GeneratedCandidate(
                        expression = "$a × $b",
                        expectedAnswer = Math.multiplyExact(a, b),
                        operation = OP_MUL,
                        fingerprint = QuestionFingerprint.commutativeBinary(OP_MUL, a, b)
                    )
                } else {
                    val divisor = rng.nextLong(2L, 13L)
                    val quotient = rng.nextLong(2L, 13L)
                    val dividend = Math.multiplyExact(divisor, quotient)
                    GeneratedCandidate(
                        expression = "$dividend ÷ $divisor",
                        expectedAnswer = quotient,
                        operation = OP_DIV,
                        fingerprint = QuestionFingerprint.orderedBinary(OP_DIV, dividend, divisor)
                    )
                }
            }
            3 -> {
                if (variantIndex % 2 == 0) {
                    val divisor = rng.nextLong(6L, 22L + scaleBoost / 2L)
                    val quotient = rng.nextLong(12L + scaleBoost, 60L + scaleBoost)
                    val dividend = Math.multiplyExact(divisor, quotient)
                    GeneratedCandidate(
                        expression = "$dividend ÷ $divisor",
                        expectedAnswer = quotient,
                        operation = OP_DIV,
                        fingerprint = QuestionFingerprint.orderedBinary(OP_DIV, dividend, divisor)
                    )
                } else {
                    val a = rng.nextLong(15L + scaleBoost, 95L + scaleBoost)
                    val b = rng.nextLong(4L, 12L)
                    GeneratedCandidate(
                        expression = "$a × $b",
                        expectedAnswer = Math.multiplyExact(a, b),
                        operation = OP_MUL,
                        fingerprint = QuestionFingerprint.commutativeBinary(OP_MUL, a, b)
                    )
                }
            }
            4 -> {
                val a = rng.nextLong(8L + scaleBoost / 2L, 22L + scaleBoost)
                val b = rng.nextLong(4L, 14L)
                val c = rng.nextLong(10L + scaleBoost, 50L + scaleBoost)
                if (variantIndex % 2 == 0) {
                    GeneratedCandidate(
                        expression = "$a × $b + $c",
                        expectedAnswer = Math.addExact(Math.multiplyExact(a, b), c),
                        operation = OP_MIXED_MUL_ADD,
                        fingerprint = QuestionFingerprint.mixedMulAndTerm(OP_MIXED_MUL_ADD, a, b, c)
                    )
                } else {
                    val prod = Math.multiplyExact(a, b)
                    val sub = c.coerceAtMost(prod - 1L)
                    GeneratedCandidate(
                        expression = "$a × $b - $sub",
                        expectedAnswer = Math.subtractExact(prod, sub),
                        operation = OP_MIXED_MUL_SUB,
                        fingerprint = QuestionFingerprint.mixedMulAndTerm(OP_MIXED_MUL_SUB, a, b, sub)
                    )
                }
            }
            5 -> {
                val base = rng.nextLong(6L + scaleBoost / 4L, 22L + scaleBoost / 2L)
                when (variantIndex % 3) {
                    0 -> {
                        val squared = Math.multiplyExact(base, base)
                        val addend = rng.nextLong(10L, 45L + scaleBoost)
                        GeneratedCandidate(
                            expression = "$base² + $addend",
                            expectedAnswer = Math.addExact(squared, addend),
                            operation = OP_POWER,
                            fingerprint = "APP_SQ_ADD_${base}_$addend"
                        )
                    }
                    1 -> {
                        val root = rng.nextLong(4L, 21L + scaleBoost / 4L)
                        val square = Math.multiplyExact(root, root)
                        GeneratedCandidate(
                            expression = "√$square",
                            expectedAnswer = root,
                            operation = OP_POWER,
                            fingerprint = "APP_SQRT_$square"
                        )
                    }
                    else -> {
                        val percent = PERCENT_CHOICES[rng.nextInt(PERCENT_CHOICES.size)]
                        val step = rng.nextLong(4L, 16L + scaleBoost / 2L)
                        val target = Math.multiplyExact(20L, step)
                        val ans = Math.multiplyExact(percent, target) / 100L
                        GeneratedCandidate(
                            expression = "$percent% of $target",
                            expectedAnswer = ans,
                            operation = OP_PERCENTAGE,
                            fingerprint = QuestionFingerprint.percentage(percent, target)
                        )
                    }
                }
            }
            else -> {
                val a = rng.nextLong(12L + scaleBoost, 48L + scaleBoost)
                val b = rng.nextLong(12L + scaleBoost / 2L, 36L + scaleBoost)
                if (variantIndex % 2 == 0) {
                    GeneratedCandidate(
                        expression = "$a × $b",
                        expectedAnswer = Math.multiplyExact(a, b),
                        operation = OP_MUL,
                        fingerprint = QuestionFingerprint.commutativeBinary(OP_MUL, a, b)
                    )
                } else {
                    val x = rng.nextLong(4L + scaleBoost / 4L, 19L + scaleBoost / 2L)
                    val coeff = rng.nextLong(3L, 12L)
                    val offset = rng.nextLong(5L, 35L + scaleBoost)
                    val rhs = Math.addExact(Math.multiplyExact(coeff, x), offset)
                    GeneratedCandidate(
                        expression = "Solve x: ${coeff}x + $offset = $rhs",
                        expectedAnswer = x,
                        operation = OP_MULTI_MUL_SUB,
                        fingerprint = "LIN_${coeff}_${offset}_$rhs"
                    )
                }
            }
        }
    }

    private fun generateCandidate(level: Int): GeneratedCandidate = when (level) {
        1 -> generateLevel1()
        2 -> generateLevel2()
        3 -> generateLevel3()
        4 -> generateLevel4()
        5 -> generateLevel5()
        else -> generateLevel6()
    }

    private fun generateLevel1(): GeneratedCandidate {
        return if (random.nextBoolean()) {
            val a = random.nextLong(10L, 100L)
            val b = random.nextLong(10L, 100L)
            GeneratedCandidate(
                expression = "$a + $b",
                expectedAnswer = Math.addExact(a, b),
                operation = OP_ADD,
                fingerprint = QuestionFingerprint.commutativeBinary(OP_ADD, a, b)
            )
        } else {
            val a = random.nextLong(10L, 100L)
            val b = random.nextLong(10L, a + 1L)
            GeneratedCandidate(
                expression = "$a - $b",
                expectedAnswer = Math.subtractExact(a, b),
                operation = OP_SUB,
                fingerprint = QuestionFingerprint.orderedBinary(OP_SUB, a, b)
            )
        }
    }

    private fun generateLevel2(): GeneratedCandidate {
        val a = random.nextLong(10L, 30L)
        val b = random.nextLong(10L, 30L)
        return GeneratedCandidate(
            expression = "$a × $b",
            expectedAnswer = Math.multiplyExact(a, b),
            operation = OP_MUL,
            fingerprint = QuestionFingerprint.commutativeBinary(OP_MUL, a, b)
        )
    }

    private fun generateLevel3(): GeneratedCandidate {
        val divisor = random.nextLong(6L, 25L)
        val quotient = random.nextLong(12L, 66L)
        val dividend = Math.multiplyExact(divisor, quotient)
        return GeneratedCandidate(
            expression = "$dividend ÷ $divisor",
            expectedAnswer = quotient,
            operation = OP_DIV,
            fingerprint = QuestionFingerprint.orderedBinary(OP_DIV, dividend, divisor)
        )
    }

    private fun generateLevel4(): GeneratedCandidate {
        return when (random.nextInt(4)) {
            0 -> {
                val a = random.nextLong(12L, 41L)
                val b = random.nextLong(6L, 19L)
                val c = random.nextLong(15L, 96L)
                val product = Math.multiplyExact(a, b)
                GeneratedCandidate(
                    expression = "($a × $b) + $c",
                    expectedAnswer = Math.addExact(product, c),
                    operation = OP_MIXED_MUL_ADD,
                    fingerprint = QuestionFingerprint.mixedMulAndTerm(OP_MIXED_MUL_ADD, a, b, c)
                )
            }
            1 -> {
                val a = random.nextLong(15L, 41L)
                val b = random.nextLong(7L, 19L)
                val product = Math.multiplyExact(a, b)
                val c = random.nextLong(15L, minOf(product, 120L))
                GeneratedCandidate(
                    expression = "($a × $b) - $c",
                    expectedAnswer = Math.subtractExact(product, c),
                    operation = OP_MIXED_MUL_SUB,
                    fingerprint = QuestionFingerprint.mixedMulAndTerm(OP_MIXED_MUL_SUB, a, b, c)
                )
            }
            2 -> {
                val divisor = random.nextLong(6L, 19L)
                val quotient = random.nextLong(8L, 31L)
                val dividend = Math.multiplyExact(divisor, quotient)
                val multiplier = random.nextLong(5L, 21L)
                GeneratedCandidate(
                    expression = "($dividend ÷ $divisor) × $multiplier",
                    expectedAnswer = Math.multiplyExact(quotient, multiplier),
                    operation = OP_MIXED_DIV_MUL,
                    fingerprint = QuestionFingerprint.mixedDivAndTerm(OP_MIXED_DIV_MUL, dividend, divisor, multiplier)
                )
            }
            else -> {
                val divisor = random.nextLong(6L, 21L)
                val quotient = random.nextLong(10L, 41L)
                val dividend = Math.multiplyExact(divisor, quotient)
                val addend = random.nextLong(15L, 96L)
                GeneratedCandidate(
                    expression = "($dividend ÷ $divisor) + $addend",
                    expectedAnswer = Math.addExact(quotient, addend),
                    operation = OP_MIXED_DIV_ADD,
                    fingerprint = QuestionFingerprint.mixedDivAndTerm(OP_MIXED_DIV_ADD, dividend, divisor, addend)
                )
            }
        }
    }

    private fun generateLevel5(): GeneratedCandidate {
        return if (random.nextBoolean()) {
            val a = random.nextLong(85L, 241L)
            val b = random.nextLong(5L, 13L)
            val product = Math.multiplyExact(a, b)
            val subtrahend = random.nextLong(120L, minOf(product - 10L, 550L))
            GeneratedCandidate(
                expression = "($a × $b) - $subtrahend",
                expectedAnswer = Math.subtractExact(product, subtrahend),
                operation = OP_MULTI_MUL_SUB,
                fingerprint = QuestionFingerprint.mixedMulAndTerm(OP_MULTI_MUL_SUB, a, b, subtrahend)
            )
        } else {
            val divisor = random.nextLong(8L, 21L)
            val quotient = random.nextLong(18L, 61L)
            val dividend = Math.multiplyExact(divisor, quotient)
            val factorA = random.nextLong(12L, 31L)
            val factorB = random.nextLong(7L, 19L)
            val product = Math.multiplyExact(factorA, factorB)
            GeneratedCandidate(
                expression = "($dividend ÷ $divisor) + ($factorA × $factorB)",
                expectedAnswer = Math.addExact(quotient, product),
                operation = OP_MULTI_DIV_ADD_MUL,
                fingerprint = QuestionFingerprint.multiStepDivAddMul(dividend, divisor, factorA, factorB)
            )
        }
    }

    private fun generateLevel6(): GeneratedCandidate {
        return when (random.nextInt(3)) {
            0 -> generatePercentage()
            1 -> generateFraction()
            else -> generatePower()
        }
    }

    private fun generatePercentage(): GeneratedCandidate {
        val percent = PERCENT_CHOICES[random.nextInt(PERCENT_CHOICES.size)]
        val unitBase = 100L / gcd(percent, 100L)
        val minStep = (100L + unitBase - 1L) / unitBase
        val maxStep = maxOf(minStep + 1L, 1000L / unitBase)
        val step = random.nextLong(minStep, maxStep + 1L)
        val base = Math.multiplyExact(unitBase, step)
        val answer = Math.multiplyExact(percent, base) / 100L
        return GeneratedCandidate(
            expression = "$percent% of $base",
            expectedAnswer = answer,
            operation = OP_PERCENTAGE,
            fingerprint = QuestionFingerprint.percentage(percent, base)
        )
    }

    private fun generateFraction(): GeneratedCandidate {
        val denominator = DENOMINATOR_CHOICES[random.nextInt(DENOMINATOR_CHOICES.size)]
        val validNumerators = (1L until denominator).filter { gcd(it, denominator) == 1L }
        val numerator = validNumerators[random.nextInt(validNumerators.size)]
        val multiplier = random.nextLong(12L, 46L)
        val base = Math.multiplyExact(denominator, multiplier)
        val answer = Math.multiplyExact(numerator, multiplier)
        return GeneratedCandidate(
            expression = "$numerator/$denominator of $base",
            expectedAnswer = answer,
            operation = OP_FRACTION,
            fingerprint = QuestionFingerprint.fraction(numerator, denominator, base)
        )
    }

    private fun generatePower(): GeneratedCandidate {
        return if (random.nextBoolean()) {
            val base = random.nextLong(3L, 26L)
            GeneratedCandidate(
                expression = "$base²",
                expectedAnswer = Math.multiplyExact(base, base),
                operation = OP_POWER,
                fingerprint = QuestionFingerprint.power(base, 2)
            )
        } else {
            val base = random.nextLong(2L, 11L)
            val squared = Math.multiplyExact(base, base)
            GeneratedCandidate(
                expression = "$base³",
                expectedAnswer = Math.multiplyExact(squared, base),
                operation = OP_POWER,
                fingerprint = QuestionFingerprint.power(base, 3)
            )
        }
    }

    private fun gcd(a: Long, b: Long): Long {
        var x = kotlin.math.abs(a)
        var y = kotlin.math.abs(b)
        while (y != 0L) {
            val temp = x % y
            x = y
            y = temp
        }
        return x
    }

    private data class GeneratedCandidate(
        val expression: String,
        val expectedAnswer: Long,
        val operation: String,
        val fingerprint: String
    )

    companion object {
        const val RECENT_FINGERPRINT_WINDOW = 10
        const val MAX_DUPLICATE_RETRIES = 32

        const val OP_ADD = "ADD"
        const val OP_SUB = "SUB"
        const val OP_MUL = "MUL"
        const val OP_DIV = "DIV"
        const val OP_MIXED_MUL_ADD = "MIXED_MUL_ADD"
        const val OP_MIXED_MUL_SUB = "MIXED_MUL_SUB"
        const val OP_MIXED_DIV_MUL = "MIXED_DIV_MUL"
        const val OP_MIXED_DIV_ADD = "MIXED_DIV_ADD"
        const val OP_MULTI_MUL_SUB = "MULTI_MUL_SUB"
        const val OP_MULTI_DIV_ADD_MUL = "MULTI_DIV_ADD_MUL"
        const val OP_PERCENTAGE = "PERCENTAGE"
        const val OP_FRACTION = "FRACTION"
        const val OP_POWER = "POWER"

        private val PERCENT_CHOICES = longArrayOf(5, 10, 12, 15, 18, 20, 25, 30, 35, 40, 45, 60, 75)
        private val DENOMINATOR_CHOICES = longArrayOf(2, 3, 4, 5, 6, 8, 10, 12)
    }
}
