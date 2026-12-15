package com.stashista.core.domain.net

import java.net.InetAddress

/**
 * Which addresses and names GuardedHttp may reach (SECURITY_PLAN 9.1). Pure byte checks: nothing here asks a DNS server.
 *
 * IPv4: everything except loopback, private, link-local, `0.0.0.0/8`, shared `100.64.0.0/10`, benchmark
 * `198.18.0.0/15`, documentation and protocol ranges, multicast and `240.0.0.0/4`.
 * IPv6: only global unicast `2000::/3`, minus documentation, Teredo and ORCHID; 6to4 (`2002::/16`) is judged by its
 * IPv4 part. IPv4 written inside IPv6 (`::ffff:a.b.c.d`) and NAT64 (`64:ff9b::/96`) are judged by the IPv4 address
 * inside, so phones on NAT64-only mobile networks can still reach normal sites.
 *
 * Limit: a public address can still forward to a private one (a proxy on the site's side). That is outside this phone.
 */
object AddressPolicy {

    private val LOCAL_SUFFIXES = listOf(".localhost", ".local", ".internal", ".arpa", ".lan", ".localdomain", ".home")
    private val DECIMAL = Regex("[0-9]+")
    private val HEX_NUMBER = Regex("0[xX][0-9a-fA-F]*")

    fun isPublic(address: InetAddress): Boolean {
        val b = address.address
        return when (b.size) {
            4 -> isPublicV4(b, 0)
            16 -> isPublicV6(b)
            else -> false
        }
    }

    /** [host] in lower case without a final dot. Names that only make sense inside this phone or a home network. */
    fun isLocalName(host: String): Boolean = host == "localhost" || LOCAL_SUFFIXES.any { host.endsWith(it) }

    /** The result of reading a host as an address literal. */
    internal sealed interface Literal {
        data object NotLiteral : Literal
        data object Invalid : Literal
        data class Address(val address: InetAddress) : Literal
    }

    /**
     * Reads [host] (lower case, no final dot, no brackets) as an address the way browsers and `inet_aton` do, so
     * `2130706433`, `0x7f.1` and `0177.0.0.1` are all 127.0.0.1. A host whose last part is a number must be an IPv4
     * address (as in the WHATWG URL rules), otherwise it is invalid.
     */
    internal fun literal(host: String): Literal {
        if (':' in host) return parseIpv6(host)?.let { Literal.Address(InetAddress.getByAddress(it)) } ?: Literal.Invalid
        val last = host.substringAfterLast('.')
        if (!DECIMAL.matches(last) && !HEX_NUMBER.matches(last)) return Literal.NotLiteral
        return numericIpv4(host)?.let { Literal.Address(it) } ?: Literal.Invalid
    }

    /** One to four parts, each decimal, `0x` hex or `0` octal; the last part fills the remaining bytes. */
    internal fun numericIpv4(host: String): InetAddress? {
        val parts = host.split('.')
        if (parts.size > 4 || parts.any { it.isEmpty() }) return null
        val numbers = parts.map { parseNumber(it) ?: return null }
        if (numbers.dropLast(1).any { it > 255 }) return null
        if (numbers.last() >= 1L shl (8 * (5 - parts.size))) return null
        var value = numbers.last()
        numbers.dropLast(1).forEachIndexed { i, n -> value += n shl (8 * (3 - i)) }
        return InetAddress.getByAddress(ByteArray(4) { (value shr (8 * (3 - it))).toByte() })
    }

    private fun parseNumber(part: String): Long? = when {
        part.startsWith("0x") || part.startsWith("0X") -> {
            val hex = part.substring(2)
            when {
                hex.isEmpty() -> 0L
                hex.length > 12 || hex.any { !isHex(it) } -> null
                else -> hex.toLong(16)
            }
        }
        part.any { it !in '0'..'9' } || part.length > 40 -> null
        part.length > 1 && part[0] == '0' -> part.trimStart('0').ifEmpty { "0" }.let { if (it.length > 12 || it.any { c -> c > '7' }) null else it.toLong(8) }
        else -> part.trimStart('0').ifEmpty { "0" }.let { if (it.length > 12) null else it.toLong() }
    }

    private fun isHex(c: Char) = c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F' // ASCII only, unlike Character.digit

