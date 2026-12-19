# 主屏网格、应用图标系统、手势交互与概览工具栏规范

本模块规范主屏幕双布局架构、现代 Android 多用户应用查询与图标归一化、跨页与防冲突手势体系、M3 Expressive 概览模式及桌面设置清单。

---

## 1. 双布局架构与 4dp/8dp 响应式网格

### 1.1 布局模式定义

1. **极简无抽屉模式（默认）**：
   - 无底部固定栏（Hotseat）与应用抽屉，全部应用平铺于桌面各页。
   - **网格规格**：常规/大 DPI `3 列 × 5 行`；小 DPI 或宽屏折叠态按 `WindowSizeClass` 自适应扩展为 `4 列 × 5 行` 或 `6 列 × 5 行`。
   - **Page 0 留白规则**：顶部 `2` 行固定预留给 36% 视窗壁纸与内置时钟；底部 `3` 行排布高频应用或高度 `≤ 3` 行的紧凑小组件（禁止向 Page 0 添加高度超出 `3` 行的小组件）。Page 1 及后续副屏全页排布图标与小组件。
2. **标准抽屉模式（可选）**：
   - 启用 `5` 槽位底部固定栏与独立 M3 Expressive 上滑应用抽屉；桌面网格扩展为 `4 × 5` 或 `5 × 5`。

### 1.2 网格与视觉参数（全 4dp/8dp 规整刻度）

| 参数名称 | 规范值 | 说明 |
| :--- | :--- | :--- |
| 图标基线尺寸 | 常规 `56 dp`；紧凑/极简 `52 dp`；小 DPI `64 dp`；底栏 `56 dp` | 结合屏幕宽度与 `WindowSizeClass` 自适应 |
| 图标尺寸 3 档倍率 | 小 `0.85×`；标准 `1.00×`；大 `1.15×` | 实时缩放桌面图标与文件夹缩略图 |
| 图标标签字体 | `14 sp`（对应 M3 `Label Medium` 缩放），投影模糊 `6 px` / 垂直偏移 `2 px` | 极亮背景下自动切换深色或增强投影 |
| 隐藏桌面图标文字 | 开启时仅隐藏文本渲染，**严格保留单元格文字占位高度** | 避免开关切换时网格跳动；文件夹展开内部始终显示名称 |
| 容器与页码留白 | 水平内边距 `16 dp`；页间距 `16 dp`；指示器高 `16 dp`（底边距含 `WindowInsets.navigationBars` + `8 dp`） | 指示器最左侧图标标识负一屏入口，最多展示 `21` 点 |
| 单元格溢出缩放 | 当 $H_{\text{cell}} \times N_{\text{rows}} > H_{\text{avail}}$ 时计算 $k_{\text{fit}} = H_{\text{avail}} / (H_{\text{cell}} \times N_{\text{rows}})$ | 统一等比缩放图标、字号并压缩文字间距为 `0`，确保异形屏不裁切 |

- **全量安全区驱动**：彻底禁用按机型型号写死顶部偏移的做法，统一以 `WindowInsets.statusBars`、`WindowInsets.displayCutout` 与 `WindowInsets.navigationBars` 计算可用高度 $H_{\text{avail}}$。

---

## 2. 现代 Launcher 核心基建

### 2.1 基于 `LauncherApps` 的多用户与快捷方式引擎

- **严禁使用 `PackageManager.queryIntentActivities`** 替代桌面应用查询。统一通过 `LauncherApps.getActivityList(null, userHandle)` 遍历 `UserManager.userProfiles` 中的全部用户：
  - 主用户（Personal）
  - 工作资料（Work Profile，自动渲染工作徽章）
  - Android 15+ 私人空间（Private Space，响应隐藏/锁定状态变化）
- **单条目异常隔离**：高版本系统（Android 15/16）查询异常、克隆或半卸载组件可能抛出 `IllegalArgumentException` 或 `SecurityException`，数据仓库层必须对单个 `LauncherActivityInfo` 解析执行独立 `try-catch` 隔离跳过，绝不阻断整屏加载。
- **实时同步与防丢失强一致校验**：
  - 注册 `LauncherApps.Callback` 监听应用安装、更新、卸载、可用性变更与快捷方式变化；
  - **无抽屉模式强一致铁律**：无抽屉状态下禁止“仅从桌面移除图标而不卸载应用”；每次冷启动及包变更回调时，将桌面数据库项与 `LauncherApps` 全量活跃列表比对，任何游离未上屏的合法应用自动补录至末页顺延空位（除非属于已锁定隐藏的 Private Space）。
