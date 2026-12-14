package io.areche.portfwd

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class StringsParityTest {
    private fun resourceFile(path: String): File {
        val candidates = listOf(
            File(path),
            File("app/$path"),
            File("../app/$path"),
        )
        return candidates.firstOrNull { it.isFile }
            ?: error("cannot find $path from ${File("").absolutePath}")
    }

    private fun parse(path: String): Map<String, String> {
        val document = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(resourceFile(path))
        val nodes = document.getElementsByTagName("string")
        val result = LinkedHashMap<String, String>()
        for (index in 0 until nodes.length) {
            val element = nodes.item(index) as Element
            result[element.getAttribute("name")] = element.textContent
        }
        return result
    }

    private fun placeholders(text: String): List<String> =
        Regex("""%[0-9]+\${'$'}s""").findAll(text).map { it.value }.sorted().toList()

    @Test
    fun englishAndSpanishHaveMatchingKeysAndPlaceholders() {
        val english = parse("src/main/res/values/strings.xml")
        val spanish = parse("src/main/res/values-es/strings.xml")
        assertTrue("english strings should not be empty", english.isNotEmpty())
        assertEquals(english.keys, spanish.keys)
        for (key in english.keys) {
            assertEquals(
                "placeholder mismatch for $key",
                placeholders(english.getValue(key)),
                placeholders(spanish.getValue(key)),
            )
        }
    }

    @Test
    fun requiredUiKeysExistInBothLanguages() {
        val english = parse("src/main/res/values/strings.xml")
        val required = listOf(
            "app_name",
            "connect_actions_connect",
            "connect_identity_title",
            "connect_stamp_mode_auto",
            "session_state_listening",
            "session_notification_listening",
            "notification_channel_name",
            "settings_language_es",
            "error_stamp_cost",
        )
        for (key in required) {
            assertTrue("missing key $key", english.containsKey(key))
        }
    }
}
