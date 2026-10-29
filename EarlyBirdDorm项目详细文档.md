# EarlyBirdDorm（早八连坐）项目详细文档

> 基于当前源码逐文件梳理生成 · App 版本 1.0（versionCode 1）· 包名 `com.xiaocaohub.earlybirddorm`

## 一、项目概述

EarlyBirdDorm（应用内名为"早八连坐"）是一个 Android 宿舍集体闹钟应用。核心玩法是"连坐式起床"：

- 一个宿舍 4 名成员共用一个统一起床闹钟；
- 闹钟响后，**所有成员都在 App 内确认"我已清醒"才会解除**；
- 只要还有人没确认，通过通知栏"暂停本轮"只能暂停——1 分钟后会自动再次响铃，直到全员确认为止。

产品 Slogan：**"一个人赖床，全宿舍都别想睡好。"**

当前为 **v1.0 单机演示版**：

- 成员为硬编码的 4 个演示数据（我、蛋蛋、转转、苗苗）；
- 室友确认通过"模拟确认"按钮完成，无联网同步（首页有明确说明文案）；
- 宿舍页的邀请码（`EARLY2026`）为静态演示文本。

## 二、技术栈与构建配置

| 项 | 配置 |
|---|---|
| 语言 | Kotlin 2.2.10 |
| UI 框架 | Jetpack Compose（BOM 2026.02.01）+ Material 3 |
| 页面架构 | 单 Activity + Compose 内 `when` 手动切页（无 Navigation 库）|
| 数据库 | Room 2.8.5（KSP 2.3.12 编译器生成实现）|
| 构建工具 | Gradle 9.6.0 Wrapper · AGP 9.4.1 |
| Java 兼容 | Java 11（source / targetCompatibility）|
| SDK 版本 | minSdk 26 · targetSdk 37 · compileSdk 37（AGP 9 `release(37)` 新写法）|
| 主要依赖 | activity-compose、core-ktx、lifecycle-runtime-ktx、material-icons-extended |
| 测试依赖 | JUnit 4、Espresso、Compose UI Test（目前仅模板用例）|

其他构建要点：

- `gradle.properties`：开启 Configuration Cache，JVM 堆 2048m，Kotlin official 代码风格。
- release 构建开启 R8 优化（`optimization { enable = true; packageScope = androidx.**/kotlin.**/kotlinx.** }`，AGP 9 新 DSL）。
- 仓库策略：`google()` + `mavenCentral()`，`FAIL_ON_PROJECT_REPOS` 禁止子项目自带仓库。
- 版本统一管理在 `gradle/libs.versions.toml` 版本目录中。

## 三、目录结构

```
EarlyBirdDorm/
├── app/
│   ├── build.gradle.kts                  # 模块构建配置（Compose、Room/KSP）
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml       # 权限、四大组件注册
│       │   ├── java/com/xiaocaohub/earlybirddorm/
│       │   │   ├── MainActivity.kt       # 主界面：3 个页面 + 全部状态管理（1068 行）
│       │   │   ├── AlarmTestActivity.kt  # 系统闹钟测试页（200 行）
│       │   │   ├── AlarmScheduler.kt     # 闹钟注册/取消工具对象（136 行）
│       │   │   ├── AlarmReceiver.kt      # 闹钟到点广播接收器（61 行）
│       │   │   ├── RingingService.kt     # 响铃前台服务（240 行）
│       │   │   ├── AppDatabase.kt        # Room 数据库 + 设置表（71 行）
│       │   │   └── ui/theme/             # 工程模板自带主题（未被使用）
│       │   └── res/                      # 图标、主题、strings、备份规则等
│       ├── test/                         # ExampleUnitTest（模板）
│       └── androidTest/                  # ExampleInstrumentedTest（模板）
├── build.gradle.kts                      # 根构建脚本（插件声明）
├── settings.gradle.kts                   # 仓库与模块声明
├── gradle.properties                     # 构建 JVM/缓存配置
└── gradle/libs.versions.toml             # 依赖版本目录
```

> 说明：`ui/theme/` 下的 `EarlyBirdDormTheme`（紫色系配色 + Android 12 动态取色）是工程模板默认生成的，**App 实际使用的是 `MainActivity.kt:80` 中自定义的 `EarlyBirdTheme`**（浅色卡片风格）。该包目前未被引用，属模板遗留。

