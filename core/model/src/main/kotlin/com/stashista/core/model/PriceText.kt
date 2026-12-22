package com.stashista.core.model

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/**
 * Price parsing and display formatting shared by the page reader, the AI client, the price
 * refresher and the screens: "Rs. 1299" → "₹1,299", "19,99 €" → "€19.99", (1299, "INR") → "₹1,299".
 *
 * change: FIX-15. v1.2 had a second parser for the screens (`PriceParser`) that read "1.299" as 1.299 and Canadian
 * dollars differently. Screens now use [amountOf] and [currencyOf] of this parser.
 */
object PriceText {

    private val PRICE_SYMBOL_REGEX = Regex(
        """(₹|US\$|CA\$|AU\$|A\$|C\$|S\$|\$|€|£|¥|\bRs\.?|\b(?:INR|USD|EUR|GBP|JPY|AUD|CAD)\b)\s*([0-9][0-9.,]{0,15}[0-9]|[0-9])""",
        RegexOption.IGNORE_CASE,
    )
    private val PRICE_SUFFIX_REGEX = Regex(
        """([0-9][0-9.,]{0,15}[0-9]|[0-9])\s*(€|£|₹|\b(?:EUR|GBP|INR|USD)\b)""",
        RegexOption.IGNORE_CASE,
    )
    private val BARE_NUMBER_REGEX = Regex("""^\s*([0-9][0-9.,]{0,15})\s*(?:/-)?\s*$""")
    private val NUMBER_REGEX = Regex("""[0-9][0-9.,]*""")
    private val CURRENCY_PREFIX_REGEX = Regex("""^[^\d\s]{1,4}""")
    /** Digit group marks other than "," and ".": "1'299", "1 299" with a no-break or thin space. */
    private val GROUP_MARK_REGEX = Regex("""(?<=\d)['\u00A0\u202F\u2009](?=\d{3}(?!\d))""")
    private val CODE_SUFFIX_REGEX = Regex("""\d\s*([A-Za-z]{3})\s*$""")
    private val ISO_CODE = Regex("[A-Z]{3}")
    private val ZERO_DECIMAL_CURRENCIES = setOf("JPY", "KRW", "VND", "IDR", "¥", "₩", "₫")
    private val MAX_AMOUNT = BigDecimal("1000000000")

    private val CURRENCY_SYMBOLS = mapOf(
        "INR" to "₹", "RS" to "₹", "RS." to "₹", "₹" to "₹",
        "USD" to "$", "US$" to "$", "$" to "$",
        "EUR" to "€", "€" to "€",
        "GBP" to "£", "£" to "£",
        "JPY" to "¥", "CNY" to "¥", "RMB" to "¥", "¥" to "¥",
        "AUD" to "A$", "A$" to "A$", "AU$" to "A$", "CAD" to "C$", "C$" to "C$", "CA$" to "C$", "SGD" to "S$", "S$" to "S$",
        "NZD" to "NZ$", "HKD" to "HK$", "MXN" to "MX$", "BRL" to "R$",
        "KRW" to "₩", "RUB" to "₽", "TRY" to "₺", "PHP" to "₱", "THB" to "฿", "VND" to "₫",
        "NGN" to "₦", "BDT" to "৳", "IDR" to "Rp", "ZAR" to "R", "ILS" to "₪", "PLN" to "zł",
    )

    /**
     * Formatted price found in [text] ("₹1,299", "Rs. 499", "$19.99", "19,99 €" …). A bare
     * number ("1299", "1,299/-") is accepted only when [currencyHint] (ISO code or symbol) is
     * given. Null when nothing usable is found or the amount is zero / absurd.
     */
    fun parse(rawText: String?, currencyHint: String? = null): String? {
        if (rawText.isNullOrBlank()) return null
        val text = rawText.replace(GROUP_MARK_REGEX, "")
        PRICE_SYMBOL_REGEX.find(text)?.let { m ->
            val amount = parseAmount(m.groupValues[2])
            if (amount != null) format(amount, m.groupValues[1])?.let { return it }
        }
        PRICE_SUFFIX_REGEX.find(text)?.let { m ->
            val amount = parseAmount(m.groupValues[1])
            if (amount != null) format(amount, m.groupValues[2])?.let { return it }
        }
        if (currencyHint.isNullOrBlank()) return null
        val bare = BARE_NUMBER_REGEX.find(text) ?: return null
        val amount = parseAmount(bare.groupValues[1]) ?: return null
        return format(amount, currencyHint)
    }

