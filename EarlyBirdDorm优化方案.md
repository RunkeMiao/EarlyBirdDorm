# EarlyBirdDorm 优化方案

> 基于《EarlyBirdDorm项目详细文档.md》的逐文件源码梳理制定，按"依赖顺序 + 投入产出"分四个阶段实施。

## 总体判断

演示链路本身是完整的：设置闹钟 → 系统到点 → 前台服务响铃 → 全员确认解除 → 状态落库，UI 与单表持久化也已成型。但作为闹钟的核心承诺——**"明天也会响"——并不成立**。当前存在三类缺口：

1. **调度缺口**：每日闹钟只注册未来最近一次（AlarmScheduler.kt:45），触发后不续订、设备重启后丢失（无 BootReceiver），响铃当天不再打开 App，第二天就不会响。
2. **状态缺口**：连坐轮次（round/phase）只由 App 内按钮推进（MainActivity.kt:246、259）；真实提醒到点再次响铃时，数据库里的轮次仍是旧值，状态与真实事件脱节。
3. **权限缺口**：注册失败静默返回 false，无任何提示（MainActivity.kt:204）；Android 14+ 新装机默认拒绝精确闹钟权限；通知权限申请藏在测试页（AlarmTestActivity.kt:87），被拒时通知栏"暂停本轮"按钮用户根本看不到。

结论：**先修正确性（P0）→ 再立架构（P1）→ 后打磨体验（P2）→ 最后多端联机（P3）**。P0 不引入新架构，全部是小改动；P0-1～P0-5 彼此独立、可立即实施。

| 阶段 | 主题 | 核心目标 | 规模 | 状态 |
|---|---|---|---|---|
| P0 | 修正确性 | "每天都响"成立，状态与真实事件一致 | 小 | ✅ 已实施（含并行改动整合）|
| P1 | 立架构 | 状态逻辑脱离 UI，Room 多表建模 | 中 | 🚧 部分提前完成（ViewModel/Repository/setAlarmClock 已落地，多表建模待做）|
| P2 | 打磨体验 | 全屏响铃、TimePicker、深色模式 | 中 | 待启动（亮屏标志、权限引导已提前落地）|
| P3 | 多端联机 | 房间码、确认同步、离线收敛 | 大 | 待启动 |

---

## P0 · 修正确性（已实施）

### P0-1 每日闹钟到点后自动续订

- **问题**：`scheduleDailyAlarm` 只注册未来最近一次；`AlarmReceiver` 触发后只拉起响铃服务，从不注册下一天。只有再次打开 App（触发 MainActivity.kt:204 的 effect）才会补上。
- **修复**：`AlarmReceiver` 处理 `DAILY_ALARM` 时，从数据库读取闹钟时间与重复日期，立即调用 `scheduleDailyAlarm` 注册下一次（`goAsync()` + 协程内完成数据库读取，避免阻塞主线程）。
- **验收**：闹钟触发后不打开 App，`AlarmManager` 中也始终存在下一次每日闹钟。

### P0-2 开机 / 应用更新后恢复注册

- **问题**：未声明 `RECEIVE_BOOT_COMPLETED`，无开机 Receiver；设备重启后所有已注册闹钟静默消失。
- **修复**：新增 `BootReceiver`，监听 `BOOT_COMPLETED` 与 `MY_PACKAGE_REPLACED`，读库后按保存的设置重新注册每日闹钟。两个 action 均为受保护的系统广播（仅系统可发送），导出无伪造风险。
- **验收**：重启设备（且设置开关为开）后，下一次闹钟仍按计划触发。

### P0-3 连坐状态由真实事件推进

- **问题**：`round`/`phase`/`confirmedIds` 只在 App 前台被改。真实场景中提醒闹钟到点再次响铃时（App 未开），数据库轮次不增长；每日闹钟响铃时也不清空昨日确认记录。
- **修复**：`AlarmReceiver` 直接写数据库推进状态——`DAILY_ALARM` 触发时重置确认记录、round=1、phase=RINGING；`REMINDER_ALARM` 触发且未全员确认时 round+1。UI 侧把一次性读取改为订阅 Room `Flow`，后台事件实时反映到界面（这也是 P1"单一数据源"的第一步）。
- **验收**：锁屏等待提醒闹钟再次响铃，打开 App 后轮次与状态文案与真实响铃一致。

### P0-4 权限失败可见化