## 四、应用总体架构

```mermaid
flowchart TB
    subgraph UI["UI 层（Compose）"]
        MA["MainActivity<br/>首页 / 闹钟 / 宿舍"]
        ATA["AlarmTestActivity<br/>系统闹钟测试页"]
    end

    subgraph CORE["闹钟核心"]
        SCH["AlarmScheduler<br/>注册 / 取消三类闹钟"]
        RCV["AlarmReceiver<br/>到点广播接收"]
        SVC["RingingService<br/>前台服务 · MediaPlayer 循环响铃"]
    end

    DB[("Room 数据库<br/>app_settings 单表")]
    SYS["Android AlarmManager<br/>系统精确闹钟"]

    MA -- "读写设置状态" --> DB
    MA -- "时间/开关/重复日变化" --> SCH
    MA -- "开始测试 / 全员停止" --> SVC
    ATA -- "安排 / 取消测试闹钟" --> SCH
    SCH -- "setExactAndAllowWhileIdle" --> SYS
    SYS -- "到点广播" --> RCV
    RCV -- "startForegroundService" --> SVC
    SVC -- "暂停本轮 → 1 分钟后提醒" --> SCH
```

职责划分一句话总结：

- **UI 层**持有全部业务状态（闹钟设置、确认进度、响铃阶段），通过 Compose 状态驱动渲染；
- **AlarmScheduler** 是唯一的系统闹钟入口，UI 只调用它，不直接触碰 `AlarmManager`；
- **AlarmReceiver / RingingService** 负责"到点之后"的事：拉起前台服务、循环播放闹铃、提供通知栏操作；
- **Room** 把所有 UI 状态收敛到单张表，实现"杀进程后进度不丢"。

## 五、核心源码组件详解

### 5.1 MainActivity.kt — 状态中枢 + 全部页面

**状态定义**（`MainActivity.kt:95` `EarlyBirdApp`）：

| 状态 | 类型 | 默认值 | 含义 |
|---|---|---|---|
| `currentPage` | `AppPage` | HOME | 当前页面（HOME / ALARM / DORM）|
| `alarmTime` | String | `"07:00"` | 闹钟时间（`HH:mm`）|
| `alarmEnabled` | Boolean | `true` | 闹钟开关 |
| `repeatDays` | `Set<Int>` | `{1,2,3,4,5}` | 重复日期（周一=1 … 周日=7）|
| `confirmedIds` | `Set<Int>` | 空 | 已确认成员 id 集合 |
| `phase` | `AlarmPhase` | IDLE | 阶段（IDLE / RINGING / RESOLVED）|
| `round` | Int | 0 | 提醒轮次 |
| `statusMessage` | String | 尚未开始测试 | 状态提示文案 |

**数据流（三条关键链路）：**

1. **启动恢复**（`MainActivity.kt:141`）：`LaunchedEffect` 在 IO 线程读取 Room 的 `app_settings`，把上次的状态全部还原到 Compose 状态，然后置 `dataLoaded = true`。
2. **自动落库**（`MainActivity.kt:173`）：`dataLoaded` 后，用 `snapshotFlow` 把整个状态组装成 `AppSettingsEntity`，`distinctUntilChanged` 后逐次写入 Room —— 任何状态变化（确认一个人、切开关）都会即时持久化。
3. **闹钟注册**（`MainActivity.kt:204`）：以 `(dataLoaded, alarmTime, alarmEnabled, repeatDays)` 为 key 的 `LaunchedEffect`——开关打开时调 `AlarmScheduler.scheduleDailyAlarm()`，关闭时调 `cancelDailyAlarm()`。

**确认逻辑**（`MainActivity.kt:216` `confirmMember`）：集中在一个闭包里，只在 `RINGING` 阶段且未确认过时生效。全部 4 人确认后：取消提醒闹钟 → 给服务发 `ACTION_STOP_CONFIRMED` 停止响铃 → 阶段置 `RESOLVED`；部分确认则更新状态文案（"xx 已确认，还差 N 人"）。

**三个测试入口：**

