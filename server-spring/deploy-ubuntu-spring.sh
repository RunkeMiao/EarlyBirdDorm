#!/usr/bin/env bash
# 在 Ubuntu 上部署 Spring 后端，并通过 Nginx 提供 HTTPS。
# 用法：sudo bash deploy-ubuntu-spring.sh 后端jar路径 域名 管理邮箱
set -euo pipefail

JAR_SRC="${1:-}"
DOMAIN="${2:-}"
CERT_EMAIL="${3:-}"
APP_DIR=/opt/earlybird-server
ENV_FILE=/etc/earlybird-server.env
SERVICE_USER=earlybird

if [[ $EUID -ne 0 || ! -f "$JAR_SRC" || -z "$DOMAIN" || -z "$CERT_EMAIL" ]]; then
  echo "用法：sudo bash $0 后端jar路径 域名 管理邮箱" >&2
  exit 2
fi

echo "请先确认域名 $DOMAIN 的 AAAA 记录指向本服务器，且公网允许访问 TCP 80 和 443 端口。"
read -r -p "现在继续为 $DOMAIN 配置 HTTPS 吗？[y/N] " answer
[[ "$answer" == "y" || "$answer" == "Y" ]] || exit 1

apt-get update
apt-get install -y wget apt-transport-https gpg nginx certbot python3-certbot-nginx
ADOPTIUM_KEY=/etc/apt/trusted.gpg.d/adoptium.gpg
ADOPTIUM_FINGERPRINT=3B04D753C9050D9A5D343F39843C48A565F8F04B
TEMP_ADOPTIUM_DIR="$(mktemp -d)"
TEMP_ADOPTIUM_KEY="$TEMP_ADOPTIUM_DIR/adoptium.asc"
if [[ ! -s "$ADOPTIUM_KEY" ]] || ! gpg --show-keys --with-colons "$ADOPTIUM_KEY" 2>/dev/null | grep -qi "$ADOPTIUM_FINGERPRINT"; then
  if wget -qO "$TEMP_ADOPTIUM_KEY" https://packages.adoptium.net/artifactory/api/gpg/key/public \
      && gpg --show-keys --with-colons "$TEMP_ADOPTIUM_KEY" 2>/dev/null | grep -qi "$ADOPTIUM_FINGERPRINT"; then
    gpg --dearmor --yes -o "$ADOPTIUM_KEY" "$TEMP_ADOPTIUM_KEY"
  else
    TEMP_GNUPGHOME="$TEMP_ADOPTIUM_DIR/gnupg"
    mkdir -m 700 "$TEMP_GNUPGHOME"
    if ! GNUPGHOME="$TEMP_GNUPGHOME" gpg --batch --keyserver hkps://keyserver.ubuntu.com \
        --recv-keys "$ADOPTIUM_FINGERPRINT"; then
      rm -rf "$TEMP_ADOPTIUM_DIR"
      echo "下载 Eclipse Temurin 官方公钥失败，请检查服务器网络后重试。" >&2
      exit 1
    fi
    GNUPGHOME="$TEMP_GNUPGHOME" gpg --export "$ADOPTIUM_FINGERPRINT" > "$TEMP_ADOPTIUM_DIR/adoptium.gpg"
    if ! gpg --show-keys --with-colons "$TEMP_ADOPTIUM_DIR/adoptium.gpg" 2>/dev/null | grep -qi "$ADOPTIUM_FINGERPRINT"; then
      rm -rf "$TEMP_ADOPTIUM_DIR"
      echo "下载到的 Eclipse Temurin 公钥指纹不匹配，已停止安装。" >&2
      exit 1
    fi
    install -m 0644 "$TEMP_ADOPTIUM_DIR/adoptium.gpg" "$ADOPTIUM_KEY"
  fi
fi
rm -rf "$TEMP_ADOPTIUM_DIR"
echo "deb https://packages.adoptium.net/artifactory/deb $(awk -F= '/^VERSION_CODENAME/{print $2}' /etc/os-release) main" \
  > /etc/apt/sources.list.d/adoptium.list
apt-get update
apt-get install -y temurin-25-jre
if command -v ufw >/dev/null 2>&1; then
  ufw allow 80/tcp
  ufw allow 443/tcp
