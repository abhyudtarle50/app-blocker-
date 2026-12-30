package com.mathlock.app.domain.math

/**
 * Produces normalized fingerprints for duplicate avoidance.
 *
 * Commutative operand pairs are sorted so e.g. `18 × 14` and `14 × 18`
 * share the same fingerprint.
 */
object QuestionFingerprint {

    fun commutativeBinary(operation: String, a: Long, b: Long): String {
        val first = minOf(a, b)
        val second = maxOf(a, b)
        return "$operation:$first:$second"
    }

    fun orderedBinary(operation: String, a: Long, b: Long): String {
        return "$operation:$a:$b"
    }

    fun mixedMulAndTerm(operation: String, factorA: Long, factorB: Long, term: Long): String {
        val low = minOf(factorA, factorB)
        val high = maxOf(factorA, factorB)
        return "$operation:$low:$high:$term"
    }

    fun mixedDivAndTerm(operation: String, dividend: Long, divisor: Long, term: Long): String {
        return "$operation:$dividend:$divisor:$term"
    }

    fun multiStepDivAddMul(
        dividend: Long,
        divisor: Long,
        factorA: Long,
        factorB: Long
    ): String {
        val low = minOf(factorA, factorB)
        val high = maxOf(factorA, factorB)
        return "MULTI_DIV_ADD_MUL:$dividend:$divisor:$low:$high"
    }

    fun percentage(percent: Long, base: Long): String = "PERCENTAGE:$percent:$base"

    fun fraction(numerator: Long, denominator: Long, base: Long): String =
        "FRACTION:$numerator:$denominator:$base"

    fun power(base: Long, exponent: Int): String = "POWER:$base:$exponent"
}