- `startSimulation`（`MainActivity.kt:246`）：清空确认 → 轮次=1 → 阶段 RINGING → **真实启动响铃服务** → 另安排 1 分钟后的提醒闹钟；
- `simulateTimeout`（`MainActivity.kt:259`）：模拟"1 分钟到期"，轮次 +1（对应提醒闹钟到点再响的场景）；
- `resetSimulation`（`MainActivity.kt:270`）：全部归零、取消提醒、停止服务。

**主题与配色**（`MainActivity.kt:35-42`）：App 实际使用的 `EarlyBirdTheme` 在本文件内定义，浅色卡片风格（详见第九节配色规范）。

### 5.2 AlarmScheduler.kt — 系统闹钟封装

`object` 单例，三类闹钟各有独立的 action 与 requestCode：

| 类型 | Action | requestCode | 触发时机 | 默认延迟 |
|---|---|---|---|---|
| 测试闹钟 | `TEST_ALARM` | 8101 | AlarmTestActivity 手动安排 | 60 秒（下限 5 秒）|
| 每日闹钟 | `DAILY_ALARM` | 8105 | 设置的时间 + 重复日期 | 下一个匹配的重复日 |
| 提醒闹钟 | `REMINDER_ALARM` | 8106 | 暂停本轮后自动安排 / 模拟超时后 | 60 秒（下限 5 秒）|

关键实现细节：

- `scheduleDailyAlarm`（`AlarmScheduler.kt:45`）：先取消旧闹钟，再从今天起遍历 0~7 天，把 `Calendar.DAY_OF_WEEK` 映射为 App 的周一=1…周日=7，找到第一个**未来时刻**匹配的重复日注册。**只注册一次**，触发后不会自动续期（见第十一节限制）。
- `scheduleExact`（`AlarmScheduler.kt:107`）：优先 `setExactAndAllowWhileIdle`（Doze 模式下也能精确触发），Android 6 以下退回 `setExact`；捕获 `SecurityException` 返回 false。
- 权限自适应（`canScheduleExact` / `openExactAlarmSettings`）：Android 12+ 检查 `canScheduleExactAlarms()`，未授权时跳转系统"闹钟和提醒"授权页。
- 所有 `PendingIntent` 均 `FLAG_UPDATE_CURRENT | FLAG_IMMUTABLE`。

### 5.3 AlarmReceiver.kt — 到点广播接收

`onReceive`（`AlarmReceiver.kt:16`）只做一件事：匹配三种闹钟 action，用 `startForegroundService` 拉起 `RingingService`（`ACTION_START`）；未知 action 记 warning 忽略。全程带 `EarlyBirdAlarm` 标签的日志，便于 `adb logcat` 排查。

### 5.4 RingingService.kt — 响铃前台服务

前台服务（`foregroundServiceType="mediaPlayback"`），三种启动 action（`RingingService.kt:21-29`）：

| Action | 行为 |
|---|---|
| `ACTION_START` | 先 `startForeground` 挂通知，再开始响铃 |
| `ACTION_STOP` | **暂停当前响铃**，但安排 1 分钟后的提醒闹钟（连坐核心：暂停≠解除）|
| `ACTION_STOP_CONFIRMED` | 全员确认：取消提醒闹钟 + 停止响铃 |

响铃实现（`RingingService.kt:99`）：`MediaPlayer` 循环播放系统默认闹铃 URI（无则退回默认来电铃声），`USAGE_ALARM` 音频属性保证走闹钟音量通道；出错自动止损停止。通知（`RingingService.kt:143`）为高优先级闹钟类通知：标题"早八连坐 · 闹钟响铃中"，带"暂时停止本轮"按钮和回到 App 的 contentIntent；通知渠道 `early_bird_alarm`（IMPORTANCE_HIGH）。返回 `START_NOT_STICKY`，`onDestroy` 释放播放器。

### 5.5 AlarmTestActivity.kt — 系统闹钟测试页

独立测试页（非导出），用于验证"系统定时 → 锁屏响铃 → 停止"这条真实链路：

- 进入即申请 Android 13+ 的 `POST_NOTIFICATIONS` 运行时权限（`AlarmTestActivity.kt:87`）；
- 检查精确闹钟权限，未授权时引导去系统设置并提示返回后刷新；
- 一键安排约 1 分钟后的测试闹钟（8101），可随时取消；
- 页面给出注意事项：强制停止 App、厂商省电、静音等会影响结果。

