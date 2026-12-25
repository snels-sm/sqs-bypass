package io.github.snelssm.sqsbypass

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LogFormatterTest {

    private fun parse(line: String): LogEntry? {
        val entries = LogFormatter.parseUserFriendly(listOf(line), errorsOnly = false)
        return entries.singleOrNull()
    }

    @Test
    fun loopbackOnlyLineMapsToHttpsError() {
        val entry = parse(
            "2026/12/25 10:00:01 [Error] transport/internet/ymq: ymq: a plain http download stream is allowed to loopback only (http://1.2.3.4/down)"
        )
        assertEquals(LogLevel.ERROR, entry!!.level)
        assertEquals("Гибридному клиенту нужен https: укажите домен с сертификатом, а не IP", entry.message)
    }

    @Test
    fun downloadGetReturnedStatusMapsToServerError() {
        val entry = parse(
            "2026/12/25 10:00:02 [Warning] transport/internet/ymq: ymq: download GET to https://cdn.example.com/down returned status 404 Not Found"
        )
        assertEquals(LogLevel.ERROR, entry!!.level)
        assertEquals("Сервер ответил на запрос download-стрима ошибкой — проверьте путь и hmacKey", entry.message)
    }

    @Test
    fun downloadGetFailedMapsToStreamOpenError() {
        val entry = parse(
            "2026/12/25 10:00:03 [Warning] transport/internet/ymq: ymq: download GET to https://cdn.example.com/down failed: dial tcp: i/o timeout"
        )
        assertEquals(LogLevel.ERROR, entry!!.level)
        assertEquals("Не удалось открыть download-стрим — проверьте домен, CDN и сертификат", entry.message)
    }

    @Test
    fun stalledStreamMapsToRestartWarning() {
        val entry = parse(
            "2026/12/25 10:00:04 [Warning] transport/internet/ymq: ymq: download stream stalled for conn c1, restarting"
        )
        assertEquals(LogLevel.WARNING, entry!!.level)
        assertEquals("Download-стрим затих — соединение перезапущено", entry.message)
    }

    @Test
    fun synResentMapsToInfo() {
        val entry = parse(
            "2026/12/25 10:00:05 [Info] transport/internet/ymq: ymq: SYN resent for conn c1 (attempt 2)"
        )
        assertEquals(LogLevel.INFO, entry!!.level)
        assertEquals("SYN отправлен повторно — ждём ответ сервера", entry.message)
    }

    @Test
    fun nonYmqDebugLineIsStillSkipped() {
        val entries = LogFormatter.parseUserFriendly(
            listOf("2026/12/25 10:00:06 [Debug] transport/internet/tcp: dialing tcp:1.2.3.4:443"),
            errorsOnly = false
        )
        assertTrue(entries.isEmpty())
    }

    @Test
    fun downloadGetFailedWithTransportReadErrorWinsOverPairRule() {
        val entry = parse(
            "2026/12/25 10:00:00 [Error] transport/internet/ymq: ymq: download GET to https://x/rest/stream/t failed. net/http: Transport failed to read from server: unexpected EOF"
        )
        assertEquals(LogLevel.ERROR, entry!!.level)
        assertEquals("Не удалось открыть download-стрим — проверьте домен, CDN и сертификат", entry.message)
    }

    @Test
    fun unmatchedYmqLineFallsThroughToGenericRules() {
        // A ymq line matching no specific hybrid rule must not produce an entry:
        // it contains no [Error]/[Warning] marker and no generic rule match.
        val entries = LogFormatter.parseUserFriendly(
            listOf("2026/12/25 10:00:07 [Info] transport/internet/ymq: ymq: poller tick processed 3 messages"),
            errorsOnly = false
        )
        assertTrue(entries.isEmpty())
    }
}
