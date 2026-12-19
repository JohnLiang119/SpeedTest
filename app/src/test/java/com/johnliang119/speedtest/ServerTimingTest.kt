package com.johnliang119.speedtest

import com.johnliang119.speedtest.core.ServerTiming
import com.johnliang119.speedtest.core.Trace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ServerTimingTest {
    // 2026-12 於台灣行動網路、TPE 機房實測的 header 原文
    private val edgeWorker = "cfSpeedEdge;dur=9, cfSpeedWorker;dur=32"
    private val l4 = "cfL4;desc=\"?proto=TCP&rtt=40559&min_rtt=30799&rtt_var=11503&sent=4&recv=4&lost=0&retrans=0&sent_bytes=3040&recv_bytes=595&delivery_rate=72811&cwnd=254&unsent_bytes=0&cid=0&ts=29&x=0\""

    @Test fun 解析兩個Server_Timing_header() {
        val m = ServerTiming.parse(listOf(edgeWorker, l4))
        assertEquals(listOf("cfSpeedEdge", "cfSpeedWorker", "cfL4"), m.map { it.name })
        assertEquals(41.0, ServerTiming.serverTimeMs(m)!!, 1e-9)
        assertEquals(40.559, ServerTiming.tcpRttMs(m)!!, 1e-9)
    }

    @Test fun header名稱大小寫不拘() {
        val headers: Map<String?, List<String>> = mapOf(
            null to listOf("HTTP/1.1 200 OK"),
            "Server-Timing" to listOf(edgeWorker),
            "server-timing" to listOf(l4),
            "Content-Length" to listOf("0"),
        )
        val m = ServerTiming.parseHeaders(headers)
        assertEquals(3, m.size)
        assertEquals(41.0, ServerTiming.serverTimeMs(m)!!, 1e-9)
    }

    @Test fun 延遲為TTFB減伺服器時間() {
        val m = ServerTiming.parse(listOf(edgeWorker, l4))
        assertEquals(92.0 - 41.0, ServerTiming.latencyMs(92.0, m), 1e-9)
    }

    @Test fun 扣完至少1ms() {
        val m = ServerTiming.parse(listOf(edgeWorker))
        assertEquals(1.0, ServerTiming.latencyMs(30.0, m), 1e-9)
    }

    @Test fun 缺欄位時用原始TTFB() {
        val m = ServerTiming.parse(listOf(l4))
        assertNull(ServerTiming.serverTimeMs(m))
        assertEquals(120.0, ServerTiming.latencyMs(120.0, m), 1e-9)
        assertEquals(120.0, ServerTiming.latencyMs(120.0, emptyList()), 1e-9)
    }

    @Test fun 大小寫與空白容錯_單一header合併() {
        val m = ServerTiming.parse(listOf("  CFSPEEDEDGE ; DUR=10.5 ,cfspeedworker;dur=\"20\";desc=\"a,b;c\" , , junk"))
        assertEquals(30.5, ServerTiming.serverTimeMs(m)!!, 1e-9)
        assertEquals("a,b;c", m[1].desc)
    }

    @Test fun 解析trace() {
        val t = Trace.parse("fl=123\nh=speed.cloudflare.com\nip=27.51.96.75\nts=1.2\ncolo=TPE\nloc=TW\n")
        assertEquals("27.51.96.75", t["ip"])
        assertEquals("TPE", t["colo"])
        assertEquals("TW", t["loc"])
    }
}
