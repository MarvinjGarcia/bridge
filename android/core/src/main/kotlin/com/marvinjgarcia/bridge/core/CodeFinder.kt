package com.marvinjgarcia.bridge.core

import kotlin.math.max

/** Finds the one-time code in a message, in Spanish and English. In doubt it finds nothing. */
object CodeFinder {
    /** A message that has a code says so with one of these words. */
    private val word = Regex(
        """(?<![\p{L}\d])(c[oó]digos?|codes?|otp|pin|clave|contraseñas?|password|passcode|token|""" +
            """verificaci[oó]n|verificar|verification|verify|autenticaci[oó]n|authentication)(?![\p{L}\d])""",
        RegexOption.IGNORE_CASE,
    )

    /** Codes that are not for proving who someone is. */
    private val otherCodes = Regex(
        """c[oó]digo\s+(postal|promocional|qr|de\s+(descuento|promoci[oó]n|rastreo|seguimiento|[aá]rea|reserva|pedido|barras))""" +
            """|(zip|postal|promo|discount|coupon|area|tracking|booking|error|qr|bar)\s?code|cup[oó]n""",
        RegexOption.IGNORE_CASE,
    )

    /** Digits, perhaps in two groups of three, or capital letters mixed with digits. */
    private val candidate = Regex(
        """(?<![\p{L}\d*$€£])(?<!\d[.,:/ -])(?<!\+)(?:G-)?""" +
            """(\d{3}[ -]\d{3}|\d{4,8}|(?=[A-Z]*\d)(?=\d*[A-Z])[A-Z\d]{5,8})""" +
            """(?![\p{L}\d*%])(?![.,:/ -]\d)""",
    )

    private val money = """us\$|usd|gtq|eur|mxn|cop|hnl|crc|q|us"""
    private val moneyBefore = Regex("""([$€£]|(?<![\p{L}\d])($money))\s?$""", RegexOption.IGNORE_CASE)
    private val moneyInside = Regex("""^($money)\d+$""", RegexOption.IGNORE_CASE)
    private val moneyAfter = Regex("""^\s?($money|quetzales|pesos|d[oó]lares|euros|dollars)(?![\p{L}\d])""", RegexOption.IGNORE_CASE)
    private val lastDigitsBefore =
        Regex("""(termina(da|do|ci[oó]n)?|finaliza(da|do)?|end(ing|s)?)\s+(en|in|with|con)\s*$""", RegexOption.IGNORE_CASE)
    private val introduced = Regex("""(\bes|\bis|:|=)\s*$""", RegexOption.IGNORE_CASE)
    private val year = Regex("""(19|20)\d\d""")

    /** How far from the word it can be. */
    private const val REACH = 80

    fun find(text: String): String? {
        if (otherCodes.containsMatchIn(text)) return null
        val words = word.findAll(text).map { it.range }.toList()
        if (words.isEmpty()) return null
        return candidate.findAll(text).mapNotNull { match ->
            val before = text.substring(0, match.range.first)
            val after = text.substring(match.range.last + 1)
            val code = match.groupValues[1].filter(Char::isLetterOrDigit)
            if (moneyBefore.containsMatchIn(before) || moneyAfter.containsMatchIn(after)) return@mapNotNull null
            if (moneyInside.matches(code) || lastDigitsBefore.containsMatchIn(before)) return@mapNotNull null
            val distance = words.minOf { max(it.first - match.range.last, match.range.first - it.last) }
            if (distance > REACH) return@mapNotNull null
            val isIntroduced = introduced.containsMatchIn(before)
            if (year.matches(code) && !isIntroduced) return@mapNotNull null
            code to distance - (if (isIntroduced) REACH else 0) - (if (code.length == 6) 10 else 0)
        }.minByOrNull { it.second }?.first
    }
}
