package com.glmquota.widget

import com.glmquota.widget.adapter.AliyunCloudAdapter
import com.glmquota.widget.data.MetricType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 阿里云云账户适配器纯函数单测（Phase 2 · 不打真实 API）：
 * parseKey / 签名原语 / parseAliyunTime / parseMetrics（券 + 余额 + ECS + 手动锚定）。
 */
class AliyunCloudAdapterTest {

    // ── parseKey ──────────────────────────────────────────────────────────────

    @Test
    fun `parseKey 正常拆分`() {
        assertEquals("LTAI5t" to "secret123", AliyunCloudAdapter.parseKey("LTAI5t:secret123"))
        assertEquals("id" to "s e:c", AliyunCloudAdapter.parseKey("id:s e:c")) // limit=2，secret 可含冒号
    }

    @Test
    fun `parseKey 非法输入容错`() {
        assertNull(AliyunCloudAdapter.parseKey(""))
        assertNull(AliyunCloudAdapter.parseKey("only-id"))
        assertNull(AliyunCloudAdapter.parseKey(":secret"))
        assertNull(AliyunCloudAdapter.parseKey("id:"))
        assertNull(AliyunCloudAdapter.parseKey("  :  "))
    }

    // ── 签名原语 ──────────────────────────────────────────────────────────────

    @Test
    fun `percentEncode RFC3986`() {
        assertEquals("a%20b%2Bc%2Ad~e", AliyunCloudAdapter.percentEncode("a b+c*d~e"))
        assertEquals("Action", AliyunCloudAdapter.percentEncode("Action"))
        assertEquals("%E4%BD%99%E9%A2%9D", AliyunCloudAdapter.percentEncode("余额"))
    }

