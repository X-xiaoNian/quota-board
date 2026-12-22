package com.glmquota.widget

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glmquota.widget.adapter.AdapterResult
import com.glmquota.widget.adapter.MonitorAdapterRegistry
import com.glmquota.widget.data.MetricType
import com.glmquota.widget.data.MonitorDatabase
import com.glmquota.widget.data.MonitorRepository
import com.glmquota.widget.data.MonitorSnapshotEntity
import com.glmquota.widget.data.MonitorTrendEntity
import com.glmquota.widget.data.RefreshEngine
import com.glmquota.widget.ui.LocalQBColors
import com.glmquota.widget.ui.QBTheme
import kotlin.math.floor

/**
 * 添加监控 · 三步引导（M1 §3.2，Compose）：
 *  1 选择平台（能力标签卡片）→ 2 粘贴 Key（剪贴板提取 / 实时格式校验 / 验证预览）→ 3 命名与预警（保存）。
 *
 * 规则：验证 ≠ 保存；验证成功即写入首帧快照（保存后无需阻塞等待刷新）；
 * 预警线默认 = 余额型取当前余额 20%（向下取整，最低 1）/ 额度型 20%。
 */
class AddMonitorActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            QBTheme {
                AddWizardScreen(onDone = { finish() })
            }
        }
    }
}

// ── 来源描述（本地固定两项；SourceRegistry 归 M4 §4.1） ──────────────────────

private class SourceSpec(
    val id: String,
    val title: String,
    val metricLine: String,
    val typeLabel: String,
    val keyRegex: Regex,
    val keyPlaceholder: String,
    val consoleUrl: String,
    val consoleLabel: String,
)

private val SPECS = listOf(
    SourceSpec(
        id = QuotaSourceCatalog.GLM,
        title = "智谱 GLM",
        metricLine = "5 小时窗口 · 每周窗口",
        typeLabel = "额度型",
        keyRegex = Regex("^[0-9a-fA-F]{32}\\.[A-Za-z0-9]{16}$"),
        keyPlaceholder = "粘贴 32 位 ID.secret 格式的 API Key",
        consoleUrl = "https://open.bigmodel.cn/usercenter/proj-mgmt/apikeys",
        consoleLabel = "open.bigmodel.cn → API Keys",
    ),
    SourceSpec(
        id = QuotaSourceCatalog.DEEPSEEK,
        title = "DeepSeek",
        metricLine = "账户余额 · 赠送余额",
        typeLabel = "余额型",
        keyRegex = Regex("^sk-[A-Za-z0-9]{20,}$"),
        keyPlaceholder = "粘贴 sk- 开头的 API Key",
        consoleUrl = "https://platform.deepseek.com/api_keys",
        consoleLabel = "platform.deepseek.com → API Keys",
    ),
)

private fun specOf(id: String): SourceSpec = SPECS.firstOrNull { it.id == id } ?: SPECS.first()

// ── 状态 ────────────────────────────────────────────────────────────────────

private class WizardState {
    var step by mutableStateOf(1)
    var sourceId by mutableStateOf(QuotaSourceCatalog.GLM)
    var key by mutableStateOf("")
    var keyVisible by mutableStateOf(false)
    var host by mutableStateOf("")
    var showAdvanced by mutableStateOf(false)
    var verifying by mutableStateOf(false)
    var verifyFail by mutableStateOf<String?>(null)
    var preview by mutableStateOf<AdapterResult.Success?>(null)
    var name by mutableStateOf("")
    var threshold by mutableStateOf("")
    var saving by mutableStateOf(false)
}

// ── 屏幕 ────────────────────────────────────────────────────────────────────

@Composable
private fun AddWizardScreen(onDone: () -> Unit) {
    val ctx = LocalContext.current
    val st = remember { WizardState() }
    val qb = LocalQBColors.current

    BackHandler(enabled = st.step > 1) { st.step -= 1 }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(qb.bg)
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp),
    ) {
        Spacer(Modifier.height(12.dp))
        WizardHeader(st, onBack = { if (st.step > 1) st.step -= 1 else onDone() })
        Spacer(Modifier.height(16.dp))

        Crossfade(targetState = st.step, label = "wizard-step") { step ->
            when (step) {
                1 -> StepPlatform(st)
                2 -> StepKey(st)
                else -> StepConfirm(st, ctx, onDone)
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun WizardHeader(st: WizardState, onBack: () -> Unit) {
    val qb = LocalQBColors.current
    val titles = listOf("选择平台", "粘贴 Key", "命名与预警")
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(qb.tile)
                .clickable { onBack() }
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) { Text("‹ 返回", color = qb.muted, fontSize = 14.sp) }
        Spacer(Modifier.width(14.dp))
        Text(titles[st.step - 1], color = qb.ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.weight(1f))
        repeat(3) { i ->
            val active = i + 1 == st.step
            Box(
                modifier = Modifier
                    .padding(start = 6.dp)
                    .width(if (active) 20.dp else 8.dp)
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (active) qb.btn else qb.tile),
            )
        }
    }
}

