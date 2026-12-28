package com.glmquota.widget

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.animateDpAsState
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.glmquota.widget.adapter.AdapterResult
import com.glmquota.widget.adapter.Capability
import com.glmquota.widget.adapter.MonitorAdapter
import com.glmquota.widget.adapter.MonitorAdapterRegistry
import com.glmquota.widget.adapter.SourceCategory
import com.glmquota.widget.adapter.SourceRegistry
import com.glmquota.widget.adapter.SourceSpec
import com.glmquota.widget.data.MetricType
import com.glmquota.widget.data.MonitorDatabase
import com.glmquota.widget.data.MonitorRepository
import com.glmquota.widget.data.MonitorSnapshotEntity
import com.glmquota.widget.data.MonitorTrendEntity
import com.glmquota.widget.data.RefreshEngine
import com.glmquota.widget.ui.LocalQBColors
import com.glmquota.widget.ui.QB
import com.glmquota.widget.ui.QBMotion
import com.glmquota.widget.ui.QBState
import com.glmquota.widget.ui.QBTheme
import com.glmquota.widget.ui.components.QBBrandBadge
import com.glmquota.widget.ui.components.QBElevatedCard
import com.glmquota.widget.ui.components.QBIcon
import com.glmquota.widget.ui.components.QBMetricRow
import com.glmquota.widget.ui.components.QBPrimaryButton
import com.glmquota.widget.ui.components.QBSectionCard
import com.glmquota.widget.ui.components.QBStatusChip
import com.glmquota.widget.ui.components.QBTopBar
import com.glmquota.widget.ui.components.qbErrorShake
import com.glmquota.widget.ui.components.qbPressable
import com.glmquota.widget.ui.rememberReducedMotion
import kotlin.math.floor

/**
 * server-agent/README.md 的「AI 部署提示词」原文（server_agent 一键复制用）。
 * 与仓库文档保持同步：README 提示词更新时此处需一并更新。
 */
private const val AGENT_DEPLOY_PROMPT = """请帮我在这台 Linux 服务器上部署一个极轻量的纯 Python 3 只读监控探针 qb-agent，用于手机端 quota-board 查看 CPU、内存、Swap、磁盘、负载和流量。要求如下：

1. 确认系统已有 python3（无需 pip 安装任何第三方包）。
2. 创建目录 /opt/qb-agent，并从以下地址下载脚本到 /opt/qb-agent/qb_agent.py：
   https://raw.githubusercontent.com/X-xiaoNian/quota-board/main/server-agent/qb_agent.py
   （如果当前机器访问 GitHub 较慢或不通，请先告诉我，我直接把 qb_agent.py 文件内容贴给你。）
3. 生成一个 32 字节（64 位十六进制）的随机 Bearer Token（例如用 `openssl rand -hex 32` 或 python `secrets.token_hex(32)`）。
4. 创建专用环境变量文件 /opt/qb-agent/agent.env（权限 chmod 600，仅 root 可读），写入：
   QB_HOST=0.0.0.0
   QB_PORT=19876
   QB_TOKEN=<刚才生成的随机Token>
   QB_DISKS=/
   （如果本机还有额外数据盘挂载点，如 /data，请自动检测并追加到 QB_DISKS，逗号分隔；如果本机已有 Caddy/Nginx 可以反代 HTTPS，也可以告诉我，改成 QB_HOST=127.0.0.1 + HTTPS 反代更安全。）
5. 创建 systemd 服务 /etc/systemd/system/qb-agent.service：
   - User=nobody（或最小权限非 root 只读用户，确认可读 /proc 即可）
   - EnvironmentFile=/opt/qb-agent/agent.env
   - ExecStart=/usr/bin/python3 /opt/qb-agent/qb_agent.py
   - Restart=always，RestartSec=5
   并执行 daemon-reload、enable --now qb-agent。
6. 检查本机防火墙（ufw / firewalld / iptables）是否需要放行 TCP 19876；同时提醒我在云厂商控制台（阿里云安全组 / AWS Security Group）放行对应端口（如果没走 HTTPS 反代或 Tailscale）。
7. 本机验证：
   - 用 `curl -s http://127.0.0.1:19876/health` 确认返回 ok
   - 用 `curl -s -H "Authorization: Bearer <Token>" http://127.0.0.1:19876/metrics` 确认返回完整 JSON
   - 查看 `systemctl status qb-agent` 与进程常驻内存（RSS）。
8. 最后请按下面格式清晰输出给我，方便我直接填进手机 App：
   - 节点名称（主机名）
   - 接入地址（Endpoint）：http://<公网IP或域名>:19876/metrics
   - Bearer Token：<Token>
   - 云控制台是否还需要放行安全组端口：是/否（具体端口号）"""

