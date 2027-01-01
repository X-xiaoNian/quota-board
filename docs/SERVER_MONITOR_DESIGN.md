# 云账户与服务器监控架构设计

> **文档状态**：已落地实施（Phase 1–3 全链路完成 + v1.44–v1.49 进阶雷达） · **对应基线**：`v1.54`
> **关联文档**：[项目主页](../README.md) · [探针部署与云凭证教程](../server-agent/README.md) · [设计规范](DESIGN.md) · [更新日志](../CHANGELOG.md)

---

## 1. 架构定位与设计目标

在 `quota-board` 既有 AI 订阅余量看板的基础上，平滑扩展为面向个人开发者的 **「AI 订阅 + 云账户赠金 + Linux 节点资源」三域统一监控看板**，以「1 台阿里云 ECS + 2 台 AWS `t4g.micro`（1 GiB 小机）」为典型基准场景，同时支持任意多账号与多主机扩展。

1. **双层解耦，各司其职**：
   - **云账户层（免探针、免 SDK，纯 Kotlin 签名）**：聚焦 **赠金 / 代金券 / 储值卡余额、最早到期倒计时、按量实例运行态、账单自动扣减与防忘关反薅预警**。
   - **服务器节点层（纯 Python 3 零依赖探针 `qb-agent`）**：聚焦 **CPU、内存 + Swap（专为 1 GiB 小机优化）、磁盘分区、Load、Uptime、实时网速、RTT、Top 5 内存进程与 Docker 容器状态**。
2. **复用核心底座**：复用 [`MonitorInstanceEntity`](../app/src/main/java/com/glmquota/widget/data/MonitorModels.kt)、[`RefreshEngine`](../app/src/main/java/com/glmquota/widget/data/RefreshEngine.kt)、[`AlertNotifier`](../app/src/main/java/com/glmquota/widget/data/AlertNotifier.kt)、[`KeyCrypto`](../app/src/main/java/com/glmquota/widget/data/KeyCrypto.kt) 与 Fluid Glass 设计系统。
3. **AI 运维友好**：所有探针部署与云厂商最小权限只读策略均提供可直接复制给 AI 运维助手的提示词（见 [`server-agent/README.md`](../server-agent/README.md)，App 添加向导内亦可一键复制）。

---

## 2. 总体通信与分层架构

```mermaid
flowchart LR
    subgraph Phone["Android 客户端 · quota-board"]
        UI["服务器 Tab / 详情页 / 4×2 小组件<br/>云详情内嵌节点 · ECG 实时雷达"]
        Engine["RefreshEngine<br/>云账户 2h 节流 · 节点 15min / 60s 冷却"]
        Adapters["AliyunCloudAdapter (ACS3)<br/>AwsCloudAdapter (SigV4)<br/>ServerAgentAdapter (qb-agent/v1)"]
        Alert["AlertNotifier<br/>30/7/3/1天防反薅 · 内存磁盘 · 离线防抖"]
        UI --> Engine --> Adapters
        Engine --> Alert
    end

    subgraph Cloud["云厂商免费只读 API（免 SDK）"]
        Aliyun["阿里云<br/>business.aliyuncs.com<br/>ecs.<region>.aliyuncs.com"]
        AWS["AWS<br/>ec2.<region>.amazonaws.com<br/>freetier.us-east-1.amazonaws.com"]
    end

    subgraph Nodes["Linux 服务器节点（纯 Python 3）"]
        Agent["qb-agent (:19876)<br/>/proc · statvfs · docker.sock"]
    end

    Adapters -- "HTTPS · RAM 只读 AK/SK" --> Aliyun
    Adapters -- "HTTPS · IAM 只读 AK/SK" --> AWS
    Adapters -- "HTTP(S) · Bearer Token" --> Agent
```

### 实例模型与关联策略

| 层级 | 来源 ID | 典型实例 | 核心指标 | 自动刷新策略 |
| :--- | :--- | :--- | :--- | :--- |
| **云账户层** | `aliyun_cloud` | 阿里云主账号 | 卡券聚合余额、最早到期倒计时、现金余额、日/月账单扣减、ECS 全地域扫描 | 最小间隔 2 小时（手动不限） |
| **云账户层** | `aws_cloud` | AWS 主账号 | 赠金到期倒计时与余额（按运行 EC2 估算日费自动扣减）、多 Region EC2、Free Tier | 最小间隔 2 小时（手动不限） |
| **节点层** | `server_agent` | 阿里云 ECS / AWS `t4g` 节点 | 在线态与 RTT、CPU%、内存 MiB + Swap、磁盘 GiB/%、Load、网速、Top 5 进程与 Docker | 随 WorkManager 周期（60s 手动冷却） |

> [!TIP]
> **内嵌关联节点与去重展示（v1.46–v1.48）**：已关联到阿里云或 AWS 云账户的 `qb-agent` 节点，会在对应云账户详情页直接内嵌渲染（CPU / 内存 / 磁盘 / 网速与 24h 趋势），并自动从首页「服务器」Tab 的独立节点列表中隐藏以消除重复（异常红点仍实时保留）。

---

## 3. 数据采集与协议规范

### 3.1 云账户层（纯 Kotlin 签名，零第三方 SDK）