// ── Step 1：平台卡片 ────────────────────────────────────────────────────────

@Composable
private fun StepPlatform(st: WizardState) {
    val qb = LocalQBColors.current
    Column {
        Card {
            Text("选择平台", color = qb.ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(12.dp))
            SPECS.forEach { spec ->
                PlatformCard(spec, selected = spec.id == st.sourceId) { st.sourceId = spec.id }
                Spacer(Modifier.height(10.dp))
            }
        }
        Spacer(Modifier.height(18.dp))
        PrimaryButton("下一步：粘贴 Key", enabled = true) { st.step = 2 }
    }
}

@Composable
private fun PlatformCard(spec: SourceSpec, selected: Boolean, onSelect: () -> Unit) {
    val qb = LocalQBColors.current
    val border = if (selected) qb.btn else qb.stroke
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) qb.surface else qb.tile)
            .border(width = 1.5.dp, color = border, shape = RoundedCornerShape(14.dp))
            .clickable { onSelect() }
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (selected) "◉" else "○",
                color = if (selected) qb.success else qb.muted,
                fontSize = 16.sp,
            )
            Spacer(Modifier.width(8.dp))
            Text(spec.title, color = qb.ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(qb.tile)
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            ) { Text("✓ ${spec.typeLabel}", color = qb.muted, fontSize = 12.sp) }
        }
        Spacer(Modifier.height(6.dp))
        Text(spec.metricLine, color = qb.muted, fontSize = 13.sp)
    }
}

// ── Step 2：粘贴 Key + 验证预览 ─────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StepKey(st: WizardState) {
    val qb = LocalQBColors.current
    val ctx = LocalContext.current
    val spec = specOf(st.sourceId)
    val adapter = MonitorAdapterRegistry.require(st.sourceId)
    val formatOk = spec.keyRegex.matches(st.key.trim())

    Column {
        Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("粘贴 ${spec.title} API Key", color = qb.ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
                Text(
                    "打开 ↗",
                    color = qb.brand,
                    fontSize = 13.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(spec.consoleUrl)))
                        }
                        .padding(4.dp),
                )
            }
            Spacer(Modifier.height(4.dp))
            Text("在 ${spec.consoleLabel} 创建；仅用于本机读取额度", color = qb.muted, fontSize = 12.sp)
            Spacer(Modifier.height(12.dp))

            OutlinedTextField(
                value = st.key,
                onValueChange = { st.key = it; st.verifyFail = null; st.preview = null },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(spec.keyPlaceholder, color = qb.caption, fontSize = 13.sp) },
                visualTransformation =
                    if (st.keyVisible) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = qb.btn,
                    unfocusedBorderColor = qb.stroke,
                    focusedContainerColor = qb.inputBg,
                    unfocusedContainerColor = qb.inputBg,
                    cursorColor = qb.btn,
                    focusedTextColor = qb.ink,
                    unfocusedTextColor = qb.ink,
                ),
                trailingIcon = {
                    Text(
                        if (st.keyVisible) "隐藏" else "显示",
                        color = qb.brand,
                        fontSize = 13.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { st.keyVisible = !st.keyVisible }
                            .padding(horizontal = 8.dp),
                    )
                },
            )
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when {
                        st.key.isBlank() -> "支持直接粘贴，自动提取 Key 片段"
                        formatOk -> "✓ 格式正确"
                        else -> "格式不符：应为 ${spec.keyPlaceholder}"
                    },
                    color = when {
                        st.key.isBlank() -> qb.caption
                        formatOk -> qb.success
                        else -> qb.err
                    },
                    fontSize = 12.sp,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    "粘贴",
                    color = qb.brand,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { pasteKey(ctx, spec, st) }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }

            // 高级：仅支持自定义 Host 的来源显示（GLM 国际版填 api.z.ai）
            if (adapter.supportsCustomHost()) {
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (st.showAdvanced) "▾ 高级：API Host" else "▸ 高级：API Host",
                        color = qb.muted,
                        fontSize = 13.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { st.showAdvanced = !st.showAdvanced }
                            .padding(vertical = 4.dp),
                    )
                }
                if (st.showAdvanced) {
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = st.host,
                        onValueChange = { st.host = it; st.verifyFail = null; st.preview = null },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text(adapter.defaultHost(), color = qb.caption, fontSize = 13.sp) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = qb.btn,
                            unfocusedBorderColor = qb.stroke,
                            focusedContainerColor = qb.inputBg,
                            unfocusedContainerColor = qb.inputBg,
                            cursorColor = qb.btn,
                            focusedTextColor = qb.ink,
                            unfocusedTextColor = qb.ink,
                        ),
                    )
                    Spacer(Modifier.height(4.dp))
                    Text("GLM 国际版填 api.z.ai；留空使用默认地址", color = qb.caption, fontSize = 12.sp)
                }
            }

            st.verifyFail?.let { msg ->
                Spacer(Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(qb.errSoft)
                        .padding(10.dp),
                ) { Text(msg, color = qb.err, fontSize = 12.sp) }
            }

            st.preview?.let { succ ->
                Spacer(Modifier.height(12.dp))
                PreviewCard(succ, spec)
            }

            Spacer(Modifier.height(14.dp))
            val canVerify = formatOk && !st.verifying
            PrimaryButton(
                when {
                    st.verifying -> "正在验证…"
                    st.preview != null -> "继续：命名与预警"
                    else -> "验证并继续"
                },
                enabled = canVerify,
            ) {
                if (st.preview != null) {
                    st.step = 3
                } else {
                    verify(ctx, st, adapter)
                }
            }
        }
    }
}