/**
 * 添加监控 · 三步引导（v1.36 · Design System v3）：
 *  1 选择平台（2 列品牌网格 + 能力摘要）
 *  2 粘贴 Key（矢量显隐 + 剪贴板一键提取 + 验证预览浮层卡）
 *  3 命名与预警（快捷阈值预设胶囊 + 保存）。
 */
class AddMonitorActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            QBTheme {
                AddWizardScreen(
                    onDone = {
                        finish()
                        QBMotion.closeWithTransition(this)
                    },
                )
            }
        }
    }
}

private fun specOf(id: String): SourceSpec = SourceRegistry.byId(id) ?: SourceRegistry.all.first()

private class WizardState {
    var step by mutableStateOf(1)
    var sourceId by mutableStateOf(SourceRegistry.all.first().id)
    var key by mutableStateOf("")
    var keyVisible by mutableStateOf(false)
    var host by mutableStateOf("")
    var showAdvanced by mutableStateOf(false)
    var verifying by mutableStateOf(false)
    var verifyFail by mutableStateOf<String?>(null)
    var preview by mutableStateOf<AdapterResult.Success?>(null)
    var copiedPrompt by mutableStateOf(false)
    var name by mutableStateOf("")
    var threshold by mutableStateOf("")
    var saving by mutableStateOf(false)
}

@Composable
private fun AddWizardScreen(onDone: () -> Unit) {
    val ctx = LocalContext.current
    val st = remember { WizardState() }
    val qb = LocalQBColors.current
    val titles = if (specOf(st.sourceId).category == SourceCategory.SERVER_NODE) {
        listOf("选择平台", "连接服务器", "命名与预警")
    } else {
        listOf("选择平台", "验证 Key", "命名与预警")
    }

    BackHandler(enabled = st.step > 1) { st.step -= 1 }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(qb.bg)
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = QB.Space.s5),
    ) {
        Spacer(Modifier.height(QB.Space.s4))
        QBTopBar(
            title = titles[st.step - 1],
            subtitle = "步骤 ${st.step} / 3",
            onBack = { if (st.step > 1) st.step -= 1 else onDone() },
            trailing = {
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                    repeat(3) { i ->
                        val active = i + 1 == st.step
                        val passed = i + 1 < st.step
                        val w by animateDpAsState(if (active) 22.dp else 8.dp, label = "stepDot")
                        Box(
                            modifier = Modifier
                                .width(w)
                                .height(7.dp)
                                .clip(RoundedCornerShape(4.dp))
                                .background(
                                    when {
                                        active -> qb.btn
                                        passed -> qb.success
                                        else -> qb.tile
                                    },
                                ),
                        )
                    }
                }
            },
        )
        Spacer(Modifier.height(QB.Space.s4))

        Crossfade(targetState = st.step, label = "wizard-step") { step ->
            when (step) {
                1 -> StepPlatform(st)
                2 -> if (specOf(st.sourceId).category == SourceCategory.SERVER_NODE) StepServer(st) else StepKey(st)
                else -> StepConfirm(st, ctx, onDone)
            }
        }
        Spacer(Modifier.height(36.dp))
    }
}

// ── Step 1：2 列品牌网格选择平台 ────────────────────────────────────────────

