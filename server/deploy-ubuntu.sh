#!/usr/bin/env bash
# 早八连坐服务端 · Ubuntu 一键部署
#
# 用法（在 Ubuntu 虚拟机里）：
#   把整个 server/ 目录拷进来（scp / 共享文件夹均可），然后：
#   sudo bash deploy-ubuntu.sh
#
# 装完会：安装 Node.js → 部署到 /opt/earlybird-server → 注册 systemd
# 服务（开机自启 + 崩溃自动拉起）→ 放行 8787 端口 → 打印服务地址。
#
# 重要：虚拟机网络要选【桥接模式】（Bridged），这样虚拟机才有局域网 IP，
# 手机才能直连。NAT 模式下手机访问不到。
set -euo pipefail

APP_DIR=/opt/earlybird-server
PORT=8787
SERVICE_USER=earlybird
SRC_DIR="$(cd "$(dirname "$0")" && pwd)"

echo "==> 1/6 安装 Node.js"
apt-get update -y
apt-get install -y nodejs

echo "==> 2/6 部署服务文件到 $APP_DIR"
mkdir -p "$APP_DIR"
cp "$SRC_DIR/server.js" "$APP_DIR/"
# 携带旧数据（账号/宿舍）则一并迁移，服务端数据无缝延续
if [ -f "$SRC_DIR/data.json" ]; then
  cp "$SRC_DIR/data.json" "$APP_DIR/"
  echo "    已带上 data.json（账号与宿舍数据延续）"
fi

echo "==> 3/6 创建专用运行用户 $SERVICE_USER"
if ! id "$SERVICE_USER" >/dev/null 2>&1; then
  useradd --system --home-dir "$APP_DIR" --shell /usr/sbin/nologin "$SERVICE_USER"
fi
chown -R "$SERVICE_USER:$SERVICE_USER" "$APP_DIR"

echo "==> 4/6 安装 systemd 服务（开机自启 + 崩溃自动拉起）"
cp "$SRC_DIR/earlybird-server.service" /etc/systemd/system/
systemctl daemon-reload
systemctl enable --now earlybird-server

echo "==> 5/6 放行防火墙端口 $PORT"
if command -v ufw >/dev/null 2>&1; then
  ufw allow "$PORT"/tcp >/dev/null 2>&1 || true
fi

echo "==> 6/6 完成"
sleep 1
systemctl --no-pager status earlybird-server --lines=0 || true
IP="$(hostname -I | awk '{print $1}')"
echo ""
echo "=================================================="
echo "  服务地址:  http://$IP:$PORT"
echo "  在手机 App「宿舍 → 联机（后端测试）」中填上面的地址"
echo "  健康检查:  curl http://$IP:$PORT/api/health"
echo "  日志查看:  journalctl -u earlybird-server -f"
echo "=================================================="