- **问题**：三处——① `scheduleDailyAlarm` 返回 false 被忽略；② `POST_NOTIFICATIONS` 申请藏在测试页；③ 授权后返回 App 没有任何补偿机制（开关已开但闹钟实际没注册）。
- **修复**：
  - 闹钟页新增精确闹钟权限警告卡（未授权时显示，含"去系统设置 / 重新检测"，从系统设置返回自动刷新）；
  - 打开"启用宿舍闹钟"开关时若无权限，立即引导跳转系统授权页并写入状态提示；
  - `POST_NOTIFICATIONS` 申请挪到 MainActivity 首启主流程；
  - 每次回前台时，若开关已开且权限已授予，补注册一次闹钟（覆盖"授权后返回"场景）。
- **验收**：Android 14+ 未授权时，用户能在界面明确看到"闹钟不会响"的原因，并被引导完成授权。

### P0-5 厂商 ROM 可靠性引导

- **问题**：目标用户（宿舍学生）大量使用 MIUI/HyperOS、ColorOS 等 ROM，省电策略会拦自启、杀后台闹钟，这是实际响铃率的最大变量，且纯代码无法解决。
- **修复**：闹钟页新增"让闹钟按时响起"引导卡，说明自启动/电池优化设置要点，并提供标准 API 入口 `ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS` 直达电池优化列表。
- **验收**：用户可一键到达电池优化设置页。

### P0-6 调度计算抽取为纯函数并补单测

- **问题**：周一=1..周日=7 的星期映射与"下一次触发"计算埋在 `scheduleDailyAlarm` 内部、依赖 `Calendar` 现场状态，无法测试。
- **修复**：抽取顶层纯函数 `nextDailyTrigger(now, hour, minute, repeatDays)` 与 `appDayOfWeek(calendar)`，`scheduleDailyAlarm` 调用之；新增 JUnit 单测覆盖：今天未到点、今天已过、跨日跳跃、跨周回绕、恰好等于当前时刻（须跳到下周）、空集六种情况。
- **验收**：`testDebugUnitTest` 全绿。

---

## P1 · 立架构（P0 后、加功能前）

1. **状态逻辑脱离 UI**：MainActivity.kt 1068 行集中了状态、业务、三套页面。拆为三个页面文件 + `AlarmViewModel` + 独立的确认状态机类（纯逻辑、可直接单测）。
2. **DAO 全量 Flow 化 + 事件化写入**：P0-3 已完成"读"的 Flow 化；P1 再把"写"从整行覆盖改为事件追加（append），消除 App 前台编辑与后台写入的毫秒级覆盖窗口。
3. **Room 多表建模**：`members / alarms / confirmations` 三表替代单行 CSV 权宜方案，开启 `exportSchema` 留迁移路径；这是 P3 多端同步的前置——成员不在数据库里，谈不上同步。
4. **闹钟 API 升级**：`setExactAndAllowWhileIdle` 换 `setAlarmClock()`（状态栏闹钟图标、对 Doze 和部分 OEM 杀后台有豁免语义，时钟类 App 标准做法）；评估 `USE_EXACT_ALARM`（Play 对闹钟核心应用的豁免通道）。

## P2 · 打磨体验

5. **全屏响铃页**：full-screen intent 亮屏大按钮界面（"暂停本轮 / 我已清醒"），替代仅靠通知栏，需要 `USE_FULL_SCREEN_INTENT`。
6. **Material 3 TimePicker** 替换 ±步进按钮，顺带支持多闹钟。
7. **响铃细节**：渐进音量、振动、最长响铃时长兜底（当前 60 秒暂停间隔是演示值，应可配置；无人确认时避免整夜循环响铃耗电）。
8. **深色模式**：`EarlyBirdTheme` 仅浅色、色值硬编码在 MainActivity.kt:35，应统一收进主题包。
9. **清理瘦身**：删未使用的 `ui/theme/` 模板残留；应用名改"早八连坐"；硬编码中文抽进 strings.xml；`material-icons-extended` 整包依赖仅为个别图标（换 core 图标或按需引入）。

## P3 · 多端联机（产品真正的方向）

