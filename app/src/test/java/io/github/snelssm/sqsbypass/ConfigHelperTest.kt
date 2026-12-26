package io.github.snelssm.sqsbypass

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class ConfigHelperTest {

    private val desktopProfile = """
        {
          "log": {"loglevel": "info"},
          "inbounds": [
            {"tag": "socks-in", "listen": "127.0.0.1", "port": 1080, "protocol": "socks", "settings": {"auth": "noauth", "udp": false}},
            {"tag": "http-in", "listen": "127.0.0.1", "port": 1081, "protocol": "http", "settings": {}}
          ],
          "outbounds": [
            {
              "tag": "proxy", "protocol": "vless",
              "settings": {"address": "127.0.0.1", "port": 443, "id": "u", "encryption": "mlkem768x25519plus.native.0rtt.x", "flow": ""},
              "streamSettings": {"network": "ymq", "ymqSettings": {"up": "https://q/up", "down": "https://q/down", "region": "ru-central1", "accessKey": "a", "secretKey": "b"}}
            }
          ]
        }
    """.trimIndent()

    private val wizardProfile = """
        {
          "inbounds": [
            {"tag": "socks-in", "listen": "127.0.0.1", "port": 10808, "protocol": "socks", "settings": {"auth": "noauth", "udp": true}},
            {"tag": "tun", "protocol": "tun", "settings": {"mtu": 1500, "name": "xray0", "userLevel": 8}}
          ],
          "outbounds": [{"tag": "proxy", "protocol": "vless"}]
        }
    """.trimIndent()

    private fun inbounds(config: String): List<JSONObject> {
        val array = JSONObject(config).getJSONArray("inbounds")
        return (0 until array.length()).map(array::getJSONObject)
    }

    @Test
    fun vpnModeInjectsTunIntoAProfileWithoutOne() {
        val (config, endpoint) = ConfigHelper.prepareForMode(desktopProfile, proxyMode = false)

        assertNull(endpoint)
        val list = inbounds(config)
        assertEquals(listOf("socks", "http", "tun"), list.map { it.getString("protocol") })
        val tun = list.last()
        assertEquals(1500, tun.getJSONObject("settings").getInt("mtu"))
        assertEquals(true, tun.getJSONObject("sniffing").getBoolean("enabled"))
    }

    @Test
    fun vpnModeKeepsAProfileWithItsOwnTunUntouched() {
        val (config, _) = ConfigHelper.prepareForMode(wizardProfile, proxyMode = false)

        assertSame(wizardProfile, config)
    }

    @Test
    fun proxyModeDropsTunAndMovesSocksToTheAppPort() {
        val (config, endpoint) = ConfigHelper.prepareForMode(wizardProfile, proxyMode = true, proxyPort = 10808)

        assertEquals("127.0.0.1:10808", endpoint?.display())
        val list = inbounds(config)
        assertEquals(listOf("socks"), list.map { it.getString("protocol") })
        assertEquals(10808, list.single().getInt("port"))
    }
}
