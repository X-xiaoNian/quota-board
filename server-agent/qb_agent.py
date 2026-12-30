#!/usr/bin/env python3
"""
qb-agent — quota-board 极轻量纯 Python 3 只读服务器探针（零第三方依赖）

特性：
  - 仅使用 Python 3 标准库，无需 pip install，无需 Go/Node 运行环境
  - 专为 1 GiB 内存小机（如 AWS t4g.micro）优化：直接读取 /proc 与 statvfs，常驻内存 ~12-15 MiB
  - 严格只读：仅暴露 GET /metrics（需 Bearer Token）与 GET /health，不含任何执行/写接口

环境变量：
  QB_HOST    监听地址，默认 0.0.0.0（若走本机 Caddy/Nginx 反代可设为 127.0.0.1）
  QB_PORT    监听端口，默认 19876
  QB_TOKEN   鉴权 Bearer Token（必填，建议 32 位以上随机字符串）
  QB_DISKS   要汇报的挂载点，逗号分隔，默认 "/"（例如 "/,/data"）
"""

from __future__ import annotations

import hmac
import json
import os
import platform
import socket
import sys
import threading
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from typing import Any

SCHEMA = "qb-agent/v1"


def _read_text(path: str) -> str:
    try:
        with open(path, "r", encoding="utf-8", errors="ignore") as f:
            return f.read()
    except OSError:
        return ""


def _read_os_pretty_name() -> str:
    for line in _read_text("/etc/os-release").splitlines():
        if line.startswith("PRETTY_NAME="):
            return line.split("=", 1)[1].strip().strip('"').strip("'")
    return f"{platform.system()} {platform.release()}"


def _read_cpu_times() -> tuple[int, int]:
    """返回 (total_jiffies, idle_jiffies)。"""
    first = _read_text("/proc/stat").splitlines()
    if not first:
        return 0, 0
    parts = first[0].split()
    if len(parts) < 5 or parts[0] != "cpu":
        return 0, 0
    vals = [int(x) for x in parts[1:] if x.isdigit()]
    idle = vals[3] + (vals[4] if len(vals) > 4 else 0)  # idle + iowait
    return sum(vals), idle


def _read_uptime_sec() -> int:
    raw = _read_text("/proc/uptime").split()
    if not raw:
        return 0
    try:
        return int(float(raw[0]))
    except ValueError:
        return 0


def _read_loadavg() -> list[float]:
    try:
        l1, l5, l15 = os.getloadavg()
        return [round(l1, 2), round(l5, 2), round(l15, 2)]
    except OSError:
        return [0.0, 0.0, 0.0]


def _read_mem_and_swap() -> tuple[dict[str, Any], dict[str, Any]]:
    info: dict[str, int] = {}
    for line in _read_text("/proc/meminfo").splitlines():
        if ":" not in line:
            continue
        k, v = line.split(":", 1)
        parts = v.strip().split()
        if parts and parts[0].isdigit():
            info[k.strip()] = int(parts[0])  # KiB

    total_kb = info.get("MemTotal", 0)
    avail_kb = info.get(
        "MemAvailable",
        info.get("MemFree", 0) + info.get("Buffers", 0) + info.get("Cached", 0),
    )
    used_kb = max(total_kb - avail_kb, 0)
    mem_pct = round(used_kb * 100.0 / total_kb, 1) if total_kb > 0 else 0.0

    swap_total_kb = info.get("SwapTotal", 0)
    swap_free_kb = info.get("SwapFree", 0)
    swap_used_kb = max(swap_total_kb - swap_free_kb, 0)
    swap_pct = round(swap_used_kb * 100.0 / swap_total_kb, 1) if swap_total_kb > 0 else 0.0

    mem = {
        "used_mb": round(used_kb / 1024),
        "total_mb": round(total_kb / 1024),
        "avail_mb": round(avail_kb / 1024),
        "pct": mem_pct,
    }
    swap = {
        "used_mb": round(swap_used_kb / 1024),
        "total_mb": round(swap_total_kb / 1024),
        "pct": swap_pct,
    }
    return mem, swap


def _read_disks(mounts: list[str]) -> list[dict[str, Any]]:
    out: list[dict[str, Any]] = []
    seen: set[str] = set()
    for m in mounts:
        m = m.strip()
        if not m or m in seen:
            continue
        seen.add(m)
        try:
            st = os.statvfs(m)
            total = st.f_blocks * st.f_frsize
            free = st.f_bavail * st.f_frsize
            used = max(total - st.f_bfree * st.f_frsize, 0)
            usable = used + free
            pct = round(used * 100.0 / usable, 1) if usable > 0 else 0.0
            gb = 1024.0 ** 3
            out.append(
                {
                    "mount": m,
                    "used_gb": round(used / gb, 2),
                    "total_gb": round(total / gb, 2),
                    "pct": pct,
                }
            )
        except OSError:
            continue
    return out