10. **同步选型**：同宿舍场景优先考虑"局域网/热点直连 + 轻后端兜底"或 Firebase/自建 WebSocket；确认事件用 append-log 建模、幂等合并，弱网下各自离线确认、恢复后收敛一致。
11. **接口隔离**：P1 的 Repository 层先用接口隔离本地/远程实现，到这一步才是纯加法而非重写。
12. **邀请码落地**：宿舍页静态邀请码 `EARLY2026` 变为真实房间码（创建/加入/退出）。

---

## 质量保障（贯穿各阶段）

- **单测**：调度计算（P0-6 已补）；P1 重构后补确认状态机单测。
- **CI**：`assemble + test` 流水线，防止行为回退。
- **真机验证清单**（每次发版前走一遍）：

| # | 场景 | 预期 |
|---|---|---|
| 1 | 设 2 分钟后的闹钟，锁屏等待 | 到点亮屏响铃，通知栏可见"暂停本轮" |
| 2 | 响铃时点"暂停本轮" | 60 秒后再次响铃，App 打开后轮次 +1 |
| 3 | 全员确认 | 立即停止响铃，当日不再触发 |
| 4 | 触发后不打开 App | 次日同一时间仍响（调度续订生效） |
| 5 | 重启设备 | 闹钟恢复注册 |
| 6 | Android 12+/14+ 拒绝精确闹钟权限 | 界面显示警告并引导授权，授权返回后补注册 |

---

## 实施记录

### 背景：并行改动整合

本方案制定期间，项目内已有另一批并行改动落地（ViewModel/Repository 架构、权限引导页、`setAlarmClock` 升级、提醒自循环等，相当于提前完成了 P1-1、P1-4、P0-4、P0-5 的大部与 P2-5 的一部分）。本次实施在整合这批改动的基础上，补齐缺失项并修复其中引入的问题，最终以构建 + 单测验证收口。

### 本次完成的修复与补缺

| 项 | 内容 |
|---|---|
| P0-1 | `AlarmReceiver` DAILY 分支触发后立即读库续订下一次每日闹钟（`goAsync` + IO 协程） |
| P0-2 | 新增 `BootReceiver`（BOOT_COMPLETED / MY_PACKAGE_REPLACED），读库恢复注册；Manifest 补 `RECEIVE_BOOT_COMPLETED` |
| P0-3 补缺 | 每日触发轮次重置为 1（原实现为 +1）；TEST 测试闹钟不再污染连坐状态；提醒循环加终止门（RESOLVED / 满员后不再响铃、不再续订） |
| 竞态修复 | `AppRepository.updateSettings` 返回更新后实体；`MainViewModel` 三个更新方法改用返回值注册闹钟，不再读可能未刷新的 StateFlow |
| 回归修复 | `updateAlarmTime` 改时间后重新注册闹钟（原实现漏掉，改时间不生效） |
| 去重 | 调度计算收敛到纯函数 `nextDailyTrigger`/`appDayOfWeek`；CSV 解析收敛到 `parseIntCsv`（Models.kt） |
| 依赖 | lifecycle 系列统一至 2.11.0，补 `lifecycle-runtime-compose`（权限页 LocalLifecycleOwner 所需） |
| 测试 | 新增 `NextDailyTriggerTest` 六个用例（当日 / 已过 / 跳日 / 跨周 / 恰好等于当前时刻 / 空集） |

### 验证结果

- `gradlew assembleDebug`：**成功**（仅 3 个过时 API 警告，来自亮屏标志 `FLAG_DISMISS_KEYGUARD` 等，功能正常，可在 P2 清理）
- `gradlew testDebugUnitTest`：**7 个用例全部通过**（含新测试 6 个 + 模板 1 个）
- 产物：`app/build/outputs/apk/debug/app-debug.apk`

### 阶段0收口 · 真机冒烟（2026-10-31，小米 2211133C / HyperOS）

冷启动冒烟时发现并修复一个**严重竞态回归**：

| 项 | 内容 |
|---|---|
| 现象 | 每次冷启动，ON_RESUME 观察者在 Lifecycle 首帧回放时即触发，此时 `stateIn` 的 `initialValue`（默认 07:00、周一至五）尚未被 Room 真实数据替换，用它注册会把系统闹钟**覆盖成默认值**（真机日志：先注册用户真实值 22:25，250ms 后被默认 07:00 覆盖）。用户改过的时间在每次重启 App 后全部失效 |
| 修复 | ① 新增 `MainViewModel.rearmDailyAlarm()`：直读数据库后注册（与 BootReceiver 同模式，天然无竞态），ON_RESUME 观察者改调此方法；② 新增 `settingsLoaded` StateFlow 门控，Room 首次真实数据到位前不渲染主界面，消除首帧闪现默认 07:00 |

