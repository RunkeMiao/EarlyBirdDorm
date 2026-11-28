# EarlyBirdDorm · 早八连坐

一款面向宿舍成员的 **Android 集体闹钟应用**。宿舍成员共同维护作息：到点全宿舍手机一起响，每人分别确认「已清醒」，全部确认后本轮才解除。联网模式下，宿舍成员、闹钟配置、响铃会话与确认状态在多台设备间实时同步；断网时本机闹钟依然可靠响铃。

## ✨ 功能特性

**闹钟与响铃**
- 多闹钟管理：时间、重复日、标签、集体/个人类型、一键启停
- 系统级准确闹钟（`SCHEDULE_EXACT_ALARM`），开机/应用更新后自动恢复注册
- 锁屏全屏响铃页，大按钮快捷操作；振动 + 渐进音量 + 前台媒体服务保活

**宿舍协作**
- 注册 / 登录，创建宿舍或凭 6 位邀请码加入，成员与房主权限管理
- 集体响铃：一端开始叫醒，全宿舍设备同步响铃
- 成员确认：每人独立确认，服务端按响铃会话精确归集，全员确认后结束本轮

**实时同步**
- SSE（Server-Sent Events）推送响铃、确认、成员、闹钟变更事件，带断线重连补偿
- 闹钟配置跨端同步采用 ID 保留式合并，消除对端列表抽动
- 离线可用：账号、宿舍、闹钟本地持久化（Room），联网恢复后自动补齐

**服务端**
- Spring Boot + MySQL（生产）/ H2（开发），Flyway 管理表结构
- JWT 认证，密码 BCrypt 存储，SSE 事件总线
- 一键 Ubuntu 部署脚本：Java 25 + Nginx + Certbot TLS + systemd 开机自启

## 📁 项目结构

```
EarlyBirdDorm/
├── app/                        # Android 客户端（Kotlin + Jetpack Compose）
│   └── src/main/java/com/xiaocaohub/earlybirddorm/
│       ├── MainActivity.kt         # 入口与导航
│       ├── AlarmScheduler.kt       # 系统闹钟注册
│       ├── AlarmReceiver.kt        # 闹钟广播接收
│       ├── RingingActivity.kt      # 锁屏全屏响铃页
│       ├── RingingService.kt       # 前台响铃服务
│       ├── AppDatabase.kt          # Room 本地存储
│       ├── LocalApi / RemoteApi    # 本地模式 / 联机模式双实现
│       └── ...
├── server-spring/              # 联网服务端（Spring Boot，Java 25）
│   ├── deploy-ubuntu-spring.sh    # Ubuntu 一键部署脚本
│   ├── DEPLOY-UBUNTU.md           # 部署指南
│   └── src/main/
│       ├── java/com/xiaocaohub/earlybird/
│       │   ├── web/               # REST 控制器（auth / dorm / sync）
│       │   ├── service/           # 业务与 SSE 事件总线
│       │   ├── security/          # JWT 过滤与签发
│       │   └── domain/ repo/      # JPA 实体与仓储
│       └── resources/
│           ├── application.yml        # 主配置（密钥全部走环境变量）
│           ├── application-dev.yml    # 开发配置（内存 H2，零配置启动）
│           └── db/migration/          # Flyway 建表脚本
└── EarlyBirdDorm开发文档.md      # 完整开发 / 联调 / 发布文档
```

## 🛠 技术栈

| 端 | 技术 |
|---|---|
| Android 客户端 | Kotlin、Jetpack Compose、Material 3、Room、Lifecycle/ViewModel、minSdk 26 / targetSdk 37 |
| 服务端 | Spring Boot 4.1、Java 25、Spring Security + JWT、Spring Data JPA、Flyway、MySQL 8（dev 用 H2） |
| 部署 | Ubuntu systemd、Nginx 反向代理、Certbot TLS |

## 🚀 快速开始

### 客户端

1. 用 Android Studio 打开项目根目录（`gradlew` 所在层级）。
2. 准备 Android SDK（compileSdk 37，JDK 17+ 即可构建，服务端才需要 JDK 25）。
3. 连接真机或模拟器，直接 Run `app`。

> 未登录也可以直接使用本地个人闹钟；登录并加入宿舍后解锁跨设备协作。

### 服务端（本地开发）

开发 profile 使用内存 H2，**无需任何配置**：

```bash
cd server-spring
mvn spring-boot:run
```

启动后健康检查：`curl http://localhost:8787/api/health` → `{"ok":true}`

客户端在「联机设置」中把服务器地址填为 `http://<你的电脑局域网IP>:8787` 即可联调。

### 服务端（生产）

生产配置全部通过环境变量注入，**仓库中不含任何密钥**：

| 变量 | 说明 |
|---|---|
| `DB_URL` / `DB_USERNAME` / `DB_PASSWORD` | MySQL 连接 |
| `JWT_SECRET` | JWT 签名密钥 |
| `SERVER_PORT` / `SERVER_ADDRESS` | 监听地址（默认 8787 / 0.0.0.0） |

打包与部署详见 **[server-spring/DEPLOY-UBUNTU.md](server-spring/DEPLOY-UBUNTU.md)**：一条命令完成 Java 25、MySQL 账号、Nginx、TLS 证书与 systemd 服务的安装，数据库密码与 JWT 密钥由脚本随机生成并保存在服务器 `/etc/earlybird-server.env`（root 可读）。

## 🔌 API 概要

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/api/health` | 健康检查 |
| POST | `/api/auth/register` · `/api/auth/login` | 注册 / 登录，返回 JWT |
| GET | `/api/auth/me` | 当前用户 |
| POST | `/api/dorms` · `/api/dorms/join` · `/api/dorms/leave` | 创建 / 加入 / 离开宿舍 |
| GET | `/api/dorms/{id}` | 宿舍详情与成员 |
| GET/POST | `/api/dorms/{id}/alarms` | 宿舍闹钟配置同步 |
| GET/POST | `/api/dorms/{id}/confirmations` | 确认状态上报与查询 |
| POST | `/api/dorms/{id}/ring` | 发起集体响铃 |
| GET | `/api/dorms/{id}/events` | SSE 实时事件流 |

## 🔒 安全说明

- 客户端与全部通信强制 HTTPS（`usesCleartextTraffic=false` + network security config）。
- 生产环境 `JWT_SECRET`、数据库密码均从环境变量读取，不进入仓库。
- 当前客户端将用户名+密码的 SHA-256 摘要发送至服务端，服务端 BCrypt 存储。该摘要可被重放为登录凭据，**公网部署必须启用 HTTPS**；后续版本计划改为 TLS 直传密码 + Argon2id 加盐存储。

## 📖 开发文档

完整的功能现状、数据模型、接口契约、部署与维护说明见 [EarlyBirdDorm开发文档.md](EarlyBirdDorm开发文档.md)。
