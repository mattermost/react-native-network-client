package com.mattermost.networkclient

import com.mattermost.networkclient.helpers.TlsContextFactory
import com.mattermost.networkclient.interceptors.TlsGroupLoggingInterceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.tls.HandshakeCertificates
import okhttp3.tls.HeldCertificate
import org.conscrypt.Conscrypt
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.security.Provider
import java.util.Collections

class TlsContextFactoryTest {
    private val serverCertificate = HeldCertificate.Builder()
        .addSubjectAlternativeName("localhost")
        .build()
    private val serverCertificates = HandshakeCertificates.Builder()
        .heldCertificate(serverCertificate)
        .build()
    private val clientCertificates = HandshakeCertificates.Builder()
        .addTrustedCertificate(serverCertificate.certificate)
        .build()

    private lateinit var server: MockWebServer
    private val logs: MutableList<String> = Collections.synchronizedList(mutableListOf())

    @Before
    fun setUp() {
        server = MockWebServer()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun startServer(provider: Provider?) {
        val sslContext = TlsContextFactory(provider)
            .newSslContext(arrayOf(serverCertificates.keyManager), arrayOf(serverCertificates.trustManager))
        server.useHttps(sslContext.socketFactory, false)
        server.start()
    }

    private fun bundledClient(): OkHttpClient {
        val sslContext = TlsContextFactory(TlsContextFactory.loadBundledProvider())
            .newSslContext(null, arrayOf(clientCertificates.trustManager))
        return OkHttpClient.Builder()
            .sslSocketFactory(sslContext.socketFactory, clientCertificates.trustManager)
            .addNetworkInterceptor(TlsGroupLoggingInterceptor { logs.add(it) })
            .build()
    }

    private fun get(client: OkHttpClient) {
        server.enqueue(MockResponse().setBody("ok"))
        client.newCall(Request.Builder().url(server.url("/")).build()).execute().use {
            assertEquals(200, it.code)
        }
    }

    @Test
    fun bundledProvider_negotiatesX25519MLKEM768_withPqcCapableServer() {
        startServer(Conscrypt.newProvider())

        get(bundledClient())

        assertEquals(1, logs.size)
        assertTrue(logs[0], logs[0].startsWith("TLS TLSv1.3 with X25519MLKEM768 for "))
    }

    @Test
    fun bundledProvider_fallsBackToX25519_withClassicalServer() {
        // The JDK's own TLS stack does not implement ML-KEM.
        startServer(null)

        get(bundledClient())

        assertEquals(1, logs.size)
        assertTrue(logs[0], logs[0].startsWith("TLS TLSv1.3 with X25519 for "))
    }

    @Test
    fun groupLogging_logsOncePerConnection() {
        startServer(Conscrypt.newProvider())
        val client = bundledClient()

        get(client)
        get(client)

        server.takeRequest()
        // A sequence number above zero means the second request reused the first connection.
        assertEquals(1, server.takeRequest().sequenceNumber)
        assertEquals(1, logs.size)
    }

    @Test
    fun loadBundledProvider_returnsConscrypt_whenAvailable() {
        val provider = TlsContextFactory.loadBundledProvider()

        assertTrue(provider != null && Conscrypt.isConscrypt(provider))
    }

    @Test
    fun loadBundledProvider_returnsNull_whenUnavailable() {
        assertNull(TlsContextFactory.loadBundledProvider(isAvailable = { false }))
    }

    @Test
    fun loadBundledProvider_returnsNull_whenNativeLibraryFailsToLoad() {
        val provider = TlsContextFactory.loadBundledProvider(
            isAvailable = { true },
            newProvider = { throw UnsatisfiedLinkError("no conscrypt_jni") },
        )

        assertNull(provider)
    }

    @Test
    fun newSslContext_usesPlatformProvider_whenBundledProviderIsMissing() {
        val sslContext = TlsContextFactory(null).newSslContext(null, arrayOf(clientCertificates.trustManager))

        assertFalse(Conscrypt.isConscrypt(sslContext))
    }
}
