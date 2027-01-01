package com.omnivault.explorer

import com.omnivault.explorer.core.BankingSafetyChecker
import com.omnivault.explorer.network.clients.CloudAdapterStatus
import com.omnivault.explorer.network.clients.CloudOAuthEngine
import com.omnivault.explorer.network.clients.CloudOAuthSession
import com.omnivault.explorer.network.clients.CloudProviderRegistry
import com.omnivault.explorer.network.clients.CloudProviderType
import com.omnivault.explorer.service.ScreenMirrorService
import com.omnivault.explorer.tools.AiProviderRegistry
import com.omnivault.explorer.tools.AiProviderStatus
import org.junit.Assert.*
import org.junit.Test

class V7ZeroDebugProTest {

    @Test
    fun cloudOAuthEngine_pkceAndUrls_areValid() {
        val verifier = CloudOAuthEngine.generateCodeVerifier()
        assertTrue(verifier.length >= 43)
        val challenge = CloudOAuthEngine.generateCodeChallengeS256(verifier)
        assertNotEquals(verifier, challenge)
        assertFalse(challenge.contains("="))
        assertFalse(challenge.contains("+"))
        assertFalse(challenge.contains("/"))

        val driveUrl = CloudOAuthEngine.buildAuthorizationUrl(
            CloudOAuthSession(CloudProviderType.GOOGLE_DRIVE, "gid-123", CloudOAuthEngine.DEFAULT_REDIRECT_URI, verifier, "st1")
        )
        assertTrue(driveUrl.startsWith("https://accounts.google.com/o/oauth2/v2/auth"))
        assertTrue(driveUrl.contains("code_challenge_method=S256"))
        assertTrue(driveUrl.contains("gid-123"))

        val dbxUrl = CloudOAuthEngine.buildAuthorizationUrl(
            CloudOAuthSession(CloudProviderType.DROPBOX, "dbx-key", CloudOAuthEngine.DEFAULT_REDIRECT_URI, verifier, "st2")
        )
        assertTrue(dbxUrl.startsWith("https://www.dropbox.com/oauth2/authorize"))
        assertTrue(dbxUrl.contains("token_access_type=offline"))

        val odUrl = CloudOAuthEngine.buildAuthorizationUrl(
            CloudOAuthSession(CloudProviderType.ONEDRIVE, "az-client", CloudOAuthEngine.DEFAULT_REDIRECT_URI, verifier, "st3")
        )
        assertTrue(odUrl.startsWith("https://login.microsoftonline.com/common/oauth2/v2.0/authorize"))
        assertTrue(odUrl.contains("Files.ReadWrite.All"))
    }

    @Test
    fun cloudOAuthEngine_parsesTokenJson() {
        val raw = """{"access_token":"abc.123","refresh_token":"ref\/456","expires_in":3600}"""
        val parsed = CloudOAuthEngine.parseTokenJson(raw)
        assertNotNull(parsed)
        assertEquals("abc.123", parsed!!.accessToken)
        assertEquals("ref/456", parsed.refreshToken)
        assertEquals(3600L, parsed.expiresInSec)
        assertNull(CloudOAuthEngine.parseTokenJson("""{"error":"invalid_grant"}"""))
    }

    @Test
    fun cloudProviderRegistry_reportsDynamicReadyStatus() {
        val none = CloudProviderRegistry.listAdapters(emptySet())
        assertEquals(CloudAdapterStatus.READY, none.first { it.type == CloudProviderType.WEBDAV }.status)
        assertEquals(CloudAdapterStatus.REQUIRES_OAUTH_CONFIG, none.first { it.type == CloudProviderType.GOOGLE_DRIVE }.status)

        val configured = CloudProviderRegistry.listAdapters(
            setOf(CloudProviderType.GOOGLE_DRIVE, CloudProviderType.DROPBOX, CloudProviderType.ONEDRIVE)
        )
        assertTrue(configured.all { it.status == CloudAdapterStatus.READY })
    }

    @Test
    fun bankingSafetyChecker_evaluatesDebugFlagsCorrectly() {
        assertTrue(BankingSafetyChecker.evaluate(false, false, false).isBankingSafe)
        assertFalse(BankingSafetyChecker.evaluate(true, false, false).isBankingSafe)
        assertFalse(BankingSafetyChecker.evaluate(false, true, false).isBankingSafe)
        assertFalse(BankingSafetyChecker.evaluate(false, false, true).isBankingSafe)
    }

    @Test
    fun screenMirrorService_buildsValidMjpegChunk() {
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0x01, 0xFF.toByte(), 0xD9.toByte())
        val chunk = ScreenMirrorService.buildMjpegChunk("omnivaultframe", jpeg)
        val text = String(chunk, Charsets.ISO_8859_1)
        assertTrue(text.startsWith("--omnivaultframe\r\nContent-Type: image/jpeg\r\nContent-Length: 5\r\n\r\n"))
        assertTrue(text.endsWith("\r\n"))
    }

    @Test
    fun aiProviderRegistry_marksBundledMlKitOcrReadyOffline() {
        val ocr = AiProviderRegistry.listProviders().first { it.id == "on_device_ocr" }
        assertEquals(AiProviderStatus.READY_OFFLINE, ocr.status)
    }
}
