package com.stashista.core.model

import java.math.BigDecimal
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Pins v1.2 `PriceText` (reference domain/Scraper.kt:1260-1441). The v1.2 UI parser `PriceParser` (LinkComponents.kt:1134-1204) is gone:
 * its callers use [PriceText.amountOf] and [PriceText.currencyOf] (FIX-15).
 */
class PriceTextTest {

    private fun parse(expected: String?, text: String?, hint: String? = null) =
        assertEquals(expected, PriceText.parse(text, hint), "parse($text, $hint)")

    @Test
    fun symbolBeforeNumber() {
        parse("₹1,299", "₹1,299")
        parse("₹1,29,999", "₹1,29,999")
        parse("₹1,299", "Price: ₹ 1,299.00")
        parse("₹1,299.50", "₹1,299.50")
        parse("₹499", "Rs. 499")
        parse("₹1,299", "Rs 1299")
        parse("₹1,299", "Rs.1299")
        parse("₹50", "rs 50")
        parse("₹2,500", "INR 2500")
        parse("$19.99", "$19.99")
        parse("$1,299", "$1,299.00")
        parse("$5", "$5")
        parse("$20", "US$20")
        parse("$20", "US$ 20")
        parse("$20", "USD 20")
        parse("A$30", "A$30")
        parse("C$12", "C$12")
        parse("S$9.50", "S$9.5")
        parse("€19.99", "€19,99")
        parse("€1,299", "€ 1.299,00")
        parse("£49.99", "£49.99")
        parse("¥1,500", "¥1500")
        parse("¥1,500", "JPY 1500")
        parse("¥1,501", "¥1500.7") // no decimals for yen, half up
    }

    @Test
    fun canadianDollarsAreNotAustralian_fix15() {
        // v1.2 read "CA$12" as "A$12" (the "A$" inside it matched first).
        // change: FIX-15
        parse("C$12", "CA$12")
        parse("C$12", "CAD 12")
        parse("A$12", "AU$12")
        parse("A$12", "AUD 12")
        assertEquals("CA$", PriceText.symbolIn("CA$12"))
        assertEquals("C$", PriceText.currencyOf("CA$12"))
    }

    @Test
    fun symbolAfterNumber() {
        parse("€19.99", "19,99 €")
        parse("€1,299", "1.299,00 €")
        parse("₹1,299", "1299 INR")
        parse("$1,299", "1299 usd")
        parse("£49", "49 GBP")
    }

    @Test
    fun bareNumberNeedsCurrencyHint() {
        parse(null, "1299")
        parse("₹1,299", "1299", "₹")
        parse("₹1,299", "1299", "INR")
        parse("$1,299", "1299", "$")
        parse("$1,299", "1299", "USD")
        parse("₹1,299", "1,299/-", "₹")
        parse("CHF 1,299", "1299", "CHF")
        parse(null, "1299", "")
        parse(null, "1299", "  ")
        parse(null, "abc", "₹")
        parse(null, "12 apples", "₹")
        parse(null, "1,299 - 1,499", "₹")
    }

    @Test
    fun rangesTakeTheFirstPrice() {
        parse("₹1,299", "₹1,299 - ₹1,499")
        parse("$10", "$10-$20")
        parse("$10", "From $10 to $20")
        parse("₹499", "₹ 499 – 999")
        parse("$29.99", "Now only $29.99 (was $59.99)")
        parse("₹1,999", "MRP ₹1,999 Inclusive of all taxes")
    }

    @Test
    fun nothingUsable() {
        parse(null, null)
        parse(null, "")
        parse(null, "   ")
        parse(null, "Free")
        parse(null, "₹0")
        parse(null, "$0.00")
        parse(null, "₹2,000,000,000") // above 1,000,000,000
        parse(null, "Cars 50") // "Rs" must start a word
        parse("₹1,00,00,00,000", "₹1,000,000,000") // the limit itself is allowed
    }