@Composable
private fun StepPlatform(st: WizardState) {
    val qb = LocalQBColors.current
    val selectedSpec = specOf(st.sourceId)
    val groups = remember {
        listOf(
            "AI 订阅" to SourceRegistry.all.filter { it.category == SourceCategory.AI_QUOTA },
            "服务器" to SourceRegistry.all.filter { it.category == SourceCategory.SERVER_NODE },
        ).filter { it.second.isNotEmpty() }
    }

    Column {
        groups.forEachIndexed { gi, (label, specs) ->
            if (gi > 0) Spacer(Modifier.height(QB.Space.s3))
            Text(
                label,
                color = qb.muted,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(QB.Space.s2))
            specs.chunked(2).forEach { rowSpecs ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(QB.Space.s3),
                ) {
                    rowSpecs.forEach { spec ->
                        PlatformGridTile(
                            spec = spec,
                            selected = spec.id == st.sourceId,
                            modifier = Modifier.weight(1f),
                        ) {
                            st.sourceId = spec.id
                            st.preview = null
                            st.verifyFail = null
                            st.copiedPrompt = false
                        }
                    }
                    if (rowSpecs.size == 1) {
                        Spacer(Modifier.weight(1f))
                    }
                }
                Spacer(Modifier.height(QB.Space.s3))
            }
        }

        // 当前所选平台能力摘要条
        QBSectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                QBBrandBadge(selectedSpec.id, size = 28.dp)
                Spacer(Modifier.width(QB.Space.s2))
                Text(
                    selectedSpec.displayName,
                    color = qb.ink,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                selectedSpec.metricSummary,
                color = qb.secondary,
                fontSize = 12.sp,
                lineHeight = 18.sp,
            )
        }

        Spacer(Modifier.height(QB.Space.s4))
        QBPrimaryButton("下一步：验证 API Key", height = 50.dp) { st.step = 2 }
    }
}