真机全链路验证（修改数据库闹钟为 3 分钟后，走**真实 AlarmManager 到点触发**，非模拟）：

| # | 场景 | 结果 |
|---|---|---|
| 1 | 冷启动注册 | ✅ 只注册一次、时间/重复日与数据库一致；`dumpsys alarm` 系统侧确认 |
| 2 | 到点触发 | ✅ `setAlarmClock` 精确触发（误差 43ms），广播→前台服务→高优先级通知（含"暂时停止本轮"动作） |
| 3 | 状态推进 | ✅ 数据库实时转 RINGING、轮次=1、清空确认（注意：直读主库文件会漏 WAL 未合并数据，须三件套一起拉取） |
| 4 | 续订 | ✅ 触发后立即续订下一次（周六重复日正确跳 +7 天） |
| 5 | 全员确认 | ✅ 4/4 后提醒闹钟取消、服务停止、通知撤销、数据库转 RESOLVED |
| 6 | 通知权限被拒的 FSI | ⚠️ `FSI_REQUESTED_BUT_DENIED`——全屏意图已被系统拒发（Android 14+ 默认拒绝），P2-5 落地时需同时处理授权引导 |

验证后已将设备数据还原为用户原值（22:25/周一至四）。备注：`adb exc-out` 重定向 stdin 回写 `run-as` 文件会死锁并截断目标文件，应改用设备侧管道 `cat 文件 | run-as 包名 sh -c 'cat > 目标'`；push 前先 force-stop 并删除 -wal/-shm。

### 权限体系强化（2026-10-31，真机反馈驱动）

用户反馈三问题：① 自启动无真实检测、不授权也能进主界面；② 权限状态刷新慢；③ 偷偷关权限后应重新索取。对应修复：

| 项 | 内容 |
|---|---|
| 自启动结果验证 | 家族 ROM 无公开 API（HyperOS 上连社区流传的 `AUTO_START` appop 都不存在）。改为**验证结果而非开关**：BootReceiver 收到 `BOOT_COMPLETED` 时记录 `Settings.Global.BOOT_COUNT`（公开免权限），App 打开时发现"新一轮开机却没有 BootReceiver 记录"即判定自启动链路失效（被关/被强停），强制回权限页重新索取。`MY_PACKAGE_REPLACED` 不计入（普通广播不受自启动限制）。不可读 BOOT_COUNT 时退化为自述（我已开启），自述持久化且仅作逃生通道；判定失效会撤销自述 |
| 门槛联动 | 冷启动与 ON_RESUME 均改为 `hasAllAlarmPrerequisites` = 三项可检测权限 + 自启动验证；任一失效撤销完成标记并回到权限引导页 |
| 撤销重索取 | 精确闹钟被撤销时 Android 会取消全部已注册闹钟：门槛回权限页 + 「进入应用」后经 Lifecycle 回放触发 `rearmDailyAlarm` 直读数据库补注册（同时覆盖被强停场景） |
| 状态刷新提速 | 权限页轮询 500ms → 200ms，授权返回后的状态翻转接近即时 |
| 通知卡片点击失效修复 | 真机反馈「通知权限点『去开启』没反应」。根因：`RequestPermission` 弹窗在权限带 `USER_FIXED` 标记（曾被授权/拒绝后固定）时被系统静默吞掉，点击零反馈；且运行时权限显示已授权时卡片不可点，MIUI 自己的「允许通知」总开关无入口检查。修复：通知卡片改为**始终可点**（`forceClickable`），点击直达 `ACTION_APP_NOTIFICATION_SETTINGS`（实测 HyperOS 可用），与其余三张「点卡片 → 跳设置」行为一致 |

真机验证（小米 2211133C / HyperOS）：

