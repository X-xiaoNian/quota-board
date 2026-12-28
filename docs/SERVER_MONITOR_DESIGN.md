# 服务器监控接入设计方案（v2.x 规划）

> 适用场景：在现有 `quota-board`（AI 订阅余量看板）基础上，接入个人云服务器监控——以 **1 台阿里云 ECS（按量抵扣赠金）+ 2 台 AWS `t4g.micro`（同账号、ARM64、2 vCPU / 1 GiB、按量抵扣赠金）** 为基准场景，同时保持通用可扩展。

---

## 1. 设计目标与产品定位

从「AI 平台余量看板」平滑演进为「**个人订阅 & 云主机余量看板**」，保持**清爽、克制、轻盈、手机端一眼扫全**的基因：

1. **双层解耦，各司其职**：
   - **云账户层（零脚本，走云厂商只读 API）**：盯紧**赠金/代金券余额、到期倒计时、按量实例开关机态、防忘关反薅预警**。
   - **服务器节点层（纯 Python 3 零依赖只读探针 `qb-agent`）**：盯紧 **CPU、内存 + Swap（专为 1 GiB `t4g.micro` 优化）、磁盘、Load、Uptime、月流量、离线告警**。
2. **复用现有底座**：复用 [`MonitorInstanceEntity`](../app/src/main/java/com/glmquota/widget/data/MonitorModels.kt)、[`RefreshEngine`](../app/src/main/java/com/glmquota/widget/data/RefreshEngine.kt)、[`AlertNotifier`](../app/src/main/java/com/glmquota/widget/data/AlertNotifier.kt)、[`KeyCrypto`](../app/src/main/java/com/glmquota/widget/data/KeyCrypto.kt) 与 Porcelain & Obsidian / Fluid Glass 设计系统。
3. **AI 运维友好**：所有服务端安装、防火墙放行、云厂商只读权限配置均提供**可直接复制给 AI 的提示词**，App 内「添加监控」向导也提供「一键复制 AI 部署提示词」。

---

## 2. 信息架构与实例模型

首页（`QuotaConfigActivity`）顶部增加轻量分段筛选：**`全部` / `AI 订阅` / `服务器`**。

在 `服务器` 分组下，按业务归属分为两类卡片（共 5 个独立监控实例）：

| 层级 | 来源 ID | 实例示例 | 核心指标 | 刷新策略 |
|---|---|---|---|---|
| **云账户层** | `aliyun_cloud` | 阿里云主账号 | 赠金总额、**最早到期倒计时**、现金余额、ECS 运行数 | 自动 2–6h（手动随时） |
| **云账户层** | `aws_cloud` | AWS 主账号 | **赠金到期倒计时**（手动锚定）、EC2 运行数、Free Tier / Budgets | 自动 2–6h（手动随时） |
| **节点层** | `server_agent` | 阿里云 · ECS<br>AWS · t4g-1<br>AWS · t4g-2 | 在线/延迟、CPU%、内存 MiB + Swap、磁盘 GB/%、Load、Uptime、流量 | 自动 15min（60s 冷却） |

> **为什么按「云账号 + 独立节点」拆开？**
> - 两台 AWS `t4g.micro` 共享同一个账号的赠金，按账号建卡不重复填 AK/SK、赠金不重复扣减。
> - 节点挂机不影响看云账号赠金；云 API 限频不影响看节点实时内存/磁盘。
> - 如果未来新增第 2 个 AWS 账号或其他小厂 VPS，直接再加实例即可，零结构改动。

---

## 3. 数据采集方案

### 3.1 云账户层（纯 Kotlin 签名，零云 SDK 依赖）

1. **阿里云（`aliyun_cloud`）**
   - 鉴权：RAM 只读子账号 `AccessKeyId` / `AccessKeySecret`（AES-256-GCM 加密存 `apiKeyEnc`），纯 Kotlin 实现 ACS3-HMAC-SHA256 签名。
   - 免费接口：
     - `bssopenapi.aliyuncs.com` → `QueryCashCoupons`（代金券/赠金余额 + 每张券 `ExpiryTime`）
     - `bssopenapi.aliyuncs.com` → `QueryAccountBalance`（账户现金余额）
     - `ecs.<region>.aliyuncs.com` → `DescribeInstances`（按量 ECS 实例名、规格、运行态、`ExpiredTime`）
   - 最小权限：`AliyunBSSReadOnlyAccess` + `AliyunECSReadOnlyAccess`。

