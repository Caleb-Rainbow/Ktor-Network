package com.util.ktor.config

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ServerUrlTest {
    @Test fun `supports address port and prefix combinations`() {
        val cases = listOf(
            Triple("https://aa.com", "3823", "/stage-api") to "https://aa.com:3823/stage-api",
            Triple("https://aa.com/stage-api", "3823", "") to "https://aa.com:3823/stage-api",
            Triple("https://aa.com/stage-api", "", "") to "https://aa.com/stage-api",
            Triple("https://aa.com:3823/stage-api", "", "") to "https://aa.com:3823/stage-api",
            Triple("https://aa.com:8080/stage-api/", "3823", " /stage-api/ ") to "https://aa.com:3823/stage-api",
            Triple("http://192.168.1.1/", "8080", "stage-api/") to "http://192.168.1.1:8080/stage-api",
            Triple("https://aa.com", "", "") to "https://aa.com",
            Triple("http://aa.com", "", "") to "http://aa.com",
            Triple("aa.com/stage-api", "3823", "") to "http://aa.com:3823/stage-api",
            Triple("https:aa.com/stage-api\\", " 3823 ", "") to "https://aa.com:3823/stage-api",
            Triple("https://aa.com/gateway", "", "/stage-api") to "https://aa.com/gateway/stage-api",
            Triple("http://[::1]/stage-api", "3823", "") to "http://[::1]:3823/stage-api"
        )
        cases.forEach { (input, expected) ->
            assertEquals(expected, ServerUrl.baseUrl(input.first, input.second, input.third), input.toString())
        }
    }

    @Test fun `rejects malformed ports and non path prefixes`() {
        listOf("abc", "0", "65536", "-1").forEach { port ->
            assertFailsWith<IllegalArgumentException> { ServerUrl.baseUrl("https://aa.com/stage-api", port) }
        }
        listOf("https://other.com", "/stage-api?x=1", "/stage-api#login").forEach { prefix ->
            assertFailsWith<IllegalArgumentException> { ServerUrl.baseUrl("https://aa.com", "", prefix) }
        }
        listOf("", "https://", "https://aa.com?x=1", "ftp://aa.com").forEach { address ->
            assertFailsWith<IllegalArgumentException> { ServerUrl.baseUrl(address) }
        }
    }

    @Test fun `joins endpoints without dropping or repeating prefix and preserves encoding`() {
        val base = "https://aa.com:3823/stage-api"
        listOf("/api/login", "api/login", "/stage-api/api/login").forEach {
            assertEquals("$base/api/login", ServerUrl.resolve(base, it))
        }
        assertEquals("$base/api/%E6%99%A8%E6%A3%80?size=20", ServerUrl.resolve(base, "/api/%E6%99%A8%E6%A3%80?size=20"))
        assertEquals("$base/stage-api-v2/login", ServerUrl.resolve(base, "/stage-api-v2/login"))
        assertEquals("https://other.com/login", ServerUrl.resolve(base, "https://other.com/login"))
    }
}
