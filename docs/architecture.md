# SlowDown 技术架构文档

## 概述

SlowDown 是一款基于 Android AccessibilityService 的数字正念应用，通过窗口状态事件、UsageStats 同步与短视频定时检查实现使用觉察与干预。

**核心技术栈**：
- Kotlin + Jetpack Compose
- AccessibilityService（应用切换监听，只取前台身份）
- UsageStatsManager（使用时长的唯一数据源）
- Room Database + DataStore（数据持久化）

**当前架构不变量**（时长同步自 v1.2.0 起采用单一数据源）：

1. **计时单一数据源**：数据库里的使用分钟数永远来自 UsageStats 同步，无障碍服务不参与计时。任何向 `updateUsageMinutes` 写入非 UsageStats 来源数值的改动都应当被质疑。
2. **边界逻辑可测试**：阈值判定、UsageStats 事件解析、快照日期计算和今日边界翻转都有独立单测。持久化冷却闸门由 Room 事务保证原子性。
3. **检测失败 ≠ 权限被拒**：所有依赖反射的探测（MIUI 后台弹出权限）返回三态，UNKNOWN 绝不触发自动降级。

---

## 系统架构

```
┌─────────────────────────────────────────────────────────────┐
│                      UI Layer (Compose)                      │
│  DashboardScreen │ AppListScreen │ StatisticsScreen │ Settings │
└──────────────────────────┬──────────────────────────────────┘
                           │
┌──────────────────────────┴──────────────────────────────────┐
│              ViewModel Layer（持 applicationContext）          │
│   DashboardViewModel │ AppListViewModel │ StatisticsViewModel │
└──────────────────────────┬──────────────────────────────────┘
                           │
┌──────────────────────────┴──────────────────────────────────┐
│                   SlowDownRepository                          │
│        （含唯一的 UsageStats→DB 同步实现 syncUsageFor）          │
└──────────────────────────┬──────────────────────────────────┘
                           │
           ┌───────────────┴───────────────┐
           ▼                               ▼
┌─────────────────────┐         ┌─────────────────────────────┐
│   Service Layer     │         │      Data Layer             │
│                     │         │                             │
│  AppMonitorService  │◄───────►│  Room Database (v8)         │
│  (Accessibility，   │         │  ├── MonitoredApp           │
│   只追踪前台身份)     │         │  ├── UsageRecord            │
│                     │         │  ├── InterventionRecord     │
│                     │         │  └── ServiceGateState       │
│  UsageTracking      │         │                             │
│  Manager (同步调度)  │         │  DataStore Preferences      │
└─────────────────────┘         └─────────────────────────────┘

纯函数单元（无 Android 依赖，全部有单元测试）：
  UsageStatsParser    事件流 → 每应用前台毫秒数
  UsageWarningPolicy  (used, limit, mode) → 警告类型
  UsageDateWindow     按快照时间计算本地日期与日界线
  DayStartTicker      "今日"边界的可观察源（跨午夜翻转）
```

---

## 时长统计：单一数据源设计（v1.2.0 起）

### 为什么重构

v1.1.x 同时维护两套写入：UsageStats 同步写**绝对值**，无障碍事件**增量累加**，且增量缓冲区是全局共享、不分包名的。后果：

- 跨应用串数据（A 攒的秒数记到 B 头上）
- 同步间隙双重计数（同一段使用被无障碍和 UsageStats 各算一次）
- strict 模式基于虚高数据强制关闭用户应用
- 当时 CHANGELOG 里 Bug fix #1~#8 连环补丁的共同根因

### 现在的数据流

```
UsageStatsManager.queryEvents(今日0点, now)
    ↓ drainEvents（Android 事件 → 中性 ForegroundEvent）
UsageStatsParser.foregroundMsByPackage()   ← 纯函数，10 个单测
    ↓ 绝对值落库
SlowDownRepository.updateUsageMinutes()    ← 唯一写入路径
    ↓
UsageRecord(packageName, date, usageMinutes)
```

**同步触发时机**：
- 定期：默认 5 分钟；任一应用限额 <10 分钟或使用 ≥80% 时缩短到 1 分钟
- 即时：切换到被监控应用时 `syncNow()`（同步完成回调会复查警告，无 sleep 等待）

**精度取舍**：限额边界精度约等于同步间隔（接近限额时 ≤60 秒）。对"提醒类"产品足够；如果未来需要秒级精度，正确方向是会话表（start/end 时间戳，查询时聚合），而不是恢复增量累加。

