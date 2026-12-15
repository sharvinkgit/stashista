package com.stashista.core.domain.net

import com.stashista.core.model.Failure
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Test
import java.net.Inet6Address
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** SECURITY_PLAN 9.1: no fetch may reach this phone, the local network or a reserved address. */
class GuardedHttpPrivateAddressTest {

    private val dns = FakeDns(
        mapOf(
            "private.example" to listOf(ip("10.0.0.5")),
            "metadata.example" to listOf(ip("169.254.169.254")),
            "cgnat.example" to listOf(ip("100.64.1.1")),
            "rebind.example" to listOf(ip("93.184.216.34"), ip("127.0.0.1")),
            "loop6.example" to listOf(ip("::1")),
            "ula.example" to listOf(ip("fd12:3456::1")),
            "mapped.example" to listOf(mapped6(127, 0, 0, 1)),
            "nat64-local.example" to listOf(ip("64:ff9b::a00:1")),
            "nat64-public.example" to listOf(ip("64:ff9b::808:808")),
            "public.example" to listOf(ip("93.184.216.34"), ip("2606:2800:220:1::1")),
        ),
    )

    /** The production rules: only the fake DNS differs. */
    private val http = GuardedHttp(dns, GuardRules()) {}

    private fun assertRefused(url: String, vararg allowed: FetchProblem) = runTest {
        val result = http.fetch(url, FetchKind.PAGE)
        val failed = assertIs<FetchResult.Failed>(result, url)
        assertTrue(failed.problem in allowed, "$url gave ${failed.problem}")
        assertEquals(Failure.INVALID_LINK, failed.failure, url)
    }

    @Test
    fun ipv4LiteralsInEveryWrittenFormAreRefusedBeforeAnyLookup() {
        listOf(
            "http://127.0.0.1/", "http://127.1/", "http://127.000.000.001/", "http://0x7f.0.0.1/", "http://0X7F.1/",
            "http://0177.0.0.1/", "http://0177.1/", "https://127.0.0.1:443/",
            "http://10.1.2.3/", "http://172.16.0.1/", "http://172.31.255.255/", "http://192.168.0.1/",
            "http://169.254.169.254/latest/meta-data/", "http://100.64.0.1/", "http://198.18.0.1/", "http://198.19.255.1/",
            "http://0.0.0.0/", "http://0.1.2.3/", "http://224.0.0.251/", "http://239.255.255.250/", "http://240.0.0.1/",
            "http://255.255.255.255/", "http://192.0.0.1/", "http://192.0.2.1/",
        ).forEach { assertRefused(it, FetchProblem.LOCAL_ADDRESS) }
        // Without dots: refused by the URL gate or by the address check, never fetched.
        listOf("http://127.0.0.1./", "http://2130706433/", "http://0x7f000001/", "http://017700000001/", "http://3232235777/", "http://foo.123/")
            .forEach { assertRefused(it, FetchProblem.LOCAL_ADDRESS, FetchProblem.INVALID_URL) }
        assertEquals(emptyList(), dns.asked)
    }

    @Test
    fun legacyNumberFormsAreDecodedLikeABrowserWould() {
        assertEquals(ip("127.0.0.1"), AddressPolicy.numericIpv4("2130706433"))
        assertEquals(ip("127.0.0.1"), AddressPolicy.numericIpv4("0x7f000001"))
        assertEquals(ip("127.0.0.1"), AddressPolicy.numericIpv4("017700000001"))
        assertEquals(ip("127.0.0.1"), AddressPolicy.numericIpv4("0x7f.1"))
        assertEquals(ip("192.168.1.1"), AddressPolicy.numericIpv4("192.168.257"))
        assertEquals(ip("10.0.0.1"), AddressPolicy.numericIpv4("012.0x0.0.1"))
        assertEquals(null, AddressPolicy.numericIpv4("256.0.0.1"))
        assertEquals(null, AddressPolicy.numericIpv4("1.2.3.4.5"))
        assertEquals(null, AddressPolicy.numericIpv4("08.0.0.1")) // 8 is not an octal digit
        assertEquals(null, AddressPolicy.numericIpv4("4294967296"))
        assertEquals(null, AddressPolicy.numericIpv4("99999999999999999999999"))
    }

    @Test
    fun ipv6LiteralsAndIpv4HiddenInsideAreRefused() {
        listOf(
            "http://[::1]/", "http://[::]/", "http://[0:0:0:0:0:0:0:1]/", "http://[::ffff:127.0.0.1]/", "http://[::ffff:7f00:1]/",
            "http://[::ffff:a00:1]/", "http://[::ffff:169.254.169.254]/", "http://[::127.0.0.1]/", "http://[::8.8.8.8]/",
            "http://[fe80::1]/", "http://[febf::1]/", "http://[fc00::1]/", "http://[fd00::1]/", "http://[fec0::1]/",
            "http://[ff02::1]/", "http://[64:ff9b::7f00:1]/", "http://[64:ff9b::a9fe:a9fe]/", "http://[64:ff9b::192.168.0.1]/",
            "http://[64:ff9b:1::808:808]/", "http://[2002:7f00:1::]/", "http://[2002:c0a8:101::1]/", "http://[2001:db8::1]/",
            "http://[2001::1]/", "http://[100::1]/",
        ).forEach { assertRefused(it, FetchProblem.LOCAL_ADDRESS) }
        assertEquals(emptyList(), dns.asked)
    }

