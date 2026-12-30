# 拾光 ShiGuang · Android 待办提醒 V1.0

依据 [ShiGuang-PRD.md](ShiGuang-PRD.md) 实现的个人自用离线待办、时间规划与计时应用。  
**Kotlin · Jetpack Compose · Room · DataStore · AlarmManager · 系统通知**，`minSdk 26 / targetSdk 36`，无需注册、服务器或网络权限。

## 安装包

- **签名 Release APK**：[dist/ShiGuang-v1.0.0.apk](dist/ShiGuang-v1.0.0.apk)
- 版本：`1.0.0`（versionCode `1`）
- 大小：`14,173,719` 字节（约 13.5 MiB）
- SHA-256：`E8899C3BA5AF696F149A5CACE5B4F1B2DDAC4530622BE525315EF146F668DB9A`
- 签名：APK Signature Scheme v2，RSA 3072，`CN=ShiGuang`；zipalign 校验通过
- 权限：`POST_NOTIFICATIONS`、`SCHEDULE_EXACT_ALARM`、`RECEIVE_BOOT_COMPLETED`、`VIBRATE`；**无 INTERNET 权限**
- 安装：`adb install -r dist\ShiGuang-v1.0.0.apk`

## 已实现功能

### 今日待办与全部清单

- 今日页：日期/星期、通知受限修复提示、今日进度（按 PRD 去重口径计算）、进行中卡片、已逾期、今日待办、接下来、收集箱提示、已完成折叠区。
- 快速添加：只填标题即可保存，默认加入今天且不开提醒；支持今天/明天/选日期/提醒快捷项；未保存关闭会确认放弃。
- 完整编辑：备注、子任务、分类、普通/重要/紧急、置顶、计划日、截止时间、多个提醒、重复规则、未确认追提醒。
- 重复规则：每天、每周指定星期、每月指定日（无该日自动跳过）、完成后 N 天；按实例保存，完成生成下一次，跳过本次不计入完成数；修改系列可选「仅本次 / 本次及以后」。
- 完成与撤销：5 秒撤销条；撤销只恢复仍有效的未来提醒；未完成子任务与未来关联规划在完成前弹窗确认，提前完成时可保留规划为独立安排或取消。
- 滑动操作：右滑展开「延后」，左滑展开「改期 / 删除」，只展开不直接删除；每行铃铛直接编辑提醒，长按进入批量选择。
- 全部待办：标题/备注搜索、收集箱/今天/未来/逾期/已完成/已归档筛选、分类筛选、批量完成/移分类/改期/删除（操作前显示影响数量）。
- 铃铛提醒记录：区分预定时间、实际回调、通知请求结果、取消原因与稍后次数。

### 时间规划

- 周历 + 横滑切日；再次点底栏「规划」回到今天并定位当前时刻。
- 00:00–24:00 时间轴（每小时 88 dp），红色当前时刻线；跨午夜事项在两日分别裁剪显示，共用同一实例。
- 点空白按 15 分钟吸附新增；长按卡片拖动改开始时间，拖底边改时长；确认后才写入，并重排全部关联提醒。
- 冲突处理：移到下个空档 / 返回修改 / 保留重叠；重叠事项并排显示。
- 固定安排不被自动移动；弹性安排顺延前展示旧/新时段，确认后才级联顺延。
- 规划计时：开始、暂停、继续、结束、延长 5 分钟；弹性暂停取消旧结束提醒，恢复按冻结余量重算并处理冲突；固定暂停保留原结束时间与提醒。
- 重复规划：每天、工作日、每周指定星期、每月同日，保存后生成未来 30 天实例；模板应用、复制昨天、保存当天为模板。
- 规划结束先标记「待确认」，不自动完成待办；最后一段结束后询问是否完成关联待办。

### 计时与倒数日

- 普通倒计时：5/10/15/30/60 分钟或自定义时分秒；支持多个实例；暂停冻结余量、继续重新排期、重置确认、停止取消提醒；归零系统通知含「再来一次 / 关闭」。
- 规划倒计时：与规划时间轴共用结束事件，不重复通知；表盘显示规划剩余时间。
- 番茄钟：默认专注 25 / 短休 5 / 长休 15 分钟，每 4 轮长休；可调时长；默认手动进入下一阶段，可开自动继续；停止取消后续阶段。
- 倒数日：目标日期、每年重复、提前 0–365 天与提醒时刻；按本地自然日显示「还有 N 天 / 就是今天」；到期可归档，每年重复自动进入下一周期。
- 计时中通知使用系统 Chronometer 倒计时，静默常驻，不依赖应用前台轮询。

