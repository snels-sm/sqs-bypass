package io.github.snelssm.sqsbypass

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.security.SecureRandom

object YmqDeploy {

    const val DEFAULT_ENDPOINT = "https://message-queue.api.cloud.yandex.net"
    const val HYBRID_STREAM_PATH = "/rest/stream/"

    fun newHmacKey(): String {
        val bytes = ByteArray(32)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun fillInstallTemplate(template: String, values: Map<String, String>): String =
        values.entries.fold(template) { acc, (key, value) ->
            acc.replace("@@$key@@", value)
        }

    fun installScript(context: Context, values: Map<String, String>): String =
        fillInstallTemplate(
            context.resources.openRawResource(R.raw.ymq_install).bufferedReader().use { it.readText() },
            values
        )

    fun parseMarker(lines: List<String>, marker: String): String? {
        val tag = "=== $marker ==="
        return lines.firstOrNull { it.trimStart().startsWith(tag) }
            ?.substringAfter(tag)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
    }

    fun clientProfile(
        vpsIp: String,
        uuid: String,
        encryption: String,
        up: String,
        down: String,
        region: String,
        endpoint: String,
        accessKey: String,
        secretKey: String
    ): String {
        val ymqSettings = JSONObject()
            .put("up", up)
            .put("down", down)
            .put("region", region)
            .put("accessKey", accessKey)
            .put("secretKey", secretKey)
            .put("provision", "ensure")
        if (endpoint.isNotBlank()) {
            ymqSettings.put("endpoint", endpoint)
        }

        val proxy = JSONObject()
            .put("tag", "proxy")
            .put("protocol", "vless")
            .put(
                "settings",
                JSONObject()
                    .put("address", vpsIp)
                    .put("port", 443)
                    .put("id", uuid)
                    .put("encryption", encryption)
                    .put("flow", "")
            )
            .put(
                "streamSettings",
                JSONObject()
                    .put("network", "ymq")
                    .put("ymqSettings", ymqSettings)
            )

        val direct = JSONObject()
            .put("tag", "direct")
            .put("protocol", "freedom")
            .put("settings", JSONObject())

        val endpointRule = JSONObject()
            .put("type", "field")
            .put("domain", JSONArray(listOf(hostOf(endpoint))))
            .put("outboundTag", "direct")

        val socksIn = JSONObject()
            .put("tag", "socks-in")
            .put("listen", "127.0.0.1")
            .put("port", XrayService.DEFAULT_PROXY_PORT)
            .put("protocol", "socks")
            .put(
                "settings",
                JSONObject()
                    .put("auth", "noauth")
                    .put("udp", true)
            )

        val tunIn = JSONObject()
            .put("tag", "tun")
            .put("protocol", "tun")
            .put(
                "settings",
                JSONObject()
                    .put("mtu", 1500)
                    .put("name", "xray0")
                    .put("userLevel", 8)
            )
            .put(
                "sniffing",
                JSONObject()
                    .put("enabled", true)
                    .put("destOverride", JSONArray(listOf("http", "tls", "quic")))
            )

        return JSONObject()
            .put("log", JSONObject().put("loglevel", "info"))
            .put("dns", JSONObject().put("servers", JSONArray(listOf("8.8.8.8", "1.1.1.1"))))
            .put("inbounds", JSONArray(listOf(socksIn, tunIn)))
            .put("outbounds", JSONArray(listOf(proxy, direct)))
            .put(
                "routing",
                JSONObject()
                    .put("domainStrategy", "IPIfNonMatch")
                    .put("rules", JSONArray(listOf(endpointRule)))
            )
            .toString(2)
    }

    fun hybridClientProfile(
        clientHost: String,
        uuid: String,
        encryption: String,
        queueUrl: String,
        hmacKey: String,
        region: String,
        endpoint: String,
        accessKey: String,
        secretKey: String
    ): String {
        val ymqSettings = JSONObject()
            .put("up", queueUrl)
            .put("hmacKey", hmacKey)
            .put("path", HYBRID_STREAM_PATH)
            .put("provision", "off")
            .put("region", region)
            .put("accessKey", accessKey)
            .put("secretKey", secretKey)
        if (endpoint.isNotBlank()) {
            ymqSettings.put("endpoint", endpoint)
        }

        val proxy = JSONObject()
            .put("tag", "proxy")
            .put("protocol", "vless")
            .put(
                "settings",
                JSONObject()
                    .put("address", clientHost)
                    .put("port", 443)
                    .put("id", uuid)
                    .put("encryption", encryption)
                    .put("flow", "")
            )
            .put(
                "streamSettings",
                JSONObject()
                    .put("network", "ymq")
                    .put("security", "tls")
                    .put(
                        "tlsSettings",
                        JSONObject()
                            .put("serverName", clientHost)
                            .put("fingerprint", "chrome")
                    )
                    .put("ymqSettings", ymqSettings)
            )

        val direct = JSONObject()
            .put("tag", "direct")
            .put("protocol", "freedom")
            .put("settings", JSONObject())

        val endpointRule = JSONObject()
            .put("type", "field")
            .put("domain", JSONArray(listOf(hostOf(endpoint))))
            .put("outboundTag", "direct")

        val socksIn = JSONObject()
            .put("tag", "socks-in")
            .put("listen", "127.0.0.1")
            .put("port", XrayService.DEFAULT_PROXY_PORT)
            .put("protocol", "socks")
            .put(
                "settings",
                JSONObject()
                    .put("auth", "noauth")
                    .put("udp", true)
            )

        val tunIn = JSONObject()
            .put("tag", "tun")
            .put("protocol", "tun")
            .put(
                "settings",
                JSONObject()
                    .put("mtu", 1500)
                    .put("name", "xray0")
                    .put("userLevel", 8)
            )
            .put(
                "sniffing",
                JSONObject()
                    .put("enabled", true)
                    .put("destOverride", JSONArray(listOf("http", "tls", "quic")))
            )

        return JSONObject()
            .put("log", JSONObject().put("loglevel", "info"))
            .put("dns", JSONObject().put("servers", JSONArray(listOf("8.8.8.8", "1.1.1.1"))))
            .put("inbounds", JSONArray(listOf(socksIn, tunIn)))
            .put("outbounds", JSONArray(listOf(proxy, direct)))
            .put(
                "routing",
                JSONObject()
                    .put("domainStrategy", "IPIfNonMatch")
                    .put("rules", JSONArray(listOf(endpointRule)))
            )
            .toString(2)
    }

    fun profileFileName(up: String): String =
        "VPS_ymq_" + up.substringAfterLast('/').replace(Regex("[^A-Za-z0-9_-]"), "_") + ".json"

    fun hostOf(endpoint: String): String {
        val value = endpoint.trim().ifEmpty { DEFAULT_ENDPOINT }
        return try {
            URI(value).host ?: bareHost(value)
        } catch (e: Exception) {
            bareHost(value)
        }
    }

    private fun bareHost(value: String): String =
        value.replace("https://", "").replace("http://", "").split("/")[0]
}
