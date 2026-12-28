package com.omnivault.explorer

import com.omnivault.explorer.network.clients.CloudAdapterStatus
import com.omnivault.explorer.network.clients.CloudProviderRegistry
import com.omnivault.explorer.network.clients.CloudProviderType
import com.omnivault.explorer.network.clients.NetworkShareConfig
import com.omnivault.explorer.network.clients.PinDecision
import com.omnivault.explorer.network.clients.ShareProtocol
import com.omnivault.explorer.network.clients.SshPinLogic
import com.omnivault.explorer.network.clients.WebDavClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase7NetworkCloudTest {

    @Test
    fun sshHostKeyPinningTofuMatchAndRejectMitm() {
        val keyA = "ssh-ed25519-server-key-A".toByteArray()
        val keyB = "ssh-ed25519-attacker-key-B".toByteArray()
        val fpA = SshPinLogic.sha256Fingerprint(keyA)
        val fpB = SshPinLogic.sha256Fingerprint(keyB)
        assertTrue(fpA.startsWith("SHA256:"))
        assertFalse(fpA == fpB)

        assertEquals(PinDecision.TRUST_FIRST_USE, SshPinLogic.evaluate(null, fpA))
        assertEquals(PinDecision.MATCHED, SshPinLogic.evaluate(fpA, fpA))
        assertEquals(PinDecision.CHANGED_REJECTED, SshPinLogic.evaluate(fpA, fpB))
        assertEquals("nas.local:22", SshPinLogic.hostPortKey("  NAS.Local ", 22))
    }

    @Test
    fun webDavUrlBuilderHandlesTlsPortsBasePathAndEncoding() {
        val tlsCfg = NetworkShareConfig(
            name = "Nextcloud",
            protocol = ShareProtocol.WEBDAV,
            host = "https://cloud.example.com",
            port = 443,
            shareName = "remote.php/webdav",
            useTls = true
        )
        assertEquals(
            "https://cloud.example.com:443/remote.php/webdav/My%20Docs/note.txt",
            WebDavClient.buildUrl(tlsCfg, "/My Docs/note.txt")
        )

        val localCfg = NetworkShareConfig(
            name = "Local WebDAV",
            protocol = ShareProtocol.WEBDAV,
            host = "192.168.0.10:8085",
            port = 8085,
            shareName = "",
            useTls = false
        )
        assertEquals(
            "http://192.168.0.10:8085/Movies",
            WebDavClient.buildUrl(localCfg, "Movies")
        )
    }

    @Test
    fun webDavPropfindXmlParserHandlesNamespacesFilesAndSelfSkip() {
        val xml = """
            <?xml version="1.0"?>
            <D:multistatus xmlns:D="DAV:">
              <D:response>
                <D:href>/webdav/Docs/</D:href>
                <D:propstat><D:prop>
                  <D:displayname>Docs</D:displayname>
                  <D:resourcetype><D:collection/></D:resourcetype>
                </D:prop></D:propstat>
              </D:response>
              <D:response>
                <D:href>/webdav/Docs/Photos/</D:href>
                <D:propstat><D:prop>
                  <D:displayname>Photos</D:displayname>
                  <D:resourcetype><D:collection/></D:resourcetype>
                </D:prop></D:propstat>
              </D:response>
              <D:response>
                <D:href>/webdav/Docs/Q4%20Report%20%26%20Notes.pdf</D:href>
                <D:propstat><D:prop>
                  <D:displayname>Q4 Report &amp; Notes.pdf</D:displayname>
                  <D:getcontentlength>4096</D:getcontentlength>
                  <D:getlastmodified>Mon, 28 Dec 2026 10:00:00 GMT</D:getlastmodified>
                  <D:resourcetype/>
                </D:prop></D:propstat>
              </D:response>
            </D:multistatus>
        """.trimIndent()

        val entries = WebDavClient.parsePropfindXml(xml, "/webdav/Docs")
        assertEquals(2, entries.size)
        assertEquals("Photos", entries[0].name)
        assertTrue(entries[0].isDirectory)
        assertEquals("Q4 Report & Notes.pdf", entries[1].name)
        assertFalse(entries[1].isDirectory)
        assertEquals(4096L, entries[1].size)
        assertTrue(entries[1].lastModified > 0L)
    }

    @Test
    fun cloudProviderRegistryReportsHonestAdapterStatus() {
        val adapters = CloudProviderRegistry.listAdapters()
        val dav = adapters.first { it.type == CloudProviderType.WEBDAV }
        val gdrive = adapters.first { it.type == CloudProviderType.GOOGLE_DRIVE }
        val dropbox = adapters.first { it.type == CloudProviderType.DROPBOX }
        val onedrive = adapters.first { it.type == CloudProviderType.ONEDRIVE }

        assertEquals(CloudAdapterStatus.READY, dav.status)
        assertEquals(CloudAdapterStatus.REQUIRES_OAUTH_CONFIG, gdrive.status)
        assertEquals(CloudAdapterStatus.REQUIRES_OAUTH_CONFIG, dropbox.status)
        assertEquals(CloudAdapterStatus.REQUIRES_OAUTH_CONFIG, onedrive.status)
    }
}