| # | 场景 | 结果 |
|---|---|---|
| 1 | 全新安装首启 | ✅ 权限页出现且自启动为「去开启」（未自述时进不去主界面） |
| 2 | 自述流程 | ✅ 设置页 → 返回确认 → 进入应用 → 补注册生效 |
| 3 | 模拟"重启后 BootReceiver 未运行"（篡改 boot_count） | ✅ 打开 App 即自动强制回权限页，自启动回到「去开启」，日志记录自启动=false |
| 4 | 强停后启动 | ✅ 系统补投 BOOT_COMPLETED → BootReceiver 记录计数并恢复闹钟 → ON_RESUME rearm 幂等覆盖，`dumpsys alarm` 单条正确 |
| 5 | 精确闹钟真撤销 | ⚠️ 自动化受阻（HyperOS 上 adb 的 appops 写入与真实权限脱钩、`pm revoke` 拒绝、input 注入被拦），依赖代码路径与场景 3 同构的门槛逻辑；建议人工在「设置 → 应用 → 早八连坐 → 闹钟和提醒」关一次做确认 |

HyperOS 已知怪癖（真机实测）：`appops set SCHEDULE_EXACT_ALARM deny` 不影响 `canScheduleExactAlarms()`（uid/pkg 分层脱钩）；`pm revoke` 对该权限报 "not a changeable permission type"；MIUI 的「USB 调试（安全设置）」关闭后 `input tap`/`keyevent` 全部 SecurityException；stopped 状态应用的 BOOT_COMPLETED 会在下次启动时补投（首次启动收到真实 BOOT_COMPLETED 属正常行为）。

### 启动提速：原生遮罩 + 检测异步化（2026-10-31，用户反馈「开 App 权限检测拖慢启动」）

| 项 | 内容 |
|---|---|
| 原生启动遮罩 | 接入 `androidx.core:core-splashscreen`（`Theme.EarlyBirdDorm.Starting`，与主界面同底色 `liquid_canvas` 无缝衔接），冷启动先展示系统遮罩（居中应用图标） |
| 权限门槛异步化 | 冷启动时 `hasAllAlarmPrerequisites`（SharedPreferences 首次加载 + 4 项系统服务检查）从首帧同步路径移出，改 `Dispatchers.IO` 异步执行，与 Room 首包并行就绪 |
| 揭幕时机 | `setKeepOnScreenCondition` 盖住初始化期：主界面等 Room 就绪后揭幕（顺带根治默认值闪现）；权限页路径门槛一出结果即揭幕 |
| 主题 | MainActivity 挂 Starting 主题，`installSplashScreen()` 后由 `postSplashScreenTheme` 还原 `Theme.EarlyBirdDorm` |

真机验证（视觉子代理逐帧分类）：0.35s/1.08s 为启动遮罩（纯色底+居中图标）→ 1.65s 图标交叉渐隐过渡 → 2.19s 完整主界面；无空白帧、无默认值闪现。此前冷启动是 1.5–3 秒纯色空白窗。注意 `am start -W` 的 TotalTime 在 keepOnScreenCondition 下口径失真（首帧计到遮罩揭幕后），启动观感应以遮罩出现时刻衡量；`uiautomator dump` 会阻塞等窗口空闲，不适合做启动时间线探针，应用 `screencap` 抓帧。

### 响铃体验完整化（2026-10-31，阶段1 功能完善第一块）

| 项 | 内容 |
|---|---|
| 振动 | 响铃同步振动（waveform 900ms 起伏循环），静音/振动模式下也能叫醒；停铃即停振。新增 `VIBRATE` 权限 |
| 渐进音量 | 音量 20 秒从 25% 线性升到 100%，给"马上能醒"的人留低冲击窗口 |
| 全屏响铃页 | 新增 `RingingActivity`：响铃时由服务拉起并覆盖锁屏（`showWhenLocked`+`turnScreenOn`），深色界面大按钮「我已清醒并下床 / 暂停本轮」+ 室友确认（演示版模拟确认）+ 实时确认进度；解除后自动退场。被后台启动限制拦截时静默失败退化为通知栏（HyperOS 实测可正常拉起） |
| 通知动作 | 增加「我已清醒」快捷确认（原只有「暂时停止本轮」）；点通知/全屏意图进入全屏响铃页而非主界面 |
| 确认逻辑统一 | `AppRepository.confirmMember(id)` 收敛读改写（返回是否全员确认），主界面、全屏页、通知动作共用；`RingingService.ACTION_CONFIRM` 统一入口 |

真机验证（20:11 真实到点，用户亲自操作）：20:11:00.02 广播 → 服务 → **RingingActivity 覆盖前台**（dumpsys 焦点确认）→ 用户在全屏页完成本人+3 室友确认 → 20:14 RESOLVED（DB `0,1,2,3`）→ 提醒取消、服务停止、下次闹钟续订 ✓。