private fun pasteKey(ctx: Context, spec: SourceSpec, st: WizardState) {
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    val raw = cm?.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
    val extracted = spec.keyRegex.find(raw)?.value ?: raw.trim()
    if (extracted.isNotBlank()) {
        st.key = extracted
        st.verifyFail = null
        st.preview = null
    }
}

private fun verify(ctx: Context, st: WizardState, adapter: com.glmquota.widget.adapter.MonitorAdapter) {
    st.verifying = true
    st.verifyFail = null
    val key = st.key.trim()
    val host = st.host.trim().ifBlank { adapter.defaultHost() }
    Thread {
        val result = adapter.fetch(key, host)
        ctx.postMessage {
            st.verifying = false
            when (result) {
                is AdapterResult.Success -> {
                    st.preview = result
                    // 预警线默认：余额型 = 当前余额 20%（向下取整，最低 1）；额度型 20%
                    val balance = result.metrics.firstOrNull { it.id == "balance_main" }?.currentValue ?: 0.0
                    st.threshold = if (adapter.supportsCustomHost()) "20"
                    else floor(balance * 0.2).toInt().coerceAtLeast(1).toString()
                }
                is AdapterResult.Failure -> st.verifyFail = friendlyError(result, host)
            }
        }
    }.start()
}

/** 错误分类可执行文案（§3.2）：AUTH → 重检查 Key；RATE → 稍后再试；NETWORK → 主机不可达。 */
private fun friendlyError(f: AdapterResult.Failure, host: String): String = when (f.kind) {
    "AUTH" -> "Key 无效：确认已复制完整且未撤销。${f.message}"
    "RATE" -> "请求过于频繁，请 30 秒后重试。"
    "NETWORK" -> "无法连接 $host，请检查网络后重试。"
    "HTTP" -> "服务异常（${f.message}），请稍后重试。"
    else -> f.message
}

private fun android.content.Context.postMessage(block: () -> Unit) {
    val h = android.os.Handler(android.os.Looper.getMainLooper())
    h.post(block)
}