@Composable
private fun PlatformGridTile(
    spec: SourceSpec,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onSelect: () -> Unit,
) {
    val qb = LocalQBColors.current
    val brand = QB.Brand.fg(spec.id)
    val shape = RoundedCornerShape(QB.Radius.card)
    val borderColor = if (selected) brand else qb.stroke

    Column(
        modifier = modifier
            .clip(shape)
            .background(if (selected) qb.surfaceElevated else qb.surface)
            .border(width = if (selected) 1.75.dp else 1.dp, color = borderColor, shape = shape)
            .qbPressable(haptic = true, onClick = onSelect)
            .padding(QB.Space.s3),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            QBBrandBadge(spec.id, size = 36.dp)
            Spacer(Modifier.weight(1f))
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(if (selected) brand else qb.tile),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) {
                    QBIcon(id = R.drawable.ic_qb_check, tint = Color.White, size = 12.dp)
                }
            }
        }
        Spacer(Modifier.height(QB.Space.s3))
        Text(
            spec.displayName,
            color = qb.ink,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            spec.capabilities.take(2).forEach { c ->
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (selected) QB.Brand.soft(spec.id, qb.isDark) else qb.tile)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                ) {
                    Text(
                        c.label,
                        color = if (selected) brand else qb.muted,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
        }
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
    val formatOk = spec.keyPattern?.matches(st.key.trim()) ?: st.key.isNotBlank()

    Column {
        QBSectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                QBBrandBadge(spec.id, size = 30.dp)
                Spacer(Modifier.width(QB.Space.s2))
                Text(
                    "${spec.displayName} API Key",
                    color = qb.ink,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "获取 Key ↗",
                    color = qb.brand,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(spec.keyDocsUrl)))
                        }
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                )
            }
            Spacer(Modifier.height(6.dp))
            Text("在 ${spec.keyDocsLabel} 创建；密钥经本机 KeyStore 加密存储，仅用于读取额度。", color = qb.muted, fontSize = 12.sp)
            Spacer(Modifier.height(QB.Space.s3))

            OutlinedTextField(
                value = st.key,
                onValueChange = { st.key = it; st.verifyFail = null; st.preview = null },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(spec.keyHint, color = qb.caption, fontSize = 13.sp) },
                visualTransformation =
                    if (st.keyVisible) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                singleLine = true,
                shape = RoundedCornerShape(QB.Radius.input),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = qb.brand,
                    unfocusedBorderColor = qb.stroke,
                    focusedContainerColor = qb.inputBg,
                    unfocusedContainerColor = qb.inputBg,
                    cursorColor = qb.brand,
                    focusedTextColor = qb.ink,
                    unfocusedTextColor = qb.ink,
                ),
                trailingIcon = {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { st.keyVisible = !st.keyVisible }
                            .padding(8.dp),
                    ) {
                        QBIcon(
                            id = if (st.keyVisible) R.drawable.ic_qb_eye_off else R.drawable.ic_qb_eye,
                            tint = qb.muted,
                            size = 18.dp,
                        )
                    }
                },
            )
            Spacer(Modifier.height(QB.Space.s2))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when {
                        st.key.isBlank() -> "支持直接粘贴，自动提取 Key 片段"
                        formatOk -> "格式校验通过"
                        else -> "格式不符：应为 ${spec.keyHint}"
                    },
                    color = when {
                        st.key.isBlank() -> qb.caption
                        formatOk -> qb.success
                        else -> qb.err
                    },
                    fontSize = 12.sp,
                    modifier = Modifier.weight(1f),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(qb.brandSoft)
                        .clickable { pasteKey(ctx, spec, st) }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    QBIcon(id = R.drawable.ic_qb_paste, tint = qb.brand, size = 14.dp)
                    Spacer(Modifier.width(4.dp))
                    Text("粘贴", color = qb.brand, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            if (spec.supportsCustomHost) {
                Spacer(Modifier.height(QB.Space.s3))
                Text(
                    if (st.showAdvanced) "▾ 高级：自定义 API Host" else "▸ 高级：自定义 API Host",
                    color = qb.secondary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { st.showAdvanced = !st.showAdvanced }
                        .padding(vertical = 4.dp),
                )
                if (st.showAdvanced) {
                    Spacer(Modifier.height(QB.Space.s2))
                    OutlinedTextField(
                        value = st.host,
                        onValueChange = { st.host = it; st.verifyFail = null; st.preview = null },
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text(spec.defaultHost, color = qb.caption, fontSize = 13.sp) },
                        singleLine = true,
                        shape = RoundedCornerShape(QB.Radius.input),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = qb.brand,
                            unfocusedBorderColor = qb.stroke,
                            focusedContainerColor = qb.inputBg,
                            unfocusedContainerColor = qb.inputBg,
                            cursorColor = qb.brand,
                            focusedTextColor = qb.ink,
                            unfocusedTextColor = qb.ink,
                        ),
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(spec.hostHint ?: "留空使用默认地址", color = qb.caption, fontSize = 11.sp)
                }
            }

            st.verifyFail?.let { msg ->
                Spacer(Modifier.height(QB.Space.s3))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .qbErrorShake(msg, rememberReducedMotion())
                        .clip(RoundedCornerShape(QB.Radius.input))
                        .background(qb.errSoft)
                        .border(1.dp, qb.err.copy(alpha = 0.25f), RoundedCornerShape(QB.Radius.input))
                        .padding(QB.Space.s3),
                ) { Text(msg, color = qb.err, fontSize = 12.sp, lineHeight = 18.sp) }
            }
        }

        st.preview?.let { succ ->
            Spacer(Modifier.height(QB.Space.s3))
            PreviewCard(succ, spec)
        }

        Spacer(Modifier.height(QB.Space.s4))
        val canVerify = formatOk && !st.verifying
        QBPrimaryButton(
            text = when {
                st.verifying -> "正在验证连接…"
                st.preview != null -> "继续：命名与预警"
                else -> "验证并继续"
            },
            enabled = canVerify,
            height = 50.dp,
        ) {
            if (st.preview != null) {
                st.step = 3
            } else {
                verify(ctx, st, adapter)
            }
        }
    }
}