fi

DB_PASSWORD="$(openssl rand -hex 32)"
JWT_SECRET="$(openssl rand -hex 48)"
systemctl enable --now mysql

run_mysql_as_root() {
  if [[ -n "${MYSQL_ROOT_PASSWORD:-}" ]]; then
    MYSQL_PWD="$MYSQL_ROOT_PASSWORD" mysql -u root "$@"
  else
    mysql -u root "$@"
  fi
}

if ! run_mysql_as_root -e "SELECT 1" >/dev/null 2>&1; then
  read -r -s -p "请输入现有 MySQL root 密码：" MYSQL_ROOT_PASSWORD
  echo
  if ! run_mysql_as_root -e "SELECT 1" >/dev/null 2>&1; then
    echo "无法登录 MySQL root。请确认密码或检查 MySQL 的管理员登录方式。" >&2
    exit 1
  fi
fi

run_mysql_as_root <<SQL
CREATE DATABASE IF NOT EXISTS earlybird CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE USER IF NOT EXISTS 'earlybird'@'localhost' IDENTIFIED BY '${DB_PASSWORD}';
ALTER USER 'earlybird'@'localhost' IDENTIFIED BY '${DB_PASSWORD}';
GRANT ALL PRIVILEGES ON earlybird.* TO 'earlybird'@'localhost';
FLUSH PRIVILEGES;
SQL

install -d -o "$SERVICE_USER" -g "$SERVICE_USER" "$APP_DIR" 2>/dev/null || {
  useradd --system --home-dir "$APP_DIR" --shell /usr/sbin/nologin "$SERVICE_USER"
  install -d -o "$SERVICE_USER" -g "$SERVICE_USER" "$APP_DIR"
}
install -o "$SERVICE_USER" -g "$SERVICE_USER" -m 0644 "$JAR_SRC" "$APP_DIR/earlybird-server.jar"
cat > "$ENV_FILE" <<EOF
DB_URL=jdbc:mysql://127.0.0.1:3306/earlybird?serverTimezone=UTC
DB_USERNAME=earlybird
DB_PASSWORD=$DB_PASSWORD
JWT_SECRET=$JWT_SECRET
JWT_EXPIRY_DAYS=7
EOF
chmod 600 "$ENV_FILE"

install -m 0644 "$(dirname "$0")/earlybird-server.service" /etc/systemd/system/earlybird-server.service
systemctl daemon-reload
systemctl enable --now earlybird-server

cat > /etc/nginx/sites-available/earlybird <<EOF
server {
    listen 80;
    listen [::]:80;
    server_name $DOMAIN;
    location / { proxy_pass http://127.0.0.1:8787; }
}
EOF
ln -sfn /etc/nginx/sites-available/earlybird /etc/nginx/sites-enabled/earlybird
nginx -t
systemctl reload nginx
certbot --nginx -d "$DOMAIN" --agree-tos --email "$CERT_EMAIL" --redirect --non-interactive

cat > /etc/nginx/sites-available/earlybird <<EOF
server {
    listen 80;
    listen [::]:80;
    server_name $DOMAIN;
    return 301 https://\$host\$request_uri;
}
server {
    listen 443 ssl;
    listen [::]:443 ssl;
    server_name $DOMAIN;
    ssl_certificate /etc/letsencrypt/live/$DOMAIN/fullchain.pem;
    ssl_certificate_key /etc/letsencrypt/live/$DOMAIN/privkey.pem;
    location / {
        proxy_pass http://127.0.0.1:8787;
        proxy_http_version 1.1;
        proxy_set_header Host \$host;
        proxy_set_header X-Real-IP \$remote_addr;
        proxy_set_header X-Forwarded-For \$proxy_add_x_forwarded_for;
        proxy_set_header X-Forwarded-Proto \$scheme;
        proxy_buffering off;
        proxy_read_timeout 1h;
        proxy_send_timeout 1h;
    }
}
EOF
nginx -t
systemctl reload nginx

echo "部署完成。请在 Android 应用的服务器地址中填写：https://$DOMAIN"
echo "健康检查：curl -6 -fsS https://$DOMAIN/api/health"
echo "查看日志：journalctl -u earlybird-server -f"
