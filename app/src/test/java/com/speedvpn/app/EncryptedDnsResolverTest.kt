package com.speedvpn.app

import java.io.IOException
import java.net.InetAddress
import org.junit.Assert.assertEquals
import org.junit.Test

class EncryptedDnsResolverTest {
    private val ipv4 = InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))
    private val ipv6 = InetAddress.getByAddress(ByteArray(16).apply { this[15] = 1 })

    @Test fun keepsAWhenAaaaFails() {
        assertEquals(listOf(ipv4), collectDnsAnswers(true) {
            if (it == 1) listOf(ipv4, ipv4) else throw IOException("AAAA timeout")
        })
    }

    @Test fun checksAaaaWhenAFails() {
        assertEquals(listOf(ipv6), collectDnsAnswers(true) {
            if (it == 28) listOf(ipv6) else throw IOException("A timeout")
        })
    }

    @Test fun skipsAaaaInV4OnlyMode() {
        val queries = mutableListOf<Int>()
        assertEquals(listOf(ipv4), collectDnsAnswers(false) {
            queries += it
            listOf(ipv4)
        })
        assertEquals(listOf(1), queries)
    }

    @Test(expected = IOException::class) fun rejectsEmptyAnswers() {
        collectDnsAnswers(true) { emptyList() }
    }
}
