package dev.huecoder.md3agent.net

import java.net.InetSocketAddress
import java.net.Proxy

object SocksAddress {
    private val schemes = listOf("socks5h://", "socks5://", "socks://")

    fun parse(input: String): Proxy? {
        var text = input.trim()
        schemes.firstOrNull { text.startsWith(it, ignoreCase = true) }?.let { text = text.substring(it.length) }
        text = text.trimEnd('/')
        val colon = text.lastIndexOf(':')
        if (colon <= 0) return null
        val host = text.substring(0, colon)
        val port = text.substring(colon + 1).toIntOrNull() ?: return null
        if (port !in 1..65535 || host.any { it.isWhitespace() || it == '/' }) return null
        return Proxy(Proxy.Type.SOCKS, InetSocketAddress.createUnresolved(host, port))
    }
}