2. **AWS（`aws_cloud`）**
   - 鉴权：IAM 只读子账号 `AccessKeyId` / `SecretAccessKey` + `Region`（如 `ap-northeast-1`），纯 Kotlin 实现 AWS SigV4 签名。
   - 免费接口：
     - `ec2.<region>.amazonaws.com` → `DescribeInstances`（两台 `t4g.micro` 的 `State`、`LaunchTime`、公网 IP）
     - `freetier.us-east-1.amazonaws.com` → `GetFreeTierUsage`（可选，免费套餐 750h 余量）
     - `budgets.amazonaws.com` → `DescribeBudgets`（可选，前 2 个预算免费查询）
   - **关于 AWS Credits（赠金）的现实约束与补齐**：
     - AWS 官方**没有公开 REST API** 查询 Credits 页面的剩余额与到期日；Cost Explorer 按次收费（\$0.01/次）且不返回赠金余额与到期日，因此**绝不调用 Cost Explorer**。
     - 添加/编辑 AWS 账号卡时支持**手动锚定赠金到期日 & 初始余额**（也支持不填 IAM Key 的纯手动到期卡模式），自动计算剩余天数并与 EC2 运行态联动预警。

### 3.2 服务器节点层（纯 Python 3 零依赖探针 `qb-agent`）

为什么不用 AWS CloudWatch Agent？
- AWS 默认不采集内存与磁盘；装官方 CloudWatch Agent 在 1 GiB `t4g.micro` 上会吃掉 ~100 MB 内存，且自定义指标超免费层会额外扣费（\$0.30/指标/月）。

`server-agent/qb_agent.py` 设计规格：
- **纯 Python 3 标准库实现**（零 `pip install`、零第三方依赖、无需装 Go 环境），常驻内存 ~12–15 MB，直接读 Linux `/proc` 与 `os.statvfs`，不 fork 子进程。
- **严格只读**：仅开放 `GET /metrics`（需要 `Authorization: Bearer <token>`）与 `GET /health`（无敏感信息，仅返回 `ok`），绝不提供任何写/执行接口。
- **响应 JSON 协议（schema v1）**：
  ```json
  {
    "schema": "qb-agent/v1",
    "ts": 1766920000,
    "hostname": "aws-t4g-1",
    "os": "Ubuntu 24.04 LTS",
    "arch": "aarch64",
    "cpu_cores": 2,
    "uptime_sec": 3628800,
    "cpu_pct": 12.4,
    "load": [0.18, 0.22, 0.19],
    "mem": {
      "used_mb": 492,
      "total_mb": 968,
      "avail_mb": 476,
      "pct": 50.8
    },
    "swap": {
      "used_mb": 64,
      "total_mb": 1024,
      "pct": 6.3
    },
    "disks": [
      { "mount": "/", "used_gb": 14.2, "total_gb": 20.0, "pct": 71.0 }
    ],
    "net": {
      "iface": "ens5",
      "rx_bytes": 50541363200,
      "tx_bytes": 117859942400,
      "rx_rate_kbps": 12.5,
      "tx_rate_kbps": 34.2
    }
  }
  ```

---

## 4. App 内部架构改动设计

### 4.1 数据层（Room + Models）
1. **`MetricType` 扩展**（`data/MonitorModels.kt`）：
   - 启用已预留的 `DURATION`：到期剩余天数（`currentValue = 剩余天数`，`resetAt = 到期时间戳 ms`）。
   - 新增 `USAGE_PERCENT`：**负载型百分比**（CPU / 内存 / 磁盘，**数值越高越危险**；与 `PERCENTAGE` 剩余百分比语义反转）。
   - 新增 `STATUS`：在线态 / 运行实例数（如 `2/2 运行中`）。
2. **`MonitorInstanceEntity` 扩展**：
   - 新增 `metaJson: String = ""`（Room migration `vN -> vN+1`），存放非密钥扩展配置：如云 Region、手动锚定的赠金到期时间戳/金额、节点自定义内存/磁盘阈值、绑定的云厂商标识（`aliyun` / `aws` / `generic`）。
3. **`SourceSpecs.kt` 扩展**：
   - 新增 `enum class SourceCategory { AI_QUOTA, CLOUD_ACCOUNT, SERVER_NODE }`。
   - `SourceSpec` 新增 `category: SourceCategory = SourceCategory.AI_QUOTA` 与 `minAutoRefreshMs: Long = 15 * 60_000L`。
   - 新增 3 个来源：`ALIYUN_CLOUD`、`AWS_CLOUD`、`SERVER_AGENT`。

