package com.client.xvideos.common.net

import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.IOException
import java.net.InetAddress
import java.net.Proxy
import java.net.ServerSocket
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class LegacyProxyTest {
    @Test
    fun validatesServerAndPort() {
        assertEquals(8080, ProxySettings.EMPTY.port)
        assertNull(ProxySettings.EMPTY.proxy)
        val saved = checkNotNull(ProxySettings.parse(" 192.168.43.1 ", "8080"))
        assertEquals("192.168.43.1:8080", saved.address)
        assertEquals(Proxy.Type.HTTP, saved.proxy?.type())
        assertNull(saved.withEnabled(false).proxy)
        assertEquals(saved, saved.withEnabled(false).withEnabled(true))
        assertEquals("[::1]:65535", ProxySettings.parse("::1", "65535")?.address)
        for (invalid in listOf("", "host", "http://10.0.0.1", "10.0.0.1:8080", "127.1", "256.0.0.1", "0.0.0.0")) {
            assertNull(invalid, ProxySettings.parse(invalid, "8080"))
        }
        for (invalid in listOf("", "0", "-1", "65536", "80a", "+80")) {
            assertNull(invalid, ProxySettings.parse("10.0.0.1", invalid))
        }
    }

    @Test
    fun existingClientUsesHttpConnectAndNeverFallsBackToDirect() {
        var active: Proxy? = null
        val client = OkHttpClient.Builder()
            .proxy(Proxy.NO_PROXY)
            .addInterceptor(AppProxyInterceptor { active })
            .callTimeout(3, TimeUnit.SECONDS)
            .build()
        val target = Request.Builder().url("https://example.invalid/").build()
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { server ->
            server.soTimeout = 4000
            active = ProxySettings.parse("127.0.0.1", server.localPort.toString())?.proxy
            var request = ""
            val listener = thread(isDaemon = true) {
                server.accept().use { socket ->
                    socket.soTimeout = 3000
                    request = socket.getInputStream().bufferedReader().readLine()
                    socket.getOutputStream().write("HTTP/1.1 403 Forbidden\r\nContent-Length: 0\r\n\r\n".toByteArray())
                }
            }
            assertThrows(IOException::class.java) { client.newCall(target).execute().close() }
            listener.join(4500)
            assertEquals("CONNECT example.invalid:443 HTTP/1.1", request)
        }
        ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { direct ->
            direct.soTimeout = 300
            val local = Request.Builder().url("https://127.0.0.1:${direct.localPort}/").build()
            assertThrows(IOException::class.java) { client.newCall(local).execute().close() }
            assertThrows(java.net.SocketTimeoutException::class.java) { direct.accept().close() }
        }
    }
}
