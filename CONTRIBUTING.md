# SlowDown 开发指导规范

本文档为 SlowDown 项目的开发指导规范，适用于个人开发和未来可能的协作开发。

## 目录
- [项目结构](#项目结构)
- [开发环境配置](#开发环境配置)
- [代码规范](#代码规范)
- [Git 工作流](#git-工作流)
- [文档管理](#文档管理)
- [测试策略](#测试策略)
- [发布流程](#发布流程)

---

## 项目结构

```
SlowDown/
├── app/
│   └── src/main/
│       ├── java/com/example/slowdown/
│       │   ├── data/              # 数据层
│       │   │   ├── local/         # Room 数据库
│       │   │   │   ├── dao/       # DAO 接口
│       │   │   │   └── entity/    # 实体类
│       │   │   ├── preferences/   # DataStore 偏好设置
│       │   │   └── repository/    # 数据仓库
│       │   ├── service/           # 后台服务
│       │   │   ├── AppMonitorService.kt    # AccessibilityService
│       │   │   └── UsageTrackingManager.kt # 使用时间追踪
│       │   ├── ui/                # UI 层 (Jetpack Compose)
│       │   │   ├── screen/        # 主页面与详情页
│       │   │   ├── onboarding/    # 首次启动引导
│       │   │   ├── components/    # 图表、呼吸、表面与导航组件
│       │   │   ├── overlay/       # 呼吸干预页
│       │   │   ├── warning/       # 使用限额提醒
│       │   │   └── theme/         # 主题和设计 token
│       │   ├── util/              # 工具类
│       │   └── viewmodel/         # ViewModel
│       └── res/
│           ├── values/            # 英文资源
│           └── values-zh/         # 中文资源
├── docs/
│   ├── architecture.md            # 技术架构文档 (应用监控与弹窗触发机制.md)
│   ├── troubleshooting.md         # 问题排查与开发日志
│   ├── function.md                # 用户功能说明书
│   ├── logcat.md                  # Logcat 日志分析
│   └── plans/                     # 设计文档存档
├── CHANGELOG.md                   # 变更日志
├── CONTRIBUTING.md                # 本文档
└── README.md                      # 项目介绍
```

---

## 开发环境配置

### 必需工具
- **Android Studio**: Ladybug (2024.2) 或更高版本
- **JDK**: 17+（项目以 JDK 21 验证）
- **Kotlin**: 2.2+（AGP 9.0）
- **Gradle**: 使用项目自带 wrapper（`./gradlew`）

### 项目配置
- **Minimum SDK**: 29 (Android 10)
- **Target SDK**: 36 (Android 16)
- **Compile SDK**: 36

### 签名配置（重要）

release 签名凭据从 `local.properties`（已 gitignore）读取，**绝不写入任何被跟踪的文件**：

```properties
RELEASE_STORE_FILE=slowdown-release-v2.keystore
RELEASE_STORE_PASSWORD=...
RELEASE_KEY_ALIAS=slowdown
RELEASE_KEY_PASSWORD=...
```

缺少任一签名字段时，Release 打包任务会失败，不会生成未签名发布 APK。历史上签名凭据曾进入版本历史，因此签名密钥、密码和 APK 均不得提交。v1.2.0 轮换过签名密钥；v1.1.x 及更早的侧载用户升级时需卸载重装。

### 关键依赖

依赖版本统一在 `gradle/libs.versions.toml` 管理；模块使用 Gradle Kotlin DSL 和 version catalog：

```kotlin
implementation(libs.androidx.material3)
implementation(libs.androidx.room.runtime)
implementation(libs.androidx.room.ktx)
ksp(libs.androidx.room.compiler)
implementation(libs.androidx.datastore.preferences)
implementation(libs.kotlinx.coroutines.android)
```

---

## 代码规范

### Kotlin 代码风格

1. **命名规范**
   - 类名：PascalCase (`AppMonitorService`)
   - 函数名/变量名：camelCase (`checkAndShowUsageWarning`)
   - 常量：UPPER_SNAKE_CASE (`COOLDOWN_DEFAULT_MINUTES`)
   - 文件名与类名一致

2. **日志规范**
   ```kotlin
   // 统一使用 AppLog 包装（util/AppLog.kt）：
   // d 仅 debug 构建输出（release 裁剪，防行为日志泄漏），w/e 始终保留
   companion object {
       private const val TAG = "SlowDown"  // 或 "SlowDownApp"
   }

   // 使用方括号标记功能模块
   AppLog.d(TAG, "[Service] onAccessibilityEvent: type=$eventType, pkg=$pkg")
   AppLog.d(TAG, "[UsageWarning] $packageName in cooldown")
   AppLog.d(TAG, "[VideoAppCheck] Starting timer for $packageName")
   ```
   不要直接使用 `android.util.Log`（AppLog 自身除外）。

3. **协程使用**
   ```kotlin
   // 在 ViewModel 中使用 viewModelScope
   viewModelScope.launch {
       repository.updateMonitoredApp(app)
   }

   // 在 Service 中使用自定义 scope
   private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
   ```

4. **空安全处理**
   ```kotlin
   // 优先使用 ?.let 和 ?: 而非 !!
   val app = repository.getMonitoredApp(packageName) ?: return

   // 对于可能为 null 的系统 API，使用 try-catch
   val actualForeground = try {
       rootInActiveWindow?.packageName?.toString()
   } catch (e: Exception) {
       null
   }
   ```

### Compose UI 规范

1. **组件命名**
   - Screen 后缀：`DashboardScreen`, `AppDetailScreen`
   - 私有组件使用 private 修饰符
   ```kotlin
   @Composable
   fun DashboardScreen(viewModel: DashboardViewModel) { }

   @Composable
   private fun StatisticsCard(data: StatData) { }
   ```

2. **状态管理**
   ```kotlin
   // 使用 collectAsState 收集 Flow
   val countdown by viewModel.countdown.collectAsState()

   // 使用 remember 缓存计算结果
   val formattedTime = remember(totalMinutes) {
       formatTime(totalMinutes)
   }
   ```

### 数据库规范

1. **迁移脚本**
   ```kotlin
   // 每次修改 Entity 必须添加迁移
   private val MIGRATION_3_4 = object : Migration(3, 4) {
       override fun migrate(database: SupportSQLiteDatabase) {
           database.execSQL("""
               ALTER TABLE monitored_apps ADD COLUMN cooldownMinutes INTEGER DEFAULT NULL
           """.trimIndent())
       }
   }
   ```

2. **版本管理**
   - 修改 Entity 后必须增加 `version`
   - 在 `getInstance()` 中注册新的 Migration
   - `exportSchema = true`：构建会更新 `app/schemas/` 下的 schema JSON，**必须随版本提交**（迁移审查依据）
   - 索引声明在 `@Entity(indices=...)` 上，不要只在迁移脚本里建（全新安装不执行迁移）；迁移建索引用 Room 默认命名 `index_<table>_<columns>`，保持升级与新装 schema 一致
   - 永远不要使用 `fallbackToDestructiveMigration()`（会丢失用户数据）

---

## Git 工作流

### 分支策略

```
main                # 稳定发布版本
  └── dev           # 开发分支
       ├── feature/xxx    # 新功能
       ├── fix/xxx        # Bug 修复
       └── refactor/xxx   # 重构
```

### Commit 规范

使用 [Conventional Commits](https://www.conventionalcommits.org/) 格式：

```
<type>(<scope>): <description>

[optional body]
```

**类型**：
- `feat`: 新功能
- `fix`: Bug 修复
- `docs`: 文档更新
- `refactor`: 重构（不改变功能）
- `perf`: 性能优化
- `test`: 测试相关
- `chore`: 构建/配置相关
- `ui`: UI 相关改动

**示例**：
```
feat(service): add short video mode with 30s timer
fix(overlay): prevent popup when user left monitored app
refactor: remove OverlayService and unify overlay launch strategy
docs: add monitoring optimization design document
```

### PR 流程

1. 从 `dev` 创建功能分支
2. 开发并测试
3. 提交 PR 到 `dev`
4. 代码审查（如有协作者）
5. 合并到 `dev`
6. 定期将 `dev` 合并到 `main` 发布

---

## 文档管理

### 文档分类

| 文档 | 用途 | 更新时机 |
|------|------|---------|
| `README.md` | 项目介绍、快速开始 | 发布新版本时 |
| `CHANGELOG.md` | 版本变更记录 | 每次发布 |
| `docs/architecture.md` | 技术架构、流程图 | 架构变更时 |
| `docs/troubleshooting.md` | 问题排查、Bug 记录 | 修复重要 Bug 时 |
| `docs/function.md` | 用户功能说明 | 功能变更时 |
| `docs/plans/*.md` | 设计文档存档 | 新功能设计时 |

### 文档规范

1. **使用中文编写**（目标用户为中文开发者）
2. **包含代码示例**（便于理解和复制）
3. **使用 Mermaid 流程图**（Markdown 原生支持）
4. **记录"为什么"而非仅"是什么"**

### 临时文件处理

- 临时文件（Claude Code 会话记录等）应添加到 `.gitignore`
- 有价值的内容提取到正式文档后再删除
- 保留 `logcat.md` 作为调试参考

---

## 测试策略

当前有 **77 个 JVM 单元测试**和 **8 个设备端测试**；每次提交前必须全绿：

```bash
./gradlew testDebugUnitTest lintDebug compileDebugAndroidTestKotlin
```

### 核心原则：提取纯函数，测真实现

历史教训：早期测试把生产逻辑**复制**进测试文件再断言（生产代码改了测试也不会红）。
正确做法是把逻辑提取成无 Android 依赖的纯单元，测试直接调用生产代码：

```kotlin
// 真实示例：UsageWarningPolicyTest 测的是生产函数本身
@Test
fun `at 100 percent strict mode returns limit reached strict`() {
    assertEquals(
        UsageWarningType.LIMIT_REACHED_STRICT,
        UsageWarningPolicy.decideWarning(usedMinutes = 60, dailyLimitMinutes = 60, limitMode = "strict")
    )
}

// 设备端测试覆盖 ServiceGateDao 的并发占用与进程重启后的持久性。
// UsageDateWindow 和统计聚合使用 JVM 测试覆盖跨午夜、无记录和真实零值。
```

可参考的既有模式：
- 可注入时钟或 ticker（`DayStartTicker`、`UsageDateWindow`、`SlowDownRepository`）
- Room 事务测试（并发闸门、v7→v8 迁移和跨重建持久性）
- 中性事件类型隔离 Android API（`ForegroundEvent` ← UsageEvents）
- mockk + Turbine + 协程 test（ViewModel 行为测试，见 `DashboardViewModelAutoDisableTest`）
- 必须比 Activity 活得久的写操作走外部 scope，并有 clear 后不丢数据的回归测试（`OverlayViewModelRecordTest`）

### 设备端测试

```bash
./gradlew connectedDebugAndroidTest   # 需连接设备/模拟器
```

覆盖：新装数据库索引、v7→v8 迁移、并发及持久化闸门、弹窗 onNewIntent、首页呼吸光环尺寸，以及干预页和限额页的操作可达性与设备截图。

### 手动测试清单

**每次发布前必须测试**：
- [ ] 无限制应用 + 软提醒模式
- [ ] 无限制应用 + 强制模式（确认 10s 内不连弹、通知一天一次）
- [ ] 有限制应用 < 80% / ≥ 80% / ≥ 100% 软 / ≥ 100% 强制
- [ ] 短视频模式（抖音/B站）+ **锁屏揣兜 1 分钟不亮屏**
- [ ] 跨午夜后 Dashboard "今日"数据归零
- [ ] 语言切换后通知文案跟随
- [ ] MIUI 设备兼容性（含权限检测失败时保护开关不被静默关闭）
- [ ] Samsung One UI 兼容性
- [ ] 呼吸页、限额页在横屏和大字体下滚动至全部操作
- [ ] 系统关闭动画时呼吸页保持静态且控件可用

---

## 发布流程

### 版本号规则

使用 [SemVer](https://semver.org/)：`MAJOR.MINOR.PATCH`

- **MAJOR**: 不兼容的 API 变更
- **MINOR**: 新功能（向后兼容）
- **PATCH**: Bug 修复

### 发布步骤

1. **更新版本号**
   ```kotlin
   // app/build.gradle.kts
   versionCode = 4
   versionName = "1.3.0"
   ```

2. **更新 CHANGELOG.md**
   - 移动 [Unreleased] 内容到新版本号下
   - 添加发布日期

3. **跑全量测试 + 构建签名 APK**
   ```bash
   ./gradlew testDebugUnitTest lintDebug compileDebugAndroidTestKotlin assembleDebug assembleRelease connectedDebugAndroidTest
   ```
   签名凭据需已配置在 `local.properties`（见"开发环境配置 → 签名配置"）。
   验证签名：`apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk`

4. **提交并推送稳定分支**
   ```bash
   git add README.md CHANGELOG.md CONTRIBUTING.md docs app gradle
   git diff --cached --check
   git commit -m "release: prepare v1.3.0"
   git push origin main
   ```

5. **创建并推送版本 Tag**
   ```bash
   git tag -a v1.3.0 -m "Release v1.3.0"
   git push origin v1.3.0
   ```

6. **发布到 GitHub Releases**
   ```bash
   Copy-Item app/build/outputs/apk/release/app-release.apk slowdown-v1.3.0.apk
   gh release create v1.3.0 slowdown-v1.3.0.apk --title "v1.3.0" --notes-file <notes>
   ```
   Release Notes 取自 CHANGELOG 对应版本段落。APK 只作为 GitHub Release 资产上传，不提交进仓库。

---

## 常见问题

### Q: 如何调试 AccessibilityService？

1. 在 `AppMonitorService` 中添加详细日志
2. 使用 `adb logcat -s SlowDown:D` 过滤日志
3. 参考 `docs/logcat.md` 的日志格式

### Q: 如何处理数据库迁移失败？

1. 检查迁移脚本 SQL 语法
2. 测试从旧版本升级
3. 使用 `fallbackToDestructiveMigrationOnDowngrade()` 仅处理降级

### Q: 如何测试 MIUI 兼容性？

1. 使用 MIUI 真机测试
2. 检查前台服务通知是否显示
3. 验证 AccessibilityService 不被冻结
4. 参考 `docs/troubleshooting.md` 的 MIUI 章节

---

*最后更新：2026-12-15（v1.3.0）*