    /** Strict IPv6 text to 16 bytes: hex groups, at most one `::`, an optional dotted IPv4 tail, no zone. */
    private fun parseIpv6(text: String): ByteArray? {
        if (text.isEmpty() || text.length > 45) return null
        if (text.any { !isHex(it) && it != ':' && it != '.' }) return null
        val gap = text.indexOf("::")
        if (gap >= 0 && text.indexOf("::", gap + 1) >= 0) return null
        val words = if (gap >= 0) {
            val head = groups(text.substring(0, gap), tailMayBeIpv4 = false) ?: return null
            val tail = groups(text.substring(gap + 2), tailMayBeIpv4 = true) ?: return null
            if (head.size + tail.size > 7) return null
            head + List(8 - head.size - tail.size) { 0 } + tail
        } else {
            groups(text, tailMayBeIpv4 = true)?.takeIf { it.size == 8 } ?: return null
        }
        return ByteArray(16) { i -> (words[i / 2] shr (if (i % 2 == 0) 8 else 0)).toByte() }
    }

    private fun groups(part: String, tailMayBeIpv4: Boolean): List<Int>? {
        if (part.isEmpty()) return emptyList()
        val pieces = part.split(':')
        val out = ArrayList<Int>(8)
        pieces.forEachIndexed { i, piece ->
            if ('.' in piece) {
                if (!tailMayBeIpv4 || i != pieces.lastIndex) return null
                val v4 = dottedQuad(piece) ?: return null
                out += (v4[0] shl 8) or v4[1]
                out += (v4[2] shl 8) or v4[3]
            } else {
                if (piece.isEmpty() || piece.length > 4) return null
                out += piece.toInt(16)
            }
        }
        return out
    }

    private fun dottedQuad(text: String): IntArray? {
        val parts = text.split('.')
        if (parts.size != 4) return null
        return IntArray(4) { i ->
            val p = parts[i]
            if (p.isEmpty() || p.length > 3 || p.any { it !in '0'..'9' }) return null
            p.toInt().takeIf { it <= 255 } ?: return null
        }
    }

    private fun isPublicV4(bytes: ByteArray, at: Int): Boolean {
        val a = bytes[at].toInt() and 0xff
        val b = bytes[at + 1].toInt() and 0xff
        val c = bytes[at + 2].toInt() and 0xff
        return when {
            a == 0 || a == 10 || a == 127 || a >= 224 -> false // this network, private, loopback, multicast, reserved
            a == 100 && b in 64..127 -> false // shared address space (carrier NAT)
            a == 169 && b == 254 -> false // link-local, cloud metadata
            a == 172 && b in 16..31 -> false
            a == 192 && b == 168 -> false
            a == 192 && b == 0 && (c == 0 || c == 2) -> false // protocol assignments, documentation
            a == 192 && b == 88 && c == 99 -> false // old 6to4 relay
            a == 198 && (b == 18 || b == 19) -> false // benchmarking
            a == 198 && b == 51 && c == 100 -> false
            a == 203 && b == 0 && c == 113 -> false
            else -> true
        }
    }

    private fun isPublicV6(b: ByteArray): Boolean {
        val w = IntArray(8) { ((b[2 * it].toInt() and 0xff) shl 8) or (b[2 * it + 1].toInt() and 0xff) }
        return when {
            (0..4).all { w[it] == 0 } && w[5] == 0xffff -> isPublicV4(b, 12) // IPv4-mapped
            w[0] == 0x64 && w[1] == 0xff9b && (2..5).all { w[it] == 0 } -> isPublicV4(b, 12) // NAT64, RFC 6052
            w[0] == 0x2002 -> isPublicV4(b, 2) // 6to4
            (w[0] and 0xe000) != 0x2000 -> false // not global unicast: ::, ::1, IPv4-compatible, fc00::/7, fe80::/10, ff00::/8…
            w[0] == 0x2001 && w[1] < 0x0200 -> false // 2001::/23 protocol assignments: Teredo, ORCHID, AS112 and others
            w[0] == 0x2001 && w[1] == 0x0db8 -> false // documentation
            w[0] == 0x3fff && w[1] < 0x1000 -> false // documentation 3fff::/20
            else -> true
        }
    }
}
