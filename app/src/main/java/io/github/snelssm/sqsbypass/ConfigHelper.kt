package io.github.snelssm.sqsbypass

import org.json.JSONArray
import org.json.JSONObject

data class SocksEndpoint(
    val host: String,
    val port: Int
) {
    fun display(): String = "$host:$port"
}

object ConfigHelper {

    fun prepareForMode(
        configContent: String,
        proxyMode: Boolean,
        proxyPort: Int = XrayService.DEFAULT_PROXY_PORT
    ): Pair<String, SocksEndpoint?> {
        val json = JSONObject(configContent)
        val inbounds = json.optJSONArray("inbounds") ?: JSONArray()
        val protocols = (0 until inbounds.length()).map { inbounds.getJSONObject(it).optString("protocol", "").lowercase() }

        if (!proxyMode) {
            // The core reads the system TUN through an inbound with protocol "tun" (the AAR passes the
            // fd via xray.tun.fd); without one every packet from the VPN interface is blackholed.
            if ("tun" in protocols) return configContent to null
            inbounds.put(systemTunInbound())
            json.put("inbounds", inbounds)
            return json.toString() to null
        }

        val filtered = JSONArray()
        var endpoint: SocksEndpoint? = null
        var hasSocks = false

        for (i in 0 until inbounds.length()) {
            val inbound = inbounds.getJSONObject(i)
            val protocol = inbound.optString("protocol", "").lowercase()
            if (protocol == "tun") continue
            if (protocol == "socks") {
                hasSocks = true
                val host = inbound.optString("listen", "127.0.0.1").ifBlank { "127.0.0.1" }
                inbound.put("listen", host)
                inbound.put("port", proxyPort)
                endpoint = SocksEndpoint(host, proxyPort)
            }
            filtered.put(inbound)
        }

        if (!hasSocks) {
            endpoint = SocksEndpoint("127.0.0.1", proxyPort)
            filtered.put(
                JSONObject().apply {
                    put("tag", "socks-in")
                    put("listen", endpoint.host)
                    put("port", endpoint.port)
                    put("protocol", "socks")
                    put("settings", JSONObject().apply {
                        put("auth", "noauth")
                        put("udp", true)
                    })
                }
            )
        }

        json.put("inbounds", filtered)
        return json.toString() to endpoint
    }

    private fun systemTunInbound(): JSONObject =
        JSONObject().apply {
            put("tag", "tun")
            put("protocol", "tun")
            put(
                "settings",
                JSONObject().apply {
                    put("mtu", 1500)
                    put("name", "xray0")
                    put("userLevel", 8)
                }
            )
            put(
                "sniffing",
                JSONObject().apply {
                    put("enabled", true)
                    put("destOverride", JSONArray(listOf("http", "tls", "quic")))
                }
            )
        }
}

object ProfileNames {
    fun display(fileName: String): String = fileName.removeSuffix(".json")
}

object ProfileTransport {
    fun label(configJson: String): String {
        return try {
            val outbounds = JSONObject(configJson).optJSONArray("outbounds")
            val outbound = if (outbounds != null && outbounds.length() > 0) outbounds.getJSONObject(0) else JSONObject()
            val protocol = outbound.optString("protocol", "")
            if (protocol == "fedarisha") {
                "S3"
            } else {
                val network = outbound.optJSONObject("streamSettings")?.optString("network", "") ?: ""
                if (!network.isNullOrBlank()) network.uppercase() else protocol.uppercase()
            }
        } catch (e: Exception) {
            "?"
        }
    }
}