#### 阿里云（`AliyunCloudAdapter`）
- **鉴权与签名**：RAM 只读子账号 `AccessKey ID / Secret` 经 AndroidKeyStore AES-256-GCM 加密存储，纯 Kotlin 实现 `ACS3-HMAC-SHA256` 签名。
- **调用的免费只读接口**：
  - `business.aliyuncs.com`：`QueryCashCoupons`（代金券）、`QueryPrepaidCards`（储值卡）、`QueryRedeem`（兑换券）、`QueryAccountBalance`（现金余额）、`QueryAccountBill`（按日账单）与 `QueryBillOverview`（按月账单）。
  - `ecs.<region>.aliyuncs.com`：`DescribeInstances`（支持单地域或未命中时自动并发扫描 12 个常用国内/海外地域；自动跳过 `PostPaid` 按量实例的 `2099-12-31` 占位到期日）。
- **赠金自动扣减**：支持手动锚定当前赠金余额与起算日，后续刷新自动按 `PretaxAmount + DeductedByCoupons` 扣减真实账单消耗。
- **最小 RAM 权限**：`AliyunBSSReadOnlyAccess` + `AliyunECSReadOnlyAccess`。

#### AWS（`AwsCloudAdapter`）
- **鉴权与签名**：IAM 只读子账号 `AccessKey ID / Secret` + 单/多 Region（逗号分隔，如 `ap-northeast-1,ap-southeast-1`），纯 Kotlin 实现 `AWS SigV4` 签名；亦支持不填 Key 的纯手动到期卡模式。
- **调用的免费只读接口**：
  - `ec2.<region>.amazonaws.com`：`DescribeInstances`（采集实例名称、规格、运行状态与公网 IPv4）。
  - `freetier.us-east-1.amazonaws.com`：`GetFreeTierUsage`（可选，免费层 750h 余量）。
- **赠金约束与日费自动扣减**：AWS 官方未提供免费读取 Credits 余额与到期日的 API（Cost Explorer 按次计费 \$0.01/次，客户端**绝不调用**）。用户在 App 内锚定赠金到期日与余额后，客户端基于运行中 EC2 实例规格 + 区域 + 公网 IPv4（\$0.005/h）自动估算日费扣减，并支持手动覆盖每日费用。

### 3.2 服务器节点层（`qb-agent` 纯 Python 3 零依赖探针）

相比官方 CloudWatch Agent（在 1 GiB `t4g.micro` 上占用 ~100 MiB 内存且自定义指标超免费层会额外计费），[`server-agent/qb_agent.py`](../server-agent/qb_agent.py) 具备以下优势：
- **零外部依赖**：仅依赖 Python 3 标准库，直接读取 `/proc`、`os.statvfs` 与可选 `/var/run/docker.sock`，常驻内存仅约 12–15 MiB。
- **严格只读**：仅暴露 `GET /metrics`（强制 `Authorization: Bearer <token>`）与 `GET /health`（返回 `ok`），绝不提供任何写操作或命令执行入口。

#### 响应 JSON 协议（`qb-agent/v1`，向后兼容）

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
  "mem": { "used_mb": 492, "total_mb": 968, "avail_mb": 476, "pct": 50.8 },
  "swap": { "used_mb": 64, "total_mb": 1024, "pct": 6.3 },
  "disks": [{ "mount": "/", "used_gb": 14.2, "total_gb": 20.0, "pct": 71.0 }],
  "net": {
    "iface": "ens5",
    "rx_bytes": 50541363200,
    "tx_bytes": 117859942400,
    "rx_rate_kbps": 12.5,
    "tx_rate_kbps": 34.2
  },
  "processes": [{ "pid": 1204, "name": "python3", "mem_mb": 14.2 }],
  "docker": [{ "name": "nginx", "state": "running", "status": "Up 12 days" }]
}
```

---

## 4. 客户端核心实现要点

| 层次 | 实现说明 |
| :--- | :--- |
| **数据模型与持久化** | `MetricType` 支持 `USAGE_PERCENT`（负载反向百分比）、`DURATION`（到期天数）与 `STATUS`；Room v3 为 `MonitorInstanceEntity` 增加 `metaJson` 存储非密钥配置（Region、手动赠金锚点、关联节点 ID、自定义日费等），并完整支持无密钥配置导出导入。 |
| **反向与到期语义色** | 负载型 `< 60%` 翡翠绿 / `60–79%` 琥珀橙 / `≥ 80%` 珊瑚红；到期天数 `> 30 天` 绿 / `8–30 天` 琥珀 / `≤ 7 天` 红。 |
| **实时雷达与透视** | 服务器详情页（`QBServerRadar.kt`）提供每 2.5 秒实时滚动的发光 ECG 心跳波形（RTT + 上下行网速，退后台自动暂停），同步展示 `/proc` Top 5 内存进程与 Docker 容器运行态。 |
| **4×2 桌面小组件** | 新增 `widget_server_large`、`widget_cloud_large` 与 `widget_server_overview_large` 三套版式，支持单节点、单云账户及「云到期 + 3 节点」混合总览。 |
| **分级预警与防抖** | 云赠金按 `30 / 7 / 3 / 1` 天阶梯提醒（≤7 天且仍有运行实例时强提示关机/释放防反薅）；服务器节点支持内存/磁盘独立跨级预警及连续 2 次失败离线防抖。 |

---

## 5. 部署与接入指南

完整的 `qb-agent` 探针部署脚本、systemd 服务模板、阿里云 RAM 与 AWS IAM 最小权限策略（含可直接粘贴给 AI 运维助手的提示词）请参阅：[**`server-agent/README.md`**](../server-agent/README.md)。