### 解析器语义（UsageStatsParser）

- 重复 RESUMED 保留最早起点（同应用多 Activity 切换不丢时长）
- 跨窗口起点的会话（如跨午夜）：首个事件是孤儿 PAUSED 时从窗口起点计入
- 中途孤儿 PAUSED 视为事件流噪声忽略
- 窗口结束仍在前台的会话计到窗口终点
- 每包独立累计，结构上不可能串数据

---

## 核心组件

### 1. AppMonitorService

**文件位置**：`service/AppMonitorService.kt`

AccessibilityService 实现，系统核心入口。

**职责**：
- 监听 `TYPE_WINDOW_STATE_CHANGED` 事件
- 维护**前台应用身份**（不计时）
- 通过 Room 中的 ServiceGateState 控制跨进程冷却与每日通知频率
- 协调干预弹窗触发
- 灭屏时停掉视频检查定时器（防止口袋里亮屏弹窗）

**关键状态**：

| 变量 | 类型 | 用途 |
|------|------|------|
| `currentForegroundApp` | String? | 当前前台应用包名（身份追踪） |
| `serviceGateDao` | ServiceGateDao | Room 事务内原子化冷却与每日通知闸门 |
| `lastCheckTime` | ConcurrentHashMap | 500ms 进程内防抖动，使用单调时钟 |
| `currentVideoApp` | String? | 当前定时检查的视频应用 |
| `screenStateReceiver` | BroadcastReceiver | ACTION_SCREEN_OFF → 停视频检查、清前台追踪 |

**事件处理流程**：

```kotlin
onAccessibilityEvent(event)
    ↓
验证包名（非 SlowDown 自身、非系统应用）
    ↓
handleForegroundChange（更新身份；切到被监控应用时触发 syncNow）
    ↓
checkAndShowUsageWarning（基于数据库值判定；同步完成回调还会复查一次）
```

**服务连接时**（onServiceConnected）：前台服务通知（MIUI 防冻结）、注册灭屏广播、启动定期同步、启动 Map 清理任务、监听 serviceEnabled、触发 90 天数据清理。

### 2. UsageTrackingManager

**文件位置**：`service/UsageTrackingManager.kt`

同步调度器，只负责安排 UsageStats 同步与警告复查。

**职责**：
- 定期触发 UsageStats → 数据库同步（实现在 Repository 的 `syncUsageFor`）
- 动态调整同步间隔（5 分钟 ↔ 1 分钟）
- 同步完成后通知监听者复查当前前台应用的警告
- `checkUsageWarning`：读数据库值，委托 `UsageWarningPolicy.decideWarning` 判定

不再持有 Context；不再有实时追踪状态机、增量缓冲区（已随双写架构删除）。

### 3. OverlayActivity（深呼吸弹窗）

**文件位置**：`ui/overlay/OverlayActivity.kt`

**触发条件**：
- 无限制应用（软模式）+ cooldown 到期
- 使用达到 80–99%
- 使用达到 100%（软模式，显示"已达限额"风格 UI）

**关键实现点**：
- 弹窗参数存放在 `mutableStateOf`，**onNewIntent 时整体替换**——singleTop + REORDER_TO_FRONT 复用旧实例时内容必须刷新，否则会显示上一个应用的"继续使用"按钮
- 锁屏场景用 `setShowWhenLocked(true)` / `setTurnScreenOn(true)`；**不使用 FLAG_DISMISS_KEYGUARD**（健康提醒没有理由解除用户锁屏）
- 干预记录通过 `SlowDownApp.applicationScope` 写库——回调里紧跟 `finish()`，挂在 viewModelScope 上会被取消导致统计丢失

### 4. UsageWarningActivity（限额提醒）

**文件位置**：`ui/warning/UsageWarningActivity.kt`

**触发条件**：使用达到 100% 的严格模式或无限制严格模式。温和限额提醒由 OverlayActivity 承载。

### 5. MindfulExperience（共享呼吸视觉）

**文件位置**：`ui/components/MindfulExperience.kt`

`BreathingOrb` 在首页、普通干预和限额提醒之间复用。首页给光环保留主视觉位置，并把今日时长放在圆心；普通干预最多给光环 336dp，限额提醒最多 300dp，窄屏时按可用宽度缩小。光环用数层低对比径向渐变淡出，不画生硬的同心描边，让青绿色保持醒目而不过分夺目。

