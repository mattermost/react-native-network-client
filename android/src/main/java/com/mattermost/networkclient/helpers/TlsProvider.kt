package com.mattermost.networkclient.helpers

import android.util.Log
import okhttp3.OkHttpClient
import java.security.KeyStore
import javax.net.ssl.KeyManager
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocketFactory
import javax.net.ssl.TrustManager
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/**
 * TLS setup shared by every OkHttp client that talks to a Mattermost server. The bundled
 * provider is passed explicitly rather than installed globally, so the rest of the process
 * (and Android's network security config trust provider) keep using the platform stack.
 */
object TlsProvider {
    private val factory: TlsContextFactory by lazy {
        val provider = TlsContextFactory.loadBundledProvider()
        if (provider == null) {
            Log.w("NetworkClient", "Bundled Conscrypt is unavailable, using the platform TLS provider")
        }
        TlsContextFactory(provider)
    }

    @JvmStatic
    fun newSslContext(keyManagers: Array<KeyManager>?, trustManagers: Array<TrustManager>): SSLContext {
        return factory.newSslContext(keyManagers, trustManagers)
    }

    /**
     * Uses the platform's default trust manager, which honours the app's network security config.
     * Initializing the platform factory with an explicit KeyStore would replace that config,
     * dropping its domain rules and pins.
     */
    @JvmStatic
    fun defaultSocketFactory(): Pair<SSLSocketFactory, X509TrustManager> {
        val trustManagerFactory = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
        trustManagerFactory.init(null as KeyStore?)
        val trustManager = trustManagerFactory.trustManagers.filterIsInstance<X509TrustManager>().first()
        val sslContext = newSslContext(null, arrayOf(trustManager))
        return Pair(sslContext.socketFactory, trustManager)
    }

    @JvmStatic
    fun applyTo(builder: OkHttpClient.Builder): OkHttpClient.Builder {
        val (sslSocketFactory, trustManager) = defaultSocketFactory()
        return builder.sslSocketFactory(sslSocketFactory, trustManager)
    }
}
