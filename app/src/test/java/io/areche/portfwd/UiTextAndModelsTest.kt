package io.areche.portfwd

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class UiTextAndModelsTest {
    private val context: Application = ApplicationProvider.getApplicationContext()

    @Test
    fun errorCodesAndFieldErrorsAreMapped() {
        assertTrue(UiText.errorText(context, "auth").contains("credential"))
        assertTrue(UiText.errorText(context, "config", field = "hash").contains("32"))
        assertTrue(UiText.errorText(context, "config", field = "stamp_cost").contains("16"))
        assertTrue(UiText.errorText(context, "shared_instance").contains("Columba"))
        assertTrue(UiText.errorText(context, "low_port").contains("1024"))
    }

    @Test
    fun protocolMismatchRendersParameters() {
        val text = UiText.errorText(
            context,
            "protocol_mismatch",
            params = mapOf("service" to "dns", "protocol" to "udp", "expected" to "tcp"),
        )
        assertTrue(text.contains("dns"))
        assertTrue(text.contains("udp"))
        assertTrue(text.contains("tcp"))
    }

    @Test
    fun unknownErrorKeepsCode() {
        assertTrue(UiText.errorText(context, "something_new").contains("something_new"))
    }

    @Test
    fun stateAndDropReasonsAreTranslated() {
        assertTrue(UiText.stateText(context, "stamping", 8.0).contains("8"))
        assertFalse(UiText.stateText(context, "listening", null).isBlank())
        assertEquals(UiText.s(context, R.string.log_drop_link), UiText.dropReason(context, "link unavailable"))
        assertEquals(UiText.s(context, R.string.log_drop_timeout), UiText.dropReason(context, "open timeout"))
        assertEquals("custom", UiText.dropReason(context, "custom"))
    }

    @Test
    fun eventLinesCoverStructuredEvents() {
        val open = UiText.eventLine(
            context,
            EngineEvent(type = "stream_open", name = "echo", port = 2222),
        )
        assertNotNull(open)
        assertTrue(open!!.contains("echo") && open.contains("2222"))

        val dropped = UiText.eventLine(
            context,
            EngineEvent(
                type = "datagrams_dropped",
                name = "dns",
                count = 3,
                reason = "open timeout",
            ),
        )
        assertNotNull(dropped)
        assertTrue(dropped!!.contains("3") && dropped.contains("dns"))

        val error = UiText.eventLine(
            context,
            EngineEvent(type = "error", code = "auth", message = "backend detail"),
        )
        assertTrue(error!!.contains("credential"))
    }

    @Test
    fun snapshotAndProfileJsonRoundTrip() {
        val json = """
            {
              "snapshot": {
                "transport": {"shared_instance": true, "state": "connected", "port": 37428},
                "session": {
                  "state": "listening", "wanted": true, "link": true,
                  "stamp_cost": 8, "retry_attempt": 0, "retry_in": null,
                  "error_params": {"service": "web", "expected": "tcp"},
                  "forwards": [{"name": "web", "requested_port": 8080, "protocol": "tcp",
                    "public": true, "actual_port": 8080, "streams": 1, "connections": 2,
                    "bytes_in": 10, "bytes_out": 20, "dropped": 0, "degraded": false}]
                },
                "forwards": [],
                "counters": {"streams": 1, "connections": 2, "bytes_in": 10, "bytes_out": 20}
              },
              "events": [
                {"type": "list_result", "ok": true, "services": [{"name": "web", "protocol": "tcp", "auth": false}]},
                {"type": "stream_open", "name": "web", "port": 8080}
              ]
            }
        """.trimIndent()
        val poll = PortfwdJson.decodeFromString<PollResponse>(json)
        assertEquals("listening", poll.snapshot.session.state)
        assertEquals(8.0, poll.snapshot.session.stamp_cost!!, 0.001)
        assertEquals("web", poll.snapshot.session.error_params["service"].toString().trim('"'))
        assertEquals(10L, poll.snapshot.session.forwards.first().bytes_in)
        assertEquals(2, poll.events.size)
        assertFalse(poll.events[0].services!!.first().auth!!)

        val profile = Profile(
            id = "p1",
            label = "Home",
            hash = "ab".repeat(16),
            forwards = listOf(ForwardConfig("echo", 2222, "udp", null)),
            list_password = null,
            identify = true,
            stamp_mode = "cost",
            stamp_cost = 6.0,
        )
        val encoded = PortfwdJson.encodeToString(profile)
        val decoded = PortfwdJson.decodeFromString<Profile>(encoded)
        assertEquals(profile, decoded)
    }

    @Test
    fun bridgeResultParsesErrorsAndValidation() {
        val error = PortfwdJson.decodeFromString<BridgeResult>(
            """{"ok":false,"error":{"code":"config","field":"port","params":{}}}"""
        )
        assertFalse(error.ok)
        assertEquals("port", error.error?.field)

        val config = PortfwdJson.decodeFromString<BridgeResult>(
            """{"ok":true,"hash":"${"ab".repeat(16)}","forwards":[{"name":"web","local_port":8080,"protocol":"tcp","password":null}],"list_password":null}"""
        )
        assertTrue(config.ok)
        assertEquals(8080, config.forwards!!.first().local_port)
    }
}
