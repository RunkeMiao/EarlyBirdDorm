# EarlyBirdDorm 安卓项目开发文档

**文档版本：** 1.0  
**整理日期：** 2026-11-10  
**文档用途：** 项目开发、联调、测试、发布与后续维护的共同基准  
**适用范围：** Android 客户端、联网服务端、产品与 QA

> 本文先描述当前源码能够确认的事实，再给出建议目标和需决策事项。源码中存在 Node 与 Spring 两套服务端实现、若干旧文档与当前实现不一致、部分生产安全能力尚未达到上线标准等情况；不能把建议目标理解为已经完成。

## 1. 项目概述

EarlyBirdDorm（产品名“早八连坐”）是一款面向宿舍成员的 Android 集体闹钟应用。用户可创建或加入宿舍，配置重复闹钟；响铃后，各成员分别确认已清醒，全部成员确认后解除本轮。联网模式下，宿舍成员、闹钟配置、响铃会话与确认状态可以在多台设备间同步。联网不可用时，设备仍可依赖已注册的本地 Android 闹钟完成本机响铃。

### 1.1 产品目标

- 让宿舍成员共同维护作息，并明确谁已确认、谁尚未确认。
- 可靠触发本地闹钟，并提供锁屏可见的响铃操作。
- 在多设备之间同步宿舍状态、闹钟和本轮确认。
- 支持离线使用与联网协作，并清晰呈现两种模式的边界。

### 1.2 成功标准（建议）

- 用户可独立完成注册、登录、创建/加入/离开宿舍及闹钟设置。
- 已授权且已注册的闹钟能按重复规则触发；重启或升级后能够按已保存配置恢复注册。
- 同一响铃会话的成员确认在在线设备间收敛，断线重连后可补齐。
- 权限缺失、服务端不可达、同步失败时，界面给出可操作的反馈，不静默丢失关键状态。
- 发布构建使用安全的网络传输、凭据存储和服务端密码处理方式。

## 2. 范围与角色

### 2.1 当前功能范围

| 功能域 | 当前源码体现 | 说明 |
|---|---|---|
| 账号 | 当前源码有用户名/昵称/密码注册登录及本地会话；目标规则为邮箱验证码注册，游客可跳过登录 | 邮箱验证码注册、游客权限边界尚需实现；远程密码协议及密码哈希方案需安全审查 |
| 宿舍 | 创建、邀请加入、离开、成员/房主信息 | 客户端目前以“最早加入的宿舍”为当前宿舍语义 |
| 闹钟 | 多闹钟增删改、启停、重复日、标签、集体闹钟标志 | 游客只能管理本地个人闹钟；登录且加入宿舍后可使用宿舍闹钟；房主权限用于管理共享配置 |
| 响铃 | 系统准确闹钟、广播接收、前台媒体服务、锁屏响铃 Activity | 受系统权限、厂商后台策略与设备状态影响 |
| 集体确认 | 本地确认集合、联网确认上报/合并、全部确认后结束 | 联网会话使用触发时间作为 session 标识 |
| 实时同步 | SSE 接收响铃、确认、成员及闹钟变更事件 | 当前实现有重连补偿逻辑 |
| 本地演示/工具 | AlarmTestActivity、单机模式路径 | 测试页不是产品核心导航的一部分 |

### 2.2 主要角色

- **宿舍房主：** 创建宿舍，维护宿舍闹钟配置；离开时按服务端规则移交房主。
- **宿舍成员：** 加入宿舍、接收叫醒事件、确认已清醒、查看成员状态。
- **游客/未登录用户：** 可跳过账号流程直接使用本地个人闹钟；不能进入宿舍协作和共享闹钟功能。当前源码尚未完整实现此产品规则。
- **运维人员：** 部署服务端、维护数据库/数据文件、TLS、备份和监控。

## 3. 术语与核心规则

| 术语 | 定义 |
|---|---|
| 闹钟配置 | 一条时间、重复日、启用状态、标签及类型组成的配置；客户端以 `AlarmEntity` 表示 |
| 闹钟触发 | Android 系统调用 PendingIntent，进入 `AlarmReceiver` 的一次本地事件 |
| 响铃会话 | 一次需要成员确认的叫醒过程；联网时通过 `triggeredAt`/`sessionId` 区分 |
| 本地模式 | `Backend` 选择 `LocalApi`，账号/宿舍等只保存在设备本地，无跨设备实时能力 |
| 远程模式 | `Backend` 选择 `RemoteApi`，通过 HTTP API 与 SSE 服务端协作 |
| 集体闹钟 | `isGroupAlarm=true`；完成条件是本宿舍预期成员均确认 |
| 个人闹钟 | 模型支持 `isGroupAlarm=false`；需确认当前 UI 和状态逻辑是否已完整支持 |

