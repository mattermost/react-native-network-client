package com.mattermost.networkclient.interceptors

import okhttp3.Interceptor
import okhttp3.Response
import org.conscrypt.Conscrypt
import java.net.Socket
import java.util.Collections
import java.util.WeakHashMap
import javax.net.ssl.SSLSocket

/**
 * Debug-only network interceptor that logs the TLS key-exchange group negotiated on each new
 * connection made through the bundled Conscrypt provider (e.g. X25519MLKEM768 or X25519).
 */
class TlsGroupLoggingInterceptor(private val log: (String) -> Unit) : Interceptor {
    private val loggedSockets: MutableSet<Socket> =
        Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))

    override fun intercept(chain: Interceptor.Chain): Response {
        val socket = chain.connection()?.socket()
        if (socket is SSLSocket && Conscrypt.isConscrypt(socket) && loggedSockets.add(socket)) {
            log("TLS ${socket.session.protocol} with ${Conscrypt.getGroupName(socket)} for ${chain.request().url.host}")
        }
        return chain.proceed(chain.request())
    }
}