同一个呼吸相位控制光环缩放和沉浸页面背景光晕，吸气扩张、呼气收拢；倒计时单独显示，不假装与呼吸秒数吻合。限额提醒在光环中央切换吸气/呼气文案，且不再叠加等待倒计时。系统关闭动画时回退为静态光环；沉浸页面保留安全区、纵向滚动和大字体下的可达操作。

**行为语义（诚实版）**：strict 模式是**持续拦截弹窗**，不是真正"关闭"应用。重新打开会再次拦截（10 秒重触发闸门防事件风暴连弹），通知一天只发一次。

**特点**：
- 无"继续使用"选项（strict 内容），按返回键回桌面
- 同样支持 onNewIntent 刷新参数
- 用户选择（continued/cancelled/redirected）会记录干预统计（interventionType = "usage_warning"）

---

## 干预触发决策树

```mermaid
graph TD
    Start[应用切换事件] --> CheckEnabled{服务启用?}
    CheckEnabled -->|否| Skip[跳过]
    CheckEnabled -->|是| CheckMonitored{应用被监控?}

    CheckMonitored -->|否| Skip
    CheckMonitored -->|是| CheckForeground{事件追踪的包名仍在前台?}

    CheckForeground -->|否| Skip
    CheckForeground -->|是| CheckLimit{有每日限额?}

    CheckLimit -->|无| NoLimitFlow[无限制流程]
    CheckLimit -->|有| CalcRatio[UsageWarningPolicy.decideWarning]

    CalcRatio --> CheckRatio{使用百分比}
    CheckRatio -->|<80%| Skip
    CheckRatio -->|80-99%| SoftReminder[SOFT_REMINDER]
    CheckRatio -->|≥100%| CheckMode{limitMode?}

    CheckMode -->|soft| LimitSoft[LIMIT_REACHED_SOFT]
    CheckMode -->|strict| LimitStrict[LIMIT_REACHED_STRICT]

    NoLimitFlow --> CheckStrictNoLimit{严格模式?}
    CheckStrictNoLimit -->|是| StrictGate[10s 重触发闸门]
    CheckStrictNoLimit -->|否| CheckCooldown{ServiceGateDao.tryAcquireCooldown}

    SoftReminder --> CheckCooldown
    LimitSoft --> CheckCooldown

    CheckCooldown -->|冷却中| Skip
    CheckCooldown -->|占用成功| ShowOverlay[显示深呼吸弹窗]

    LimitStrict --> StrictGate
    StrictGate -->|闸门通过| ShowWarning[显示强制警告界面]
    StrictGate -->|10s 内重复| Skip
```

---

## 冷却时间机制（ServiceGateDao）

### 为什么原子化

旧实现 `checkCooldown()` 与 `updateCooldown()` 是两次独立 Map 操作，中间隔着 suspend 点（读 DataStore 取配置），两个并发检查可以同时通过 → 同一应用双弹窗。

### 现在的实现

闸门状态保存在 `service_gate_states` 表。DAO 在事务中先插入缺失记录，再用带时间条件的单条 `UPDATE` 抢占闸门。多个服务协程或进程同时检查时，只有一次更新能成功。冷却使用墙上时钟保存，因此服务进程重建后状态仍然存在。

### 适用范围

| 场景 | 闸门 |
|------|------|
| 深呼吸弹窗（SOFT_REMINDER） | Room 持久化应用冷却（1–30 分钟，应用级覆盖全局） |
| 100% 软模式（LIMIT_REACHED_SOFT） | 应用冷却 |
| 无限制 + 软模式 | 应用冷却 |
| 视频应用定时检查 | 应用冷却 |
| 强制警告（LIMIT_REACHED_STRICT） | **10 秒持久化重触发闸门**（保持"再开再拦"语义，掐断连弹）+ 每日一次通知 |

### 内存管理

防抖状态每小时清理一次。持久化闸门在用户关闭服务时清空，监控应用移除时也应删除对应记录。

---

## "今日"边界翻转（DayStartTicker）

熬夜跨午夜恰是本应用的核心场景。旧实现把 `getTodayStart()` 在 Flow 构造时固化，ViewModel 跨午夜后"今日统计"仍锚在昨天零点。

```kotlin
// SlowDownRepository — 所有今日/本周查询走这里
private fun <T> todayBound(query: (Long) -> Flow<T>): Flow<T> =
    dayTicker.dayStartFlow().distinctUntilChanged().flatMapLatest { start -> query(start) }
```