private fun pasteKey(ctx: Context, spec: SourceSpec, st: WizardState) {
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    val raw = cm?.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
    val extracted = spec.keyPattern?.find(raw)?.value ?: raw.trim()
    if (extracted.isNotBlank()) {
        st.key = extracted
        st.verifyFail = null
        st.preview = null
    }
}

// ── Step 2 · 服务器节点：Endpoint + Bearer Token + 一键复制部署提示词 ───────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StepServer(st: WizardState) {
    val qb = LocalQBColors.current
    val ctx = LocalContext.current
    val spec = specOf(st.sourceId)
    val adapter = MonitorAdapterRegistry.require(st.sourceId)
    val formatOk = st.key.trim().length >= 16

    Column {
        QBSectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                QBBrandBadge(spec.id, size = 30.dp)
                Spacer(Modifier.width(QB.Space.s2))
                Text(
                    "服务器探针连接",
                    color = qb.ink,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "先在服务器上部署只读探针 qb-agent（纯 Python 3，免装依赖），拿到接入地址与 Token 后填到这里；Token 经本机 KeyStore 加密存储。",
                color = qb.muted,
                fontSize = 12.sp,
                lineHeight = 18.sp,
            )
            Spacer(Modifier.height(QB.Space.s3))

            Text("接入地址 Endpoint", color = qb.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(QB.Space.s1))
            OutlinedTextField(
                value = st.host,
                onValueChange = { st.host = it; st.verifyFail = null; st.preview = null },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text("http(s)://ip:port，自动补 /metrics", color = qb.caption, fontSize = 13.sp) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                shape = RoundedCornerShape(QB.Radius.input),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = qb.brand,
                    unfocusedBorderColor = qb.stroke,
                    focusedContainerColor = qb.inputBg,
                    unfocusedContainerColor = qb.inputBg,
                    cursorColor = qb.brand,
                    focusedTextColor = qb.ink,
                    unfocusedTextColor = qb.ink,
                ),
            )
            Spacer(Modifier.height(QB.Space.s3))

            Text("Bearer Token（QB_TOKEN）", color = qb.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(QB.Space.s1))
            OutlinedTextField(
                value = st.key,
                onValueChange = { st.key = it; st.verifyFail = null; st.preview = null },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(spec.keyHint, color = qb.caption, fontSize = 13.sp) },
                visualTransformation =
                    if (st.keyVisible) VisualTransformation.None else PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                singleLine = true,
                shape = RoundedCornerShape(QB.Radius.input),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = qb.brand,
                    unfocusedBorderColor = qb.stroke,
                    focusedContainerColor = qb.inputBg,
                    unfocusedContainerColor = qb.inputBg,
                    cursorColor = qb.brand,
                    focusedTextColor = qb.ink,
                    unfocusedTextColor = qb.ink,
                ),
                trailingIcon = {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { st.keyVisible = !st.keyVisible }
                            .padding(8.dp),
                    ) {
                        QBIcon(
                            id = if (st.keyVisible) R.drawable.ic_qb_eye_off else R.drawable.ic_qb_eye,
                            tint = qb.muted,
                            size = 18.dp,
                        )
                    }
                },
            )
            Spacer(Modifier.height(QB.Space.s2))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when {
                        st.key.isBlank() -> "部署完成后 AI 会输出 Token，可直接粘贴"
                        formatOk -> "格式校验通过"
                        else -> "Token 过短：应为 64 位十六进制随机串"
                    },
                    color = when {
                        st.key.isBlank() -> qb.caption
                        formatOk -> qb.success
                        else -> qb.err
                    },
                    fontSize = 12.sp,
                    modifier = Modifier.weight(1f),
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(qb.brandSoft)
                        .clickable { pasteKey(ctx, spec, st) }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    QBIcon(id = R.drawable.ic_qb_paste, tint = qb.brand, size = 14.dp)
                    Spacer(Modifier.width(4.dp))
                    Text("粘贴", color = qb.brand, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            Spacer(Modifier.height(QB.Space.s3))
            // 一键复制 AI 部署提示词：整段进剪贴板，发给服务器上的 AI 即可完成部署
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(QB.Radius.input))
                    .background(qb.brandSoft)
                    .qbPressable(haptic = true) {
                        copyAgentPrompt(ctx)
                        st.copiedPrompt = true
                    }
                    .padding(horizontal = QB.Space.s3, vertical = 12.dp),
            ) {
                QBIcon(id = R.drawable.ic_qb_copy, tint = qb.brand, size = 15.dp)
                Spacer(Modifier.width(QB.Space.s2))
                Text(
                    if (st.copiedPrompt) "已复制 · 整段发给服务器 AI 即可" else "一键复制 AI 部署提示词",
                    color = qb.brand,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
            }
            if (st.copiedPrompt) {
                Spacer(Modifier.height(QB.Space.s2))
                Text(
                    "提示词已进剪贴板：发给对应服务器的 AI，按它的输出回填 Endpoint / Token。",
                    color = qb.caption,
                    fontSize = 11.sp,
                    lineHeight = 16.sp,
                )
            }

            st.verifyFail?.let { msg ->
                Spacer(Modifier.height(QB.Space.s3))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .qbErrorShake(msg, rememberReducedMotion())
                        .clip(RoundedCornerShape(QB.Radius.input))
                        .background(qb.errSoft)
                        .border(1.dp, qb.err.copy(alpha = 0.25f), RoundedCornerShape(QB.Radius.input))
                        .padding(QB.Space.s3),
                ) { Text(msg, color = qb.err, fontSize = 12.sp, lineHeight = 18.sp) }
            }
        }

        st.preview?.let { succ ->
            Spacer(Modifier.height(QB.Space.s3))
            PreviewCard(succ, spec)
        }

        Spacer(Modifier.height(QB.Space.s4))
        val canVerify = st.host.isNotBlank() && formatOk && !st.verifying
        QBPrimaryButton(
            text = when {
                st.verifying -> "正在连接探针…"
                st.preview != null -> "继续：命名与预警"
                else -> "验证并继续"
            },
            enabled = canVerify,
            height = 50.dp,
        ) {
            if (st.preview != null) {
                st.step = 3
            } else {
                verify(ctx, st, adapter)
            }
        }
        Spacer(Modifier.height(QB.Space.s2))
        Text(
            "还没部署探针？点上方按钮复制提示词，发给服务器上的 AI 自动完成部署。",
            color = qb.caption,
            fontSize = 11.sp,
        )
    }
}