### 5.6 AppDatabase.kt — Room 持久化

单表 `app_settings`、单行记录（主键 id=1），实体字段（`AppDatabase.kt:14`）：

| 字段 | 类型/默认值 | 说明 |
|---|---|---|
| `alarmTime` | String "07:00" | 闹钟时间 |
| `alarmEnabled` | Boolean true | 开关 |
| `repeatDaysCsv` | String "1,2,3,4,5" | 重复日期，CSV 存储 |
| `confirmedIdsCsv` | String "" | 已确认成员 id，CSV 存储 |
| `phase` | String "IDLE" | 阶段名 |
| `round` | Int 0 | 轮次 |
| `statusMessage` | String | 状态文案 |

DAO 只有两个方法：`getSettings()`（suspend 查询）和 `save()`（`REPLACE` 策略整体覆盖）。`getInstance` 标准双重检查锁单例，数据库名 `early_bird_dorm.db`。

## 六、页面功能详解

### 首页（HomePage，`MainActivity.kt:351`）

- 头部："EARLY BIRD" 眉题 + "早八连坐" 大标题 + Slogan；
- "测试真正的系统闹钟"按钮 → 跳转 AlarmTestActivity；
- **主卡片**：宿舍集体闹钟（时间、开关状态）→ 阶段文本（响铃中显示橙色、已解除显示绿色）→ 54sp 大号时间 → 确认进度（`已确认人数/4` + 百分比 + 进度条）→ "开始真实叫醒测试"、"我已清醒并下床"（本机成员确认）→ 状态消息气泡 → 测试工具（手动模拟超时进入下一轮、重置测试）；
- **成员列表**：4 人卡片，响铃中未确认的室友显示"模拟确认"按钮，本人确认后显示"已起床"徽标；
- 底部"连坐规则"说明卡 + "当前为单机测试"免责说明。

### 闹钟页（AlarmPage，`MainActivity.kt:754`）

- 时间调节：`− 小时 / + 小时 / − 5 分钟 / + 5 分钟` 四个步进按钮（非 TimePicker）；
- "启用宿舍闹钟"开关（副文案"保存设置并安排系统闹钟"）；
- 周一~周日圆形选择器，实时显示"已选择 N 天"；
- 尾部说明：Android 12+ 需"闹钟和提醒"权限、关闭开关会取消闹钟。

### 宿舍页（DormPage，`MainActivity.kt:973`）

- "当前宿舍"卡片：我的宿舍、成员人数 x/4、演示邀请码 `EARLY2026`（附注：静态演示，尚不能让其他手机加入）；
- 成员名单：本人为"本机成员"，其余显示"模拟成员"。

### 系统闹钟测试页（AlarmTestActivity）

精确闹钟权限状态卡（可刷新）、"安排 1 分钟后响铃" / "取消待触发闹钟" 按钮、锁屏测试说明与风险提示。

## 七、核心机制：一次完整的连坐流程

```
[打开 App] → 从 Room 恢复设置 → 自动注册下一个重复日的每日闹钟
     ↓（次日到点）
每日闹钟触发 → AlarmReceiver → RingingService 前台通知 + 循环响铃
     ↓
成员们陆续打开 App，点"我已清醒并下床"（室友为模拟确认）
     ├─ 有人点通知栏"暂时停止本轮" → 服务暂停 + 安排 1 分钟后提醒
     │       ↓（1 分钟后）
     │    提醒闹钟触发 → 再次响铃（轮次 +1）
     ↓（第 4 人确认）
全员确认 → 取消提醒闹钟 + ACTION_STOP_CONFIRMED 停止响铃 → RESOLVED
     ↓
所有过程状态（确认集合、轮次、阶段、文案）已随 snapshotFlow 实时写入 Room
```

## 八、权限清单（AndroidManifest.xml）

| 权限 | 用途 |
|---|---|
| `SCHEDULE_EXACT_ALARM` | 精确闹钟（Android 12+；Android 14+ 新装机默认拒绝，需用户在系统设置手动授予，App 内有引导）|
| `POST_NOTIFICATIONS` | 响铃通知（Android 13+ 运行时申请，测试页触发）|
| `FOREGROUND_SERVICE` | 前台服务基础权限 |
| `FOREGROUND_SERVICE_MEDIA_PLAYBACK` | `mediaPlayback` 类型前台服务（响铃播放）|

