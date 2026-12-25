package io.github.snelssm.sqsbypass

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YmqDeployTest {

    private fun hybridProfile(endpoint: String): JSONObject =
        JSONObject(
            YmqDeploy.hybridClientProfile(
                clientHost = System.getenv("YMQ_TEST_HOST") ?: "cdn.example.com",
                uuid = System.getenv("YMQ_TEST_UUID") ?: "0f6bd441-6d6d-4d0a-a5ba-3d6f2f8f6b21",
                encryption = System.getenv("YMQ_TEST_ENC")
                    ?: "vless-ymq-ns-15-key-9b74c9893c1e0544031855df2ec55ba764b26bd6ec1a493ba9f41f37dc84d339",
                queueUrl = "https://yds.serverless.yandexcloud.net/queue/up",
                hmacKey = System.getenv("YMQ_TEST_HMAC") ?: YmqDeploy.newHmacKey(),
                region = "ru-central1",
                endpoint = endpoint,
                accessKey = "a",
                secretKey = "b"
            )
        )

    @Test
    fun hybridProfileHasTheShapeTheCoreRequires() {
        val withEndpoint = hybridProfile("https://yds.serverless.yandexcloud.net/queue/up")
        val proxy = withEndpoint.getJSONArray("outbounds").getJSONObject(0)
        val ymq = proxy.getJSONObject("streamSettings").getJSONObject("ymqSettings")

        assertFalse(proxy.getJSONObject("streamSettings").getJSONObject("ymqSettings").has("down"))
        assertEquals("off", ymq.getString("provision"))
        assertEquals("/rest/stream/", ymq.getString("path"))
        assertEquals("https://yds.serverless.yandexcloud.net/queue/up", ymq.getString("up"))
        assertTrue(ymq.getString("hmacKey").isNotEmpty())
        assertEquals("cdn.example.com", proxy.getJSONObject("settings").getString("address"))
        assertEquals("ymq", proxy.getJSONObject("streamSettings").getString("network"))
        val tls = proxy.getJSONObject("streamSettings").getJSONObject("tlsSettings")
        assertEquals("tls", proxy.getJSONObject("streamSettings").getString("security"))
        assertEquals("cdn.example.com", tls.getString("serverName"))
        assertEquals("chrome", tls.getString("fingerprint"))
        assertEquals(
            "yds.serverless.yandexcloud.net",
            withEndpoint.getJSONObject("routing").getJSONArray("rules").getJSONObject(0)
                .getJSONArray("domain").getString(0)
        )
        assertEquals("direct", withEndpoint.getJSONObject("routing").getJSONArray("rules")
            .getJSONObject(0).getString("outboundTag"))

        val noEndpoint = hybridProfile("")
        assertFalse(
            noEndpoint.getJSONArray("outbounds").getJSONObject(0)
                .getJSONObject("streamSettings").getJSONObject("ymqSettings").has("endpoint")
        )
        val given = hybridProfile("https://endpoint.example.com/q")
        assertEquals(
            "https://endpoint.example.com/q",
            given.getJSONArray("outbounds").getJSONObject(0)
                .getJSONObject("streamSettings").getJSONObject("ymqSettings").getString("endpoint")
        )

        System.getenv("YMQ_PROFILE_DUMP")?.let { path ->
            java.io.File(path).writeText(withEndpoint.toString(2))
        }
    }

    @Test
    fun newHmacKeyIs64HexAndUnique() {
        val a = YmqDeploy.newHmacKey()
        val b = YmqDeploy.newHmacKey()
        assertTrue(a.matches(Regex("^[0-9a-f]{64}$")))
        assertTrue(b.matches(Regex("^[0-9a-f]{64}$")))
        assertNotEquals(a, b)
    }

    @Test
    fun parseMarkerReadsTheValueAndIgnoresGarbage() {
        val lines = listOf(
            "Installing xray...",
            "=== VLESS_ENCRYPTION === vless-ymq-ns-15-key-abc",
            "=== MARKER === noise",
            "done"
        )
        assertEquals("vless-ymq-ns-15-key-abc", YmqDeploy.parseMarker(lines, "VLESS_ENCRYPTION"))

        val empty = listOf("=== VLESS_ENCRYPTION ===", "=== VLESS_ENCRYPTION === x")
        assertNull(YmqDeploy.parseMarker(empty, "VLESS_ENCRYPTION"))
        assertNull(YmqDeploy.parseMarker(lines, "NO_SUCH_MARKER"))
        assertNull(YmqDeploy.parseMarker(listOf("noise === VLESS_ENCRYPTION === value"), "VLESS_ENCRYPTION"))
    }

    @Test
    fun parseMarkerReadsTheRecordedHybridRun() {
        // Redacted console output of a real hybrid deployment (todo 13, docker stand): the marker
        // lines keep their shape, the secrets are placeholders
        val fixture = javaClass.getResourceAsStream("/fixture-hybrid.out")!!.bufferedReader().use { it.readText() }
        val lines = fixture.lines()

        // The script accepts the poller line only when it ends in /<queue name>, so the URL handed to
        // the phone must resolve to the queue the script waited for
        val queueName = Regex("Ожидание URL очереди (\\S+) ").find(fixture)!!.groupValues[1]
        val queueUrl = YmqDeploy.parseMarker(lines, "QUEUE_URL")
        assertNotNull(queueUrl)
        assertTrue(queueUrl!!.startsWith("https://message-queue.api.cloud.yandex.net/"))
        assertTrue(queueUrl.endsWith("/$queueName"))

        assertNotNull(YmqDeploy.parseMarker(lines, "VLESS_ENCRYPTION"))
        assertNotNull(YmqDeploy.parseMarker(lines, "VLESS_UUID"))
        // Bare markers: the success line and the hint block carry nothing after the tag
        assertNull(YmqDeploy.parseMarker(lines, "DEPLOYMENT_SUCCESS"))
        assertNull(YmqDeploy.parseMarker(lines, "PROXY_HINT"))
        assertNull(YmqDeploy.parseMarker(lines, "NO_SUCH_MARKER"))

        // The PROXY_HINT block the wizard shows: five lines between its marker and the success marker
        val hintStart = lines.indexOf("=== PROXY_HINT ===")
        val successIndex = lines.indexOf("=== DEPLOYMENT_SUCCESS ===")
        assertEquals(5, successIndex - hintStart - 1)
        assertTrue(lines[hintStart + 1].startsWith("Caddy"))
    }

    @Test
    fun fillInstallTemplateReplacesEveryPlaceholder() {
        val template = listOf(
            "a=@@VLESS_UUID@@",
            "b=@@YMQ_MODE@@",
            "c=@@QUEUE_UP@@",
            "d=@@QUEUE_DOWN@@",
            "e=@@HMAC_KEY@@",
            "f=@@REGION@@",
            "g=@@ENDPOINT@@",
            "h=@@ACCESS_KEY@@",
            "i=@@SECRET_KEY@@"
        ).joinToString("\n")
        val values = mapOf(
            "VLESS_UUID" to "VALUE-VLESS_UUID", "YMQ_MODE" to "VALUE-YMQ_MODE",
            "QUEUE_UP" to "VALUE-QUEUE_UP", "QUEUE_DOWN" to "VALUE-QUEUE_DOWN",
            "HMAC_KEY" to "VALUE-HMAC_KEY", "REGION" to "VALUE-REGION",
            "ENDPOINT" to "VALUE-ENDPOINT", "ACCESS_KEY" to "VALUE-ACCESS_KEY",
            "SECRET_KEY" to "VALUE-SECRET_KEY"
        )
        val expected = listOf(
            "a=VALUE-VLESS_UUID",
            "b=VALUE-YMQ_MODE",
            "c=VALUE-QUEUE_UP",
            "d=VALUE-QUEUE_DOWN",
            "e=VALUE-HMAC_KEY",
            "f=VALUE-REGION",
            "g=VALUE-ENDPOINT",
            "h=VALUE-ACCESS_KEY",
            "i=VALUE-SECRET_KEY"
        ).joinToString("\n")
        assertEquals(expected, YmqDeploy.fillInstallTemplate(template, values))
        assertFalse(YmqDeploy.fillInstallTemplate(template, values).contains("@@"))

        val partialExpected = expected.replace("e=VALUE-HMAC_KEY", "e=@@HMAC_KEY@@")
        assertEquals(partialExpected, YmqDeploy.fillInstallTemplate(template, values - "HMAC_KEY"))
    }
}