**核心状态：** `IDLE`（无活跃响铃）、`RINGING`（响铃并等待确认）、`RESOLVED`（全部确认）。每次新会话需清空旧确认；确认只能计入对应会话；全员确认时取消提醒并停止铃声。暂停铃声不等于解除会话，应保留未确认成员并安排提醒。

**访问规则：** 应用支持游客（未登录）使用。游客可创建、编辑、启用、关闭和删除本地个人闹钟；宿舍、宿舍成员、集体宿舍闹钟和跨设备同步属于账号功能，必须登录后使用。新账号通过邮箱验证码完成验证和注册。

## 4. 系统上下文与架构

### 4.1 架构图

```mermaid
flowchart TB
  subgraph Android[Android 客户端]
    UI[Compose UI\nMainActivity / AuthScreens]
    VM[MainViewModel]
    Repo[AppRepository / UserRepository]
    Room[(Room)]
    Backend[Backend API 选择器]
    Local[LocalApi]
    Remote[RemoteApi]
    SSE[SseClient]
    Scheduler[AlarmScheduler]
    AM[Android AlarmManager]
    Receiver[AlarmReceiver]
    Service[RingingService]
    RingUI[RingingActivity]
    UI --> VM --> Repo --> Room
    VM --> Scheduler --> AM --> Receiver --> Service --> RingUI
    Repo --> Backend
    Backend --> Local
    Backend --> Remote
    VM --> SSE
  end
  Remote <-->|HTTPS REST| Server[服务端 API]
  SSE <-->|SSE| Server
  subgraph ServerImpl[服务端实现（二选一部署）]
    Node[server/server.js\nJSON 文件存储]
    Spring[server-spring\nSpring Boot + JPA]
  end
  Server -. 当前协议由实现提供 .-> Node
  Server -. 当前协议由实现提供 .-> Spring
```

### 4.2 Android 分层职责

| 层 | 职责 | 关键文件 |
|---|---|---|
| 表现层 | Compose 页面、导航、用户输入、权限引导 | `MainActivity.kt`、`AuthScreens.kt`、`PermissionsScreen.kt` |
| 状态协调层 | UI 状态流、闹钟用例、SSE 事件协调、系统服务触发 | `MainViewModel.kt` |
| 数据/业务层 | Room 访问、账号宿舍缓存、确认规则、同步补偿 | `AppRepository.kt`、`UserRepository.kt`、`Api.kt` |
| 系统集成层 | AlarmManager、Receiver、前台服务、开机恢复 | `AlarmScheduler.kt`、`AlarmReceiver.kt`、`RingingService.kt`、`BootReceiver.kt` |
| 网络层 | REST、SSE、认证头、错误映射 | `RemoteApi.kt`、`SseClient.kt` |

### 4.3 服务端职责

- API 接入、认证、授权和输入校验。
- 账号、宿舍、成员、闹钟、确认和响铃事件持久化。
- 校验成员对宿舍的访问权及房主对闹钟配置的写权限。
- 将状态变化通过 SSE 广播给同宿舍在线客户端。
- 生产环境负责 TLS、备份、日志、监控、数据迁移和故障恢复。

## 5. 代码库与模块说明

### 5.1 仓库结构

```text
EarlyBirdDorm/
├── app/                         Android 单模块应用
│   └── src/main/java/...        Compose、ViewModel、Room、闹钟与网络
├── server/                      Node.js 单文件服务端，JSON 文件持久化
├── server-spring/               Spring Boot 服务端，JPA 持久化
├── gradle/libs.versions.toml    Android 依赖版本目录
├── 项目快速上手.md              快速阅读导览
├── EarlyBirdDorm项目详细文档.md  早期说明，部分内容已过期
└── EarlyBirdDorm优化方案.md      早期优化记录，需逐项核对
```

### 5.2 关键 Android 文件

| 文件 | 说明 |
|---|---|
| `MainActivity.kt` | 唯一主 Activity、Compose 主题和主界面/页面组织；文件较大，后续建议拆分页面组件 |
| `MainViewModel.kt` | 闹钟 CRUD、同步推送、重启重注册、SSE 重连和事件处理、叫醒业务 |
| `Models.kt` | UI/业务模型及 `AlarmPhase`、`RingEvent`、`MemberView` 等 |
| `Entities.kt` | Room 的用户、宿舍、宿舍成员、闹钟实体及 DAO |
| `AppDatabase.kt` | Room 数据库定义及版本；当前版本 3，开启 destructive migration |
| `AppRepository.kt` | 设置、成员、确认与闹钟数据访问，协调本地与远程确认 |
| `UserRepository.kt` | 账号/宿舍相关本地操作与会话数据（按源码进一步维护） |
| `Api.kt` | `Api` 契约、`Backend` 模式切换与 `LocalApi` |
| `RemoteApi.kt` | 远程 REST API 请求与 DTO 映射 |
| `SseClient.kt` | SSE 建连、事件解析与断线返回 |
| `AlarmScheduler.kt` | 系统闹钟注册/取消及权限检查 |
| `AlarmReceiver.kt` | 系统触发入口，启动响铃服务 |
| `RingingService.kt` | 前台通知、循环播放、暂停及确认完成操作 |
| `RingingActivity.kt` | 锁屏响铃 UI |
| `BootReceiver.kt` | 开机/应用升级后重新注册闹钟 |
| `AlarmTestActivity.kt` | 系统闹钟测试工具 |

