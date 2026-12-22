package com.glmquota.widget.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glmquota.widget.QuotaSourceCatalog

/**
 * QB 设计 token 层（M2 §2.1 正典）。
 *
 * 间距 / 圆角 / 字号与 res/values/dimens.xml 的 radius_* · space_* · text_* 一一对应：
 * Compose 页面一律读 QB.*，View 页与小组件的 dimens.xml 在其迁移完成前保持同值同步。
 * 六态语义色经 QBColors.stateTone(state) 取用；来源品牌色集中在本文件的 QB.Brand。
 */

object QB {

    /** 间距标尺：space_1..space_6。 */
    object Space {
        val s1: Dp = 4.dp
        val s2: Dp = 8.dp
        val s3: Dp = 12.dp
        val s4: Dp = 16.dp
        val s5: Dp = 20.dp
        val s6: Dp = 24.dp
    }

    /** 圆角标尺：radius_small / button / input / card / xl。 */
    object Radius {
        val small: Dp = 8.dp
        val button: Dp = 12.dp
        val input: Dp = 12.dp
        val card: Dp = 16.dp
        val xl: Dp = 20.dp
    }

    /** 字阶：text_display / title / section / body / caption。 */
    object Type {
        val display: TextUnit = 32.sp
        val title: TextUnit = 22.sp
        val section: TextUnit = 16.sp
        val body: TextUnit = 14.sp
        val caption: TextUnit = 12.sp

        /** 数值一律 tabular-nums（QBMetricRow / QBStatTile / 详情数字）。 */
        fun numeric(size: TextUnit): TextStyle = TextStyle(
            fontSize = size,
            fontFeatureSettings = "tnum",
        )
    }

    /** 来源品牌色：徽标圆底与品牌强调，深浅主题同值（饱和色两版皆清晰）。 */
    object Brand {
        val glm: Color = Color(0xFF4266F5)
        val deepseek: Color = Color(0xFF4D6BFE)

        val glmSoftLight: Color = Color(0xFFEAEFFF)
        val glmSoftDark: Color = Color(0xFF223046)
        val deepseekSoftLight: Color = Color(0xFFEAF0FF)
        val deepseekSoftDark: Color = Color(0xFF242E4A)

        /** 来源 id → 品牌主色；未知来源回退 GLM 蓝。 */
        fun fg(sourceId: String): Color = when (sourceId) {
            QuotaSourceCatalog.DEEPSEEK -> deepseek
            else -> glm
        }

        /** 来源 id → 品牌软底（跟随主题）。 */
        fun soft(sourceId: String, dark: Boolean): Color = when (sourceId) {
            QuotaSourceCatalog.DEEPSEEK -> if (dark) deepseekSoftDark else deepseekSoftLight
            else -> if (dark) glmSoftDark else glmSoftLight
        }
    }
}

/** 监控状态六态（§2.2 状态机：ok / low / warn / debt / fail / running）。 */
enum class QBState { OK, LOW, WARN, DEBT, FAIL, RUNNING }

/** 六态语气：前景（文字/图标）、软底（胶囊背景）、描边（ring，自动 = fg @ 35%）。 */
data class QBStateTone(
    val fg: Color,
    val soft: Color,
    val ring: Color,
)

/**
 * 状态 → 语气映射（QBColors 已含 debt/fail/runSoft）：
 * ok=绿 · low=琥珀 · warn=红 · debt=深红 · fail=灰红 · running=柔绿实时。
 */
fun QBColors.stateTone(state: QBState): QBStateTone {
    val fg: Color
    val soft: Color
    when (state) {
        QBState.OK -> { fg = success; soft = successSoft }
        QBState.LOW -> { fg = warn; soft = warnSoft }
        QBState.WARN -> { fg = err; soft = errSoft }
        QBState.DEBT -> { fg = debt; soft = debtSoft }
        QBState.FAIL -> { fg = fail; soft = failSoft }
        QBState.RUNNING -> { fg = btn; soft = runSoft }
    }
    return QBStateTone(fg = fg, soft = soft, ring = fg.copy(alpha = 0.35f))
}
