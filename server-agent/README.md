# 服务器与云账号接入教程（含可直接粘贴给 AI 的提示词）

本目录提供 `quota-board` 的极轻量纯 Python 3 只读探针 [`qb_agent.py`](qb_agent.py)，以及给 AI 运维助手直接执行的部署提示词和阿里云 / AWS 只读凭证获取指南。

- **零额外环境**：只需系统自带 `python3`（标准库实现，无 `pip install`，无需 Go/Node）。
- **低内存占用**：常驻约 12–15 MiB，专为 1 GiB 的 AWS `t4g.micro` 等小机优化。
- **严格只读**：只开放 `GET /metrics`（需要 `Bearer Token`）与 `GET /health`，不包含任何执行或写入接口。

---

## 一、部署节点探针 `qb-agent`（3 台服务器各执行一次）

### 方式 A：直接把下面这段提示词复制发给管理你服务器的 AI

> 适用对象：你的阿里云 ECS、AWS `t4g.micro` #1、AWS `t4g.micro` #2。直接整段复制发给对应服务器的 AI 即可。

````text
请帮我在这台 Linux 服务器上部署一个极轻量的纯 Python 3 只读监控探针 qb-agent，用于手机端 quota-board 查看 CPU、内存、Swap、磁盘、负载和流量。要求如下：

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
   - 云控制台是否还需要放行安全组端口：是/否（具体端口号）
````

### 安全建议（可选）
- **最省心**：直接用高端口 `19876` + 64 位随机 Bearer Token，在安全组放行 TCP `19876`。
- **更安全（推荐）**：如果机器上已有 Caddy/Nginx 和域名，把 `QB_HOST` 改为 `127.0.0.1`，通过 HTTPS 反代 `/metrics`；或者手机与服务器组 Tailscale，不向公网暴露任何端口。

---

## 二、获取阿里云只读凭证（看赠金余额 + 到期时间 + ECS 状态）

> **最小权限原则**：不要用主账号 AK/SK，创建一个**仅只读**的 RAM 子账号。

### 手动步骤（约 2 分钟）
1. 登录 [阿里云 RAM 控制台](https://ram.console.aliyun.com/users) → **身份管理 → 用户 → 创建用户**。
2. 勾选 **OpenAPI 调用访问**，用户名可填 `quota-board-ro`。
3. 保存生成的 `AccessKey ID` 和 `AccessKey Secret`。
4. 点该用户的 **添加权限**，仅勾选这两条系统只读策略：
   - `AliyunBSSReadOnlyAccess`（查代金券/赠金余额、到期日、账户余额）
   - `AliyunECSReadOnlyAccess`（查 ECS 实例运行态与规格）
5. 记下你 ECS 所在的 **Region ID**（如上海 `cn-shanghai`、北京 `cn-beijing`、香港 `cn-hongkong`、新加坡 `ap-southeast-1`）。

### 如果你通过 AI 操作阿里云 CLI（`aliyun`），可直接粘贴：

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

## 三、获取 AWS 只读凭证（看两台 `t4g.micro` 运行态 + Free Tier + 赠金到期）

> **重要说明**：AWS 官方**没有公开 API** 读取控制台 Credits 页面的赠金余额与到期日，因此：
> - **自动层**（IAM 只读 Key，完全免费）：自动同步两台 `t4g.micro` 运行/关机态、Free Tier 750h 余量、Budgets 消费（绝不调用收费的 Cost Explorer）。
> - **赠金到期锚定**：你在 AWS 控制台看一眼 Credits 页面的到期日和余额，填进 App 即可自动倒计时 + 到期前 30/7/3/1 天防忘关机强预警。

### 手动步骤（约 3 分钟）
1. 登录 [AWS IAM 控制台](https://us-east-1.console.aws.amazon.com/iam/home#/users) → **Users → Create user**，命名 `quota-board-ro`（不勾选 Console access）。
2. 在权限页选择 **Attach policies directly → Create policy → JSON**，粘贴下面这段**最小只读策略**：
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
3. 把该策略绑定到 `quota-board-ro` → 进入用户详情 → **Security credentials → Create access key**（选 Other）→ 保存 `Access Key ID` 和 `Secret Access Key`。
4. 记下两台 `t4g.micro` 所在的 **Region**（例如东京 `ap-northeast-1`、新加坡 `ap-southeast-1`、美东 `us-east-1`；如跨区可填多个）。
5. 打开 [AWS Billing → Credits](https://us-east-1.console.aws.amazon.com/billing/home#/credits)，记下当前赠金的 **剩余金额** 与 **到期日期（Expiration date）**，填入 App 的 AWS 账号卡。

### 如果你通过 AI 操作 AWS CLI（`aws`），可直接粘贴：

````text
请帮我在当前 AWS 账号创建一个仅供 quota-board 手机看板使用的「最小权限只读 IAM 用户」：
1. 创建 IAM 用户 `quota-board-ro`。
2. 创建并绑定内联只读策略 `QuotaBoardReadOnly`，仅允许以下 4 个只读 Action（Resource: "*"）：
   - ec2:DescribeInstances
   - ec2:DescribeInstanceStatus
   - freetier:GetFreeTierUsage
   - budgets:ViewBudget
3. 为该用户创建 Access Key。
4. 顺便用 `aws ec2 describe-instances` 帮我确认两台 t4g.micro 所在的 Region 和 Instance ID。
5. 最后按以下格式输出给我：
   - Access Key ID
   - Secret Access Key
   - Region（及两台 t4g.micro 的 Instance ID / 名称）
   - 并提醒我去 AWS Billing -> Credits 页面抄一下赠金剩余金额与到期日期填入 App。
````