`DayStartTicker.dayStartFlow()` 先发射当天零点，睡到下一个午夜再发射新的一天；`flatMapLatest` 用新边界重建 Room 查询。时钟可注入，有虚拟时间单测。

---

## 视频应用特殊处理

### 问题背景

短视频应用（抖音、B站等）刷视频时不触发 `TYPE_WINDOW_STATE_CHANGED`（视频切换是 ViewPager2/RecyclerView，不涉及 Activity 切换）。

### 解决方案

标记 `isVideoApp = true` 的应用在前台时启动 30 秒定时器主动检查。

### 停止条件（按优先级）

1. **灭屏**（ACTION_SCREEN_OFF 广播 + 定时器内 `isInteractive` 双重防线）——否则定时器会在口袋里点亮屏幕弹窗
2. 前台明确切换到其他应用
3. 服务禁用 / 应用被取消监控

服务仅跟踪窗口状态事件中的包名，不读取窗口树；全屏视频画面不会因窗口节点不可用而被误判为离开。

---

## MIUI 兼容性处理

### AccessibilityService 防冻结

前台服务通知（`FOREGROUND_SERVICE_TYPE_SPECIAL_USE` + `PROPERTY_SPECIAL_USE_FGS_SUBTYPE = accessibility_monitoring`），配置见 AndroidManifest。

### 后台弹出权限检测：三态

```kotlin
// util/MiuiHelper.kt
enum class BackgroundStartStatus { GRANTED, DENIED, UNKNOWN }
```

检测手段是反射调用 MIUI 内部 API（checkOpNoThrow，opCode 10021），ROM 升级随时可能让它失效。**UNKNOWN（检测失败）≠ DENIED（确定拒绝）**：

| 状态 | 开关放行 | 自动关闭保护 | UI 提示 |
|------|---------|-------------|--------|
| GRANTED | ✅ | 不触发 | 已确认 |
| UNKNOWN | ✅（不挡用户） | **绝不触发** | 显示"未确认"，引导手动检查 |
| DENIED | ❌ | 触发（且先核对持久化开关状态） | 列入缺失权限 |

决策矩阵在 `PermissionState`（纯数据类，有完整单测）。

### 后台启动 Activity

- 无障碍服务在目标应用切换时尝试启动干预 Activity，系统可能按版本和 ROM 限制后台启动。
- 没有依赖 MIUI 私有 Intent 标志或 `moveTaskToFront`。启动失败时展示由用户点击打开的普通通知。
- `SYSTEM_ALERT_WINDOW` 仍用于系统允许的后台启动豁免。最终表现需要在目标 ROM 上验证。

---

## 数据模型

### MonitoredApp（被监控应用）

```kotlin
@Entity(tableName = "monitored_apps")
data class MonitoredApp(
    @PrimaryKey val packageName: String,
    val appName: String,
    val isEnabled: Boolean = true,           // 监控开关
    val dailyLimitMinutes: Int? = null,      // 每日限额（null=无限制）
    val limitMode: String = "soft",          // "soft" 或 "strict"
    val isVideoApp: Boolean = false,         // 短视频应用标记
    val redirectPackage: String? = null,     // 替代应用包名
    val cooldownMinutes: Int? = null         // 应用独有冷却（null=使用全局）
)
```

### UsageRecord（使用记录）

```kotlin
@Entity(tableName = "usage_records", primaryKeys = ["packageName", "date"])
data class UsageRecord(
    val packageName: String,
    val date: String,           // "yyyy-MM-dd"
    val usageMinutes: Int = 0,  // 唯一写入者：UsageStats 同步
    val lastUpdated: Long = 0
)
```

### InterventionRecord（干预记录）

```kotlin
@Entity(
    tableName = "intervention_records",
    indices = [Index("timestamp"), Index("packageName", "timestamp")]  // 实体声明，新装用户也有索引
)
data class InterventionRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val packageName: String,
    val appName: String,
    val timestamp: Long,
    val interventionType: String,   // "countdown"（深呼吸）/ "usage_warning"（强制警告）
    val userChoice: String,         // "continued", "redirected", "cancelled"
    val countdownDuration: Int,
    val actualWaitTime: Int
)
```

### 数据库版本

当前 v8，`exportSchema = true`（schema 历史在 `app/schemas/`，随版本提交）。v7→8 新增 `service_gate_states`，让冷却与每日通知闸门跨进程重建保留。v6→7 把迁移建的自定义名索引替换为 Room 默认命名。90 天数据自动清理在服务连接和日期翻转时触发。

---

## 关键配置参数

### 全局设置