- **App Shortcuts 与 Pinned Shortcuts**：长按图标经 `Default Spatial` 弹簧弹出 M3 Expressive 气泡菜单（`Large 16dp` 圆角），展示动态/静态快捷方式与“应用信息 / 卸载 / 编辑图标”。

### 2.2 Adaptive Icons 与视觉面积归一化

1. **统一遮罩形状**：支持系统默认圆形、圆角矩形及 M3 Expressive 精选形状（如 `Square`、`4-Leaf Clover`、`Cookie`）裁剪自适应图标（`AdaptiveIconDrawable`）。
2. **单色主题图标（Android 13+）**：在图标自定义设置中支持开启“主题色图标”，对提供 `monochrome` 图层的自适应图标自动着染 HCT `primary` / `onPrimaryContainer` 色。
3. **非自适应图标与第三方图标包归一化**：对遗留矩形图标或第三方图标包（标准 `appfilter.xml` 映射协议），在后台解码时计算非透明像素边界填充率（Visual Footprint），按目标安全圆/方框面积自动缩放归一化，避免桌面图标大小参差不齐。

### 2.3 主屏 `AppWidget` 宿主规范

- 绑定授权规范走 `AppWidgetManager.ACTION_APPWIDGET_BIND`；
- 启动小组件配置页（Android 14+）须显式传入 `ActivityOptions.setPendingIntentBackgroundActivityStartMode(MODE_BACKGROUND_ACTIVITY_START_ALLOWED)`；
- 宿主监听启停（`startListening` / `stopListening`）在 `Lifecycle` 回调中做好状态去重与异常包装，防止 Android 14–16 特定进程状态下偶发系统空指针；
- 主屏小组件长按后支持弹出可拖拽调整大小的 **Resize Frame**（以 `Default Spatial` 跟手缩放并在松手后按网格步进调用 `updateAppWidgetSize`）。

---

## 3. 手势交互体系、防冲突与无障碍合规

### 3.1 统一手势方向定义

| 手势操作 | 触发条件与方向 | 目标行为与动效规范 |
| :--- | :--- | :--- |
| **手指向左滑** | 主屏（Page 0）→ Page 1+ | 切换至右侧副屏并同步按滚动进度激活全景毛玻璃 |
| **手指向右滑** | 仅主页（Page 0）→ Page -1 | 进入左侧负一屏信息流（不激活副屏毛玻璃） |
| **空白处上滑** | 避开底部 `WindowInsets.systemGestures` 区域 | 经 `Slow Spatial` 唤起全局快速搜索 |
| **空白处下滑** | 主屏任意空白处向下滑动 | 展开系统通知栏（可选无障碍全局操作） |
| **双击空白** | 同一空白热区快速双击 | 熄屏锁屏（可选无障碍全局操作） |
| **长按空白** | 桌面空白处长按 | 桌面经 `Default Spatial` 缩放至 `60%` 进入概览模式 |

- **跨页滑动与分层景深**：
  - **Page 0 ↔ 副屏（Page 1+）**：页面内容 1:1 跟手平铺（无 3D 翻页特效）；无界地平线与竖屏壁纸图层严格 1:1 锁定视口（绝不缩边露白），Page 0 时钟随页面滑出并伴随轻微景深缩放（`1.0 → 0.96`）与 `Default Effects` 淡隐入上升的毛玻璃层后；若处于「美术馆装裱画框」模式，装裱画框本身同样叠加轻微 `1.0 → 0.97` 退后景深。
  - **Page 0 ↔ 负一屏（Page -1）**：手指向右滑时负一屏面板跟手滑入，底层主页叠加 `Slow Effects` 轻暗化 Scrim（不激活副屏毛玻璃）。
