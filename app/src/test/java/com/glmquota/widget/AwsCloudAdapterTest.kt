package com.glmquota.widget

import com.glmquota.widget.adapter.AwsCloudAdapter
import com.glmquota.widget.data.MetricType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * AWS 云账户适配器纯函数单测（Phase 2 · 不打真实 API）：
 * parseKey / SigV4 原语 / parseInstancesXml / parseFreeTier / manualMetrics。
 */
class AwsCloudAdapterTest {

    // ── parseKey ──────────────────────────────────────────────────────────────

    @Test
    fun `parseKey 正常拆分`() {
        assertEquals("AKIA" to "secret", AwsCloudAdapter.parseKey("AKIA:secret"))
        assertNull(AwsCloudAdapter.parseKey("no-colon"))
        assertNull(AwsCloudAdapter.parseKey("AKIA:"))
        assertNull(AwsCloudAdapter.parseKey(":secret"))
    }

    // ── SigV4 原语 ────────────────────────────────────────────────────────────

    @Test
    fun `percentEncode RFC3986`() {
        assertEquals("a%20b%2Bc%2Ad~e", AwsCloudAdapter.percentEncode("a b+c*d~e"))
        assertEquals("DescribeInstances", AwsCloudAdapter.percentEncode("DescribeInstances"))
    }