### 5.3 技术栈（源码可见）

| 类别 | 当前配置 |
|---|---|
| Android | Kotlin、Jetpack Compose、Material 3 |
| 生命周期 | AndroidX Lifecycle ViewModel/Runtime |
| 本地数据库 | Room 2.8.5，KSP 编译器 |
| 网络 | 项目自有 `RemoteApi`、SSE 客户端（需核对 HTTP 实现依赖） |
| Android 构建 | AGP 9.4.1、Gradle Wrapper、Kotlin 2.2.10 |
| Android SDK | minSdk 26，target/compileSdk 37 |
| 客户端 Java 字节码 | Java 11 source/target |
| 单元测试 | JUnit 4；另有 AndroidX Instrumented/Compose 测试依赖 |
| Node 服务端 | Node 内置 HTTP/crypto/fs，无 package.json 依赖声明 |
| Spring 服务端 | Spring Boot 4.1.2、Spring Security、JPA；`pom.xml` 配 Java 25 |

**构建提示：** Android 工程 wrapper/插件版本较新，应以仓库 Wrapper 和 Android Studio 配套 JDK 为准。Spring 服务端当前要求 Java 25，与 Android 字节码 Java 11 无关。

## 6. 业务功能需求

### 6.1 游客、本地闹钟与账号门槛

- 首次启动允许用户直接以游客身份进入应用，不应强制注册或登录。
- 游客可以创建、查看、编辑、启用/关闭和删除本地个人闹钟；数据保存在本机，设备之间不自动同步。
- 游客不得创建/加入宿舍，不得查看宿舍成员，不得创建或修改宿舍共享闹钟，不得发送/接收宿舍叫醒与确认事件。
- 游客点击宿舍或共享功能时，进入登录/注册引导；完成登录后再恢复原目标操作。
- 游客升级为账号时，应保留该设备上的本地个人闹钟；个人闹钟不得自动变为宿舍共享闹钟。是否提供显式迁移入口由产品确认。
- 登出后回到游客模式，本地个人闹钟仍可使用；宿舍数据/共享配置不再展示或操作。退出账号不得误删本地个人闹钟。
- 闹钟模型需明确区分 `PERSONAL` 与 `DORM_SHARED` 的所有者和同步范围，避免仅依赖 `isGroupAlarm` 布尔值造成权限/数据混淆。

### 6.2 账号与会话

- 产品目标注册字段：邮箱、邮箱验证码、昵称、密码（具体字段可由产品调整）；必须先验证邮箱验证码，再完成账号创建。
- 邮箱验证码需有过期时间、单次使用、重发间隔、每日/IP 限额和尝试次数限制；错误或过期验证码不得创建账号。
- 邮箱地址需规范化并唯一；已注册邮箱进入登录/找回密码路径，不得重复创建账号。
- 当前源码仍是用户名/昵称/密码注册，邮箱验证码流程尚未实现，接口和数据模型需要升级。
- 登录成功后保存用户标识、认证 Token 及必要的模式信息。
- 登出应清理 Token、断开 SSE，并转换为游客可用状态；个人闹钟保留，账号/宿舍专属数据应隔离。
- 多设备账号切换时，必须刷新账号/宿舍缓存，不能误用旧成员或旧闹钟数据；游客本地个人闹钟需与登录账号数据分区管理。
- 密码策略需在生产版本重新设计（见安全章节）；不得将当前 SHA-256 方案直接视为生产级密码存储。

### 6.3 宿舍与成员

- 用户可以创建宿舍，成为房主并获得邀请代码。
- 用户可以用邀请代码加入；重复加入需返回可理解错误。
- 用户离开后，若仍有成员则保留宿舍；房主离开需明确移交规则；最后一人离开可解散宿舍。
- 成员加入/离开应广播事件并刷新同宿舍 UI。
- 产品应定义宿舍人数上限、用户多宿舍规则、邀请代码失效/重置、封禁/移除成员等（当前未完整定义）。