### 我的与提醒自检

- 默认提醒时间、稍后时长、锁屏隐私（开启后锁屏只显示「有一项提醒」）。
- 四个通知渠道：普通待办、重要日程、计时结束、计时中；可逐项跳转系统渠道设置。
- 提醒自检区分「可检测」（系统通知、各渠道、精确闹钟、下一次计划）与「需手动确认」（HyperOS/MIUI 自启动、锁屏、悬浮通知、省电策略），提供立即测试、1 分钟后锁屏测试、重建提醒。
- 分类管理：默认工作/学习/生活/会议，可新增/改名/换色/换图标/删除；删除时待办迁入未分类。
- 模板管理、本地提醒记录与执行记录（各保留最近 200 条）。

### 系统提醒协议

- 独立渠道：`todo_normal`（默认）、`schedule_important`（高）、`timer_end`（高）、`timer_running`（低、静默）。
- 每条提醒使用「实例 ID + 事件类型 + 提醒 ID + 版本」构造唯一 `shiguang://reminder/...` Intent URI；动作 PendingIntent 也使用独立 URI、显式接收器和不可变标志。
- 精确闹钟：Android 12+ 检查 `canScheduleExactAlarms()`；有权限用 `setExactAndAllowWhileIdle`，无权限降级 `setAndAllowWhileIdle`，失败保留 `PENDING` 待对账重试。
- 接收器核对版本、状态与过期回调；通知动作以 `ActionLogEntity` 主键防重复；「稍后」提升提醒版本，旧通知再次点击会因版本不匹配被忽略。
- `BOOT_COMPLETED`、应用更新、时间/时区/日期变化、精确闹钟授权变化、应用启动/恢复时全量对账；过期开始/提前提醒不补播，错过事项合并为一条汇总通知。
- 每次调度、回调、通知请求、撤销和操作均写入本地记录；权限状态随提醒保存。

## 界面预览

| 今日首页 | 快速新建 | 运行中首页 | 锁屏提醒 |
| --- | --- | --- | --- |
| ![今日首页](docs/screenshots/01-home-empty.png) | ![快速新建](docs/screenshots/02-quick-add.png) | ![运行中首页](docs/screenshots/03-home-running.png) | ![锁屏提醒](docs/screenshots/04-lockscreen-reminder.png) |

| 通知快捷操作 | 时间规划 | 番茄钟 | 倒数日 |
| --- | --- | --- | --- |
| ![通知快捷操作](docs/screenshots/05-notification-actions.png) | ![时间规划](docs/screenshots/06-plan-timeline.png) | ![番茄钟](docs/screenshots/07-pomodoro-break.png) | ![倒数日](docs/screenshots/08-countdown-day.png) |

更多截图：[模板预览](docs/screenshots/09-template-preview.png)、[提醒自检](docs/screenshots/10-self-check.png)、[本地记录](docs/screenshots/11-local-logs.png)、[全部待办](docs/screenshots/12-all-tasks.png)。

视觉使用纯浅青 `#BFF6FA` → 冰蓝 `#B9D9FC` → 淡紫 `#D2BCFF` 连续渐变、白色半透明磨砂卡片（22 dp 圆角、白色半透明描边）、悬浮胶囊底栏与中央蓝色加号；不依赖位图壁纸或网络资源。

## 工程结构

```
app/src/main/java/com/shiguang/app/
├── MainActivity.kt / ShiGuangApplication.kt / AppContainer.kt
├── data/
│   ├── db/                 Room 实体、DAO、数据库（13 张表）
│   ├── RepoCore.kt         提醒登记/撤销、日志、动作去重
│   ├── TaskRepository.kt   待办、子任务、重复实例、完成/撤销/批量
│   ├── BlockRepository.kt  时间块、冲突顺延、模板、规划计时
│   ├── TimerRepository.kt  普通计时、番茄钟、倒数日
│   ├── AppRepository.kt    提醒回调引擎、通知动作、全量对账
│   └── SettingsRepository.kt  DataStore 偏好
├── domain/                 纯 Kotlin 规则：时间、重复、冲突布局、番茄推进、今日统计
├── reminder/               AlarmScheduler、NotificationHelper、三个 BroadcastReceiver
└── ui/
    ├── MainViewModel.kt    单一状态源与全部业务入口
    ├── ShiGuangApp.kt      根布局、悬浮导航、对话框、提示条、面板宿主
    ├── theme/ components/  渐变主题、玻璃组件、日期/时间选择器、任务行
    ├── screens/            Today / AllTasks / Plan / Timer / Profile
    └── sheets/             待办、规划、快速添加、详情、模板预览、倒数日编辑
```