    @Test
    fun `sha256Hex 已知向量`() {
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            AwsCloudAdapter.sha256Hex(ByteArray(0)),
        )
    }

    @Test
    fun `amzDates UTC 格式`() {
        val (amzDate, dateStamp) = AwsCloudAdapter.amzDates(0L)
        assertEquals("19700101T000000Z", amzDate)
        assertEquals("19700101", dateStamp)
    }

    @Test
    fun `sigV4Authorization 结构与确定性`() {
        val auth = AwsCloudAdapter.sigV4Authorization(
            keyId = "AKIDEXAMPLE",
            secret = "wJalrXUtnFEMI",
            region = "ap-northeast-1",
            service = "ec2",
            host = "ec2.ap-northeast-1.amazonaws.com",
            nowMs = 0L,
            method = "GET",
            canonicalQuery = "Action=DescribeInstances",
            payloadHash = AwsCloudAdapter.sha256Hex(ByteArray(0)),
        )
        assertTrue(auth.startsWith("AWS4-HMAC-SHA256 Credential=AKIDEXAMPLE/19700101/ap-northeast-1/ec2/aws4_request, "))
        assertTrue(auth.contains("SignedHeaders=host;x-amz-date"))
        val sig = auth.substringAfter("Signature=")
        assertEquals(64, sig.length)
        assertTrue(sig.all { it.isDigit() || it in 'a'..'f' })
        // 同输入两次调用结果一致（无时间漂移）
        val auth2 = AwsCloudAdapter.sigV4Authorization(
            keyId = "AKIDEXAMPLE", secret = "wJalrXUtnFEMI", region = "ap-northeast-1",
            service = "ec2", host = "ec2.ap-northeast-1.amazonaws.com", nowMs = 0L,
            method = "GET", canonicalQuery = "Action=DescribeInstances",
            payloadHash = AwsCloudAdapter.sha256Hex(ByteArray(0)),
        )
        assertEquals(auth, auth2)
    }

    // ── parseInstancesXml ─────────────────────────────────────────────────────

    private val describeXml = """
        <?xml version="1.0" encoding="UTF-8"?>
        <DescribeInstancesResponse>
          <reservationSet>
            <item>
              <instancesSet>
                <item>
                  <instanceId>i-1</instanceId>
                  <instanceState><code>16</code><name>running</name></instanceState>
                  <instanceType>t3.micro</instanceType>
                </item>
                <item>
                  <instanceId>i-2</instanceId>
                  <instanceState><code>80</code><name>stopped</name></instanceState>
                  <instanceType>t3.small</instanceType>
                </item>
              </instancesSet>
            </item>
          </reservationSet>
        </DescribeInstancesResponse>
    """.trimIndent()

    @Test
    fun `DescribeInstances XML 解析`() {
        val r = AwsCloudAdapter.parseInstancesXml(describeXml)
        assertEquals(1, r?.running) // 仅 1 台 running
        assertEquals(2, r?.total)
        assertEquals(listOf("t3.micro", "t3.small"), r?.types)
    }

    @Test
    fun `DescribeInstances XML 容错`() {
        assertNull(AwsCloudAdapter.parseInstancesXml("not xml <<<"))
        assertNull(AwsCloudAdapter.parseInstancesXml("<EmptyResponse></EmptyResponse>"))
    }

    // ── parseFreeTier ─────────────────────────────────────────────────────────

    @Test
    fun `FreeTier JSON 解析`() {
        val json = """
            {"freeTierUsages":[
              {"service":"AmazonEC2","freeTierAmount":10.0,"monthlyLimit":200.0},
              {"service":"AmazonS3","freeTierAmount":5.0,"monthlyLimit":5.0}
            ]}
        """.trimIndent()
        val u = AwsCloudAdapter.parseFreeTier(json)
        assertEquals(10.0, u?.used ?: -1.0, 1e-6)
        assertEquals(200.0, u?.limit ?: -1.0, 1e-6)
    }

    @Test
    fun `FreeTier 容错`() {
        assertNull(AwsCloudAdapter.parseFreeTier("{}"))
        assertNull(AwsCloudAdapter.parseFreeTier("""{"freeTierUsages":[{"service":"S3","freeTierAmount":1.0,"monthlyLimit":1.0}]}"""))
        assertNull(AwsCloudAdapter.parseFreeTier("""{"freeTierUsages":[{"service":"EC2","freeTierAmount":1.0,"monthlyLimit":0.0}]}"""))
        assertNull(AwsCloudAdapter.parseFreeTier("broken"))
    }

    // ── manualMetrics ─────────────────────────────────────────────────────────

    private val now = 1_798_761_600_000L // 2027-01-01T00:00:00Z

    @Test
    fun `手动锚定产出到期与赠金`() {
        val expiryAt = now + 10 * 86_400_000L
        val metrics = AwsCloudAdapter.manualMetrics(expiryAt, 50.0, now)
        assertEquals(2, metrics.size)
        val expiry = metrics[0]
        assertEquals("expiry_main", expiry.id)
        assertEquals(MetricType.DURATION, expiry.type)
        assertEquals(10.0, expiry.currentValue, 1e-6)
        assertEquals(expiryAt, expiry.resetAt)
        val credit = metrics[1]
        assertEquals("credit_second", credit.id)
        assertEquals(50.0, credit.currentValue, 1e-6)
        assertEquals("USD", credit.unit)
    }

    @Test
    fun `手动锚定赠金为负或 NaN 则省略`() {
        val expiryAt = now + 5 * 86_400_000L
        assertEquals(1, AwsCloudAdapter.manualMetrics(expiryAt, Double.NaN, now).size)
        assertEquals(1, AwsCloudAdapter.manualMetrics(expiryAt, 0.0, now).size)
    }

    @Test
    fun `无到期锚定返回空列表`() {
        assertTrue(AwsCloudAdapter.manualMetrics(0L, 100.0, now).isEmpty())
        assertTrue(AwsCloudAdapter.manualMetrics(-1L, 100.0, now).isEmpty())
    }

    @Test
    fun `parseFreeTier_兼容真实AWS的actualUsageAmount与limit字段`() {
        val json = """
            {"freeTierUsages":[
              {"service":"Amazon Elastic Compute Cloud","actualUsageAmount":312.5,"limit":750.0,"unit":"Hrs"}
            ]}
        """.trimIndent()
        val u = AwsCloudAdapter.parseFreeTier(json)
        assertEquals(312.5, u?.used ?: -1.0, 1e-6)
        assertEquals(750.0, u?.limit ?: -1.0, 1e-6)
    }

    @Test
    fun `estimateDailyCostUsd 按运行中EC2规格与公网IP估算日费并忽略关机实例`() {
        val details = listOf(
            AwsCloudAdapter.InstanceDetail("i-1", "a", "t4g.micro", "running", "ap-northeast-1", hasPublicIp = true),
            AwsCloudAdapter.InstanceDetail("i-2", "b", "t4g.micro", "running", "ap-northeast-1", hasPublicIp = true),
            AwsCloudAdapter.InstanceDetail("i-3", "c", "t4g.micro", "stopped", "ap-northeast-1", hasPublicIp = true),
        )
        val daily = AwsCloudAdapter.estimateDailyCostUsd(details)
        // 每台东京 t4g.micro + 公网 IPv4 = (0.0084 * 1.28 + 0.005) * 24 ≈ 0.378048 USD/天，2 台 ≈ 0.756 USD/天
        assertEquals(2.0 * (0.0084 * 1.28 + 0.005) * 24.0, daily, 1e-6)
    }

    @Test
    fun `appendCreditAndCostMetrics 按天数自动扣减AWS赠金并产出日费与月费`() {
        val out = ArrayList<com.glmquota.widget.data.MonitorMetric>()
        val anchorAt = now - 10L * 86_400_000L // 10 天前
        AwsCloudAdapter.appendCreditAndCostMetrics(
            metrics = out,
            creditBalance = 100.0,
            creditAnchorAt = anchorAt,
            effectiveDailyCost = 0.75,
            isManualDaily = false,
            nowMs = now,
        )
        val credit = out.firstOrNull { it.id == "credit_second" }
        assertEquals(92.5, credit?.currentValue ?: -1.0, 1e-6)
        assertEquals(100.0, credit?.totalValue ?: -1.0, 1e-6)
        val daily = out.firstOrNull { it.id == com.glmquota.widget.adapter.AliyunCloudAdapter.METRIC_DAILY_SPEND }
        assertEquals(0.75, daily?.currentValue ?: -1.0, 1e-6)
        assertEquals("估算日费", daily?.label)
        val monthly = out.firstOrNull { it.id == com.glmquota.widget.adapter.AliyunCloudAdapter.METRIC_MONTH_SPEND }
        assertEquals(22.5, monthly?.currentValue ?: -1.0, 1e-6)
    }
}
