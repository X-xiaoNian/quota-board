package com.glmquota.widget.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * 配置备份（1.31 · 数据管理）：导出 / 导入「监控实例配置」的纯逻辑。
 *
 * 安全红线（§1 P6）：导出只写白名单字段 sourceId / name / host / lowThreshold / enabled，
 * **永不包含 API Key**（apiKeyEnc 永远不出现在 JSON 里）。
 */
object ConfigBackup {

    const val SCHEMA = "quota-board/config"
    const val VERSION = 1

    /** 一条可备份的实例配置（不含 Key）。 */
    data class Draft(
        val sourceId: String,
        val name: String,
        val host: String,
        val lowThreshold: Int = 20,
        val enabled: Boolean = true,
        /** 非密钥扩展配置 JSON（Phase 1 服务器监控起携带；旧版本导入端自动忽略未知键）。 */
        val metaJson: String = "",
    )

    /** 导入结果：成功条数 / 跳过条数（未知来源、同来源同名重复）。 */
    data class ImportOutcome(val added: Int, val skipped: Int)

    /** 序列化为带 schema / version / exportedAt 的 JSON 文本。 */
    fun encode(drafts: List<Draft>, exportedAt: Long): String {
        val arr = JSONArray()
        drafts.forEach { d ->
            arr.put(
                JSONObject()
                    .put("sourceId", d.sourceId)
                    .put("name", d.name)
                    .put("host", d.host)
                    .put("lowThreshold", d.lowThreshold)
                    .put("enabled", d.enabled)
                    .put("metaJson", d.metaJson)
            )
        }
        return JSONObject()
            .put("schema", SCHEMA)
            .put("version", VERSION)
            .put("exportedAt", exportedAt)
            .put("monitors", arr)
            .toString(2)
    }

    /**
     * 解析备份文本。schema / 版本 / 结构不符 → IllegalArgumentException（消息可直接展示）。
     * 缺省可选字段走默认值；sourceId 为空的条目直接跳过。
     */
    fun decode(text: String): List<Draft> {
        val root = try {
            JSONObject(text)
        } catch (t: Throwable) {
            throw IllegalArgumentException("不是有效的 JSON 配置")
        }
        if (root.optString("schema") != SCHEMA) throw IllegalArgumentException("不是余量看板的配置文件")
        val version = root.optInt("version", 0)
        if (version <= 0) throw IllegalArgumentException("缺少配置版本号")
        if (version > VERSION) throw IllegalArgumentException("配置来自更新的版本，请先升级应用")
        val arr = root.optJSONArray("monitors") ?: throw IllegalArgumentException("缺少 monitors 列表")
        val out = ArrayList<Draft>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val sourceId = o.optString("sourceId", "").trim()
            if (sourceId.isEmpty()) continue
            out += Draft(
                sourceId = sourceId,
                name = o.optString("name", "").trim(),
                host = o.optString("host", "").trim(),
                lowThreshold = o.optInt("lowThreshold", 20).coerceIn(1, 10000),
                enabled = o.optBoolean("enabled", true),
                metaJson = o.optString("metaJson", ""),
            )
        }
        return out
    }
}
