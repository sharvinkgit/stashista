package com.stashista.app

import com.stashista.core.ai.AiService
import org.junit.Assert.assertEquals
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** SECURITY_PLAN 9.2: plain http only for page fetches; never for an AI host. Read from the source file the build packs. */
class NetworkSecurityConfigTest {
    private val root = DocumentBuilderFactory.newInstance().newDocumentBuilder()
        .parse(File("src/main/res/xml/network_security_config.xml")).documentElement

    private fun first(parent: Element, tag: String) = parent.getElementsByTagName(tag).item(0) as Element

    @Test fun pagesMayUseHttpAndOnlySystemCertificatesAreTrusted() {
        val base = first(root, "base-config")
        assertEquals("true", base.getAttribute("cleartextTrafficPermitted"))
        val anchors = base.getElementsByTagName("certificates")
        assertEquals(1, anchors.length)
        assertEquals("system", (anchors.item(0) as Element).getAttribute("src"))
    }

    @Test fun theAiHostsNeverUseHttp() {
        val config = first(root, "domain-config")
        assertEquals("false", config.getAttribute("cleartextTrafficPermitted"))
        val domains = config.getElementsByTagName("domain").let { n -> (0 until n.length).map { n.item(it) as Element } }
        assertEquals(AiService.entries.map { it.host }, domains.map { it.textContent.trim() })
        domains.forEach { assertEquals("true", it.getAttribute("includeSubdomains")) }
        assertEquals(1, root.getElementsByTagName("domain-config").length)
    }
}
