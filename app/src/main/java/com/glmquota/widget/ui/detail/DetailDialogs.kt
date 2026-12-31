package com.glmquota.widget.ui.detail

import android.app.Activity
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.glmquota.widget.R
import com.glmquota.widget.adapter.AdapterResult
import com.glmquota.widget.adapter.AliyunCloudAdapter
import com.glmquota.widget.adapter.MonitorAdapterRegistry
import com.glmquota.widget.adapter.SourceRegistry
import com.glmquota.widget.data.MonitorInstanceEntity
import com.glmquota.widget.data.MonitorMetric
import com.glmquota.widget.data.MonitorRepository
import com.glmquota.widget.data.MonitorSnapshotEntity
import com.glmquota.widget.ui.LocalQBColors
import com.glmquota.widget.ui.QB
import com.glmquota.widget.ui.components.QBDangerButton
import com.glmquota.widget.ui.components.QBIcon
import com.glmquota.widget.ui.components.QBPrimaryButton
import com.glmquota.widget.ui.components.QBSecondaryButton
import com.glmquota.widget.ui.components.qbErrorShake
import com.glmquota.widget.ui.rememberReducedMotion
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** 关联服务器节点多选对话框：将已有 qb-agent 节点绑定到当前云账户。 */
@Composable
internal fun QBLinkServerNodesDialog(
    monitorId: String,
    currentMeta: String,
    currentlyLinkedIds: Set<String>,
    allServerNodes: List<MonitorInstanceEntity>,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
) {
    val ctx = LocalContext.current
    val qb = LocalQBColors.current
    var selected by remember { mutableStateOf(currentlyLinkedIds) }

    Dialog(onDismissRequest = onDismiss) {
        val shape = RoundedCornerShape(QB.Radius.xl)
        Column(
            modifier = Modifier
                .clip(shape)
                .background(qb.surfaceElevated)
                .border(1.dp, qb.stroke, shape)
                .padding(QB.Space.s5),
        ) {
            Text("关联服务器节点", color = qb.ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(
                "勾选属于此云账户的 qb-agent 节点，详情页将直接嵌入实时指标与趋势图。",
                color = qb.muted,
                fontSize = 12.sp,
                lineHeight = 17.sp,
            )
            Spacer(Modifier.height(QB.Space.s3))
            if (allServerNodes.isEmpty()) {
                Text("暂无已添加的 qb-agent 服务器节点。", color = qb.muted, fontSize = 13.sp)
            } else {
                allServerNodes.forEach { node ->
                    val checked = node.id in selected
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clip(RoundedCornerShape(QB.Radius.input))
                            .background(if (checked) qb.brandSoft else qb.tile)
                            .border(1.dp, if (checked) qb.brand else qb.stroke, RoundedCornerShape(QB.Radius.input))
                            .clickable {
                                selected = if (checked) selected - node.id else selected + node.id
                            }
                            .padding(horizontal = QB.Space.s3, vertical = 10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(if (checked) qb.brand else qb.stroke),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (checked) QBIcon(id = R.drawable.ic_qb_check, tint = Color.White, size = 11.dp)
                        }
                        Spacer(Modifier.width(QB.Space.s2))
                        Column(Modifier.weight(1f)) {
                            Text(node.name, color = qb.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            Text(node.host, color = qb.muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            Spacer(Modifier.height(QB.Space.s4))
            Row(horizontalArrangement = Arrangement.spacedBy(QB.Space.s2)) {
                QBSecondaryButton(
                    text = stringResource(R.string.action_cancel),
                    modifier = Modifier.weight(1f),
                    height = 44.dp,
                ) { onDismiss() }
                QBPrimaryButton(
                    text = "保存",
                    modifier = Modifier.weight(1f),
                    height = 44.dp,
                ) {
                    val json = JSONObject(if (currentMeta.isBlank()) "{}" else currentMeta)
                    val arr = JSONArray()
                    selected.forEach { arr.put(it) }
                    json.put("linkedNodeIds", arr)
                    MonitorRepository.setMetaJson(ctx, monitorId, json.toString())
                    onSaved()
                }
            }
        }
    }
}

/** 云账户锚定编辑（手动到期日 / 赠金余额 / 起算基线，写入 metaJson，密钥不动）。 */
@Composable
internal fun QBCloudAnchorDialog(
    sourceId: String,
    monitorId: String,
    currentMeta: String,
    primary: MonitorMetric?,
    snap: MonitorSnapshotEntity?,
    onDismiss: () -> Unit,
    onSaved: () -> Unit,
) {
    val ctx = LocalContext.current
    val qb = LocalQBColors.current
    val spec = SourceRegistry.byId(sourceId)
    val isAliyun = sourceId == "aliyun_cloud"
    val isAws = sourceId == "aws_cloud"
    val base = JSONObject(if (currentMeta.isBlank()) "{}" else currentMeta)
    val initialCreditStr = base.optDouble("creditBalance", Double.NaN).let { if (it.isNaN()) "" else it.toString() }
    val initialAnchorDate = base.optString("creditAnchorDate", "")
    val initialDailyCost = base.optDouble("dailyCost", Double.NaN).let { if (it.isNaN() || it <= 0.0) "" else it.toString() }
    var expiry by remember {
        mutableStateOf(
            base.optLong("expiryAt", 0L).takeIf { it > 0 }
                ?.let { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(it)) }
                ?: "",
        )
    }
    var credit by remember { mutableStateOf(initialCreditStr) }
    var anchorDate by remember { mutableStateOf(initialAnchorDate) }
    var dailyCost by remember { mutableStateOf(initialDailyCost) }
    var error by remember { mutableStateOf<String?>(null) }
    val hint = primary?.resetAt?.takeIf { it > 0 }
        ?.let { "当前锚定到期日：" + SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(it)) }
        ?: "未手动锚定，可自定义到期日与赠金余额"

    fun save() {
        val date = if (expiry.isBlank()) null else parseCloudDate(expiry.trim())
        if (expiry.isNotBlank() && date == null) {
            error = "到期日期格式应为 yyyy-MM-dd，例如 2027-06-30"
            return
        }
        val trimmedAnchor = anchorDate.trim()
        val parsedAnchorMs = if (trimmedAnchor.isBlank()) null else parseCloudDate(trimmedAnchor)
        if (trimmedAnchor.isNotBlank() && parsedAnchorMs == null) {
            error = "起算日期格式应为 yyyy-MM-dd，例如 2026-12-01"
            return
        }
        val json = JSONObject(if (currentMeta.isBlank()) "{}" else currentMeta)
        if (date != null && date > 0) json.put("expiryAt", date) else json.remove("expiryAt")
        val cb = credit.trim().toDoubleOrNull()
        if (cb != null && cb >= 0.0) {
            json.put("creditBalance", cb)
            val creditChanged = credit.trim() != initialCreditStr.trim()
            val anchorChanged = trimmedAnchor != initialAnchorDate.trim()
            if (isAliyun) {
                val dates = AliyunCloudAdapter.billingDates(System.currentTimeMillis())
                val hasBaseline = json.optString("creditBaselineMonth").isNotBlank()
                if (creditChanged || anchorChanged || !hasBaseline) {
                    val effectiveDate = trimmedAnchor.ifBlank { dates.todayDate }
                    val month = effectiveDate.take(7)
                    val curMonthSpend = snap?.metrics()
                        ?.firstOrNull { it.id == AliyunCloudAdapter.METRIC_MONTH_SPEND }
                        ?.currentValue ?: 0.0
                    json.put("creditAnchorDate", effectiveDate)
                    json.put("creditBaselineMonth", month)
                    val baselineSpent = if (effectiveDate == dates.todayDate) curMonthSpend else 0.0
                    json.put("creditBaselineSpent", baselineSpent)
                }
            } else if (isAws) {
                val hasAnchor = json.optLong("creditAnchorAt", 0L) > 0L
                if (creditChanged || anchorChanged || !hasAnchor) {
                    val anchorMs = parsedAnchorMs ?: System.currentTimeMillis()
                    json.put("creditAnchorAt", anchorMs)
                    if (trimmedAnchor.isNotBlank()) json.put("creditAnchorDate", trimmedAnchor)
                    else json.remove("creditAnchorDate")
                }
            }
        } else {
            json.remove("creditBalance")
            json.remove("creditAnchorAt")
            json.remove("creditAnchorDate")
            json.remove("creditBaselineMonth")
            json.remove("creditBaselineSpent")
        }
        if (isAws) {
            val dc = dailyCost.trim().toDoubleOrNull()
            if (dc != null && dc > 0.0) json.put("dailyCost", dc) else json.remove("dailyCost")
        }
        MonitorRepository.setMetaJson(ctx, monitorId, json.toString())
        onSaved()
    }

    Dialog(onDismissRequest = onDismiss) {
        val shape = RoundedCornerShape(QB.Radius.xl)
        Column(
            modifier = Modifier
                .clip(shape)
                .background(qb.surfaceElevated)
                .border(1.dp, qb.stroke, shape)
                .padding(QB.Space.s5),
        ) {
            Text("编辑${spec?.displayName ?: "云账户"}锚定", color = qb.ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(hint, color = qb.muted, fontSize = 12.sp, lineHeight = 17.sp)
            Spacer(Modifier.height(QB.Space.s3))
            Text("到期日期（yyyy-MM-dd，留空 = 自动获取）", color = qb.muted, fontSize = 11.sp)
            Spacer(Modifier.height(4.dp))
            BasicTextField(
                value = expiry,
                onValueChange = { expiry = it; error = null },
                singleLine = true,
                textStyle = TextStyle(color = qb.ink, fontSize = 14.sp),
                cursorBrush = SolidColor(qb.brand),
                decorationBox = { inner ->
                    if (expiry.isEmpty()) Text("2027-06-30", color = qb.caption, fontSize = 13.sp)
                    inner()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(QB.Radius.input))
                    .background(qb.inputBg)
                    .border(1.dp, qb.stroke, RoundedCornerShape(QB.Radius.input))
                    .padding(horizontal = QB.Space.s3, vertical = 10.dp),
            )
            Spacer(Modifier.height(QB.Space.s2))
            Text(
                if (isAliyun) "赠金余额（CNY · 将按阿里云账单自动扣减）" else "赠金余额（USD · 将按日费自动扣减）",
                color = qb.muted,
                fontSize = 11.sp,
            )
            Spacer(Modifier.height(4.dp))
            BasicTextField(
                value = credit,
                onValueChange = { credit = it.filter { ch -> ch.isDigit() || ch == '.' }; error = null },
                singleLine = true,
                textStyle = TextStyle(color = qb.ink, fontSize = 14.sp),
                cursorBrush = SolidColor(qb.brand),
                decorationBox = { inner ->
                    if (credit.isEmpty()) Text(if (isAliyun) "300.00" else "100.00", color = qb.caption, fontSize = 13.sp)
                    inner()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(QB.Radius.input))
                    .background(qb.inputBg)
                    .border(1.dp, qb.stroke, RoundedCornerShape(QB.Radius.input))
                    .padding(horizontal = QB.Space.s3, vertical = 10.dp),
            )
            Spacer(Modifier.height(QB.Space.s2))
            Text("起算日期（yyyy-MM-dd，留空 = 今天当前余额起扣）", color = qb.muted, fontSize = 11.sp)
            Spacer(Modifier.height(4.dp))
            BasicTextField(
                value = anchorDate,
                onValueChange = { anchorDate = it; error = null },
                singleLine = true,
                textStyle = TextStyle(color = qb.ink, fontSize = 14.sp),
                cursorBrush = SolidColor(qb.brand),
                decorationBox = { inner ->
                    if (anchorDate.isEmpty()) Text("留空则从今天起按日扣减", color = qb.caption, fontSize = 12.sp)
                    inner()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(QB.Radius.input))
                    .background(qb.inputBg)
                    .border(1.dp, qb.stroke, RoundedCornerShape(QB.Radius.input))
                    .padding(horizontal = QB.Space.s3, vertical = 10.dp),
            )
            if (isAws) {
                Spacer(Modifier.height(QB.Space.s2))
                Text("每日费用（USD/天，留空 = 按运行中 EC2 规格自动估算）", color = qb.muted, fontSize = 11.sp)
                Spacer(Modifier.height(4.dp))
                BasicTextField(
                    value = dailyCost,
                    onValueChange = { dailyCost = it.filter { ch -> ch.isDigit() || ch == '.' }; error = null },
                    singleLine = true,
                    textStyle = TextStyle(color = qb.ink, fontSize = 14.sp),
                    cursorBrush = SolidColor(qb.brand),
                    decorationBox = { inner ->
                        if (dailyCost.isEmpty()) Text("留空自动估算，如 0.76", color = qb.caption, fontSize = 12.sp)
                        inner()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(QB.Radius.input))
                        .background(qb.inputBg)
                        .border(1.dp, qb.stroke, RoundedCornerShape(QB.Radius.input))
                        .padding(horizontal = QB.Space.s3, vertical = 10.dp),
                )
            }
            error?.let { msg ->
                Spacer(Modifier.height(QB.Space.s2))
                Text(msg, color = qb.err, fontSize = 12.sp, lineHeight = 17.sp)
            }
            Spacer(Modifier.height(QB.Space.s4))
            Row(horizontalArrangement = Arrangement.spacedBy(QB.Space.s2)) {
                QBSecondaryButton(
                    text = stringResource(R.string.action_cancel),
                    enabled = true,
                    modifier = Modifier.weight(1f),
                    height = 44.dp,
                ) { onDismiss() }
                QBPrimaryButton(
                    text = "保存",
                    enabled = true,
                    modifier = Modifier.weight(1f),
                    height = 44.dp,
                ) { save() }
            }
        }
    }
}

internal fun parseCloudDate(text: String): Long? = runCatching {
    val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    fmt.isLenient = false
    fmt.parse(text.trim())?.time
}.getOrNull()

@Composable
internal fun QBInputDialog(
    title: String,
    initial: String,
    numeric: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val qb = LocalQBColors.current
    var value by remember { mutableStateOf(initial) }
    Dialog(onDismissRequest = onDismiss) {
        val shape = RoundedCornerShape(QB.Radius.xl)
        Column(
            modifier = Modifier
                .clip(shape)
                .background(qb.surfaceElevated)
                .border(1.dp, qb.stroke, shape)
                .padding(QB.Space.s5),
        ) {
            Text(title, color = qb.ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(QB.Space.s3))
            BasicTextField(
                value = value,
                onValueChange = { if (!numeric || it.isEmpty() || it.matches(Regex("-?\\d*"))) value = it },
                singleLine = true,
                textStyle = TextStyle(color = qb.ink, fontSize = 15.sp, fontFeatureSettings = "tnum"),
                cursorBrush = SolidColor(qb.brand),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(QB.Radius.input))
                    .background(qb.inputBg)
                    .border(1.dp, qb.stroke, RoundedCornerShape(QB.Radius.input))
                    .padding(horizontal = QB.Space.s3, vertical = 14.dp),
            )
            Spacer(Modifier.height(QB.Space.s4))
            Row(horizontalArrangement = Arrangement.spacedBy(QB.Space.s2)) {
                QBSecondaryButton(
                    text = stringResource(R.string.action_cancel),
                    modifier = Modifier.weight(1f),
                    height = 44.dp,
                ) { onDismiss() }
                QBPrimaryButton(
                    text = stringResource(R.string.action_verify_and_save),
                    modifier = Modifier.weight(1f),
                    height = 44.dp,
                ) { onConfirm(value) }
            }
        }
    }
}

@Composable
internal fun QBReplaceKeyDialog(
    sourceId: String,
    currentHost: String,
    metaJson: String = "",
    onDismiss: () -> Unit,
    onSaved: (String, String?, AdapterResult.Success) -> Unit,
) {
    val ctx = LocalContext.current
    val qb = LocalQBColors.current
    val spec = SourceRegistry.byId(sourceId) ?: SourceRegistry.all.first()
    val adapter = MonitorAdapterRegistry.require(sourceId)
    var key by remember { mutableStateOf("") }
    var host by remember { mutableStateOf(currentHost) }
    var visible by remember { mutableStateOf(false) }
    var verifying by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    Dialog(onDismissRequest = { if (!verifying) onDismiss() }) {
        val shape = RoundedCornerShape(QB.Radius.xl)
        Column(
            modifier = Modifier
                .clip(shape)
                .background(qb.surfaceElevated)
                .border(1.dp, qb.stroke, shape)
                .padding(QB.Space.s5),
        ) {
            Text("更换 ${spec.displayName} API Key", color = qb.ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(
                "验证通过后替换密钥，30 天趋势与热力日历完整保留。",
                color = qb.muted,
                fontSize = 12.sp,
            )
            Spacer(Modifier.height(QB.Space.s3))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(QB.Radius.input))
                    .background(qb.inputBg)
                    .border(1.dp, qb.stroke, RoundedCornerShape(QB.Radius.input))
                    .padding(horizontal = QB.Space.s3, vertical = 12.dp),
            ) {
                BasicTextField(
                    value = key,
                    onValueChange = { key = it; error = null },
                    singleLine = true,
                    visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
                    textStyle = TextStyle(color = qb.ink, fontSize = 14.sp),
                    cursorBrush = SolidColor(qb.brand),
                    decorationBox = { inner ->
                        if (key.isEmpty()) Text(spec.keyHint, color = qb.caption, fontSize = 13.sp)
                        inner()
                    },
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(6.dp))
                Box(
                    Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { visible = !visible }
                        .padding(4.dp),
                ) {
                    QBIcon(
                        id = if (visible) R.drawable.ic_qb_eye_off else R.drawable.ic_qb_eye,
                        tint = qb.muted,
                        size = 16.dp,
                    )
                }
            }
            Spacer(Modifier.height(QB.Space.s2))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.weight(1f))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(qb.brandSoft)
                        .clickable {
                            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            val raw = cm?.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
                            val extracted = spec.keyPattern?.find(raw)?.value ?: raw.trim()
                            if (extracted.isNotBlank()) {
                                key = extracted
                                error = null
                            }
                        }
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    QBIcon(id = R.drawable.ic_qb_paste, tint = qb.brand, size = 13.dp)
                    Spacer(Modifier.width(4.dp))
                    Text("从剪贴板粘贴", color = qb.brand, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            if (spec.supportsCustomHost) {
                Spacer(Modifier.height(QB.Space.s2))
                Text("API Host（可选）", color = qb.muted, fontSize = 11.sp)
                Spacer(Modifier.height(4.dp))
                BasicTextField(
                    value = host,
                    onValueChange = { host = it; error = null },
                    singleLine = true,
                    textStyle = TextStyle(color = qb.ink, fontSize = 13.sp),
                    cursorBrush = SolidColor(qb.brand),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(QB.Radius.input))
                        .background(qb.inputBg)
                        .border(1.dp, qb.stroke, RoundedCornerShape(QB.Radius.input))
                        .padding(horizontal = QB.Space.s3, vertical = 10.dp),
                )
            }
            error?.let { msg ->
                Spacer(Modifier.height(QB.Space.s2))
                Text(
                    msg,
                    color = qb.err,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    modifier = Modifier.qbErrorShake(msg, rememberReducedMotion()),
                )
            }
            Spacer(Modifier.height(QB.Space.s4))
            Row(horizontalArrangement = Arrangement.spacedBy(QB.Space.s2)) {
                QBSecondaryButton(
                    text = stringResource(R.string.action_cancel),
                    enabled = !verifying,
                    modifier = Modifier.weight(1f),
                    height = 44.dp,
                ) { onDismiss() }
                QBPrimaryButton(
                    text = if (verifying) "验证中…" else "验证并保存",
                    enabled = key.isNotBlank() && !verifying,
                    modifier = Modifier.weight(1f),
                    height = 44.dp,
                ) {
                    verifying = true
                    error = null
                    val k = key.trim()
                    val h = host.trim().ifBlank { adapter.defaultHost() }
                    Thread {
                        val res = adapter.fetch(k, h, metaJson)
                        (ctx as? Activity)?.runOnUiThread {
                            verifying = false
                            when (res) {
                                is AdapterResult.Success -> onSaved(k, if (spec.supportsCustomHost) h else null, res)
                                is AdapterResult.Failure -> error = when (res.kind) {
                                    "AUTH" -> "Key 无效，请确认已复制完整且未撤销。"
                                    "RATE" -> "请求过于频繁，请稍后再试。"
                                    "NETWORK" -> "无法连接 $h，请检查网络。"
                                    else -> res.message
                                }
                            }
                        }
                    }.start()
                }
            }
        }
    }
}

@Composable
internal fun QBConfirmDialog(title: String, body: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    val qb = LocalQBColors.current
    Dialog(onDismissRequest = onDismiss) {
        val shape = RoundedCornerShape(QB.Radius.xl)
        Column(
            modifier = Modifier
                .clip(shape)
                .background(qb.surfaceElevated)
                .border(1.dp, qb.stroke, shape)
                .padding(QB.Space.s5),
        ) {
            Text(title, color = qb.ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(QB.Space.s2))
            Text(body, color = qb.secondary, fontSize = 13.sp, lineHeight = 19.sp)
            Spacer(Modifier.height(QB.Space.s4))
            Row(horizontalArrangement = Arrangement.spacedBy(QB.Space.s2)) {
                QBSecondaryButton(
                    text = stringResource(R.string.action_cancel),
                    modifier = Modifier.weight(1f),
                    height = 44.dp,
                ) { onDismiss() }
                QBDangerButton(
                    text = stringResource(R.string.action_confirm),
                    modifier = Modifier.weight(1f),
                    height = 44.dp,
                ) { onConfirm() }
            }
        }
    }
}
