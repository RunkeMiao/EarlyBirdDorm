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

## 遗留风险与说明

- **写回竞态已基本消除**：并行重构移除了 UI snapshotFlow 整行写回，MainViewModel 成为唯一写入方（读-改-写单点）；App 前台操作与后台接收器同时写入的窗口收敛到 Repository 内部，P1 引入事件化建模后可彻底消除。
- **提醒循环无总时长兜底**：每 60 秒自循环直到全员确认，无人确认时理论上整夜循环；P2 提供可配置间隔与最长响铃兜底。
- **BootReceiver 导出**：两个 action 均为受保护系统广播，无伪造风险；lint 可能报 `ExportedReceiver` 警告。
- **`REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`**：权限引导页用 `ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` 直接弹窗请求豁免，Google Play 对该权限有政策审查口径，上架前需确认豁免理由或改为仅跳系统列表页。
- **过时 API 警告**：MainActivity 亮屏窗口标志（`FLAG_DISMISS_KEYGUARD`/`FLAG_SHOW_WHEN_LOCKED`/`FLAG_TURN_SCREEN_ON`）已过时但仍有效，`setShowWhenLocked`/`setTurnScreenOn`（API 27+）已在用，P2 清理冗余标志。
- **空文件**：`PermissionCheckScreen.kt` 为 0 字节空文件（疑似未完成的并行编辑），不影响编译，已保留待确认。
- **厂商自启动设置**：无公开 Intent，只能文字引导（权限页第 4 项已按此设计）。