    @Test
    fun thousandsAndDecimalSeparators() {
        // "1.299" is a thousands separator, as in v1.2 PriceText; v1.2 PriceParser read 1.299. change: FIX-15
        parse("$1,299", "$1.299")
        parse("€1,299,000", "€1.299.000")
        parse("€1,299.50", "€1.299.50")
        parse("€12.50", "€12,50")
        parse("€1.50", "€1,5")
        parse("€1,234,567", "€1,234,567")
        parse("$20", "$20.")
        parse("₹1,299", "₹1.299", null)
        parse("₹1,299", "1.299", "₹")
        // change: FIX-15 (PriceParser handled these group separators; PriceText did not)
        parse("CHF 1,299", "1'299", "CHF")
        parse("€1,299", "€1 299")
    }

    @Test
    fun parseAmount() {
        fun amount(expected: String?, v: Any?) {
            val got = PriceText.parseAmount(v)
            if (expected == null) assertNull(got, "parseAmount($v)") else assertEquals(0, BigDecimal(expected).compareTo(got), "parseAmount($v) = $got")
        }
        amount("1299", "1,299")
        amount("1299", "1.299,00")
        amount("12.5", "12,50")
        amount("12.5", 12.5)
        amount("5", 5)
        amount("1299", "1,299 - 1,499")
        amount("129999.5", "₹1,29,999.50")
        amount("12", "12.")
        amount("0", "0")
        amount(null, null)
        amount(null, emptyList<String>())
        amount(null, "abc")
        amount(null, Double.NaN)
        amount(null, Double.POSITIVE_INFINITY)
    }

    @Test
    fun format() {
        fun f(expected: String?, amount: String, currency: String?) = assertEquals(expected, PriceText.format(BigDecimal(amount), currency), "format($amount, $currency)")
        f("₹1,299", "1299", "INR")
        f("₹1,29,999.50", "129999.5", "INR")
        f("₹99", "99", "INR")
        f("₹1,000", "1000", "INR")
        f("₹1,00,000", "100000", "INR")
        f("₹1,23,45,678", "12345678", "INR")
        f("$1,234.50", "1234.5", "USD")
        f("$1,234.57", "1234.567", "USD")
        f("$0.50", "0.5", "USD")
        f("$1,234,567", "1234567", "USD") // only rupees use Indian grouping
        f("€1,234", "1234", "EUR")
        f("¥1,500", "1500", "JPY")
        f("₩1,501", "1500.5", "KRW")
        f("CHF 10", "10", "CHF")
        f("XYZ 10", "10", "xyz")
        f("10", "10", null)
        f("10", "10", "  ")
        f("₹1,299", "1299", " inr ")
        f("C$5", "5", "CAD")
        f("A$5", "5", "AUD")
        f(null, "0", "INR")
        f(null, "-5", "INR")
        f(null, "1000000001", "INR")
    }

    @Test
    fun formatThenParseRoundTrips() {
        listOf("INR" to "129999.5", "USD" to "19.99", "EUR" to "1299", "JPY" to "1500", "GBP" to "0.99", "CAD" to "12", "INR" to "1000000000").forEach { (cur, amt) ->
            val text = PriceText.format(BigDecimal(amt), cur)!!
            assertEquals(BigDecimal(amt).toDouble(), PriceText.amountOf(text), text)
            assertEquals(text, PriceText.parse(text), text)
        }
    }

    @Test
    fun isHigher() {
        assertTrue(PriceText.isHigher("₹2,000", "₹1,000"))
        assertFalse(PriceText.isHigher("₹1,000", "₹2,000"))
        assertFalse(PriceText.isHigher("₹1,000", "₹1,000"))
        assertFalse(PriceText.isHigher("₹2,000", "$1,000")) // other currency
        assertTrue(PriceText.isHigher("2,000", "₹1,000")) // no symbol on one side
        assertFalse(PriceText.isHigher("₹2,000", "₹1,000", factor = 2.0))
        assertTrue(PriceText.isHigher("₹2,000", "₹1,000", factor = 1.9))
        assertFalse(PriceText.isHigher("abc", "₹1,000"))
        assertFalse(PriceText.isHigher("₹1,000", "abc"))
    }