### 6.4 闹钟管理

- 支持多个本地个人闹钟及宿舍共享闹钟；字段包含 UUID、所有者/宿舍 ID、时间、重复日、启用状态、标签、闹钟类型和同步范围。
- 周重复日映射需统一：周一=1 至周日=7；CSV/接口格式需统一并校验非法值。
- 游客个人闹钟只保存在本地并注册到 Android AlarmManager；不要求账号或网络。
- 登录用户可管理个人闹钟；房主管理的宿舍共享闹钟同步到同宿舍设备。保存、启用、修改、删除时同步更新 Room 与 Android AlarmManager。
- 权限不足时，保留用户配置但提示系统闹钟未能注册，并提供跳转设置入口。
- 重启/升级后从持久化配置重新注册启用的闹钟；应校验禁用或已删除闹钟不会被恢复。
- 需要明确无重复日（单次闹钟）的到期后行为及数据库清理策略（待产品决策）。

### 6.5 响铃和确认

- 闹钟到点后尽快启动本地响铃；通知及全屏界面提供“打开应用/暂停本轮”入口。
- 暂停本轮仅停止当前声音并安排稍后提醒，保留会话与确认记录。
- 游客个人闹钟响铃后可由本机用户直接停止/稍后提醒，不进入宿舍成员确认流程。
- 宿舍共享闹钟响铃后，成员在当前会话确认；当前设备本地立即更新，远程模式异步上报。
- 仅当前活跃会话的确认可计入当前回合；旧会话确认不能泄漏到新会话。
- 全员确认时：取消提醒闹钟、停止播放、变更为 `RESOLVED`。
- 服务端事件重复、延迟或乱序时客户端应幂等处理。
- 需确定宿舍成员变更发生在响铃中时的预期成员集合策略（按会话开始快照或动态成员；待产品决策）。

### 6.6 同步与离线

- 游客个人闹钟始终走本地存储和系统闹钟，不依赖 `Backend` 登录状态。
- 登录后，宿舍/共享闹钟和确认流程才可通过 `Backend` 选择本地演示 API 或远程 API。
- 闹钟采用服务端全量快照同步；客户端重连时拉取并替换本地配置，再重注册系统闹钟。
- 确认采用事件上报/合并；断线期间上报失败需持久化待补发标记。
- SSE 重连后调用状态补偿路径，恢复可能遗漏的响铃/确认/配置变化。
- 网络同步失败不应覆盖或丢弃用户本地有效配置；冲突规则必须明示（当前服务端快照以房主写入为准）。

## 7. 关键流程设计

### 7.1 应用启动与闹钟恢复

```mermaid
sequenceDiagram
  participant OS as Android 系统
  participant Activity as MainActivity
  participant VM as MainViewModel
  participant Repo as AppRepository
  participant DB as Room
  participant Scheduler as AlarmScheduler
  Activity->>VM: 初始化/订阅状态
  VM->>Repo: 读取设置和闹钟
  Repo->>DB: Flow/查询
  DB-->>VM: 已持久化状态
  VM->>Repo: 远程模式下对齐服务端闹钟
  VM->>Scheduler: 注册启用闹钟
  Scheduler->>OS: AlarmManager PendingIntent
```

应用冷启动时，UI 初始 StateFlow 值不能当作数据库真值；必须等待持久化数据加载后再执行依赖真实配置的调度。

### 7.2 本地闹钟响铃

```mermaid
sequenceDiagram
  participant AM as AlarmManager
  participant R as AlarmReceiver
  participant S as RingingService
  participant VM as MainViewModel
  participant API as Remote API
  participant Other as 同宿舍设备
  AM->>R: 到点 PendingIntent
  R->>S: ACTION_START
  S->>S: 前台通知 + 循环播放
  S->>VM: 本机状态/服务动作
  VM->>API: 发布 ring 事件（远程模式）
  API-->>Other: SSE ring_started
  Other->>Other: 校验事件并启动本机响铃
```

### 7.3 集体确认

1. 取得当前宿舍成员 ID 集合和响铃会话 ID。
2. 确认操作仅在 `RINGING` 状态生效；重复确认不重复计数。
3. 本地先写入确认，远程模式再发送确认事件。
4. 接收 SSE 或重连补拉的其他确认，按会话 ID 合并。
5. 满足全员完成条件后，取消提醒并停止服务；未完成则维持响铃会话。

## 8. 数据设计

### 8.1 Android Room 实体