    /**
     * True when the formatted price [a] is higher than [b] × [factor] and both use the same
     * currency symbol (or [b] has none). Used to validate original (MRP) prices.
     */
    fun isHigher(a: String, b: String, factor: Double = 1.0): Boolean {
        val amountA = parseAmount(a) ?: return false
        val amountB = parseAmount(b) ?: return false
        val symA = symbolIn(a)?.let { symbolFor(it) ?: it }
        val symB = symbolIn(b)?.let { symbolFor(it) ?: it }
        if (symA != null && symB != null && symA != symB) return false
        return amountA.toDouble() > amountB.toDouble() * factor
    }

    /**
     * Display symbol for an ISO code or symbol ("INR" → "₹", "usd" → "$", "₹" → "₹"); unknown
     * 3-letter codes are returned upper-cased, null / blank → null.
     */
    fun displaySymbol(currency: String?): String? {
        val code = currency?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return CURRENCY_SYMBOLS[code.uppercase(Locale.ROOT)] ?: code.uppercase(Locale.ROOT).takeIf { it.length <= 4 }
    }

    /** ISO code for a code or display symbol ("₹" → "INR", "usd" → "USD"), or null. "¥" gives JPY: it is shown the same. */
    fun codeOf(currency: String?): String? {
        val text = currency?.trim()?.uppercase(Locale.ROOT) ?: return null
        return text.takeIf(ISO_CODE::matches)
            ?: CURRENCY_SYMBOLS.entries.firstOrNull { ISO_CODE.matches(it.key) && it.value.equals(text, ignoreCase = true) }?.key
    }

    /** Amount of a formatted price as a double ("₹1,299" → 1299.0), or null. */
    fun amountOf(text: String?): Double? = text?.let { parseAmount(it)?.toDouble() }

    /** Display symbol of a formatted price ("₹1,299" → "₹"), or null. */
    fun currencyOf(text: String?): String? = text?.let { t ->
        symbolIn(t)?.let { symbolFor(it) ?: it }
            ?: CURRENCY_PREFIX_REGEX.find(t)?.value?.trim()
            // change: FIX-15 ("5 AED": the v1.2 screen parser read this, the scraper's did not)
            ?: CODE_SUFFIX_REGEX.find(t)?.groupValues?.get(1)?.uppercase(Locale.ROOT)?.let { symbolFor(it) ?: it }
    }

    /** First currency symbol / code that is attached to a number in [text]. */
    fun symbolIn(text: String): String? =
        PRICE_SYMBOL_REGEX.find(text)?.groupValues?.get(1) ?: PRICE_SUFFIX_REGEX.find(text)?.groupValues?.get(2)

    /** The display symbol used most often next to numbers in [text] ("₹", "$", …), or null. */
    fun dominantCurrency(text: String): String? {
        val counts = HashMap<String, Int>()
        PRICE_SYMBOL_REGEX.findAll(text).take(200).forEach { m ->
            val symbol = symbolFor(m.groupValues[1]) ?: return@forEach
            counts[symbol] = (counts[symbol] ?: 0) + 1
        }
        PRICE_SUFFIX_REGEX.findAll(text).take(200).forEach { m ->
            val symbol = symbolFor(m.groupValues[2]) ?: return@forEach
            counts[symbol] = (counts[symbol] ?: 0) + 1
        }
        return counts.maxByOrNull { it.value }?.key
    }

    private fun symbolFor(raw: String): String? = CURRENCY_SYMBOLS[raw.trim().uppercase(Locale.ROOT)]

    fun parseAmount(value: Any?): BigDecimal? = when (value) {
        null -> null
        is Number -> try {
            BigDecimal(value.toString())
        } catch (e: NumberFormatException) {
            null
        }
        is String -> parseAmountString(value)
        else -> null
    }

