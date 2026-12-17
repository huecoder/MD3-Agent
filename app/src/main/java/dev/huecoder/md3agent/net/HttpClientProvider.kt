package dev.huecoder.md3agent.net

import android.util.Log
import dev.huecoder.md3agent.data.settings.NetworkSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import okhttp3.OkHttpClient
import okhttp3.dnsoverhttps.DnsOverHttps
import java.util.concurrent.TimeUnit

class HttpClientProvider(networkSettings: Flow<NetworkSettings>, scope: CoroutineScope) {
    private val systemClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .writeTimeout(WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

    val client: StateFlow<OkHttpClient> = networkSettings
        .map(::buildClient)
        .stateIn(scope, SharingStarted.Eagerly, systemClient)

    fun current(): OkHttpClient = client.value

    private fun buildClient(settings: NetworkSettings): OkHttpClient {
        val baseClient = proxied(settings)
        if (!settings.dohEnabled) return baseClient
        val dohUrl = DohUrl.parse(settings.dohUrl)
        if (dohUrl == null) {
            Log.w(TAG, "DoH is enabled but '${settings.dohUrl}' is not a valid URL, using system DNS")
            return baseClient
        }
        val dns = DnsOverHttps.Builder()
            .client(baseClient)
            .url(dohUrl)
            .includeIPv6(true)
            .build()
        return baseClient.newBuilder().dns(dns).build()
    }

    private fun proxied(settings: NetworkSettings): OkHttpClient {
        if (!settings.proxyEnabled) return systemClient
        val proxy = SocksAddress.parse(settings.proxyAddress)
        if (proxy == null) {
            Log.w(TAG, "SOCKS proxy is enabled but '${settings.proxyAddress}' is not host:port, connecting directly")
            return systemClient
        }
        return systemClient.newBuilder().proxy(proxy).build()
    }

    private companion object {
        const val TAG = "HttpClientProvider"
        const val CONNECT_TIMEOUT_SECONDS = 20L
        const val READ_TIMEOUT_SECONDS = 180L
        const val WRITE_TIMEOUT_SECONDS = 60L
    }
}