| 表 | 主键 | 当前主要字段 | 用途 |
|---|---|---|---|
| `users` | `id` | 当前用户名、昵称、密码哈希；目标增加唯一邮箱和邮箱验证时间 | 当前账号缓存；邮箱验证码由服务端验证 |
| `dorms` | `id` | `name`、`inviteCode`、`ownerId`、`createdAt` | 本地宿舍缓存 |
| `dorm_members` | 自增 `id` | `dormId`、`userId`、`nickname`、`isOwner`、`joinedAt` | 宿舍成员缓存 |
| `alarms` | 自增 `id` | 当前闹钟字段；目标增加 `scope`、所有者用户 ID/宿舍 ID | 本地个人或宿舍共享闹钟，需明确归属和同步范围 |
| `app_settings` | 固定 `id=1` | 闹钟设置兼容字段、确认 CSV、阶段、轮次、状态消息 | 运行状态/旧设置承载 |

另有 SharedPreferences 承载会话 Token、当前用户、响铃会话时间、待补发确认标记、最后处理响铃时间等跨进程状态。个人闹钟需在登出后保留，账号和宿舍数据按用户隔离；还需梳理存储来源，避免状态不一致。个人闹钟需要与登录状态无关并在登出后保留；账号和宿舍数据则需按用户隔离。

### 8.2 服务端数据

- Node：`users`、`dorms`、`members`、`tokens`、`alarms`、`confirmations` 存在 `server/data.json`；响铃事件以最近事件字段/数组实现（依源码版本核对）。
- Spring：JPA 实体 `AppUser`、`Dorm`、`DormMember`、`AlarmRecord`、`Confirmation`、`RingEvent`，通过 Repository 操作关系型数据库。
- `alarms` 是按宿舍的当前配置快照；确认和响铃事件是过程记录，应有明确保留期限与清理策略。

### 8.3 数据一致性约束（目标）

- 用户名唯一；邀请代码唯一；`(dormId,userId)` 成员关系唯一；`(dormId,alarmUuid)` 闹钟唯一。
- 每个宿舍最多一个房主；房主 ID 必须是宿舍成员。
- 确认唯一键至少包含 `(dormId, sessionId, userId)`。
- 所有 API 的日期采用 ISO `yyyy-MM-dd`；时间采用 24 小时 `HH:mm`；时间戳统一毫秒 UTC epoch。
- 配置快照更新需具有版本号或更新时间/ETag，以避免多设备并发写入无提示覆盖（当前建议增强）。

### 8.4 迁移与备份

当前 Android `AppDatabase` 使用 `fallbackToDestructiveMigration(dropAllTables = true)`，会在缺少迁移时删除并重建表；这只适合可丢弃数据的开发阶段。进入正式数据阶段前应启用 Room schema 导出、逐版本 Migration、迁移测试和备份/恢复验证。

## 9. API 契约

### 9.1 当前可见路由

| 方法 | 路径 | 用途 | 认证 |
|---|---|---|---|
| `GET` | `/api/health` | 服务健康检查 | 否 |
| `POST` | `/api/register` | 当前用户名注册；目标改为邮箱验证码验证后注册 | 否 |
| `POST` | `/api/auth/email-code`（建议新增） | 发送注册/登录/找回密码验证码 | 否，需限流 |
| `POST` | `/api/auth/verify-email-code`（建议新增） | 校验邮箱验证码或完成邮箱注册 | 否，验证码一次性有效 |
| `POST` | `/api/login` | 登录 | 否 |
| `GET` | `/api/me` | 当前用户与当前宿舍 | 是 |
| `POST` | `/api/dorms` | 创建宿舍 | 是 |
| `POST` | `/api/dorms/join` | 使用邀请码加入 | 是 |
| `POST` | `/api/dorms/leave` | 离开当前宿舍 | 是 |
| `GET` | `/api/dorms/{id}` | 获取宿舍信息 | 是，且应验证成员身份 |
| `GET/POST` | `/api/dorms/{id}/alarms` | 读取/替换闹钟快照 | 是；写入仅房主 |
| `GET/POST` | `/api/dorms/{id}/confirmations` | 读取/记录确认 | 是，记录用户由 Token 推导 |
| `POST` | `/api/dorms/{id}/ring` | 创建/合并响铃事件 | 是 |
| `GET` | `/api/dorms/{id}/ring` | 读取最近响铃事件 | 是 |
| `GET` | `/api/dorms/{id}/events` | SSE 实时事件流 | 是 |

### 9.2 请求与响应约定（建议基准）

- 认证：`Authorization: Bearer <token>`。
- JSON：UTF-8；请求失败统一为 `{ "error": "可读错误信息", "code": "稳定错误码" }`。
- 成功响应采用明确 DTO，避免把数据库实体直接暴露为 API。
- 时间戳使用 UTC 毫秒；事件应带 `eventId`、`occurredAt`、`dormId`、必要时 `sessionId`。
- 所有写操作应考虑幂等性；确认以会话和用户为幂等键，闹钟替换支持版本校验。
- SSE 事件名当前包括 `hello`、`ring_started`、`confirmed`、`member_joined`、`member_left`、`alarms_changed`；事件 payload 需版本化并有兼容策略。