    @Test
    fun `sha256Hex 已知向量`() {
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            AliyunCloudAdapter.sha256Hex(ByteArray(0)),
        )
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            AliyunCloudAdapter.sha256Hex("abc".toByteArray(Charsets.UTF_8)),
        )
    }

    @Test
    fun `canonicalRequest 结构与阿里云真实服务端哈希完全一致`() {
        val emptySha = AliyunCloudAdapter.sha256Hex(ByteArray(0))
        val headers = sortedMapOf(
            "host" to "business.aliyuncs.com",
            "x-acs-action" to "QueryCashCoupons",
            "x-acs-content-sha256" to emptySha,
            "x-acs-date" to "2026-12-29T05:52:29Z",
            "x-acs-signature-nonce" to "18115aa3-0510-47d8-80cd-b523f109337a",
            "x-acs-version" to "2017-12-14",
        )
        val cr = AliyunCloudAdapter.canonicalRequest(
            "GET", "/",
            "Action=QueryCashCoupons&EffectiveOrNot=true&Format=JSON&Version=2017-12-14",
            headers, emptySha,
        )
        // 与阿里云真实服务端返回的 CanonicalRequest SHA-256 逐位一致
        assertEquals(
            "fa8c56b712061853827475389655a8009498942e258d85e6efc2060594c37df8",
            AliyunCloudAdapter.sha256Hex(cr.toByteArray(Charsets.UTF_8)),
        )
    }

    @Test
    fun `acs3Authorization 结构与确定性`() {
        val headers = sortedMapOf("host" to "h", "x-acs-date" to "t")
        val a1 = AliyunCloudAdapter.acs3Authorization("AK", "SK", headers, "canonical")
        val a2 = AliyunCloudAdapter.acs3Authorization("AK", "SK", headers, "canonical")
        assertEquals(a1, a2)
        assertTrue(a1.startsWith("ACS3-HMAC-SHA256 Credential=AK, "))
        assertTrue(a1.contains("SignedHeaders=host;x-acs-date"))
        val sig = a1.substringAfter("Signature=")
        assertEquals(64, sig.length)
        assertTrue(sig.all { it.isDigit() || it in 'a'..'f' })
    }

    @Test
    fun `acsTimestamp UTC 格式`() {
        assertEquals("1970-01-01T00:00:00Z", AliyunCloudAdapter.acsTimestamp(0L))
        // 2027-01-01T00:00:00Z = 1798761600000
        assertEquals("2027-01-01T00:00:00Z", AliyunCloudAdapter.acsTimestamp(1_798_761_600_000L))
    }

    // ── parseAliyunTime ───────────────────────────────────────────────────────

    @Test
    fun `时间解析兼容两种格式并指向同一 UTC 时刻`() {
        // 2027-01-15T16:00:00Z（UTC）与 2027-01-16 00:00:00（GMT+8）是同一时刻
        val expected = 1_800_028_800_000L
        assertEquals(expected, AliyunCloudAdapter.parseAliyunTime("2027-01-15T16:00:00Z"))
        assertEquals(expected, AliyunCloudAdapter.parseAliyunTime("2027-01-16 00:00:00"))
    }

    @Test
    fun `时间解析缺字段容错`() {
        assertNull(AliyunCloudAdapter.parseAliyunTime(""))
        assertNull(AliyunCloudAdapter.parseAliyunTime("not-a-date"))
        assertNull(AliyunCloudAdapter.parseAliyunTime("2027-13-99 99:99:99"))
    }

    // ── parseMetrics ──────────────────────────────────────────────────────────

    private val now = 1_798_761_600_000L // 2027-01-01T00:00:00Z

    @Test
    fun `券求和与最早到期`() {
        val couponJson = """
            {"CashCoupons":{"CashCoupon":[
              {"ApplicableAmount":"100.50","ExpiryTime":"2027-01-15T16:00:00Z"},
              {"ApplicableAmount":"200","ExpiryTime":"2027-06-01T00:00:00Z"}
            ]}}
        """.trimIndent()
        val metrics = AliyunCloudAdapter.parseMetrics(couponJson, null, null, 0L, now)
        val coupon = metrics.firstOrNull { it.id == "coupon_second" }
        assertEquals(300.5, coupon?.currentValue ?: -1.0, 1e-6)
        assertEquals("CNY", coupon?.unit)
        val expiry = metrics.firstOrNull { it.id == "expiry_main" }
        assertEquals("天", expiry?.unit)
        assertEquals(1_800_028_800_000L, expiry?.resetAt) // 最早的一张券
        assertEquals(15.0, expiry?.currentValue ?: -1.0, 1e-6) // ceil(14.667) = 15
        assertEquals(MetricType.DURATION, expiry?.type)
    }

    @Test
    fun `余额与 ECS 实例计数`() {
        val balanceJson = """{"AvailableAmount":"88.20","Currency":"CNY"}"""
        val ecsJson = """
            {"TotalCount":3,"Instances":{"Instance":[
              {"Status":"Running","ExpiredTime":"2999-01-01T00:00:00Z"},
              {"Status":"Stopped","ExpiredTime":"2999-01-01T00:00:00Z"},
              {"Status":"Running","ExpiredTime":"2028-01-01T00:00:00Z"}
            ]}}
        """.trimIndent()
        val metrics = AliyunCloudAdapter.parseMetrics(null, balanceJson, ecsJson, 0L, now)
        val balance = metrics.firstOrNull { it.id == "balance_second" }
        assertEquals(88.2, balance?.currentValue ?: -1.0, 1e-6)
        val inst = metrics.firstOrNull { it.id == "instances_second" }
        assertEquals(2.0, inst?.currentValue ?: -1.0, 1e-6) // 2 台 Running
        assertEquals(3.0, inst?.totalValue ?: -1.0, 1e-6)
        assertEquals("台运行", inst?.unit)
        assertEquals(MetricType.STATUS, inst?.type)
        // 2999 永久实例的 ExpiredTime 不参与倒计时 → 最早为 2028-01-01（Running 那台）
        val expiry = metrics.firstOrNull { it.id == "expiry_main" }
        assertEquals(365.0, expiry?.currentValue ?: -1.0, 1e-6) // ceil(364.96) = 365
    }

    @Test
    fun `手动锚定早于券到期则取锚定`() {
        val couponJson = """{"CashCoupons":{"CashCoupon":[{"ApplicableAmount":"10","ExpiryTime":"2027-06-01T00:00:00Z"}]}}"""
        val manual = now + 3 * 86_400_000L // 3 天后
        val metrics = AliyunCloudAdapter.parseMetrics(couponJson, null, null, manual, now)
        val expiry = metrics.firstOrNull { it.id == "expiry_main" }
        assertEquals(manual, expiry?.resetAt)
        assertEquals(3.0, expiry?.currentValue ?: -1.0, 1e-6)
    }

    @Test
    fun `无任何数据返回空列表`() {
        assertTrue(AliyunCloudAdapter.parseMetrics(null, null, null, 0L, now).isEmpty())
        assertTrue(AliyunCloudAdapter.parseMetrics("not-json", "{}", null, 0L, now).isEmpty())
    }

    @Test
    fun `空账户也产出条目但券为零则省略`() {
        // 券 JSON 存在但数组为空 → couponSum=0 → 不产 coupon_second
        val emptyCoupons = """{"CashCoupons":{"CashCoupon":[]}}"""
        val metrics = AliyunCloudAdapter.parseMetrics(emptyCoupons, null, null, 0L, now)
        assertTrue(metrics.none { it.id == "coupon_second" })
        assertTrue(metrics.none { it.id == "expiry_main" })
    }

    @Test
    fun `真实BSS_Data包裹与无秒ExpiredTime均可解析`() {
        val couponJson = """
            {"Code":"Success","Success":true,"Data":{"CashCoupon":[
              {"Balance":"1,186.50","NominalValue":"1,500.00","ExpiryTime":"2027-01-11T00:00Z"}
            ]}}
        """.trimIndent()
        val balanceJson = """{"Code":"Success","Success":true,"Data":{"AvailableAmount":"0.00"}}"""
        val metrics = AliyunCloudAdapter.parseMetrics(couponJson, balanceJson, null, 0L, now)
        val expiry = metrics.firstOrNull { it.id == "expiry_main" }
        val coupon = metrics.firstOrNull { it.id == "coupon_second" }
        val balance = metrics.firstOrNull { it.id == "balance_second" }
        assertEquals(10.0, expiry?.currentValue ?: -1.0, 1e-6)
        assertEquals(1186.5, coupon?.currentValue ?: -1.0, 1e-6)
        assertEquals(0.0, balance?.currentValue ?: -1.0, 1e-6)
    }

    @Test
    fun `按量ECS的2099永久到期时间不参与倒计时`() {
        val ecsJson = """
            {"TotalCount":1,"Instances":{"Instance":[
              {"InstanceName":"xixi-hangzhou","InstanceType":"ecs.e-c1m1.large","Status":"Running",
               "InstanceChargeType":"PostPaid","RegionId":"cn-hangzhou","ExpiredTime":"2099-12-31T15:59Z"}
            ]}}
        """.trimIndent()
        val metrics = AliyunCloudAdapter.parseMetrics(null, null, ecsJson, 0L, now)
        assertTrue(metrics.none { it.id == "expiry_main" })
        assertTrue(metrics.any { it.id == "instances_second" && it.currentValue == 1.0 })
    }

    @Test
    fun `parseBillTotal 同时计入应付金额与优惠券抵扣`() {
        val billJson = """
            {"Code":"Success","Data":{"BillingCycle":"2026-12","Items":{"Item":[
              {"PretaxAmount":0.0,"DeductedByCoupons":1.85,"Currency":"CNY"},
              {"PretaxAmount":0.45,"DeductedByCoupons":0.0,"Currency":"CNY"}
            ]}}}
        """.trimIndent()
        assertEquals(2.30, AliyunCloudAdapter.parseBillTotal(billJson) ?: -1.0, 1e-6)
        assertEquals(0.0, AliyunCloudAdapter.parseBillTotal("""{"Data":{"Items":{"Item":[]}}}""") ?: -1.0, 1e-6)
        assertNull(AliyunCloudAdapter.parseBillTotal("not-json"))
    }

    @Test
    fun `billingMonthsBetween 跨年生成与上限截断`() {
        assertEquals(
            listOf("2026-11", "2026-12", "2027-01", "2027-02"),
            AliyunCloudAdapter.billingMonthsBetween("2026-11", "2027-02"),
        )
        assertEquals(
            listOf("2027-01", "2027-02"),
            AliyunCloudAdapter.billingMonthsBetween("2025-01", "2027-02", maxMonths = 2),
        )
        assertEquals(
            listOf("2026-12"),
            AliyunCloudAdapter.billingMonthsBetween("2026-12", "2026-12"),
        )
    }

    @Test
    fun `手动赠金余额按账单自动扣减并产出日计费与月累计`() {
        val dailyBill = """{"Code":"Success","Data":{"Items":{"Item":[{"PretaxAmount":0.0,"DeductedByCoupons":2.40}]}}}"""
        val month1Bill = """{"Code":"Success","Data":{"Items":{"Item":[{"PretaxAmount":10.0,"DeductedByCoupons":20.0}]}}}"""
        val month2Bill = """{"Code":"Success","Data":{"Items":{"Item":[{"PretaxAmount":5.0,"DeductedByCoupons":7.5}]}}}"""
        // 锚定 300 元，基线时已消费 10 元，跨两月共消费 30 + 12.5 = 42.5 元 → 扣减 32.5 元 → 剩余 267.5 元
        val metrics = AliyunCloudAdapter.parseMetrics(
            couponJson = """{"Code":"Success","Data":{"CashCoupon":[]}}""",
            balanceJson = """{"Code":"Success","Data":{"AvailableAmount":"0.00"}}""",
            ecsJson = null,
            manualExpiryAt = now + 90 * 86_400_000L,
            nowMs = now,
            dailyBillJson = dailyBill,
            dailyBillLabel = "昨日计费",
            monthBillJsons = listOf(month1Bill, month2Bill),
            manualCreditBalance = 300.0,
            creditBaselineSpent = 10.0,
        )
        val coupon = metrics.firstOrNull { it.id == "coupon_second" }
        assertEquals(267.5, coupon?.currentValue ?: -1.0, 1e-6)
        assertEquals(300.0, coupon?.totalValue ?: -1.0, 1e-6)
        val daily = metrics.firstOrNull { it.id == AliyunCloudAdapter.METRIC_DAILY_SPEND }
        assertEquals(2.40, daily?.currentValue ?: -1.0, 1e-6)
        assertEquals("昨日计费", daily?.label)
        val monthly = metrics.firstOrNull { it.id == AliyunCloudAdapter.METRIC_MONTH_SPEND }
        assertEquals(12.5, monthly?.currentValue ?: -1.0, 1e-6)
    }
}