所有页面与系统接收器最终调用同一套 Repository；页面统一订阅 Room/DataStore Flow。规划时间块冲突、今日进度去重、重复日期、计时剩余量和番茄推进等核心规则为纯函数并有 JVM 单元测试。

更详细说明：[架构与数据模型](docs/架构说明.md)。

## 构建

已验证工具链：

| 工具 | 版本 / 本机路径 |
| --- | --- |
| JDK | 17（`D:\sandbox\bettergi-verify\jdk\jdk-17.0.21.1+2`） |
| Android SDK | `D:\sandbox\bettergi-verify\android-sdk`，platform `android-36.1`，build-tools `36.1.0` |
| Gradle | 9.2.1（`D:\sandbox\bettergi-verify\gradle\gradle-9.2.1`，仓库内亦带 Wrapper） |
| Gradle 缓存 | `D:\sandbox\bettergi-verify\gradle-home` |
| AGP / Kotlin / KSP | 9.0.1 / 2.2.10 / 2.2.10-2.0.2 |
| Compose BOM / Room / DataStore | 2026.06.01 / 2.8.5 / 1.3.0 |

```powershell
$env:JAVA_HOME='D:\sandbox\bettergi-verify\jdk\jdk-17.0.21.1+2'
$env:ANDROID_HOME='D:\sandbox\bettergi-verify\android-sdk'
$env:ANDROID_SDK_ROOT=$env:ANDROID_HOME
$env:GRADLE_USER_HOME='D:\sandbox\bettergi-verify\gradle-home'

# 单元测试 + Lint + Debug
& 'D:\sandbox\bettergi-verify\gradle\gradle-9.2.1\bin\gradle.bat' --offline --no-daemon :app:testDebugUnitTest :app:lintDebug :app:assembleDebug

# 已签名 Release
& 'D:\sandbox\bettergi-verify\gradle\gradle-9.2.1\bin\gradle.bat' --offline --no-daemon :app:assembleRelease
```

`local.properties` 指向本机 SDK。其他机器可改用自己的 SDK 路径并使用 `gradlew.bat`（首次会下载 Gradle 9.2.1 与依赖）。

### 签名

`keystore/shiguang-release.jks` 与 `keystore.properties` 为本项目生成的 Release 签名材料，alias `shiguang`。后续升级必须使用同一密钥；请自行备份并勿公开。若删除这两个文件，`assembleRelease` 会产出未签名 APK。

## 验证

- JVM 单元测试：**22 个，全部通过**（`RecurrenceTest` 9、`PlanSchedulerTest` 7、`TodayLogicTest` 6）。
- Android Lint：`lintDebug` 通过（0 error，保留少量依赖版本/方向锁定等非阻断警告）。
- 模拟器回归：Android 15（API 35）Google APIs x86_64，1080×2400 @420 dpi；验证了锁屏通知→稍后 10 分钟→再次通知→完成、规划开始/暂停/恢复/结束、冲突顺延、普通计时暂停/归零/再来一次、番茄钟阶段推进、倒数日、模板防重与本地日志。
- 完整记录与已知边界：[docs/验收记录.md](docs/验收记录.md)。

**真机提示**：本环境没有小米 15 / HyperOS 实机，HyperOS 的自启动、锁屏展示、悬浮通知和省电策略需按应用内「我的 → 提醒自检」逐项手动确认；系统接受通知请求也不代表已读。应用不申请网络权限，且已关闭系统备份，数据只保存在本机。

## V1 边界

按 PRD，灵动岛提示、桌面小组件、页面小组件属于 V2，本版本不提供入口，也不作为系统提醒前置条件。通知最终展示仍受用户授权、渠道设置、勿扰模式与厂商策略控制。
