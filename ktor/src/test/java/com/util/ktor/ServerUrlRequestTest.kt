package com.util.ktor

import com.util.ktor.config.NetworkConfigProvider
import com.util.ktor.data.login.LoginRepository
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Test
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ServerUrlRequestTest {
    private class Config : NetworkConfigProvider {
        override var serverAddress = "https://aa.com"
        override var serverPort = "3823"
        override var serverPathPrefix = "/stage-api"
        override var token = ""
        override val tenant = ""
        override val username = "admin"
        override val password = "test"
        override val deviceNumber = "device"
        override var loginPath = "/api/login"
        override val uploadFilePath = "/api/upload"
        override val checkUpdatePath = "/api/version"
        override val heartBeatPath = "/api/heartbeat"
        override val bucketName = "test"
        override val getLogoPath = "/api/logo"
        override fun onNewTokenReceived(token: String, tenant: String?, officeId: Int?) { this.token = token }
    }
    private val json = Json { ignoreUnknownKeys = true }
    private val headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())

    @Test fun `relative API paths keep prefix and query while absolute URLs stay independent`() = runTest {
        val urls = mutableListOf<String>()
        val config = Config()
        val engine = MockEngine { request ->
            urls += request.url.toString()
            respond("{}", headers = headers)
        }
        HttpClient(engine) { installPlugins(config, json) }.use { client ->
            client.get("/api/users") { parameter("page", 2) }
            client.get("api/heartbeat")
            client.get("/stage-api/api/users")
            client.get("https://other.com/files/photo.jpg")
            client.get("http://aa.com:9090/standalone")
        }
        assertEquals(listOf(
            "https://aa.com:3823/stage-api/api/users?page=2",
            "https://aa.com:3823/stage-api/api/heartbeat",
            "https://aa.com:3823/stage-api/api/users",
            "https://other.com/files/photo.jpg",
            "http://aa.com:9090/standalone"
        ), urls)
    }

    @Test fun `same client reads updated settings and keeps path embedded in old addresses`() = runTest {
        val config = Config()
        val urls = mutableListOf<String>()
        val engine = MockEngine { request -> urls += request.url.toString(); respond("{}", headers = headers) }
        HttpClient(engine) { installPlugins(config, json) }.use { client ->
            client.get("/api/users")
            config.serverAddress = "https://bb.com/stage-api/"
            config.serverPort = ""
            config.serverPathPrefix = ""
            client.get("/api/users")
            config.serverAddress = "http://bb.com:9090/stage-api"
            client.get("/api/users")
        }
        assertEquals(listOf("https://aa.com:3823/stage-api/api/users", "https://bb.com/stage-api/api/users",
            "http://bb.com:9090/stage-api/api/users"), urls)
    }

    @Test fun `connection verification uses entered base rather than saved server`() = runTest {
        val config = Config().apply { serverPathPrefix = "/old-api"; token = "old-token" }
        val engine = MockEngine { request ->
            assertEquals("https://new.com:444/stage-api/api/login", request.url.toString())
            assertEquals(null, request.headers[HttpHeaders.Authorization])
            respond("""{"code":200,"data":{"token":"new-token"}}""", headers = headers)
        }
        HttpClient(engine) { installPlugins(config, json) }.use { client ->
            val repo = LoginRepository(HttpUtil(client, json, config), json, config)
            assertTrue(repo.passwordLogin("https://new.com:444/stage-api/", "admin", "test", "device").isSuccess())
        }
    }

    @Test fun `token refresh posts to prefixed login without bearer token`() = runTest {
        val config = Config().apply { token = "expired" }
        val urls = mutableListOf<String>()
        val engine = MockEngine { request ->
            urls += request.url.toString()
            when {
                request.url.encodedPath.endsWith("/api/login") -> {
                    assertEquals(null, request.headers[HttpHeaders.Authorization])
                    respond("""{"code":200,"msg":"ok","data":{"token":"fresh"}}""", headers = headers)
                }
                request.headers[HttpHeaders.Authorization] == "Bearer fresh" -> respond("{}", headers = headers)
                else -> respond("{}", HttpStatusCode.Unauthorized, headersOf(
                    HttpHeaders.ContentType to listOf(ContentType.Application.Json.toString()),
                    HttpHeaders.WWWAuthenticate to listOf("Bearer realm=\"Access to protected resources\"")
                ))
            }
        }
        HttpClient(engine) { installPlugins(config, json) }.use { client ->
            assertEquals(HttpStatusCode.OK, client.get("/api/users").status)
        }
        assertEquals("fresh", config.token)
        assertTrue("https://aa.com:3823/stage-api/api/login" in urls)
    }

    @Test fun `multipart upload uses same base and keeps multipart content type`() = runTest {
        val config = Config()
        val file = File.createTempFile("server-prefix", ".txt").apply { writeText("sample") }
        val engine = MockEngine { request ->
            assertEquals("https://aa.com:3823/stage-api/api/upload?bucketName=test", request.url.toString())
            assertTrue(request.body.contentType.toString().startsWith("multipart/form-data"))
            assertTrue(request.body.toByteArray().isNotEmpty())
            respond("""{"code":200,"msg":"ok","data":{"url":"photo.jpg"}}""", headers = headers)
        }
        try {
            HttpClient(engine) { installPlugins(config, json) }.use { client ->
                assertTrue(HttpUtil(client, json, config).uploadFile(file).isSuccess())
            }
        } finally { file.delete() }
    }
}