    private fun parseAmountString(raw: String): BigDecimal? {
        // Keep only the first number in the string ("1,299 - 1,499" → "1,299").
        val match = NUMBER_REGEX.find(raw.replace(GROUP_MARK_REGEX, "")) ?: return null
        var t = match.value.trimEnd('.', ',')
        if (t.isEmpty()) return null
        val lastDot = t.lastIndexOf('.')
        val lastComma = t.lastIndexOf(',')
        t = when {
            lastDot >= 0 && lastComma >= 0 ->
                if (lastComma > lastDot) t.replace(".", "").replace(',', '.') else t.replace(",", "")
            lastComma >= 0 -> {
                val decimals = t.length - lastComma - 1
                if (decimals in 1..2 && t.count { it == ',' } == 1) t.replace(',', '.') else t.replace(",", "")
            }
            lastDot >= 0 -> {
                val decimals = t.length - lastDot - 1
                when {
                    t.count { it == '.' } > 1 ->
                        if (decimals == 3) t.replace(".", "") else t.substring(0, lastDot).replace(".", "") + t.substring(lastDot)
                    decimals == 3 -> t.replace(".", "") // "1.299" → thousands separator
                    else -> t
                }
            }
            else -> t
        }
        return try {
            BigDecimal(t)
        } catch (e: NumberFormatException) {
            null
        }
    }

    /** "₹1,299", "$19.99", "€5" … ; null for zero / absurd amounts. */
    fun format(amount: BigDecimal, currency: String?): String? {
        if (amount.signum() <= 0 || amount > MAX_AMOUNT) return null
        val code = currency?.trim()?.uppercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }
        val symbol = when {
            code == null -> ""
            CURRENCY_SYMBOLS.containsKey(code) -> CURRENCY_SYMBOLS.getValue(code)
            code.length == 3 && code.all { it.isLetter() } -> "$code "
            else -> code
        }
        val zeroDecimals = code != null && code in ZERO_DECIMAL_CURRENCIES
        val scaled = if (zeroDecimals) amount.setScale(0, RoundingMode.HALF_UP) else amount.setScale(2, RoundingMode.HALF_UP)
        val hasFraction = scaled.stripTrailingZeros().scale() > 0
        val number = if (symbol == "₹") {
            indianFormat(scaled, hasFraction)
        } else {
            val pattern = if (hasFraction) "#,##0.00" else "#,##0"
            DecimalFormat(pattern, DecimalFormatSymbols(Locale.US)).format(scaled)
        }
        return symbol + number
    }

    /** Indian digit grouping: 129999 → "1,29,999". */
    private fun indianFormat(amount: BigDecimal, withFraction: Boolean): String {
        val integer = amount.setScale(0, RoundingMode.DOWN).toPlainString()
        val fraction = if (withFraction) {
            "." + amount.setScale(2, RoundingMode.HALF_UP).toPlainString().substringAfter('.', "00").padEnd(2, '0').take(2)
        } else {
            ""
        }
        if (integer.length <= 3) return integer + fraction
        val last3 = integer.takeLast(3)
        var rest = integer.dropLast(3)
        val groups = ArrayList<String>()
        while (rest.length > 2) {
            groups.add(0, rest.takeLast(2))
            rest = rest.dropLast(2)
        }
        if (rest.isNotEmpty()) groups.add(0, rest)
        return groups.joinToString(",") + "," + last3 + fraction
    }

    // Stock labels. The page reader in `:core:domain` finds the elements; these two rules decide on their text (v1.2 Scraper.kt:203-209, 1226-1253).

    val SOLD_OUT_PHRASES = listOf(
        "sold out", "out of stock", "currently unavailable", "temporarily unavailable",
        "no longer available", "out-of-stock", "soldout", "not available for purchase",
    )
    val IN_STOCK_BUTTON_PHRASES = listOf("add to cart", "add to bag", "add to basket", "buy now", "add to trolley")

    /** A short label (80 characters at most) that says the item cannot be bought. */
    fun looksSoldOut(label: String?): Boolean {
        val text = label?.trim().orEmpty()
        if (text.isEmpty() || text.length > 80) return false
        val lower = text.lowercase(Locale.ROOT)
        return SOLD_OUT_PHRASES.any { lower.contains(it) }
    }

    /** A short button text (40 characters at most) such as "Add to cart". */
    fun looksLikeBuyButton(label: String?): Boolean {
        val text = label?.trim().orEmpty()
        if (text.isEmpty() || text.length > 40) return false
        val lower = text.lowercase(Locale.ROOT)
        return IN_STOCK_BUTTON_PHRASES.any { lower.contains(it) }
    }
}
