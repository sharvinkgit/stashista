package com.stashista.core.model

import java.math.BigDecimal
import java.util.Locale
import kotlin.math.floor

/** One formatter for short numbers, slider labels and the price shown on a product (PLAN section 6). */
object PriceDisplay {

    /** Sale price, the struck-through original price and the discount (PARITY G10). */
    data class Shown(val sale: String, val original: String?, val percentOff: Int?)

    /**
     * 950 → "950", 1,250 → "1.2K", 48,999 → "48K", 1,299,999 → "1.2M", 3,000,000,000 → "3B".
     * Thousands and up are cut, never rounded up; below 1,000 whole units are rounded (v1.2 `StepScale.compact`).
     */
    fun short(value: Double): String {
        val v = if (value.isNaN() || value.isInfinite() || value < 0.0) 0.0 else value
        fun scaled(divisor: Double, suffix: String): String {
            val n = v / divisor
            val text = if (n >= 100 || n == floor(n)) {
                String.format(Locale.US, "%.0f", floor(n))
            } else {
                String.format(Locale.US, "%.1f", floor(n * 10) / 10).removeSuffix(".0")
            }
            return text + suffix
        }
        return when {
            v >= 1_000_000_000.0 -> scaled(1_000_000_000.0, "B")
            v >= 1_000_000.0 -> scaled(1_000_000.0, "M")
            v >= 1_000.0 -> scaled(1_000.0, "K")
            else -> Math.round(v).let { if (it >= 1_000L) "1K" else it.toString() }
        }
    }

    /** "₹64,990", "$2,000", "₹0". [currency] is a symbol or code as stored with the price. */
    fun price(amount: Double, currency: String?): String {
        if (amount.isNaN() || amount <= 0.0) {
            // PriceText.format refuses zero; format 1 and swap the digit, so "AED 0" keeps the same spacing.
            return (PriceText.format(BigDecimal.ONE, currency) ?: "1").dropLast(1) + "0"
        }
        return PriceText.format(BigDecimal.valueOf(amount), currency) ?: short(amount)
    }

    /** "All, ₹0 – ₹64,990" at full range, otherwise "₹500 – ₹2,000". */
    fun priceLabel(range: StepRange, currency: String?): String {
        val text = price(range.stops[range.low], currency) + " – " + price(range.stops[range.high], currency)
        return if (range.isFull) "All, $text" else text
    }

    /** "Any number of followers" at full range, otherwise "10K – 1M followers". */
    fun followerLabel(range: StepRange): String =
        if (range.isFull) "Any number of followers" else "${short(range.stops[range.low])} – ${short(range.stops[range.high])} followers"

    /**
     * Price to show. When both prices are readable and differ, the lower one is the sale price and the higher one is
     * struck through: some pages swap the two. Null when there is no price at all (v1.2 `PriceInfo.displayOf`).
     */
    fun shown(price: String?, originalPrice: String?): Shown? {
        val sale = price?.trim()?.takeIf { it.isNotEmpty() }
        val original = originalPrice?.trim()?.takeIf { it.isNotEmpty() }
        if (sale == null) return original?.let { Shown(it, null, null) }
        if (original == null || original == sale) return Shown(sale, null, null)
        val a = PriceText.amountOf(sale)
        val b = PriceText.amountOf(original)
        if (a == null || b == null || a == b || a <= 0.0 && b <= 0.0) return Shown(sale, null, null)
        val (saleText, originalText) = if (a < b) sale to original else original to sale
        val high = maxOf(a, b)
        val percent = (((high - minOf(a, b)) / high) * 100).toInt().takeIf { it in 1..99 }
        return Shown(saleText, originalText, percent)
    }
}