@Composable
private fun PreviewCard(succ: AdapterResult.Success, spec: SourceSpec) {
    val qb = LocalQBColors.current
    val unavailable = succ.level.contains("已停用")
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(qb.successSoft)
            .padding(12.dp),
    ) {
        Text("✓ 验证通过", color = qb.success, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(8.dp))
        succ.metrics.forEach { m ->
            Row(modifier = Modifier.padding(vertical = 2.dp)) {
                Text(m.label, color = qb.ink, fontSize = 13.sp)
                Spacer(Modifier.weight(1f))
                Text(
                    when (m.type) {
                        MetricType.AMOUNT ->
                            com.glmquota.widget.QuotaFormat.moneyUnit(m.unit, m.currentValue)
                        else -> com.glmquota.widget.QuotaFormat.number(m.currentValue.toLong())
                    },
                    color = qb.ink,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            if (unavailable) "账户状态：已停用" else "账户状态：可用",
            color = if (unavailable) qb.err else qb.success,
            fontSize = 12.sp,
        )
    }
}

// ── Step 3：命名与预警 ──────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StepConfirm(st: WizardState, ctx: Context, onDone: () -> Unit) {
    val qb = LocalQBColors.current
    val spec = specOf(st.sourceId)
    val adapter = MonitorAdapterRegistry.require(st.sourceId)
    val isAmount = !adapter.supportsCustomHost() // DeepSeek = 余额型（金额）；GLM = 额度型（%）
    val defaultName = remember(st.sourceId) { MonitorRepository.defaultName(ctx, st.sourceId) }

    Column {
        Card {
            Text("实例名称", color = qb.ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = st.name,
                onValueChange = { st.name = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(defaultName, color = qb.caption, fontSize = 13.sp) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = qb.btn,
                    unfocusedBorderColor = qb.stroke,
                    focusedContainerColor = qb.inputBg,
                    unfocusedContainerColor = qb.inputBg,
                    cursorColor = qb.btn,
                    focusedTextColor = qb.ink,
                    unfocusedTextColor = qb.ink,
                ),
            )
            Spacer(Modifier.height(16.dp))
            Text(
                if (isAmount) "预警线（¥）" else "低量阈值（%）",
                color = qb.ink,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = st.threshold,
                onValueChange = { st.threshold = it.filter { ch -> ch.isDigit() }.take(5) },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(if (isAmount) "10" else "20", color = qb.caption, fontSize = 13.sp) },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = qb.btn,
                    unfocusedBorderColor = qb.stroke,
                    focusedContainerColor = qb.inputBg,
                    unfocusedContainerColor = qb.inputBg,
                    cursorColor = qb.btn,
                    focusedTextColor = qb.ink,
                    unfocusedTextColor = qb.ink,
                ),
            )
            Spacer(Modifier.height(6.dp))
            if (isAmount && st.preview != null) {
                val balance =
                    st.preview?.metrics?.firstOrNull { it.id == "balance_main" }?.currentValue ?: 0.0
                val pct: Int = if (balance > 0) {
                    ((st.threshold.toIntOrNull() ?: 0) / balance * 100).toInt()
                } else {
                    0
                }
                Text(
                    "≈ 当前余额的 " + (if (pct >= 1) "$pct%" else "<1%") + " · 低于此值标红并通知",
                    color = qb.muted,
                    fontSize = 12.sp,
                )
            } else {
                Text("低于该百分比标红并通知", color = qb.muted, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.height(18.dp))
        PrimaryButton(if (st.saving) "正在创建…" else "保存并完成", enabled = !st.saving) {
            saveAndFinish(ctx, st, onDone)
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "保存后立即显示刚验证的余额，后台自动补一次刷新",
            color = qb.caption,
            fontSize = 12.sp,
        )
    }
}

private fun saveAndFinish(ctx: Context, st: WizardState, onDone: () -> Unit) {
    if (st.saving) return
    st.saving = true
    val adapter = MonitorAdapterRegistry.require(st.sourceId)
    val key = st.key.trim()
    val host = st.host.trim().ifBlank { adapter.defaultHost() }
    val fallbackThreshold = if (adapter.supportsCustomHost()) 20 else 1
    val threshold = st.threshold.toIntOrNull()?.coerceIn(1, 10000) ?: fallbackThreshold

    val entity = MonitorRepository.createMonitor(
        ctx, st.sourceId, st.name, key, host, threshold,
    )

    // 验证 ≠ 保存：预览数据即首帧快照（§3.2），并补一条趋势种子供燃尽估算
    st.preview?.let { succ ->
        try {
            val now = System.currentTimeMillis()
            MonitorDatabase.dao(ctx).upsertSnapshot(
                MonitorSnapshotEntity.of(entity.id, succ.level, succ.metrics, now),
            )
            succ.metrics.firstOrNull { it.id == "balance_main" }?.let { m ->
                MonitorDatabase.dao(ctx).insertTrend(
                    MonitorTrendEntity(monitorId = entity.id, time = now, pct = m.remainingPercent?.toInt(), value = m.currentValue),
                )
            }
        } catch (_: Throwable) {
            // 快照种子失败不阻塞创建；下次刷新会补齐
        }
    }

    // 后台补一次刷新（更新小组件 + 校准快照），不阻塞返回
    Thread { RefreshEngine.manualRefreshOne(ctx, entity.id) }.start()
    onDone()
}

// ── 通用组件 ────────────────────────────────────────────────────────────────

@Composable
private fun Card(content: @Composable () -> Unit) {
    val qb = LocalQBColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(qb.surface)
            .padding(16.dp),
    ) { content() }
}

@Composable
private fun PrimaryButton(text: String, enabled: Boolean, onClick: () -> Unit) {
    val qb = LocalQBColors.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (enabled) qb.btn else qb.tile)
            .clickable(enabled = enabled) { onClick() },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            color = if (enabled) qb.btnInk else qb.muted,
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}