- **图标按压与启动反馈**：按下图标瞬间经 `Fast Spatial`（`damping = 0.6, stiffness = 800`）弹性微缩至 `0.92×`（矩形/自适应图标叠加微幅圆角向 `Medium 12dp` 收拢），抬手弹性回弹并启动应用。

### 3.2 角度防斜滑误触公式

计算手指起始位移向量 $(\Delta x, \Delta y)$ 与水平轴夹角 $\theta = \arctan\left(\frac{|\Delta y|}{|\Delta x|}\right)$：
- $\theta \le 30^\circ$：立即按标准 `touchSlop` 响应水平翻页；
- $30^\circ < \theta \le 60^\circ$：按夹角递增放大水平触发阻尼阈值，避免单手斜向滑屏误触发左右翻页；
- $\theta > 60^\circ$：锁定禁止水平翻页，交由垂直手势判定（上滑搜索 / 下滑通知栏）。

### 3.3 拖拽重排与文件夹合并规则

- 拖拽图标进入悬浮态时，目标页面经 `Default Spatial` 缩放至 `80%`；
- 拖至另一图标中心距离 `≤ 0.80 × cellWidth` 悬停触发合并预览框：目标槽位以 `Fast Spatial` 弹出动态圆形/圆角呼吸光环提示可合并（松手新建文件夹或投入既有文件夹）；
- 拖至顶部操作区或向上快速甩动（速度 `≤ -1500 dp/s`）触发应用信息 / 卸载确认；
- 拖拽会话结束时自动淡出清理尾部连续空屏。

### 3.4 预测性返回（Predictive Back）

针对 Android 14–16 全面接入 `BackHandler` / `PredictiveBackHandler`：
- 概览模式、定制器抽屉、沉浸式文件夹、批量整理托盘、负一屏与全局搜索浮层均需响应系统侧滑返回手势，展示平滑缩放/位移预撤回反馈。

### 3.5 无障碍服务与上架政策合规

- 双击锁屏（`GLOBAL_ACTION_LOCK_SCREEN`）与下滑通知栏（`GLOBAL_ACTION_NOTIFICATIONS`）统一通过一个轻量可选的 `AccessibilityService` 执行；
- 开启开关但未授权时弹出清晰用途说明并引导跳转系统无障碍设置；未授权时静默安全降级，绝不阻塞桌面其他操作；
- **分发渠道隔离**：针对 Google Play 对非残障辅助用途使用无障碍 API 的审核限制，工程需支持构建变体开关（如 `foss` 全功能版保留；`play` 合规版可通过 Gradle Flavor 裁剪无障碍声明，仅保留系统可调用手势）。

---

## 4. M3 Expressive 概览模式与桌面设置清单

### 4.1 概览模式界面结构

- **页面缩略视图**：长按空白后主屏页面由 `100%` 经 `Default Spatial`（`damping = 0.8, stiffness = 380`）平滑缩至 `60%`，同时页面外框圆角从 `0 dp` 同步过渡至 `Extra Large (28 dp)`，支持左右滑览各页与拖拽调整页面顺序。
- **底部悬浮胶囊工具栏（M3 Expressive Floating Toolbar）**：
  - 从底部安全区下方沿 `Default Spatial` 弹起，居中悬浮于底部安全区上方 `16 dp`，容器圆角 `Full`，背景使用 `surfaceContainerHigh`；
  - 承载 5 项均分图标操作：**壁纸与视窗 / 小组件 / 图标整理 / 图标自定义 / 桌面设置**；
  - 点击任一按钮触发 `Fast Spatial` 按压圆角挤压形变（`Full → Small 8dp`）并跳转对应模块。

### 4.2 桌面设置持久化清单

- **常规交互**：启用负一屏（开）、上滑快速搜索（开）、下滑快速通知（开，带无障碍引导）、双击空白锁屏（开，带无障碍引导）、启用桌面小组件（开）、允许桌面旋转（关）。
- **外观与布局**：桌面布局模式（极简无抽屉 / 标准抽屉）、隐藏桌面图标文字（关）、新装应用自动添加到桌面（开）、动效风格（Expressive 默认 / Standard 克制）。
- **权限与数据**：天气数据源与开关、图标包与主题色设置、无障碍权限状态入口。
