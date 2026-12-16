package com.stashista.core.domain.net

import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.Dns
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import java.io.Closeable
import java.net.InetAddress
import java.net.ServerSocket
import java.net.UnknownHostException
import java.util.concurrent.CopyOnWriteArrayList

internal val LOOPBACK: InetAddress = InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))

/** Parses a literal only; never asks a DNS server. */
internal fun ip(literal: String): InetAddress = InetAddress.getByName(literal)

/** Answers from a fixed table and remembers every name it was asked for. Unknown names fail. */
internal class FakeDns(private val answers: Map<String, List<InetAddress>>) : Dns {
    val asked = CopyOnWriteArrayList<String>()

    override fun lookup(hostname: String): List<InetAddress> {
        asked += hostname
        return answers[hostname] ?: throw UnknownHostException("no answer")
    }
}

/**
 * Two local servers that play `shop.example` and `cdn.example`: one plain, one https with a test certificate.
 * GuardedHttp refuses loopback, so the test rules allow exactly 127.0.0.1 and the two server ports; every other rule is
 * the real one.
 */
internal class LocalSites(extraHosts: List<String> = emptyList()) : Closeable {
    private val cert = HeldCertificate.Builder()
        .addSubjectAlternativeName("shop.example")
        .addSubjectAlternativeName("cdn.example")
        .build()

    val http = MockWebServer().apply { start(LOOPBACK, 0) }
    val https = MockWebServer().apply {
        useHttps(HandshakeCertificates.Builder().heldCertificate(cert).build().sslSocketFactory())
        start(LOOPBACK, 0)
    }

    /** A port where nothing listens: an https attempt there is refused at once. */
    val closedPort: Int = ServerSocket(0, 1, LOOPBACK).use { it.localPort }

    val dns = FakeDns(
        mapOf(
            "shop.example" to listOf(InetAddress.getByAddress("shop.example", LOOPBACK.address)),
            "cdn.example" to listOf(InetAddress.getByAddress("cdn.example", LOOPBACK.address)),
            "private.example" to listOf(ip("10.0.0.5")),
        ) + extraHosts.associateWith { listOf(InetAddress.getByAddress(it, LOOPBACK.address)) }, // more names for the local plain server
    )

    fun httpUrl(path: String, host: String = "shop.example") = "http://$host:${http.port}$path"
    fun httpsUrl(path: String, host: String = "shop.example") = "https://$host:${https.port}$path"

    /**
     * [httpsPort] says where the https-first attempt for a plain link goes. By default nothing listens there, so
     * plain links fall back to http at once.
     */
    fun client(
        timeoutMillis: (FetchKind) -> Long = { it.totalTimeoutMillis },
        httpsPort: (Int) -> Int = { closedPort },
    ): GuardedHttp {
        val trust = HandshakeCertificates.Builder().addTrustedCertificate(cert.certificate).build()
        val rules = GuardRules(
            allowedPorts = setOf(80, 443, http.port, https.port, closedPort),
            isAllowedAddress = { it == LOOPBACK || AddressPolicy.isPublic(it) },
            httpsPortFor = httpsPort,
            timeoutMillis = timeoutMillis,
        )
        return GuardedHttp(dns, rules) { it.sslSocketFactory(trust.sslSocketFactory(), trust.trustManager) }
    }

    override fun close() {
        http.close()
        https.close()
    }
}

internal fun page(html: String = "<html><title>ok</title></html>", type: String = "text/html; charset=utf-8") =
    MockResponse.Builder().code(200).setHeader("Content-Type", type).body(html).build()

internal fun redirect(location: String, code: Int = 302) =
    MockResponse.Builder().code(code).setHeader("Location", location).build()