### 4.2 视觉语义与 Fluid Glass 适配（`ui/QBFluid.kt`）
- **`USAGE_PERCENT` 反向色板**：
  - `< 60%` → `HEALTHY`（翡翠绿）
  - `60% – 79%` → `CAUTION`（琥珀橙）
  - `≥ 80%` → `ALERT`（珊瑚红）
- **`DURATION` 到期色板**：
  - `> 30 天` → `HEALTHY`
  - `8 – 30 天` → `CAUTION`
  - `≤ 7 天`（或已过期）→ `ALERT`

### 4.3 页面与交互
- **首页（`QuotaConfigActivity`）**：
  - 顶部轻分段：`全部` / `AI 订阅` / `服务器`。
  - Hero 卡新增 2 种形态：
    - **云账户到期卡**：大字 `剩 N 天` + 到期日期 + 赠金余额砖 + 实例运行态砖。
    - **服务器节点卡**：在线状态 & RTT + CPU / 内存（附 `MiB` 与 Swap）/ 磁盘三条 `QBFluidBar` + Uptime / 流量。
  - 原「近 24 小时消耗榜」仅统计 `AI_QUOTA` 实例。
- **添加向导（`AddMonitorActivity`）**：
  - 选平台时按「AI 订阅」与「云服务器 / 节点」分组。
  - 选 `SERVER_AGENT` / `ALIYUN_CLOUD` / `AWS_CLOUD` 时，提供**「一键复制 AI 配置提示词」**按钮，直接复制发给管理服务器的 AI 即可拿到 Endpoint + Token 或指导生成只读 Key。
- **详情页（`MonitorDetailActivity`）**：
  - 云账户：到期倒计时 + 阿里云代金券明细列表 / AWS 手动赠金编辑 + 名下实例列表。
  - 节点：CPU / 内存 + Swap / 磁盘详情 + 24h 内存/CPU 趋势折线（复用 `QBSparkline`）+ 磁盘分区与流量 + 阈值编辑。

### 4.4 4×2 桌面小组件（`QuotaWidgetLargeProvider`）
- **服务器总览卡（最契合 1 阿里云 + 2 AWS）**：
  - 顶栏：紧凑显示云账户最早到期（如 `阿里云 剩42天 · AWS 剩118天`）。
  - 主体：3 行紧凑节点条，每行展示 `● 节点名` + `C%` / `M%` / `D%` + 延迟。
- **单节点 / 单云账号卡**：支持绑定单个节点或单个云账户。

### 4.5 分级预警（`AlertNotifier` + `NotifierPolicy`）
- **到期防反薅**：剩 `30 天` → `7 天` → `3 天` → `1 天` 跨级提醒；若到期 ≤ 7 天且检测到按量实例仍为 `Running`，通知文案明确提醒「仍有 N 台实例运行中，请及时关机/释放防扣费」。
- **节点健康**：内存 ≥ 85%、磁盘 ≥ 85%（≥ 95% 强预警）、连续 2 次探测失败报离线（避免手机切网单次误报）。

---

## 5. 分期实施路线

| 阶段 | 目标 | 交付物 |
|---|---|---|
| **Phase 0（本轮）** | 设计定稿 + 纯 Python 探针 + AI 运维提示词教程 | `docs/SERVER_MONITOR_DESIGN.md`、`server-agent/qb_agent.py`、`server-agent/README.md` |
| **Phase 1** | 底层抽象 + 节点监控闭环 | `SourceCategory`、`USAGE_PERCENT` 反向色板、`ServerAgentAdapter`、首页分类、节点 Hero/列表/详情/告警、添加页「一键复制 AI 提示词」 |
| **Phase 2** | 阿里云 & AWS 云账户与赠金到期 | `AliyunCloudAdapter`（ECS + 代金券 + 余额）、`AwsCloudAdapter`（EC2 + Free Tier + 手动赠金锚定）、阶梯到期防反薅通知 |
| **Phase 3** | 4×2 服务器桌面小组件 | 服务器总览卡（到期 + 3 节点）与单节点/单云账号版式 |

---

## 6. 部署与接入教程（含可直接粘贴给 AI 的提示词）

完整步骤与可直接复制给 AI 的提示词见：[server-agent/README.md](../server-agent/README.md)。
