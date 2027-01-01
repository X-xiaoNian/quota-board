# 服务器探针部署与云账户只读凭证指南

本指南覆盖 `quota-board` 的轻量级只读服务器探针 [`qb_agent.py`](qb_agent.py) 的部署流程，以及阿里云 / AWS 最小权限只读凭证的创建步骤（均附可直接复制给 AI 运维助手执行的标准提示词）。

| 特性 | 说明 |
| :--- | :--- |
| **零额外依赖** | 仅使用系统自带 `python3` 标准库，无需 `pip install`、Go 或 Node 运行时 |
| **极低内存占用** | 常驻内存约 `12–15 MiB`，专为 1 GiB 的 AWS `t4g.micro` 等轻量云主机优化 |
| **严格只读安全** | 仅暴露 `GET /metrics`（强制 `Bearer Token`）与 `GET /health`，无任何写操作或执行接口 |
| **进阶透视能力** | 自动采集 CPU、内存/Swap、磁盘、Load、实时网速、`/proc` Top 5 内存进程与可选 Docker 容器状态 |

> **快速导航**：[一、部署节点探针 `qb-agent`](#一部署节点探针-qb-agent) · [二、获取阿里云只读凭证](#二获取阿里云只读凭证) · [三、获取 AWS 只读凭证](#三获取-aws-只读凭证) · [返回项目主页](../README.md)

---

## 一、部署节点探针 `qb-agent`

适用于阿里云 ECS、AWS EC2 或任意 Linux 服务器。

### 方式 A：直接复制提示词发给 AI 运维助手（推荐）

````text
请帮我在这台 Linux 服务器上部署一个极轻量的纯 Python 3 只读监控探针 qb-agent，用于手机端 quota-board 查看 CPU、内存、Swap、磁盘、负载、网速、Top 5 进程与 Docker 容器状态。要求如下：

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
   - User=nobody（或最小权限非 root 只读用户，确认可读 /proc；如需读取 Docker 状态可加入 docker 组）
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
   - 云控制台是否还需要放行安全组端口：是/否（具体端口号）
````

> [!TIP]
> **网络安全建议**：
> - **快捷方案**：高端口 `19876` + 64 位随机 Bearer Token，在云安全组放行 TCP `19876`。
> - **加固方案（推荐）**：若主机已部署 Caddy / Nginx 与域名，将 `QB_HOST` 设为 `127.0.0.1` 并通过 HTTPS 反代 `/metrics`；或通过 Tailscale 组网访问，不向公网暴露端口。

---

## 二、获取阿里云只读凭证

用于自动拉取 **代金券 / 储值卡 / 兑换券聚合余额、最早到期倒计时、现金余额、按日/按月账单消耗与 ECS 运行态**。

> [!IMPORTANT]
> **最小权限原则**：请勿使用阿里云主账号 AK/SK，务必创建**仅具备只读权限**的 RAM 子账号。

### 手动配置步骤（约 2 分钟）

1. 登录 [阿里云 RAM 控制台](https://ram.console.aliyun.com/users) → **身份管理 → 用户 → 创建用户**。
2. 仅勾选 **OpenAPI 调用访问**（无需控制台登录），用户名可设为 `quota-board-ro`。
3. 妥善保存生成的 `AccessKey ID` 与 `AccessKey Secret`。
4. 进入该用户的 **添加权限**，**仅勾选**以下两条系统只读策略：
   - `AliyunBSSReadOnlyAccess`（查询卡券/赠金余额、到期日、现金余额与账单）
   - `AliyunECSReadOnlyAccess`（查询 ECS 实例规格与运行状态）
5. 记录 ECS 所在 **Region ID**（如 `cn-shanghai`、`cn-beijing`、`cn-hongkong`、`ap-southeast-1`；如未填写或跨区，App 亦支持自动扫描 12 个常用地域）。

### AI 运维提示词（适用于已配置 `aliyun` CLI 的环境）

````text
请帮我在阿里云创建一个仅供 quota-board 手机看板使用的「只读 RAM 子账号」，要求最小权限：
1. 创建 RAM 用户 `quota-board-ro`（仅 OpenAPI 访问，不开控制台登录）。
2. 为其授予且仅授予以下两条只读策略：
   - AliyunBSSReadOnlyAccess
   - AliyunECSReadOnlyAccess
3. 为该用户创建一对 AccessKey，并查询我当前 ECS 实例所在的 Region ID。
4. 最后按以下格式输出给我（注意提醒我妥善保管 Secret）：
   - AccessKey ID
   - AccessKey Secret
   - Region ID
````

---

## 三、获取 AWS 只读凭证

用于自动同步 **多 Region EC2 运行状态、Free Tier 750h 余量**，并结合手动锚定的赠金余额实现 **按运行 EC2 规格自动估算日费扣减与 30 / 7 / 3 / 1 天到期防反薅提醒**。

> [!NOTE]
> **关于 AWS Credits（赠金）的说明**：
> - **自动同步层（免费只读 API）**：读取 EC2 运行态与可选 Free Tier 余量，**绝不调用收费的 Cost Explorer**。
> - **赠金锚定层**：AWS 官方无免费 API 读取控制台 Credits 余额与到期日；请在 AWS 控制台查看后填入 App，客户端将自动计算倒计时并按运行实例规格估算每日扣减。

### 手动配置步骤（约 3 分钟）

1. 登录 [AWS IAM 控制台](https://us-east-1.console.aws.amazon.com/iam/home#/users) → **Users → Create user**，命名 `quota-board-ro`（不勾选 Console access）。
2. 在权限页选择 **Attach policies directly → Create policy → JSON**，粘贴以下最小只读策略：
   ```json
   {
     "Version": "2012-10-17",
     "Statement": [
       {
         "Sid": "QuotaBoardReadOnly",
         "Effect": "Allow",
         "Action": [
           "ec2:DescribeInstances",
           "ec2:DescribeInstanceStatus",
           "freetier:GetFreeTierUsage",
           "budgets:ViewBudget"
         ],
         "Resource": "*"
       }
     ]
   }
   ```
3. 将该策略绑定至 `quota-board-ro` → 进入 **Security credentials → Create access key**（用途选 Other）→ 保存 `Access Key ID` 与 `Secret Access Key`。
4. 记录 EC2 所在 **Region**（支持逗号分隔多区域，如 `ap-northeast-1,ap-southeast-1`）。
5. 打开 [AWS Billing → Credits](https://us-east-1.console.aws.amazon.com/billing/home#/credits)，记录当前赠金 **剩余金额（USD）** 与 **到期日期（Expiration date）**，填入 App 的 AWS 账号卡片。

### AI 运维提示词（适用于已配置 `aws` CLI 的环境）

````text
请帮我在当前 AWS 账号创建一个仅供 quota-board 手机看板使用的「最小权限只读 IAM 用户」：
1. 创建 IAM 用户 `quota-board-ro`。
2. 创建并绑定内联只读策略 `QuotaBoardReadOnly`，仅允许以下 4 个只读 Action（Resource: "*"）：
   - ec2:DescribeInstances
   - ec2:DescribeInstanceStatus
   - freetier:GetFreeTierUsage
   - budgets:ViewBudget
3. 为该用户创建 Access Key。
4. 顺便用 `aws ec2 describe-instances` 帮我确认运行中实例所在的 Region 和 Instance ID。
5. 最后按以下格式输出给我：
   - Access Key ID
   - Secret Access Key
   - Region（及实例的 Instance ID / 名称）
   - 并提醒我去 AWS Billing -> Credits 页面记录赠金剩余金额与到期日期填入 App。
````
