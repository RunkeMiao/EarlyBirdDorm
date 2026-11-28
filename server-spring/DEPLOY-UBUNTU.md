# Ubuntu 原生部署指南

本指南介绍如何直接在 Ubuntu 上安装和运行后端。部署完成后，Android 应用通过公网 IPv6 和 HTTPS 访问后端。

## 部署前准备

你需要准备：

- 一台可从公网访问的 Ubuntu 服务器，且已安装 MySQL。
- 一个域名，例如 `api.example.com`，并添加 AAAA 记录指向服务器的公网 IPv6 地址。若服务器有 IPv4，也可以同时添加 A 记录。
- 云服务器安全组和 Ubuntu 防火墙允许 TCP 80、443 入站。不要把 MySQL 的 3306 或 Spring 后端的 8787 端口开放到公网。
- 用于申请 TLS 证书的邮箱。

建议使用域名而不是直接输入 IPv6 地址：域名的 AAAA 记录会把 App 的连接导向 IPv6，而有效 HTTPS 证书可保证 Android 接受服务器身份。应用当前禁止明文 HTTP。

## 第一步：在电脑上打包后端

在项目的 `server-spring` 目录运行：

```bash
mvn -B -DskipTests package
```

成功后会生成：

```text
server-spring/target/earlybird-server-1.0.0.jar
```

把这个 JAR 文件和 `deploy-ubuntu-spring.sh`、`earlybird-server.service` 一起上传到 Ubuntu 服务器上的同一个目录。可使用 `scp`、SFTP 或你平时使用的文件传输工具。

## 第二步：运行原生部署脚本

在 Ubuntu 上切换到刚才上传的目录，运行以下命令。把 JAR 文件名、域名和邮箱换成自己的：

```bash
sudo bash deploy-ubuntu-spring.sh ./earlybird-server-1.0.0.jar api.example.com you@example.com
```

脚本会执行以下工作：

1. 启动已安装的 MySQL 服务；添加 Eclipse Temurin 软件源，并安装 Java 25 运行环境、Nginx 和 Certbot。
2. 在现有 MySQL 中创建 `earlybird` 数据库和专用数据库账号，并生成随机数据库密码与 JWT 签名密钥。
3. 将后端安装到 `/opt/earlybird-server`，创建专用系统用户和开机自动启动的 systemd 服务。
4. 运行 Flyway 数据库迁移，自动建立应用所需的数据表。
5. 配置 Nginx 监听 IPv4/IPv6，申请 TLS 证书，并将 HTTPS 请求转发给本机的 Spring 服务。

脚本开始前会询问是否继续。输入 `y` 后按回车。若证书申请失败，先检查域名 AAAA 记录是否生效，以及云厂商安全组是否允许 TCP 80 和 443。

配置 MySQL 时，脚本会先尝试本机免密管理员登录；若失败，会在终端提示输入你现有的 MySQL `root` 密码。输入时屏幕不会显示密码。这个密码只用于创建应用数据库账号，不会写入后端配置文件。

在 IntelliJ IDEA 本机直接运行时，默认使用 `dev` 配置和内存 H2 数据库，不需要设置 MySQL 密码或 `JWT_SECRET`。Ubuntu 的 systemd 服务会启用 `prod` 配置，从 `/etc/earlybird-server.env` 读取 MySQL 连接和 JWT 密钥。

## 第三步：检查服务器

部署脚本结束后，在另一条网络或设备上执行：

```bash
curl -6 -fsS https://api.example.com/api/health
```

将示例域名替换成自己的。正常时应返回：

```json
{"ok":true}
```

`curl -6` 明确通过 IPv6 发起连接，可用来检查服务器的公网 IPv6 链路和 HTTPS 服务。

## 第四步：在 Android App 中填写地址

打开 App 的联机设置，开启联机后，在服务器地址中填写：

```text
https://api.example.com
```

地址末尾不要添加 `/api`。保存后点连接检查，成功后再登录或注册。只要域名的 AAAA 记录指向服务器，Android 会通过 IPv6 连接；如果设备网络只有 IPv4，是否能连接取决于网络运营商提供的 IPv6/IPv4 转换能力。

## 常用维护命令

```bash
# 查看后端运行状态
sudo systemctl status earlybird-server

# 查看后端实时日志
sudo journalctl -u earlybird-server -f

# 重启后端
sudo systemctl restart earlybird-server

# 检查并重载 Nginx 配置
sudo nginx -t && sudo systemctl reload nginx
```

MySQL 只监听服务器本机，不要开放 3306 公网访问。部署脚本生成的数据库密码和 JWT 密钥保存在 `/etc/earlybird-server.env`，该文件权限限制为 root 可读。更换 JWT 密钥会让已有登录令牌失效。请定期备份 `earlybird` 数据库，并实际演练恢复。

当前 Android 客户端发送由用户名和密码计算出的 SHA-256 摘要。服务端会用 BCrypt 保存摘要并逐步升级旧格式数据；该摘要可被直接重放为登录凭据，所以公网连接必须使用 HTTPS。
