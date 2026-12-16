package com.stashista.core.model

/**
 * Hosts that `GuardedHttp` refuses, judged from the text only (no DNS). A copy of the ranges in `:core:domain`
 * `AddressPolicy` (PHASE4_DESIGN 3), because the model cannot depend on the domain: change both together.
 */
internal object LocalAddresses {

    private val LOCAL_SUFFIXES = listOf(".localhost", ".local", ".internal", ".arpa", ".lan", ".localdomain", ".home")
    private val DECIMAL = Regex("[0-9]+")
    private val HEX_NUMBER = Regex("0[xX][0-9a-fA-F]*")

    /** [host] as HttpUrl gives it (lower case, IPv6 without brackets). True for local names and non-public addresses. */
    fun isLocal(host: String): Boolean {
        val h = host.lowercase().trimEnd('.').removePrefix("[").removeSuffix("]")
        if (h == "localhost" || LOCAL_SUFFIXES.any { h.endsWith(it) }) return true
        if (':' in h) return parseIpv6(h)?.let { !isPublicV6(it) } ?: true
        val last = h.substringAfterLast('.')
        if (!DECIMAL.matches(last) && !HEX_NUMBER.matches(last)) return false // a name, not an address
        return numericIpv4(h)?.let { !isPublicV4(it, 0) } ?: true // an address that cannot be read is refused too
    }

    /** One to four parts, each decimal, `0x` hex or `0` octal; the last part fills the remaining bytes. */
    private fun numericIpv4(host: String): ByteArray? {
        val parts = host.split('.')
        if (parts.size > 4 || parts.any { it.isEmpty() }) return null
        val numbers = parts.map { parseNumber(it) ?: return null }
        if (numbers.dropLast(1).any { it > 255 }) return null
        if (numbers.last() >= 1L shl (8 * (5 - parts.size))) return null
        var value = numbers.last()
        numbers.dropLast(1).forEachIndexed { i, n -> value += n shl (8 * (3 - i)) }
        return ByteArray(4) { (value shr (8 * (3 - it))).toByte() }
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

    private fun isHex(c: Char) = c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F'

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
            (w[0] and 0xe000) != 0x2000 -> false // not global unicast: ::, ::1, fc00::/7, fe80::/10, ff00::/8…
            w[0] == 0x2001 && w[1] < 0x0200 -> false // 2001::/23 protocol assignments: Teredo, ORCHID, AS112 and others
            w[0] == 0x2001 && w[1] == 0x0db8 -> false // documentation
            w[0] == 0x3fff && w[1] < 0x1000 -> false // documentation 3fff::/20
            else -> true
        }
    }
}
