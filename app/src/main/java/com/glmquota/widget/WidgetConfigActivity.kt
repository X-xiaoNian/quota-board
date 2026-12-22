package com.glmquota.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glmquota.widget.data.MonitorRepository
import com.glmquota.widget.data.WidgetBindingEntity
import com.glmquota.widget.ui.LocalQBColors
import com.glmquota.widget.ui.QB
import com.glmquota.widget.ui.QBMotion
import com.glmquota.widget.ui.QBTheme
import com.glmquota.widget.ui.components.QBBrandBadge
import com.glmquota.widget.ui.components.QBPrimaryButton
import com.glmquota.widget.ui.components.QBSectionCard

/**
 * 小组件配置（v1.20 · 全量 Compose）：
 *  - 勾选监控实例（单选=单卡视图，多选=多列汇总）+ 自动轮换开关；
 *  - 保存即写绑定并立即重绘小组件，无需等待下一轮刷新；
 *  - 沿用 launcher 协议：返回 RESULT_OK 并携带 EXTRA_APPWIDGET_ID。
 */
class WidgetConfigActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        setContent {
            QBTheme {
                ConfigScreen(
                    appWidgetId = appWidgetId,
                    onClose = {
                        val ok = appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID
                        if (ok) {
                            setResult(
                                RESULT_OK,
                                Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId),
                            )
                        }
                        finish()
                        QBMotion.closeWithTransition(this)
                    },
                )
            }
        }
    }
}

@Composable
private fun ConfigScreen(appWidgetId: Int, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val qb = LocalQBColors.current
    val invalid = appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID

    var monitors by remember { mutableStateOf(MonitorRepository.enabledMonitors(ctx)) }
    var selected by rememberSaveable {
        mutableStateOf(
            MonitorRepository.binding(ctx, appWidgetId)?.ids()?.toSet().orEmpty(),
        )
    }
    var autoRotate by rememberSaveable { mutableStateOf(WidgetPrefs.autoRotate(ctx, appWidgetId)) }

    LaunchedEffect(invalid) { if (invalid) onClose() }
    if (invalid) {
        Box(Modifier.fillMaxSize().background(qb.bg))
        return
    }

    fun save() {
        val ids = selected.toList()
        val binding = if (ids.size == 1) {
            WidgetBindingEntity.single(appWidgetId, ids[0])
        } else {
            WidgetBindingEntity.overview(appWidgetId, ids)
        }
        MonitorRepository.saveBinding(ctx, binding)
        WidgetPrefs.setAutoRotate(ctx, appWidgetId, autoRotate)
        RefreshScheduler.ensureScheduled(ctx)
        WidgetUpdater.updateAll(ctx)
        onClose()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(qb.bg)
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = QB.Space.s5),
    ) {
        Spacer(Modifier.height(QB.Space.s3 + QB.Space.s2))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(QB.Radius.small))
                    .background(qb.tile)
                    .clickable { onClose() }
                    .padding(horizontal = QB.Space.s3, vertical = QB.Space.s2),
            ) { Text(stringResource(R.string.action_back), color = qb.muted, fontSize = QB.Type.body) }
            Spacer(Modifier.width(QB.Space.s3))
            Text("添加小组件", color = qb.ink, fontSize = QB.Type.title, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(QB.Space.s4))

        QBSectionCard {
            Text(bindingHint(selected.size), color = qb.muted, fontSize = QB.Type.caption, lineHeight = 17.sp)
        }
        Spacer(Modifier.height(QB.Space.s4))

        QBSectionCard(title = "选择监控") {
            if (monitors.isEmpty()) {
                Text(
                    "还没有启用中的监控，先回到主界面添加一个。",
                    color = qb.muted,
                    fontSize = QB.Type.caption,
                )
            } else {
                monitors.forEach { m ->
                    val picked = m.id in selected
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(QB.Radius.input))
                            .clickable {
                                selected = if (picked) selected - m.id else selected + m.id
                            }
                            .padding(vertical = QB.Space.s2),
                    ) {
                        QBBrandBadge(m.sourceId, size = 32.dp)
                        Spacer(Modifier.width(QB.Space.s3))
                        Column(Modifier.weight(1f)) {
                            Text(m.name, color = qb.ink, fontSize = QB.Type.body)
                            Text(
                                "预警线 ${m.lowThreshold}%",
                                color = qb.caption,
                                fontSize = QB.Type.caption,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(if (picked) qb.btn else Color.Transparent)
                                .border(
                                    width = 1.5.dp,
                                    color = if (picked) qb.btn else qb.stroke,
                                    shape = CircleShape,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (picked) Text("✓", color = qb.btnInk, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(QB.Space.s4))

        QBSectionCard(title = "展示设置") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("自动轮换", color = qb.ink, fontSize = QB.Type.body)
                    Spacer(Modifier.height(2.dp))
                    Text("多选时定时在所选监控之间切换", color = qb.caption, fontSize = QB.Type.caption)
                }
                QBToggle(checked = autoRotate) { autoRotate = it }
            }
        }
        Spacer(Modifier.weight(1f))
        QBPrimaryButton("完成") { save() }
        Spacer(Modifier.height(36.dp))
    }
}

@Composable
private fun QBToggle(checked: Boolean, onChange: (Boolean) -> Unit) {
    val qb = LocalQBColors.current
    val knob by animateDpAsState(if (checked) 22.dp else 2.dp, label = "knob")
    Box(
        modifier = Modifier
            .size(width = 46.dp, height = 26.dp)
            .clip(RoundedCornerShape(13.dp))
            .background(if (checked) qb.btn else qb.tile)
            .clickable { onChange(!checked) },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .offset(x = knob)
                .padding(2.dp)
                .size(22.dp)
                .clip(CircleShape)
                .background(Color.White),
        )
    }
}

private fun bindingHint(count: Int): String = when {
    count <= 0 -> "未选择监控：小组件将显示空状态，保存后随时可以回来调整。"
    count == 1 -> "已选 1 个：小组件将显示所选监控的单卡视图。"
    count == 2 -> "已选 2 个：小组件将以两列并排展示。"
    else -> "已选 $count 个：小组件将以三列并排展示前 3 个所选监控。"
}