数据库操作配方修正（真机踩坑）：Room 空表重建后 schema 可能只存在于 -wal 中（主库仅 4096 字节头）。**勿先删 -wal/-shm 再拉主库**（会丢 schema 且推回毒化设备）。安全配方：force-stop → 三件套静止拷出 → 本地 sqlite 合并/改写并 `PRAGMA wal_checkpoint(TRUNCATE)` → 只推回合并后的主库 → 再删设备 -wal/-shm。

### 客户端功能完备（2026-10-31，阶段1+账号/宿舍/多闹钟，接后端前的完整客户端）

| 项 | 内容 |
|---|---|
| 数据层 v2 | Room 多表：`users / dorms / dorm_members / alarms`（连坐运行态仍走 `app_settings`）。版本 1→2 破坏性迁移（旧数据为演示数据；上线前再补正式 Migration + exportSchema） |
| 联机接口契约 | `Api` 接口收敛注册/登录/建宿舍/凭码加入/退出全部跨端语义；`LocalApi` 用本地 Room 实现（单机走通全部流程与错误分支）；`Backend.init` 为后端接入切换点，接后端后换 `RemoteApi` 实现，业务层零改动 |
| 账号体系 | 注册/登录页（用户名/昵称/密码，本地 SHA-256 摘要鉴权）+ 会话持久化 + 退出登录；登录门插在启动链：启动遮罩 → 登录 → 权限引导 → 主界面 |
| 宿舍分组 | 创建宿舍（6 位邀请码，去混淆字符集）、凭码加入（无效/已在宿舍等错误分支）、真实成员列表（房主标识）、退出宿舍（房主退出由最早成员接任，空宿舍解散）、复制邀请码 |
| 多闹钟 | `alarms` 表驱动：闹钟列表（时间/备注/重复摘要/开关）+ 编辑器（TimeWheel 复用 + 重复日 + 备注 + 删除）；`AlarmScheduler` 按闹钟 ID 独立 requestCode 注册/取消，到点广播携带 `EXTRA_ALARM_ID` 精确续订自己；BootReceiver/回前台补注册均全量对齐 |
| 保留边界 | 响铃确认仍为单机演示语义（我+3 模拟室友）；「真实成员各自手机确认」随联机阶段落地（确认身份切换为 userId 是联机核心改动，与同步层一起做） |

真机验证（用户手动操作 + 数据侧终审）：注册两账号（testuser1/2）✅ 登录态往返 ✅ 创建宿舍「8-204」邀请码 2FL8Z2 ✅ 凭码加入（t2 入住，成员 2 人）✅ 添加闹钟 07:00 工作日「早八」✅ 冷启动按 ID 补注册 `DAILY#1`（周一 07:00）✅ 全程无应用异常。







## 遗留风险与说明

- **写回竞态已基本消除**：并行重构移除了 UI snapshotFlow 整行写回，MainViewModel 成为唯一写入方（读-改-写单点）；App 前台操作与后台接收器同时写入的窗口收敛到 Repository 内部，P1 引入事件化建模后可彻底消除。
- **提醒循环无总时长兜底**：每 60 秒自循环直到全员确认，无人确认时理论上整夜循环；P2 提供可配置间隔与最长响铃兜底。
- **BootReceiver 导出**：两个 action 均为受保护系统广播，无伪造风险；lint 可能报 `ExportedReceiver` 警告。
- **`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`**：权限引导页用 `ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` 直接弹窗请求豁免，Google Play 对该权限有政策审查口径，上架前需确认豁免理由或改为仅跳系统列表页。
- **过时 API 警告**：MainActivity 亮屏窗口标志（`FLAG_DISMISS_KEYGUARD`/`FLAG_SHOW_WHEN_LOCKED`/`FLAG_TURN_SCREEN_ON`）已过时但仍有效，`setShowWhenLocked`/`setTurnScreenOn`（API 27+）已在用，P2 清理冗余标志。
- **空文件**：`PermissionCheckScreen.kt` 为 0 字节空文件（疑似未完成的并行编辑），不影响编译，已保留待确认。
- **厂商自启动设置**：无公开 Intent，只能文字引导（权限页第 4 项已按此设计）。

### 联机后端接入第一阶段（2026-10-31，局域网联调）

