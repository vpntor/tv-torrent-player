package org.tvtorrentplayer.tv.poster

import java.io.File
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.*
import org.junit.Test
import org.w3c.dom.Element

class PosterCertificateTest {
    @Test fun imageHostUsesTheExpectedPublicIssuerAndKeepsSystemTrust() {
        val res = File("src/main/res")
        val config = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File(res, "xml/network_security_config.xml"))
        val entries = config.getElementsByTagName("certificates")
        val imageHost = (0 until entries.length).map { entries.item(it) as Element }
            .single { it.getAttribute("src") == "@raw/globalsign_root_r46" }
        val scope = imageHost.parentNode.parentNode as Element
        assertEquals("domain-config", scope.tagName)
        val domains = scope.getElementsByTagName("domain")
        assertEquals(1, domains.length)
        val domain = domains.item(0) as Element
        assertEquals("imageban.ru", domain.textContent.trim())
        assertEquals("true", domain.getAttribute("includeSubdomains"))
        val anchors = scope.getElementsByTagName("certificates")
        assertTrue((0 until anchors.length).any { (anchors.item(it) as Element).getAttribute("src") == "system" })
        val cert = File(res, "raw/globalsign_root_r46.pem").inputStream().use {
            CertificateFactory.getInstance("X.509").generateCertificate(it) as X509Certificate
        }
        val fingerprint = MessageDigest.getInstance("SHA-256").digest(cert.encoded).joinToString("") { "%02x".format(it) }
        assertEquals("4fa3126d8d3a11d1c4855a4f807cbad6cf919d3a5a88b03bea2c6372d93c40c9", fingerprint)
        assertTrue(cert.basicConstraints >= 0)
    }
}
