#!/usr/bin/env bash
# 早八连坐服务端（Spring Boot + MySQL）· Ubuntu 一键部署
#
# 用法（在 Ubuntu 虚拟机里，拷入 jar 后）：
#   sudo bash deploy-ubuntu-spring.sh <earlybird-server-1.0.0.jar 路径>
#
# 一条龙：JRE 25 → MySQL（建库 earlybird + 账号 earlybird）→ 部署 jar
#        → systemd（开机自启/崩溃拉起）→ 放行 8787。
#
# 重要：虚拟机网络选【桥接模式】（Bridged），手机才能直连虚拟机 IP。
set -euo pipefail

APP_DIR=/opt/earlybird-server
PORT=8787
SERVICE_USER=earlybird
DB_NAME=earlybird
DB_USER=earlybird
DB_PASS=earlybird123
JAR_SRC="${1:-}"

if [ -z "$JAR_SRC" ] || [ ! -f "$JAR_SRC" ]; then
  echo "用法: sudo bash deploy-ubuntu-spring.sh <earlybird-server-1.0.0.jar 路径>"
  exit 1
fi

echo "==> 1/6 安装 Java 25 运行时"
apt-get update -y
if ! apt-get install -y openjdk-25-jre-headless; then
  echo "    源里没有 openjdk-25，可改用 Temurin 25："
  echo "    https://adoptium.net/temurin/releases/?version=25 （解压后把 java 软链到 /usr/bin/java）"
  exit 1
fi

echo "==> 2/6 安装 MySQL 并建库建账号"
apt-get install -y mysql-server
# 新装的 mysql-server 用 auth_socket：root 系统用户可直接免密执行 SQL
mysql -u root <<SQL
CREATE DATABASE IF NOT EXISTS ${DB_NAME} CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE USER IF NOT EXISTS '${DB_USER}'@'localhost' IDENTIFIED BY '${DB_PASS}';
GRANT ALL PRIVILEGES ON ${DB_NAME}.* TO '${DB_USER}'@'localhost';
FLUSH PRIVILEGES;
SQL
echo "    数据库 ${DB_NAME} / 账号 ${DB_USER} 就绪"

echo "==> 3/6 部署到 $APP_DIR"
mkdir -p "$APP_DIR"
cp "$JAR_SRC" "$APP_DIR/earlybird-server.jar"

echo "==> 4/6 创建专用运行用户 $SERVICE_USER"
if ! id "$SERVICE_USER" >/dev/null 2>&1; then
  useradd --system --home-dir "$APP_DIR" --shell /usr/sbin/nologin "$SERVICE_USER"
fi
chown -R "$SERVICE_USER:$SERVICE_USER" "$APP_DIR"

echo "==> 5/6 安装 systemd 服务（开机自启 + 崩溃自动拉起）"
cp "$(dirname "$0")/earlybird-server.service" /etc/systemd/system/earlybird-server.service
systemctl daemon-reload
systemctl enable --now earlybird-server

echo "==> 6/6 放行防火墙端口 $PORT"
if command -v ufw >/dev/null 2>&1; then
  ufw allow "$PORT"/tcp >/dev/null 2>&1 || true
fi

sleep 3
systemctl --no-pager status earlybird-server --lines=0 || true
IP="$(hostname -I | awk '{print $1}')"
echo ""
echo "=================================================="
echo "  服务地址:  http://$IP:$PORT"
echo "  手机 App「宿舍 → 联机」填上面地址（契约与旧版一致，客户端零改动）"
echo "  健康检查:  curl http://$IP:$PORT/api/health"
echo "  应用日志:  journalctl -u earlybird-server -f"
echo "  数据库:    mysql -u ${DB_USER} -p${DB_PASS} ${DB_NAME}"
echo "=================================================="