private fun copyAgentPrompt(ctx: Context) {
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(android.content.ClipData.newPlainText("qb-agent 部署提示词", AGENT_DEPLOY_PROMPT))
    android.widget.Toast.makeText(ctx, "已复制 AI 部署提示词", android.widget.Toast.LENGTH_SHORT).show()
}

private fun verify(ctx: Context, st: WizardState, adapter: MonitorAdapter) {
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
                    val main = result.metrics.firstOrNull { it.id.endsWith("_main") }
                        ?: result.metrics.firstOrNull()
                    st.threshold = when {
                        specOf(st.sourceId).category == SourceCategory.SERVER_NODE -> "80"
                        main?.remainingPercent != null -> "20"
                        else -> floor((main?.currentValue ?: 0.0) * 0.2).toInt().coerceAtLeast(1).toString()
                    }
                }
                is AdapterResult.Failure -> st.verifyFail = friendlyError(result, host)
            }
        }
    }.start()
}

private fun friendlyError(f: AdapterResult.Failure, host: String): String = when (f.kind) {
    "AUTH" -> "Key 无效：确认已复制完整且未撤销。${f.message}"
    "RATE" -> "请求过于频繁，请 30 秒后重试。"
    "NETWORK" -> "无法连接 $host，请检查网络后重试。"
    "HTTP" -> "服务异常（${f.message}），请稍后重试。"
    else -> f.message
}