    @Test
    fun symbolsAndAmountsOfStoredText() {
        assertEquals("₹", PriceText.symbolIn("₹1,299"))
        assertEquals("€", PriceText.symbolIn("19,99 €"))
        assertEquals("Rs.", PriceText.symbolIn("Rs. 499"))
        assertEquals("US$", PriceText.symbolIn("US$20"))
        assertNull(PriceText.symbolIn("1299"))

        assertEquals("₹", PriceText.currencyOf("₹1,299"))
        assertEquals("$", PriceText.currencyOf("$19.99"))
        assertEquals("€", PriceText.currencyOf("19,99 €"))
        assertEquals("₹", PriceText.currencyOf("Rs. 499"))
        assertEquals("$", PriceText.currencyOf("US$20"))
        assertEquals("C$", PriceText.currencyOf("C$12"))
        assertEquals("A$", PriceText.currencyOf("A$12"))
        assertEquals("CHF", PriceText.currencyOf("CHF 20"))
        assertNull(PriceText.currencyOf("1299"))
        assertNull(PriceText.currencyOf(null))
        assertEquals("AED", PriceText.currencyOf("5 AED")) // change: FIX-15 (PriceParser read this)

        assertEquals(1299.0, PriceText.amountOf("₹1,299"))
        assertEquals(1299.0, PriceText.amountOf("1.299,00 €"))
        assertEquals(19.99, PriceText.amountOf("$19.99"))
        assertEquals(129999.0, PriceText.amountOf("₹1,29,999"))
        assertEquals(1299.0, PriceText.amountOf("₹1.299")) // change: FIX-15 (PriceParser said 1.299)
        assertNull(PriceText.amountOf(null))
        assertNull(PriceText.amountOf("abc"))
    }

    @Test
    fun dominantCurrency() {
        assertEquals("₹", PriceText.dominantCurrency("₹100 ₹200 $5"))
        assertEquals("€", PriceText.dominantCurrency("€5 and 10 EUR"))
        assertEquals("$", PriceText.dominantCurrency("$5 $6 US$7 €1"))
        assertNull(PriceText.dominantCurrency("nothing here 123"))
    }

    @Test
    fun displaySymbol() {
        assertEquals("₹", PriceText.displaySymbol("INR"))
        assertEquals("$", PriceText.displaySymbol("usd"))
        assertEquals("₹", PriceText.displaySymbol("₹"))
        assertEquals("₹", PriceText.displaySymbol("Rs"))
        assertEquals("€", PriceText.displaySymbol(" eur "))
        assertEquals("C$", PriceText.displaySymbol("CAD"))
        assertEquals("XYZ", PriceText.displaySymbol("xyz"))
        assertNull(PriceText.displaySymbol("ABCDE"))
        assertNull(PriceText.displaySymbol(null))
        assertNull(PriceText.displaySymbol("  "))
    }

    @Test
    fun soldOutAndBuyButtonText() {
        listOf("Sold Out", "SOLD OUT", "Currently unavailable", "Out of stock", "Temporarily Unavailable", "No longer available", "out-of-stock",
            "SoldOut", "Not available for purchase", "This item is sold out.").forEach { assertTrue(PriceText.looksSoldOut(it), it) }
        listOf("Add to cart", "In stock", "Unavailable", "", "   ", "Buy now").forEach { assertFalse(PriceText.looksSoldOut(it), it) }
        assertTrue(PriceText.looksSoldOut("  Sold out  "))
        assertTrue(PriceText.looksSoldOut("x".repeat(72) + "sold out")) // 80 characters
        assertFalse(PriceText.looksSoldOut("x".repeat(73) + "sold out")) // 81: long page text is not a label
        listOf("Add to cart", "Add to Bag", "ADD TO BASKET", "Buy now", "Add to trolley").forEach { assertTrue(PriceText.looksLikeBuyButton(it), it) }
        listOf("Notify me", "Sold out", "", "Add to wishlist").forEach { assertFalse(PriceText.looksLikeBuyButton(it), it) }
        assertFalse(PriceText.looksLikeBuyButton("buy now " + "x".repeat(40))) // longer than 40
    }
}