| 参数 | 范围 | 默认值 | 说明 |
|------|------|--------|------|
| defaultCountdown | 3-30 秒 | 10 秒 | 深呼吸倒计时 |
| globalCooldown | 1-30 分钟 | 5 分钟 | 弹窗间隔 |
| customReminder | 文本 | 空 | 自定义提醒语 |

### 应用设置

| 参数 | 范围 | 默认值 | 说明 |
|------|------|--------|------|
| dailyLimitMinutes | 1-1440 分钟 | null | 每日限额 |
| limitMode | soft/strict | soft | 限制模式 |
| cooldownMinutes | 1-30 分钟 | null（使用全局） | 应用独有冷却 |
| isVideoApp | 布尔 | false | 短视频模式 |

---

## 国际化（i18n）

应用内语言（en/zh）独立于系统语言，存于 DataStore：

- Activity：`attachBaseContext` 中用 `SlowDownApp.cachedLanguage`（缓存，<1ms）构造本地化 Context；MainActivity 冷启动最多阻塞 200ms 等 DataStore 首读
- **Activity 之外**（通知、Service、持 applicationContext 的 ViewModel）：必须经 `SlowDownApp.localizedAppContext()` 取字符串，直接 `getString` 会落到系统语言

---

## 生命周期与协程安全

### 必须比 Activity 活得久的写操作

干预记录落库挂在 `SlowDownApp.applicationScope`（public）。回调里紧跟 `finish()` 的写操作绝不能用 viewModelScope——onCleared 会取消它，写入非确定性丢失。

### ViewModel 持 applicationContext

NavGraph 向所有 ViewModel Factory 传 `applicationContext`。语言切换会 `recreate()` Activity，ViewModel 持 Activity 引用 = 每切一次泄漏一个。

### 协程取消检查

无限循环协程必须检查 `isActive`；Handler 复用类级别实例（详见 git 历史 Bug fix #5/#6）。

---

## 日志策略

`util/AppLog`：`d` 仅 debug 构建输出（服务每个无障碍事件都打日志、内容含用户打开的应用包名——release 裁剪既省开销也防行为泄漏），`w`/`e` 始终保留。**排查线上问题需要 debug 构建**，见 `docs/logcat.md`。

---

## 测试策略

JVM 单元测试通过 `./gradlew testDebugUnitTest` 运行，核心原则是直接测试生产逻辑，不在测试里复制逻辑。

| 被测单元 | 测试文件 | 覆盖点 |
|---------|---------|--------|
| UsageStatsParser | UsageStatsParserTest | 嵌套/越界/跨午夜/串数据回归 |
| UsageWarningPolicy | UsageWarningPolicyTest | 阈值矩阵 ×soft/strict、除零防护 |
| DayStartTicker | DayStartTickerTest | 虚拟时间跨午夜翻转 |
| UsageDateWindow | UsageDateWindowTest | 午夜前后快照归属与当地日界线 |
| PermissionState | PermissionStateTest | 三态决策矩阵 |
| DashboardViewModel | DashboardViewModelAutoDisableTest | UNKNOWN 不静默关保护 |
| OverlayViewModel | OverlayViewModelRecordTest | clear 后记录不丢 |
| Repository | RepositoryTodayRolloverTest 等 | 午夜重查询、90 天清理 |

当前测试集：77 个 JVM 单元测试和 8 个设备端测试。运行 `./gradlew testDebugUnitTest connectedDebugAndroidTest`。设备端覆盖新装索引、v7→v8 迁移、并发闸门、onNewIntent、首页光环尺寸，以及干预页和限额提醒的操作可达性。首页和统计页另有回归测试，确保无记录与真实零值分开显示。

---

## 权限要求

| 权限 | 用途 |
|------|------|
| BIND_ACCESSIBILITY_SERVICE | AccessibilityService 基础 |
| SYSTEM_ALERT_WINDOW | 非 MIUI 设备后台启动弹窗的 BAL 豁免（承重，勿删） |
| PACKAGE_USAGE_STATS | 使用时长获取 |
| FOREGROUND_SERVICE(_SPECIAL_USE) | 前台服务（MIUI 防冻结） |
| POST_NOTIFICATIONS | Android 13+ 的前台服务状态和提醒通知（需用户授权） |

包可见性走 `<queries>` 的 launcher-intent 声明，**不使用** QUERY_ALL_PACKAGES。

---

*最后更新：2026-12-15（v1.3.0 呼吸界面、限额提醒与统计空值语义）*