def _read_primary_net() -> tuple[str, int, int]:
    """选取流量最大的非回环/非虚拟网卡，返回 (iface, rx_bytes, tx_bytes)。"""
    best_iface = ""
    best_rx = 0
    best_tx = 0
    best_sum = -1
    ignore_prefixes = ("lo", "docker", "br-", "veth", "virbr", "cali", "flannel", "cni")
    for line in _read_text("/proc/net/dev").splitlines()[2:]:
        if ":" not in line:
            continue
        iface, data = line.split(":", 1)
        iface = iface.strip()
        if not iface or iface.startswith(ignore_prefixes):
            continue
        cols = data.split()
        if len(cols) < 10:
            continue
        try:
            rx = int(cols[0])
            tx = int(cols[8])
        except ValueError:
            continue
        if rx + tx > best_sum:
            best_sum = rx + tx
            best_iface, best_rx, best_tx = iface, rx, tx
    return best_iface, best_rx, best_tx


def _read_top_processes(limit: int = 5) -> list[dict[str, Any]]:
    """纯 /proc 扫描返回内存占用最高的前 N 个进程（零子进程、零第三方依赖）。"""
    rows: list[tuple[int, int, str]] = []
    try:
        entries = os.listdir("/proc")
    except OSError:
        return []
    for entry in entries:
        if not entry.isdigit():
            continue
        status = _read_text(f"/proc/{entry}/status")
        if not status:
            continue
        name = ""
        rss_kb = 0
        for line in status.splitlines():
            if line.startswith("Name:"):
                name = line.split(":", 1)[1].strip()
            elif line.startswith("VmRSS:"):
                parts = line.split(":", 1)[1].strip().split()
                if parts and parts[0].isdigit():
                    rss_kb = int(parts[0])
                break
        if name and rss_kb > 0:
            rows.append((rss_kb, int(entry), name))
    rows.sort(key=lambda x: x[0], reverse=True)
    return [
        {"pid": pid, "name": name[:32], "mem_mb": round(rss_kb / 1024.0, 1)}
        for rss_kb, pid, name in rows[:limit]
    ]


def _read_docker_containers(limit: int = 8) -> list[dict[str, Any]]:
    """通过 /var/run/docker.sock 只读查询容器状态（无 Docker 或无权限时静默返回空列表）。"""
    sock_path = os.environ.get("QB_DOCKER_SOCK", "/var/run/docker.sock").strip()
    if not sock_path or not os.path.exists(sock_path):
        return []
    try:
        with socket.socket(socket.AF_UNIX, socket.SOCK_STREAM) as s:
            s.settimeout(0.6)
            s.connect(sock_path)
            s.sendall(
                b"GET /containers/json?all=1 HTTP/1.0\r\n"
                b"Host: localhost\r\n"
                b"Connection: close\r\n\r\n"
            )
            chunks: list[bytes] = []
            total = 0
            while total < 512 * 1024:
                buf = s.recv(8192)
                if not buf:
                    break
                chunks.append(buf)
                total += len(buf)
        raw = b"".join(chunks)
        sep = raw.find(b"\r\n\r\n")
        if sep < 0:
            return []
        body = raw[sep + 4 :].decode("utf-8", errors="ignore")
        arr = json.loads(body)
        if not isinstance(arr, list):
            return []
        out: list[dict[str, Any]] = []
        # 运行中的排前面
        arr.sort(key=lambda c: 0 if str(c.get("State", "")).lower() == "running" else 1)
        for c in arr[:limit]:
            names = c.get("Names") or []
            cname = str(names[0]).lstrip("/") if names else str(c.get("Id", ""))[:12]
            out.append(
                {
                    "name": cname[:32],
                    "state": str(c.get("State", "")).lower(),
                    "status": str(c.get("Status", ""))[:40],
                }
            )
        return out
    except Exception:
        return []