| 项 | 内容 |
|---|---|
| 服务端 | `server/server.js`：零依赖 Node（纯标准库）+ data.json 持久化。注册/登录（Bearer Token）、创建宿舍/凭码加入/退出（房主接任/空宿舍解散）、闹钟与确认事件存取、SSE 事件流接口。运行：`node server/server.js`（0.0.0.0:8787）；迁 VPS 直接拷贝目录，上线前须加 TLS |
| 客户端 | `RemoteApi` 实现 `Api` 接口（HttpURLConnection + org.json，零新依赖），成功结果回写本地表做缓存，UI 读 Room Flow 零改动；`Backend` 双模式切换（联机开关 + 服务器地址在宿舍页开发卡），`DEFAULT_SERVER_URL` 换成 VPS 地址即可迁移 |
| 明文放行 | Manifest 开 `usesCleartextTraffic`（局域网 http 测试用，迁 HTTPS 后关）+ `INTERNET` 权限 |

真机局域网验证（手机 ↔ 本机服务器）：连通探测 ✅ 注册两账号 ✅ 创建宿舍出邀请码 ✅ 凭码加入 2 成员 ✅（服务端 data.json 终审一致）。调试中修复三个坑：① 网络请求未切 IO 线程（NetworkOnMainThreadException 被误报为“无法连接”）；② 缺 INTERNET 权限；③ RemoteApi create/join 漏写 dorms 表导致宿舍卡不出现。

**待办（联机闭环剩余）**：SSE 订阅接入（成员/确认实时推送）、闹钟配置跨端同步 UI、确认身份切 userId（真实成员各自手机确认）、VPS 部署 + TLS + 真实域名。

### 服务端 Spring Boot 化（2026-10-31，技术选型确定：Spring Boot + Java 25）

| 项 | 内容 |
|---|---|
| 工程 | `server-spring/`：Spring Boot 4.1.2 + Java 25 + Spring Web/Security(JWT)/Data JPA + H2 文件库。分层 = web(接口)/security(JWT 过滤器)/service(业务规则)/domain(实体)/repo(JPA 仓库)，与架构图逐层对应 |
| 契约 | 与旧版 `server/server.js` 逐字段一致（含错误响应 `{"error":..}`），Android 客户端零改动即可切换；旧 Node 版保留为备用 |
| 同步 | 闹钟整表镜像 + 确认事件追加 + SSE 广播（SseEmitter），语义与 Node 版一致 |
| 部署 | `deploy-ubuntu-spring.sh` + systemd（JRE 25 + java -jar，开机自启/崩溃拉起）；H2 数据随目录迁移 |
| 验证 | 全套 curl 契约回归一次通过：注册/登录/建宿舍/凭码加入/me/闹钟推送拉取/确认事件/错误分支(409/404/401)/退出；SSE 流实测推送 hello 事件 |
| 起点差异 | H2 为全新库，旧 data.json 的测试账号需在新服务重新注册（或日后写导入器） |

### 存储层切换 MySQL（2026-11-01）

主库改为 MySQL（`mysql-connector-j` + `application.yml` 默认配置指向 localhost:3306/earlybird，账号 earlybird）；H2 降级为 dev profile（`--spring.profiles.active=dev` 本地免安装开发）。`deploy-ubuntu-spring.sh` 升级为一条龙：JRE 25 → mysql-server（建库/建账号 utf8mb4）→ jar → systemd。本地无 MySQL（用户选择在虚拟机部署），MySQL 连通验证随 VM 部署进行；dev 档启动冒烟通过。

### Ubuntu 虚拟机部署完成（2026-11-01）

目标机 Ubuntu 26.04 LTS（192.168.183.212，桥接）：JRE 25 + MySQL 8.4.11 + systemd 守护，服务地址 http://192.168.183.212:8787。数据库 earlybird / 账号 earlybird（密码需满足 MySQL 8 密码策略：Earlybird123!）。部署踩坑记录：① MySQL 8 密码策略拒绝弱口令；② Ubuntu 上 root@localhost 非免密，SQL 需走 /etc/mysql/debian.cnf 维护凭据（脚本已做双路兼容）；③ PowerShell 发请求正文按 latin1 编码，中文入库成乱码——真机 App 是 UTF-8 不受影响，测试数据须用 App/UTF-8 客户端生成。

MySQL 真实契约回归全绿（注册/建宿舍/加入/闹钟/确认/409/401），Hibernate 建表 utf8mb4 正常。
