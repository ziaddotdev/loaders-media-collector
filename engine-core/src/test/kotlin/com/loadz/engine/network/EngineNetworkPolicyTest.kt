package com.loadz.engine.network

import com.loadz.engine.process.YtDlpRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EngineNetworkPolicyTest {

  @Test
  fun `an untouched install adds nothing to the command line`() {
    val request = YtDlpRequest("https://example.com/v")
      .withNetworkPolicy(EngineNetworkPolicy.OFF, download = true)
    assertEquals(listOf("https://example.com/v"), request.arguments)
  }

  @Test
  fun `a proxy goes on every request and the speed limit only on a download`() {
    val policy = EngineNetworkPolicy(proxyUrl = "socks5://127.0.0.1:1080", limitRateKbps = 512)

    val download = YtDlpRequest("https://example.com/v")
      .withNetworkPolicy(policy, download = true)
    assertEquals(
      listOf("--proxy", "socks5://127.0.0.1:1080", "--limit-rate", "512K", "https://example.com/v"),
      download.arguments,
    )

    // Extraction asks for metadata, not bytes: capping it would only make the format list slow.
    val extract = YtDlpRequest("https://example.com/v")
      .withNetworkPolicy(policy, download = false)
    assertEquals(
      listOf("--proxy", "socks5://127.0.0.1:1080", "https://example.com/v"),
      extract.arguments,
    )
  }

  @Test
  fun `a speed limit without a proxy still applies`() {
    val policy = EngineNetworkPolicy(limitRateKbps = 2000)
    val request = YtDlpRequest("u").withNetworkPolicy(policy, download = true)
    assertEquals(listOf("--limit-rate", "2000K", "u"), request.arguments)
  }

  @Test
  fun `a proxy without a speed limit leaves the rate alone`() {
    val policy = EngineNetworkPolicy(proxyUrl = "http://10.0.0.2:3128")
    val request = YtDlpRequest("u").withNetworkPolicy(policy, download = true)
    assertEquals(listOf("--proxy", "http://10.0.0.2:3128", "u"), request.arguments)
  }

  @Test
  fun `a proxy address is accepted in the forms people type`() {
    assertEquals("http://127.0.0.1:8080", ProxyUrl.normalize("127.0.0.1:8080"))
    assertEquals("http://127.0.0.1:8080", ProxyUrl.normalize("  http://127.0.0.1:8080  "))
    assertEquals("socks5://proxy.local:1080", ProxyUrl.normalize("socks5://proxy.local:1080"))
    assertEquals("socks5h://proxy.local:1080", ProxyUrl.normalize("SOCKS5H://proxy.local:1080"))
    assertEquals("http://user:pass@proxy.local:8080", ProxyUrl.normalize("user:pass@proxy.local:8080"))
  }

  @Test
  fun `anything that is not a proxy address is refused`() {
    assertNull(ProxyUrl.normalize(null))
    assertNull(ProxyUrl.normalize(""))
    assertNull(ProxyUrl.normalize("   "))
    assertNull(ProxyUrl.normalize("proxy.local"))
    assertNull(ProxyUrl.normalize("http://proxy.local"))
    assertNull(ProxyUrl.normalize("http://proxy.local:0"))
    assertNull(ProxyUrl.normalize("http://proxy.local:99999"))
    assertNull(ProxyUrl.normalize("ftp://proxy.local:21"))
    assertNull(ProxyUrl.normalize("http://proxy local:8080"))
  }
}