class MetricsSampler:
    """后台每 5 秒采样一次 CPU 与网速差分，HTTP 请求直接零延迟返回。"""

    def __init__(self, mounts: list[str], interval: float = 5.0) -> None:
        self._mounts = mounts
        self._interval = interval
        self._lock = threading.Lock()
        self._os_name = _read_os_pretty_name()
        self._arch = platform.machine()
        self._cores = os.cpu_count() or 1
        self._prev_cpu = _read_cpu_times()
        self._prev_net = _read_primary_net()
        self._prev_ts = time.monotonic()
        self._cpu_pct = 0.0
        self._rx_kbps = 0.0
        self._tx_kbps = 0.0

    def start(self) -> None:
        t = threading.Thread(target=self._loop, daemon=True)
        t.start()

    def _loop(self) -> None:
        while True:
            time.sleep(self._interval)
            now = time.monotonic()
            dt = max(now - self._prev_ts, 0.1)

            cur_cpu = _read_cpu_times()
            d_total = cur_cpu[0] - self._prev_cpu[0]
            d_idle = cur_cpu[1] - self._prev_cpu[1]
            cpu_pct = round(max(0.0, min(100.0, (d_total - d_idle) * 100.0 / d_total)), 1) if d_total > 0 else 0.0

            cur_net = _read_primary_net()
            rx_kbps = 0.0
            tx_kbps = 0.0
            if cur_net[0] and cur_net[0] == self._prev_net[0]:
                d_rx = max(cur_net[1] - self._prev_net[1], 0)
                d_tx = max(cur_net[2] - self._prev_net[2], 0)
                rx_kbps = round(d_rx / 1024.0 / dt, 1)
                tx_kbps = round(d_tx / 1024.0 / dt, 1)

            with self._lock:
                self._prev_cpu = cur_cpu
                self._prev_net = cur_net
                self._prev_ts = now
                self._cpu_pct = cpu_pct
                self._rx_kbps = rx_kbps
                self._tx_kbps = tx_kbps

    def snapshot(self) -> dict[str, Any]:
        mem, swap = _read_mem_and_swap()
        disks = _read_disks(self._mounts)
        iface, rx_b, tx_b = _read_primary_net()
        with self._lock:
            cpu_pct = self._cpu_pct
            rx_kbps = self._rx_kbps
            tx_kbps = self._tx_kbps
        return {
            "schema": SCHEMA,
            "ts": int(time.time()),
            "hostname": socket.gethostname(),
            "os": self._os_name,
            "arch": self._arch,
            "cpu_cores": self._cores,
            "uptime_sec": _read_uptime_sec(),
            "cpu_pct": cpu_pct,
            "load": _read_loadavg(),
            "mem": mem,
            "swap": swap,
            "disks": disks,
            "net": {
                "iface": iface,
                "rx_bytes": rx_b,
                "tx_bytes": tx_b,
                "rx_rate_kbps": rx_kbps,
                "tx_rate_kbps": tx_kbps,
            },
            "top_procs": _read_top_processes(5),
            "docker": _read_docker_containers(8),
        }


def make_handler(token: str, sampler: MetricsSampler):
    expected_header = f"Bearer {token}"

    class Handler(BaseHTTPRequestHandler):
        def log_message(self, format: str, *args: Any) -> None:
            # 静默常规访问日志，避免小磁盘被日志写满
            return

        def _send_json(self, code: int, payload: dict[str, Any]) -> None:
            body = json.dumps(payload, ensure_ascii=False).encode("utf-8")
            self.send_response(code)
            self.send_header("Content-Type", "application/json; charset=utf-8")
            self.send_header("Content-Length", str(len(body)))
            self.send_header("Cache-Control", "no-store")
            self.end_headers()
            self.wfile.write(body)

        def do_GET(self) -> None:
            path = self.path.split("?", 1)[0]
            if path == "/health":
                self._send_json(200, {"ok": True, "schema": SCHEMA})
                return
            if path != "/metrics":
                self._send_json(404, {"error": "not_found"})
                return

            auth = self.headers.get("Authorization", "")
            if not hmac.compare_digest(auth, expected_header):
                self._send_json(401, {"error": "unauthorized"})
                return

            self._send_json(200, sampler.snapshot())

    return Handler


def main() -> None:
    token = os.environ.get("QB_TOKEN", "").strip()
    if len(token) < 16:
        sys.stderr.write("ERROR: QB_TOKEN must be set and at least 16 characters long.\n")
        sys.exit(2)

    host = os.environ.get("QB_HOST", "0.0.0.0").strip() or "0.0.0.0"
    port = int(os.environ.get("QB_PORT", "19876"))
    mounts = [x.strip() for x in os.environ.get("QB_DISKS", "/").split(",") if x.strip()] or ["/"]

    sampler = MetricsSampler(mounts=mounts)
    sampler.start()

    server = ThreadingHTTPServer((host, port), make_handler(token, sampler))
    print(f"qb-agent listening on {host}:{port} (disks={mounts})", flush=True)
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        server.server_close()


if __name__ == "__main__":
    main()
