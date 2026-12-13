package com.client.xvideos.common.net

import com.client.xvideos.core.BuildConfig
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext

class AppTlsTest {
    @Test
    fun onlyLegacyAcceptsUnverifiedPeerAndDoesNotChangeGlobalDefaults() {
        val defaultFactory = HttpsURLConnection.getDefaultSSLSocketFactory()
        val defaultVerifier = HttpsURLConnection.getDefaultHostnameVerifier()
        val client = OkHttpClient.Builder().applyAppTls().build()
        val legacy = BuildConfig.FLAVOR == "legacy"
        val unverifiedSession = SSLContext.getDefault().createSSLEngine().session
        assertEquals(legacy, client.hostnameVerifier.verify("example.invalid", unverifiedSession))
        val manager = checkNotNull(client.x509TrustManager)
        val acceptsEmptyChain = runCatching { manager.checkServerTrusted(emptyArray(), "RSA") }.isSuccess
        assertEquals(legacy, acceptsEmptyChain)
        assertSame(defaultFactory, HttpsURLConnection.getDefaultSSLSocketFactory())
        assertSame(defaultVerifier, HttpsURLConnection.getDefaultHostnameVerifier())
    }
}