Manifest 注册的组件：`MainActivity`（launcher，`adjustResize`）、`AlarmTestActivity`（不导出）、`AlarmReceiver`（不导出）、`RingingService`（不导出）。未注册开机自启 Receiver —— 重启后闹钟不会自动恢复（见第十一节）。

## 九、UI 设计规范

**配色**（定义在 `MainActivity.kt:35-42`，浅色卡片风格，主色为 Apple 系统蓝）：

| 色值 | 用途 |
|---|---|
| `#F5F6FA` | 页面背景（AppBackground）|
| `#FFFFFF` | 卡片（CardWhite）|
| `#3478F6` | 主色 / 强调蓝（AccentBlue）|
| `#202534` | 主文本（MainText）|
| `#858B9A` | 次要文本（SecondaryText）|
| `#EAF1FF` / `#E5F8EE` / `#FFF1DF` | 柔和蓝（进度底/气泡）/ 绿（已确认）/ 橙（规则卡）|
| `#B87618` / `#168650` | 响铃中橙 / 解除后绿 |
| `#E2ECFF` `#FFE8D9` `#E5F8EE` `#F0E5FF` | 四位成员头像底色 |

**字号字重**：眉题 12sp Bold（letterSpacing 2sp）、页面大标题 29–30sp Bold、卡片时间 48–54sp Light、正文 12–19sp，SemiBold/Bold 强调层级分明。图标统一使用 Material Icons Rounded（Home / Alarm / Groups / CheckCircle / Settings）。

## 十、构建与测试

```powershell
# 构建
.\gradlew.bat assembleDebug
# 单元测试
.\gradlew.bat test
# 连接设备后的仪器测试
.\gradlew.bat connectedAndroidTest
```

测试现状：仅工程模板自带的 `ExampleUnitTest` / `ExampleInstrumentedTest`，**没有任何针对业务逻辑（调度、确认、持久化）的测试**。真实验证依赖 AlarmTestActivity 的真机手动测试路径。

## 十一、已知限制与后续方向

| # | 限制 | 说明 |
|---|---|---|
| 1 | **每日闹钟不自动续期** | `scheduleDailyAlarm` 只注册未来最近一次；响铃触发后 `AlarmReceiver` 不会注册下一天，只有再次打开 App（触发 `MainActivity.kt:204` 的 effect 重排）才会续上。响铃当天不打开 App，次日不会响 |
| 2 | **重启后闹钟丢失** | 无 `RECEIVE_BOOT_COMPLETED` 权限与开机 Receiver，设备重启后已注册闹钟全部失效 |
| 3 | 单机演示 | 成员硬编码、室友确认为模拟按钮、邀请码静态，多设备同步是产品下一步的核心方向 |
| 4 | 架构未分层 | 状态、业务逻辑、UI 全部集中在 `MainActivity.kt`（1068 行），无 ViewModel/Repository；demo 阶段可接受，扩展前值得重构 |
| 5 | 时间选择为步进按钮 | 无 TimePicker、无多闹钟支持 |
| 6 | Room 数据模型极简 | 单表单行 + CSV 字段，无成员表/闹钟表实体 |
| 7 | 模板残留 | `ui/theme/` 包未使用（App 用自定义主题）；`strings.xml` 应用名仍为工程名 EarlyBirdDorm |
| 8 | 无业务测试 | 全部状态流转、调度逻辑未被自动化测试覆盖 |

**自然的后续迭代顺序**（按依赖关系）：每日闹钟触发后自动 re-arm + 开机恢复 → 成员/闹钟数据建模（Room 多表）→ ViewModel/Repository 分层重构 → 多设备同步（邀请码加入房间、Socket 或推送同步确认状态）→ TimePicker 与多闹钟。

## 附：三大闹钟链路速查

```
测试：AlarmTestActivity ──scheduleTestAlarm(8101)──▶ AlarmManager
每日：MainActivity(设置变化) ──scheduleDailyAlarm(8105)──▶ AlarmManager
提醒：暂停本轮/开始测试 ──scheduleReminder(8106)──▶ AlarmManager
三者到点统一：AlarmReceiver ──▶ RingingService(ACTION_START) ──▶ 循环响铃
```