## 10. 权限、平台约束与异常处理

### 10.1 Android 权限/组件

当前 Manifest 声明准确闹钟、通知、媒体播放前台服务、全屏意图、唤醒锁、振动、忽略电池优化请求、开机广播和网络权限。运行时/系统设置需按 Android 版本检查：

- Android 12+：准确闹钟特殊访问权限。
- Android 13+：通知运行时权限。
- 全屏通知展示受系统策略和全屏意图访问权影响。
- 电池优化与厂商自启动限制无法保证完全一致，需提供分机型说明但不得强制绕过系统策略。
- 应按 targetSdk 版本检查前台服务类型、后台启动限制和通知渠道要求。

### 10.2 错误分类与用户反馈

| 类别 | 处理要求 |
|---|---|
| 权限缺失 | 配置保留；显示未注册状态、解释原因并可跳转设置 |
| 网络断开/超时 | 本地响铃照常；确认/配置进入可重试路径并显示同步状态 |
| 401/Token 失效 | 停止 SSE、清理无效会话并回到登录流程 |
| 403/无权限 | 不执行写入；解释房主/成员权限边界 |
| 服务端 5xx | 不覆盖本地数据；记录可诊断错误并退避重试 |
| SSE 重连 | 指数退避并加随机抖动；建立连接后补拉状态，避免重复响铃 |
| 闹钟启动异常 | 记录结构化日志并提示用户；避免 service 未启动却显示运行中 |

## 11. 安全与隐私要求

以下是正式发布前的阻断项或高优先级改进项：

1. **传输加密：** Manifest 当前 `usesCleartextTraffic=true`，默认服务 URL 是明文 HTTP 局域网地址。生产环境必须使用 HTTPS/WSS（如适用），发布构建禁用明文流量。
2. **密码存储：** 客户端源码使用 SHA-256 哈希并将哈希提交服务端；SHA-256 不适合作为密码 KDF。应改为 TLS 上传密码并由服务端使用 Argon2id/bcrypt/scrypt 加盐存储，迁移旧账号；不得把客户端静态哈希当作安全口令。
3. **Token 生命周期：** 明确有效期、刷新/撤销、登出失效、设备管理；客户端使用 Android Keystore-backed 加密存储或安全凭据库。不要把长效 Bearer Token 放在普通偏好设置中。
4. **授权校验：** 每个宿舍资源路由都需校验当前用户是该宿舍成员；`getDorm`、alarms、confirmations、ring、SSE 均需覆盖。房主写权限由服务端最终校验，不能只依赖 UI/客户端。
5. **敏感信息最小化：** 日志不得记录密码、完整 Token、邀请代码和不必要的个人数据；设置数据留存/删除政策。
6. **服务端可靠性：** Node JSON 文件方案缺少事务、并发锁、备份恢复与水平扩容能力；生产环境建议使用受支持的关系数据库、定期备份和迁移管理。
7. **邀请代码：** 采用密码学安全随机数、速率限制、尝试审计，可撤销/轮换并设置有效期。
8. **邮箱验证码：** 验证码采用安全随机数，存储哈希值，设置短有效期、单次消费、重发冷却、错误次数锁定和 IP/邮箱双维度限流；不向未验证邮箱创建正式账号。

## 12. 非功能需求（建议验收基线）

| 维度 | 目标 |
|---|---|
| 可靠性 | 已授权的启用闹钟在应用进程关闭后仍可触发；设备重启/升级后能恢复注册 |
| 时效性 | 同宿舍在线设备收到响铃/确认事件目标 P95 ≤ 3 秒（需在真实网络验证） |
| 可用性 | 网络中断不阻塞本机闹钟与 UI；恢复后状态可补偿 |
| 数据正确性 | 会话隔离、重复事件幂等；全员确认规则无漏算/串轮 |
| 性能 | 冷启动、列表渲染和网络操作目标需建立基准；当前无正式性能数据 |
| 可维护性 | 架构边界清晰；状态迁移、API DTO 与 Room schema 有版本管理 |
| 可观测性 | 结构化客户端/服务端日志，按请求/事件 ID 关联；不记录秘密信息 |
| 可访问性 | 关键操作有语义标签、足够触控区域、支持系统字体缩放与深浅色 |
| 兼容性 | Android 8.0+（minSdk 26）；重点覆盖 Android 12、13、14+ 权限差异及主流厂商 ROM |

## 13. 测试策略与验收

> 本节定义后续应建立的测试，不代表本次已运行测试。