    @Test
    fun localNamesAreRefusedBeforeAnyLookup() {
        listOf(
            "http://localhost/", "http://LOCALHOST./", "http://app.localhost/", "http://printer.local/",
            "http://db.internal/", "http://router.home.arpa/", "http://nas.lan/", "http://1.0.0.127.in-addr.arpa/",
        ).forEach { assertRefused(it, FetchProblem.LOCAL_ADDRESS, FetchProblem.INVALID_URL) }
        assertEquals(emptyList(), dns.asked)
    }

    @Test
    fun onlyPorts80And443() {
        listOf("http://public.example:8080/", "http://public.example:22/", "https://public.example:8443/", "http://public.example:6379/")
            .forEach { assertRefused(it, FetchProblem.BAD_PORT) }
        assertEquals(emptyList(), dns.asked)
    }

    @Test
    fun dnsAnswersPointingInsideAreRefused() {
        listOf(
            "http://private.example/", "http://metadata.example/latest/meta-data/", "http://cgnat.example/",
            "http://rebind.example/", "http://loop6.example/", "http://ula.example/", "http://mapped.example/",
            "http://nat64-local.example/",
        ).forEach { assertRefused(it, FetchProblem.LOCAL_ADDRESS) }
        assertTrue("rebind.example" in dns.asked)
    }

    @Test
    fun guardedDnsKeepsPublicAnswersIncludingNat64() {
        val guarded = GuardedDns(dns, AddressPolicy::isPublic)
        assertEquals(listOf(ip("64:ff9b::808:808")), guarded.lookup("nat64-public.example"))
        assertEquals(2, guarded.lookup("public.example").size)
        val e = assertFailsWith<GuardedHttpException> { guarded.lookup("rebind.example") }
        assertEquals(FetchProblem.LOCAL_ADDRESS, e.problem)
    }

    @Test
    fun addressRulesMatchTheTable() {
        listOf(
            "8.8.8.8", "93.184.216.34", "1.1.1.1", "172.15.255.255", "172.32.0.0", "100.63.255.255", "100.128.0.0",
            "198.17.255.255", "198.20.0.0", "169.253.255.255", "223.255.255.255", "2606:4700::1111", "2a00:1450::1",
            "64:ff9b::808:808", "64:ff9b::93.184.216.34", "2002:808:808::1",
        ).forEach { assertTrue(AddressPolicy.isPublic(ip(it)), it) }
        listOf(
            "127.0.0.1", "10.0.0.1", "172.16.0.1", "192.168.1.1", "169.254.0.1", "100.64.0.0", "100.127.255.255",
            "198.18.0.0", "198.19.255.255", "0.0.0.0", "224.0.0.1", "255.255.255.255", "::1", "::", "fe80::1",
            "fc00::1", "fdff::1", "ff05::2", "64:ff9b::7f00:1", "64:ff9b::a00:1", "64:ff9b::6440:1",
        ).forEach { assertFalse(AddressPolicy.isPublic(ip(it)), it) }
        assertFalse(AddressPolicy.isPublic(mapped6(10, 0, 0, 1)))
        assertTrue(AddressPolicy.isPublic(mapped6(8, 8, 8, 8)))
    }

    @Test
    fun aRedirectToALocalAddressIsNotFollowed() = runTest {
        LocalSites().use { sites ->
            val client = sites.client()
            val targets = listOf(
                "http://169.254.169.254/latest/meta-data/",
                "http://[::1]:${sites.http.port}/",
                "http://localhost:${sites.http.port}/",
                "http://0x7f.0.0.2:${sites.http.port}/", // 127.0.0.2: the test rules allow only 127.0.0.1
                "http://private.example:${sites.http.port}/",
            )
            targets.forEach { target ->
                sites.http.enqueue(redirect(target))
                val failed = assertIs<FetchResult.Failed>(client.fetch(sites.httpUrl("/start"), FetchKind.PAGE), target)
                assertEquals(FetchProblem.LOCAL_ADDRESS, failed.problem, target)
                assertFalse(failed.toString().contains("169.254") || failed.toString().contains("private"))
            }
            assertEquals(targets.size, sites.http.requestCount) // only the first hop of each
        }
    }

    @Test
    fun theConnectedAddressIsCheckedEvenWhenDnsIsSkipped() {
        // OkHttp does not ask Dns for an IP literal, so the third check reads the socket really connected to.
        MockWebServer().use { server ->
            server.start(LOOPBACK, 0)
            val client = OkHttpClient.Builder()
                .addNetworkInterceptor(ConnectedAddressCheck(AddressPolicy::isPublic, setOf(server.port)))
                .build()
            val e = assertFailsWith<GuardedHttpException> {
                client.newCall(Request.Builder().url("http://127.0.0.1:${server.port}/").build()).execute()
            }
            assertEquals(FetchProblem.LOCAL_ADDRESS, e.problem)
            assertEquals("LOCAL_ADDRESS", e.message) // no host or address in the text
            assertEquals(0, server.requestCount) // no request bytes were sent
        }
    }

    private fun mapped6(a: Int, b: Int, c: Int, d: Int): Inet6Address {
        val bytes = ByteArray(16)
        bytes[10] = -1
        bytes[11] = -1
        bytes[12] = a.toByte()
        bytes[13] = b.toByte()
        bytes[14] = c.toByte()
        bytes[15] = d.toByte()
        return Inet6Address.getByAddress("mapped.example", bytes, -1)
    }
}
