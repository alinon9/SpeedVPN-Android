package com.speedvpn.app

import android.net.Network
import android.system.Os
import android.system.OsConstants
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.net.SocketException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.SocketFactory

class EncryptedDnsResolver(
    network: Network,
    protect: (Socket) -> Boolean,
    private val dnsIpv4Only: Boolean,
) {
    companion object {
        private const val DOH_HOST = "cloudflare-dns.com"
        private val dohUrl = "https://$DOH_HOST/dns-query".toHttpUrl()
        private val dohAddress = InetAddress.getByAddress(byteArrayOf(1, 1, 1, 1))
    }

    private val client = OkHttpClient.Builder()
        .dns(object : Dns {
            override fun lookup(hostname: String): List<InetAddress> {
                if (hostname != DOH_HOST) throw UnknownHostException(hostname)
                return listOf(dohAddress)
            }
        })
        .proxy(Proxy.NO_PROXY)
        .socketFactory(ProtectedNetworkSocketFactory(network, protect))
        .followRedirects(false)
        .retryOnConnectionFailure(false)
        .build()

    fun resolve(host: String, budgetMs: Long): List<InetAddress> {
        require(host.isNotBlank()) { "empty host" }
        parseNumericAddress(host)?.let { return listOf(it) }
        val deadlineNs = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(budgetMs)
        return collectDnsAnswers(!dnsIpv4Only) { type ->
            val remainingMs = TimeUnit.NANOSECONDS.toMillis(deadlineNs - System.nanoTime())
            if (remainingMs <= 0) throw IOException("Encrypted DNS deadline exceeded")
            val perQueryBudget = if (type == 1 && !dnsIpv4Only) (budgetMs / 2).coerceAtLeast(1) else budgetMs
            query(host, type, minOf(remainingMs, perQueryBudget))
        }
    }

    private fun query(host: String, type: Int, timeoutMs: Long): List<InetAddress> {
        val url = dohUrl.newBuilder()
            .addQueryParameter("name", host)
            .addQueryParameter("type", if (type == 1) "A" else "AAAA")
            .build()
        val request = Request.Builder().url(url).header("Accept", "application/dns-json").build()
        val call = client.newCall(request)
        call.timeout().timeout(timeoutMs, TimeUnit.MILLISECONDS)
        return call.execute().use { response ->
            if (!response.isSuccessful) throw IOException("DoH HTTP ${response.code}")
            val json = try {
                JSONObject(response.body?.string().orEmpty())
            } catch (e: JSONException) {
                throw IOException("Invalid DoH response", e)
            }
            val status = json.optInt("Status", -1)
            if (status != 0) throw IOException("DoH DNS status $status")
            val answers = json.optJSONArray("Answer") ?: return@use emptyList()
            buildList {
                for (i in 0 until answers.length()) {
                    val answer = answers.optJSONObject(i) ?: continue
                    if (answer.optInt("type", -1) != type) continue
                    val address = parseNumericAddress(answer.optString("data")) ?: continue
                    if (address.address.size == if (type == 1) 4 else 16) add(address)
                }
            }
        }
    }

    // inet_pton accepts address literals only; it never falls through to OS DNS.
    private fun parseNumericAddress(value: String): InetAddress? = when {
        ':' in value -> Os.inet_pton(OsConstants.AF_INET6, value)
        '.' in value -> Os.inet_pton(OsConstants.AF_INET, value)
        else -> null
    }

    private class ProtectedNetworkSocketFactory(
        private val network: Network,
        private val protect: (Socket) -> Boolean,
    ) : SocketFactory() {
        private inline fun protectedSocket(configure: Socket.() -> Unit = {}): Socket {
            val socket = Socket()
            try {
                network.bindSocket(socket)
                if (!protect(socket)) throw SocketException("DNS socket protection failed")
                socket.configure()
                return socket
            } catch (failure: Exception) {
                runCatching { socket.close() }
                throw failure
            }
        }

        override fun createSocket(): Socket = protectedSocket()
        override fun createSocket(host: String, port: Int): Socket = protectedSocket {
            connect(InetSocketAddress(host, port))
        }
        override fun createSocket(host: String, port: Int, localHost: InetAddress, localPort: Int): Socket = protectedSocket {
            bind(InetSocketAddress(localHost, localPort))
            connect(InetSocketAddress(host, port))
        }
        override fun createSocket(host: InetAddress, port: Int): Socket = protectedSocket {
            connect(InetSocketAddress(host, port))
        }
        override fun createSocket(address: InetAddress, port: Int, localAddress: InetAddress, localPort: Int): Socket = protectedSocket {
            bind(InetSocketAddress(localAddress, localPort))
            connect(InetSocketAddress(address, port))
        }
    }
}

internal fun collectDnsAnswers(includeAaaa: Boolean, query: (Int) -> List<InetAddress>): List<InetAddress> {
    val results = mutableListOf<InetAddress>()
    val errors = mutableListOf<IOException>()
    for (type in if (includeAaaa) listOf(1, 28) else listOf(1)) {
        try {
            results.addAll(query(type))
        } catch (e: IOException) {
            errors.add(e)
        }
    }
    if (results.isEmpty()) {
        val error = IOException("Encrypted DNS returned no usable address")
        errors.forEach(error::addSuppressed)
        throw error
    }
    return results.distinctBy { it.hostAddress }
}