private fun Context.postMessage(block: () -> Unit) {
    val h = android.os.Handler(android.os.Looper.getMainLooper())
    h.post(block)
}

@Composable
private fun PreviewCard(succ: AdapterResult.Success, spec: SourceSpec) {
    val qb = LocalQBColors.current
    val unavailable = succ.level.contains("已停用")
    QBElevatedCard(glowColor = qb.success, radius = QB.Radius.card) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            QBStatusChip(
                state = if (unavailable) QBState.WARN else QBState.OK,
                label = if (unavailable) "账户已停用" else "验证通过",
            )
            Spacer(Modifier.weight(1f))
            Text(spec.displayName, color = qb.muted, fontSize = 11.sp)
        }
        Spacer(Modifier.height(QB.Space.s3))
        succ.metrics.forEach { m ->
            QBMetricRow(
                label = m.label,
                value = when (m.type) {
                    MetricType.AMOUNT -> QuotaFormat.moneyUnit(m.unit, m.currentValue)
                    else -> m.remainingPercent?.let { "${it.toInt()}%" }
                        ?: QuotaFormat.number(m.currentValue.toLong())
                },
            )
        }
    }
}

// ── Step 3：命名与预警 ──────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StepConfirm(st: WizardState, ctx: Context, onDone: () -> Unit) {
    val qb = LocalQBColors.current
    val spec = specOf(st.sourceId)
    val isAmount = !spec.capabilities.contains(Capability.WINDOW_QUOTA)
    val isServer = spec.category == SourceCategory.SERVER_NODE
    val previewMain = st.preview?.metrics?.firstOrNull { it.id.endsWith("_main") }
    val sym = QuotaFormat.currencySymbol(previewMain?.unit)
    val defaultName = remember(st.sourceId) { MonitorRepository.defaultName(ctx, st.sourceId) }
    val balance = previewMain?.currentValue ?: 0.0

    val presets: List<Pair<String, String>> = when {
        isServer -> listOf("70%（偏高）" to "70", "80%（过高）" to "80", "90%（危险）" to "90")
        isAmount -> {
            val p10 = floor(balance * 0.1).toInt().coerceAtLeast(1)
            val p20 = floor(balance * 0.2).toInt().coerceAtLeast(1)
            val p30 = floor(balance * 0.3).toInt().coerceAtLeast(1)
            listOf(
                "10% ($sym$p10)" to p10.toString(),
                "20% ($sym$p20)" to p20.toString(),
                "30% ($sym$p30)" to p30.toString(),
            ).distinctBy { it.second }
        }
        else -> listOf("10%" to "10", "20%" to "20", "30%" to "30")
    }

    Column {
        QBSectionCard {
            Text("实例名称", color = qb.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(QB.Space.s2))
            OutlinedTextField(
                value = st.name,
                onValueChange = { st.name = it },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(defaultName, color = qb.caption, fontSize = 13.sp) },
                singleLine = true,
                shape = RoundedCornerShape(QB.Radius.input),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = qb.brand,
                    unfocusedBorderColor = qb.stroke,
                    focusedContainerColor = qb.inputBg,
                    unfocusedContainerColor = qb.inputBg,
                    cursorColor = qb.brand,
                    focusedTextColor = qb.ink,
                    unfocusedTextColor = qb.ink,
                ),
            )
            Spacer(Modifier.height(QB.Space.s4))
            Text(
                when {
                    isServer -> "负载预警阈值（%）"
                    isAmount -> "预警线（$sym）"
                    else -> "低量预警阈值（%）"
                },
                color = qb.ink,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(QB.Space.s2))
            OutlinedTextField(
                value = st.threshold,
                onValueChange = { st.threshold = it.filter { ch -> ch.isDigit() }.take(5) },
                modifier = Modifier.fillMaxWidth(),
                placeholder = { Text(if (isServer) "80" else if (isAmount) "10" else "20", color = qb.caption, fontSize = 13.sp) },
                singleLine = true,
                shape = RoundedCornerShape(QB.Radius.input),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = qb.brand,
                    unfocusedBorderColor = qb.stroke,
                    focusedContainerColor = qb.inputBg,
                    unfocusedContainerColor = qb.inputBg,
                    cursorColor = qb.brand,
                    focusedTextColor = qb.ink,
                    unfocusedTextColor = qb.ink,
                ),
            )
            Spacer(Modifier.height(QB.Space.s2))
            Row(horizontalArrangement = Arrangement.spacedBy(QB.Space.s2)) {
                presets.forEach { (label, v) ->
                    val picked = st.threshold == v
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (picked) qb.brandSoft else qb.tile)
                            .border(
                                width = 1.dp,
                                color = if (picked) qb.brand.copy(alpha = 0.45f) else Color.Transparent,
                                shape = RoundedCornerShape(8.dp),
                            )
                            .clickable { st.threshold = v }
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                    ) {
                        Text(
                            label,
                            color = if (picked) qb.brand else qb.secondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
            Spacer(Modifier.height(QB.Space.s2))
            if (isServer) {
                Text(
                    "内存 / 磁盘占用达到该阈值时标红提醒并发送系统通知（建议 80%）",
                    color = qb.muted,
                    fontSize = 12.sp,
                )
            } else if (isAmount && st.preview != null) {
                val pct: Int = if (balance > 0) {
                    ((st.threshold.toIntOrNull() ?: 0) / balance * 100).toInt()
                } else 0
                Text(
                    "≈ 当前余额的 " + (if (pct >= 1) "$pct%" else "<1%") + " · 低于此值标黄提醒并发送系统通知",
                    color = qb.muted,
                    fontSize = 12.sp,
                )
            } else {
                Text("低于该百分比标黄提醒并发送系统通知", color = qb.muted, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.height(QB.Space.s4))
        QBPrimaryButton(
            text = if (st.saving) "正在创建…" else "保存并完成",
            enabled = !st.saving,
            height = 50.dp,
        ) {
            saveAndFinish(ctx, st, onDone)
        }
        Spacer(Modifier.height(QB.Space.s2))
        Text(
            "保存后立即展示刚验证的实时快照，后台自动同步桌面小组件。",
            color = qb.caption,
            fontSize = 11.sp,
        )
    }
}

private fun saveAndFinish(ctx: Context, st: WizardState, onDone: () -> Unit) {
    if (st.saving) return
    st.saving = true
    val adapter = MonitorAdapterRegistry.require(st.sourceId)
    val spec = specOf(st.sourceId)
    val key = st.key.trim()
    val host = st.host.trim().ifBlank { adapter.defaultHost() }
    val fallbackThreshold = when {
        spec.category == SourceCategory.SERVER_NODE -> 80
        spec.capabilities.contains(Capability.WINDOW_QUOTA) -> 20
        else -> 1
    }
    val threshold = st.threshold.toIntOrNull()?.coerceIn(1, 10000) ?: fallbackThreshold

    val entity = MonitorRepository.createMonitor(
        ctx, st.sourceId, st.name, key, host, threshold,
    )

    st.preview?.let { succ ->
        try {
            val now = System.currentTimeMillis()
            MonitorDatabase.dao(ctx).upsertSnapshot(
                MonitorSnapshotEntity.of(entity.id, succ.level, succ.metrics, now),
            )
            succ.metrics.firstOrNull { it.id == "balance_main" }?.let { m ->
                MonitorDatabase.dao(ctx).insertTrend(
                    MonitorTrendEntity(
                        monitorId = entity.id,
                        time = now,
                        pct = m.remainingPercent?.toInt(),
                        value = m.currentValue,
                    ),
                )
            }
        } catch (_: Throwable) {
            // 快照种子失败不阻塞创建
        }
    }

    Thread { RefreshEngine.manualRefreshOne(ctx, entity.id) }.start()
    onDone()
}