### 13.1 单元测试

- 重复日期到下一次触发时刻计算，覆盖跨午夜、当天已过、空重复集和周日/周一边界。
- 确认集合：重复确认、未知成员、全员确认、单人宿舍、旧 session 确认。
- 闹钟快照合并：同 UUID 更新、远程新增、本地删除、空列表、重复 UUID。
- API DTO/错误映射及 SSE 事件解析。
- 房主移交、邀请码唯一与宿舍解散规则（服务端）。

### 13.2 集成测试

- Room migration 从每个历史 schema 升级，数据保持不丢失。
- AlarmScheduler 与 PendingIntent 区分不同闹钟，修改时取消旧触发并注册新触发。
- Receiver 启动前台服务、通知动作、媒体播放和全员完成停止链路。
- 远程 API 登录后宿舍创建/加入、闹钟推拉、确认上报、SSE 事件和重连补偿。
- 服务端权限矩阵：非成员读写、成员改闹钟、非房主写闹钟均应拒绝。

### 13.3 端到端/设备测试

- 权限授予/拒绝、锁屏、Doze、省电模式、应用被划掉、强制停止、重启、升级。
- 两台及以上真实设备同时触发同一闹钟并确认；覆盖网络断开、切换 Wi-Fi/蜂窝、服务端重启。
- 通知权限关闭、全屏意图拒绝、媒体音量为零、勿扰模式、蓝牙/耳机等现实情况。
- Node 与 Spring 服务端分别执行相同 API 契约测试，保证客户端可替换部署。

### 13.4 发布验收清单

- release 网络策略不允许明文；服务端 TLS 与证书验证通过。
- 数据库 migration、备份恢复演练通过；Room 不再使用 destructive migration。
- 权限拒绝和服务端不可达时有清晰 UI 状态。
- 登录/注册/宿舍/闹钟/响铃/确认核心路径在支持设备上通过。
- R8 混淆后远程 DTO/序列化、Room、SSE 均正常。
- 游客无需登录即可创建、编辑、启停和删除个人本地闹钟；杀进程/重启设备后按约定恢复。
- 游客访问宿舍共享功能时被引导登录，且不会看到或修改宿舍数据。
- 邮箱验证码正确、错误、过期、重复使用、频繁重发、已注册邮箱等分支均通过；未验证邮箱不能创建账号。
- 登出后个人本地闹钟保留，宿舍共享功能关闭；重新登录后账号数据正确恢复且无跨账号泄漏。
- 版本号、隐私政策、数据删除说明、崩溃诊断与发布回滚方案齐备。

## 14. 构建、运行与环境配置

### 14.1 Android 客户端

- 工程根目录由 Gradle Wrapper 管理，Android 模块为 `:app`。
- `settings.gradle.kts` 当前只包含 `:app`；两个服务端目录不是 Gradle 子模块。
- 默认后端地址在 `Api.kt` 的 `DEFAULT_SERVER_URL`，同步开关和地址可由 `Backend` 偏好设置提供。
- 本地联调地址必须是设备可访问的主机地址；Android 模拟器访问宿主机时需使用对应模拟器映射地址。
- 发布前应通过 BuildConfig/环境配置区分 debug 与 release 地址，移除代码内固定局域网地址。

### 14.2 Node 服务端

- 入口：`server/server.js`；监听 `PORT`，默认 8787；绑定 `0.0.0.0`。
- 数据文件：`server/data.json`，服务首次启动时按目录内文件恢复。
- 仅适合局域网验证/原型；公网部署前需反向代理 TLS、访问控制、备份及持久层升级。

### 14.3 Spring 服务端

- Maven 工程：`server-spring/pom.xml`，Spring Boot 4.1.2，配置 Java 25。
- REST Controller 位于 `web`，业务服务位于 `service`，JPA 实体/Repository 分层。
- 需检查 `application.properties`/profile 数据库配置、JWT 密钥外部化和部署说明；不要将密钥提交仓库。

## 15. 日志、监控与运维

- 客户端使用稳定 tag 记录调度 ID、会话 ID、事件类型、失败类别；不记录口令和 Token。
- 服务端记录请求 ID、用户/宿舍内部 ID、状态码、耗时和事件 ID；避免输出完整个人信息。
- 健康检查 `/api/health` 应扩展为数据库连接、版本和依赖状态检查，但不能泄漏用户数据。
- 监控建议：API 错误率/延迟、SSE 在线数与重连数、响铃/确认事件数、数据库连接、磁盘/备份状态。
- 建立数据备份、恢复演练、日志轮转、容量告警、密钥轮换和版本回滚流程。

## 16. 发布与版本管理

