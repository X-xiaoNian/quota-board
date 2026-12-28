package com.glmquota.widget

import com.glmquota.widget.data.ConfigBackup
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ConfigBackupTest {

    private val drafts = listOf(
        ConfigBackup.Draft("deepseek", "DeepSeek 开放平台", "api.deepseek.com", 20, true),
        ConfigBackup.Draft("glm", "GLM 主力", "open.bigmodel.cn", 35, false),
    )

    @Test
    fun roundTripKeepsOrderAndFields() {
        val text = ConfigBackup.encode(drafts, 1_700_000_000_000L)
        assertEquals(drafts, ConfigBackup.decode(text))
    }

    @Test
    fun exportJsonHasNoApiKeyFields() {
        val text = ConfigBackup.encode(drafts, 0L)
        assertFalse(text.contains("apiKey", ignoreCase = true))
        assertFalse(text.contains("apiKeyEnc"))
        val first = JSONObject(text).getJSONArray("monitors").getJSONObject(0)
        assertEquals(
            setOf("sourceId", "name", "host", "lowThreshold", "enabled", "metaJson"),
            first.keySet(),
        )
        assertEquals(ConfigBackup.SCHEMA, JSONObject(text).getString("schema"))
        assertEquals(ConfigBackup.VERSION, JSONObject(text).getInt("version"))
    }

    @Test
    fun roundTripKeepsMetaJson() {
        val withMeta = listOf(
            ConfigBackup.Draft(
                "server_agent",
                "web-01",
                "http://192.168.1.10:9090",
                80,
                true,
                metaJson = """{"vendor":"aliyun"}""",
            ),
        )
        assertEquals(withMeta, ConfigBackup.decode(ConfigBackup.encode(withMeta, 0L)))
    }

    @Test
    fun decodeRejectsWrongSchema() {
        expectInvalid("""{"schema":"other","version":1,"monitors":[]}""")
    }

    @Test
    fun decodeRejectsNewerVersion() {
        expectInvalid("""{"schema":"quota-board/config","version":2,"monitors":[]}""")
    }

    @Test
    fun decodeRejectsInvalidJson() {
        expectInvalid("not a json")
    }

    @Test
    fun decodeDefaultsMissingOptionalFields() {
        val list = ConfigBackup.decode("""{"schema":"quota-board/config","version":1,"monitors":[{"sourceId":"glm"}]}""")
        assertEquals(1, list.size)
        assertEquals(ConfigBackup.Draft("glm", "", "", 20, true), list[0])
    }

    @Test
    fun decodeSkipsBlankSourceId() {
        val list = ConfigBackup.decode(
            """{"schema":"quota-board/config","version":1,"monitors":[{"sourceId":" "},{"sourceId":"glm","name":"A"}]}"""
        )
        assertEquals(1, list.size)
        assertEquals("glm", list[0].sourceId)
    }

    @Test
    fun decodeClampsThreshold() {
        val list = ConfigBackup.decode(
            """{"schema":"quota-board/config","version":1,"monitors":[{"sourceId":"glm","lowThreshold":999999},{"sourceId":"glm","lowThreshold":0}]}"""
        )
        assertEquals(10000, list[0].lowThreshold)
        assertEquals(1, list[1].lowThreshold)
    }

    private fun expectInvalid(text: String) {
        try {
            ConfigBackup.decode(text)
            fail("expected IllegalArgumentException")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.isNotEmpty())
        }
    }
}
