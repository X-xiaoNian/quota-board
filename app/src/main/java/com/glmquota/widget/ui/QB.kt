package com.glmquota.widget.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glmquota.widget.adapter.SourceRegistry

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

    /**
     * Fluid Glass 字阶（v1.30 · §2）：六档，全部启用 tabular-nums（tnum），
     * 数值滚动时不产生水平抖动。金额符号（¥ / $）建议缩到 70% 字号并基线对齐。
     */
    object Typography {
        val metricHero: TextStyle = TextStyle(
            fontSize = 32.sp,
            lineHeight = 36.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.5).sp,
            fontFeatureSettings = "tnum",
        )
        val metricCard: TextStyle = TextStyle(
            fontSize = 24.sp,
            lineHeight = 28.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = (-0.3).sp,
            fontFeatureSettings = "tnum",
        )
        val metricCompact: TextStyle = TextStyle(
            fontSize = 18.sp,
            lineHeight = 22.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = (-0.2).sp,
            fontFeatureSettings = "tnum",
        )
        val cardTitle: TextStyle = TextStyle(
            fontSize = 15.sp,
            lineHeight = 20.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.sp,
        )
        val body: TextStyle = TextStyle(
            fontSize = 13.sp,
            lineHeight = 18.sp,
            fontWeight = FontWeight.Normal,
            letterSpacing = 0.sp,
        )
        val caption: TextStyle = TextStyle(
            fontSize = 11.sp,
            lineHeight = 14.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.2.sp,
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
        fun fg(sourceId: String): Color =
            Color(SourceRegistry.byId(sourceId)?.brandColor ?: SourceRegistry.GLM.brandColor)

        /** 来源 id → 品牌软底（跟随主题）。 */
        fun soft(sourceId: String, dark: Boolean): Color {
            val spec = SourceRegistry.byId(sourceId) ?: SourceRegistry.GLM
            return Color(if (dark) spec.brandSoftDark else spec.brandSoftLight)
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