- Android 使用语义化 `versionName` 和单调递增 `versionCode`；release keystore 通过安全渠道管理。
- Android 版本发布应包含变更说明、权限变化、数据迁移说明、回滚兼容性和已知问题。
- 服务端 API 需保持向后兼容；重大 DTO/事件变更引入 `/v2` 或显式 schema version。
- 数据库 schema 迁移先兼容旧客户端，再逐步移除旧字段。
- Node 与 Spring 应共享契约测试和 OpenAPI 文档，避免两套实现行为漂移。

## 17. 当前技术债与优先级建议

### P0：公网/正式发布前必须处理

- 明文 HTTP 与 `usesCleartextTraffic=true`。
- 密码 SHA-256 协议与服务端密码存储方式。
- 对所有宿舍资源接口进行成员授权审查，尤其 GET、SSE、响铃与确认数据。
- 服务端 Token 过期/撤销及客户端安全存储。
- Room destructive migration 与 schema 不导出。
- 服务端生产存储、事务、备份、恢复和部署安全。

### P1：稳定性与可维护性

- 抽离 `MainActivity.kt` 的页面与组件，减少单文件承载导航和复杂 UI 的问题。
- 将闹钟调度、确认会话、同步协调拆为可注入用例/服务，降低 ViewModel 职责。
- 统一本地状态、偏好设置和 Room 中重复/兼容字段；为状态变更建立单一来源。
- 统一服务端 Node/Spring 契约，补充 OpenAPI 与契约测试。
- 为 SSE 加事件 ID/Last-Event-ID、重试退避和事件版本。
- 为闹钟全量快照增加并发版本控制，处理多设备写入冲突。

### P2：产品完善

- 明确多宿舍、人数上限、成员踢出、邀请码轮换和房主转让规则。
- 明确个人闹钟、单次闹钟、响铃时成员变化和暂停时长策略。
- 增加隐私说明、账号删除、数据导出、成员离开后的数据留存规则。
- 完善无障碍、通知自定义、铃声选择与系统限制引导。

## 18. 建议迭代计划

| 阶段 | 目标 | 主要交付 |
|---|---|---|
| 0. 现状冻结 | 选定部署服务端，实现基线和 API 行为盘点 | 系统图、接口清单、环境说明、已知问题列表 |
| 1. 游客与账号 | 游客本地闹钟、邮箱验证码注册、登录/登出切换、个人/宿舍数据隔离 | 游客与账号状态图、验证码 API、权限矩阵和验收用例 |
| 2. 安全基线 | TLS、密码 KDF、Token 生命周期、成员授权、密钥外置 | 安全审查通过的远程联调环境 |
| 3. 数据可靠性 | Room Migration、服务端正式数据库、备份恢复、事件幂等 | 升级/恢复测试与数据一致性约束 |
| 4. 闹钟可靠性 | Android 版本权限覆盖、重启/升级/Doze 设备验证 | 设备兼容矩阵、调度诊断与异常提示 |
| 5. 同步稳定性 | SSE 恢复、确认离线补发、配置冲突版本 | 多设备网络故障 E2E 报告 |
| 6. 产品化发布 | UX/无障碍/隐私/监控/发布回滚 | 上线验收包、运行手册、发布流程 |

## 19. 需要产品/技术负责人确认的决策

1. 正式服务端选 Node 还是 Spring？两套是否都要持续维护？
2. 邮箱验证码用于注册验证即可，还是也用于登录/找回密码？验证码长度、有效期和发送上限是多少？
3. 一个账号可加入几个宿舍？客户端当前“最早加入宿舍”是否应变为用户可切换？
4. 宿舍人数上限、房主离开、成员移除、邀请码过期规则是什么？
5. 全员确认的成员集合以响铃开始时快照为准，还是随成员加入/离开实时变化？
6. 普通个人闹钟与集体闹钟的产品差异是什么？暂停时长、重复轮次上限是多少？
7. 远程同步是否属于必需能力？是否支持离线创建和后续冲突合并？
8. 账号注销后，宿舍、闹钟、确认历史保留多久，谁可删除？

## 20. 源码依据与文档维护

本文件根据仓库当前 Android、Node 与 Spring 源码整理。涉及版本、接口和安全现状时，应以对应代码与构建配置复核。每次业务规则、数据库结构、API 路由、权限或事件格式变化时同步更新本文件，并在 PR 中说明更新章节。

相关源码入口：

- Android：`app/src/main/AndroidManifest.xml`、`app/build.gradle.kts`、`app/src/main/java/com/xiaocaohub/earlybirddorm/`
- Node 服务端：`server/server.js`
- Spring 服务端：`server-spring/src/main/java/com/xiaocaohub/earlybird/`、`server-spring/pom.xml`
- 依赖版本：`gradle/libs.versions.toml`
