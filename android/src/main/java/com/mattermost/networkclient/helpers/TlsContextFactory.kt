package com.mattermost.networkclient.helpers

import org.conscrypt.Conscrypt
import java.security.Provider
import java.security.SecureRandom
import javax.net.ssl.KeyManager
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager

/**
 * Builds SSLContexts on the bundled Conscrypt provider, which offers the post-quantum hybrid
 * X25519MLKEM768 by default regardless of the device's own Conscrypt module. A null provider
 * means the bundled one could not load, in which case the platform provider is used.
 */
internal class TlsContextFactory(val provider: Provider?) {
    fun newSslContext(keyManagers: Array<KeyManager>?, trustManagers: Array<TrustManager>): SSLContext {
        val sslContext = if (provider != null) {
            SSLContext.getInstance(PROTOCOL, provider)
        } else {
            SSLContext.getInstance(PROTOCOL)
        }
        sslContext.init(keyManagers, trustManagers, SecureRandom())
        return sslContext
    }

    companion object {
        private const val PROTOCOL = "TLS"

        fun loadBundledProvider(
            isAvailable: () -> Boolean = Conscrypt::isAvailable,
            newProvider: () -> Provider = Conscrypt::newProvider,
        ): Provider? {
            return try {
                if (isAvailable()) newProvider() else null
            } catch (e: LinkageError) {
                null
            }
        }
    }
}
