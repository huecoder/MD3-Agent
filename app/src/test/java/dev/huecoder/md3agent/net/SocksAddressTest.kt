package dev.huecoder.md3agent.net

import java.net.InetSocketAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SocksAddressTest {
    private fun hostPort(input: String) = (SocksAddress.parse(input)?.address() as? InetSocketAddress)?.let { it.hostString to it.port }

    @Test
    fun `host and port with or without a socks scheme are accepted`() {
        assertEquals("127.0.0.1" to 1080, hostPort("127.0.0.1:1080"))
        assertEquals("proxy.example.com" to 9050, hostPort(" socks5://proxy.example.com:9050/ "))
        assertEquals("h" to 1, hostPort("SOCKS5h://h:1"))
    }

    @Test
    fun `a missing or wrong port is refused`() {
        assertNull(SocksAddress.parse(""))
        assertNull(SocksAddress.parse("proxy.example.com"))
        assertNull(SocksAddress.parse("proxy.example.com:0"))
        assertNull(SocksAddress.parse("proxy.example.com:70000"))
        assertNull(SocksAddress.parse(":1080"))
        assertNull(SocksAddress.parse("a b:1080"))
    }
}
