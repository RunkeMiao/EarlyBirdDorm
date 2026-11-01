#!/usr/bin/env bash
# 早八连坐服务端（Spring Boot 版）· Ubuntu 一键部署
#
# 用法（在 Ubuntu 虚拟机里）：
#   1. 本机构建：mvn package（在 server-spring/ 目录，产出 target/earlybird-server-1.0.0.jar）
#   2. 把 jar 拷进虚拟机（scp / 共享文件夹），然后：
#        sudo bash deploy-ubuntu-spring.sh <jar文件路径>
#
# 装完：JRE 25 → /opt/earlybird-server → systemd（开机自启 + 崩溃拉起）→ 放行 8787。
#
# 重要：虚拟机网络选【桥接模式】（Bridged），手机才能直连虚拟机 IP。
set -euo pipefail

APP_DIR=/opt/earlybird-server
PORT=8787
SERVICE_USER=earlybird
JAR_SRC="${1:-}"

if [ -z "$JAR_SRC" ] || [ ! -f "$JAR_SRC" ]; then
  echo "用法: sudo bash deploy-ubuntu-spring.sh <earlybird-server-1.0.0.jar 路径>"
  exit 1
fi

echo "==> 1/5 安装 Java 25 运行时"
apt-get update -y
if ! apt-get install -y openjdk-25-jre-headless; then
  echo "    源里没有 openjdk-25，可改用 Temurin 25："
  echo "    https://adoptium.net/temurin/releases/?version=25 （解压后把 java 软链到 /usr/bin/java）"
  exit 1
fi

echo "==> 2/5 部署到 $APP_DIR"
mkdir -p "$APP_DIR"
cp "$JAR_SRC" "$APP_DIR/earlybird-server.jar"
# 如携带旧 H2 数据目录则一并迁移
if [ -d "$(dirname "$JAR_SRC")/../data" ]; then
  cp -r "$(dirname "$JAR_SRC")/../data" "$APP_DIR/" 2>/dev/null || true
fi

echo "==> 3/5 创建专用运行用户 $SERVICE_USER"
if ! id "$SERVICE_USER" >/dev/null 2>&1; then
  useradd --system --home-dir "$APP_DIR" --shell /usr/sbin/nologin "$SERVICE_USER"
fi
chown -R "$SERVICE_USER:$SERVICE_USER" "$APP_DIR"

echo "==> 4/5 安装 systemd 服务（开机自启 + 崩溃自动拉起）"
cp "$(dirname "$0")/earlybird-server.service" /etc/systemd/system/earlybird-server.service
systemctl daemon-reload
systemctl enable --now earlybird-server

echo "==> 5/5 放行防火墙端口 $PORT"
if command -v ufw >/dev/null 2>&1; then
  ufw allow "$PORT"/tcp >/dev/null 2>&1 || true
fi

sleep 2
systemctl --no-pager status earlybird-server --lines=0 || true
IP="$(hostname -I | awk '{print $1}')"
echo ""
echo "=================================================="
echo "  服务地址:  http://$IP:$PORT"
echo "  手机 App「宿舍 → 联机」填上面地址（与旧版契约一致，客户端零改动）"
echo "  健康检查:  curl http://$IP:$PORT/api/health"
echo "  日志查看:  journalctl -u earlybird-server -f"
echo "=================================================="
