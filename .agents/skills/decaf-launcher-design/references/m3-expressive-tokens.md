# Material 3 Expressive 视觉、动效、图形与排印基础规范

本文档定义 DecafLauncher 全局统一的设计 Token 与 Jetpack Compose 主题装配标准。

---

## 1. Theme 装配入口

根容器统一使用 `androidx.compose.material3` 1.4+ 提供的 `MaterialExpressiveTheme`，默认开启 `MotionScheme.expressive()`（同时在桌面设置中保留切换为 `MotionScheme.standard()` 的无障碍/克制模式选项）：

```kotlin
MaterialExpressiveTheme(
    colorScheme = dynamicLauncherColorScheme,
    motionScheme = if (preferStandardMotion) MotionScheme.standard() else MotionScheme.expressive(),
    shapes = DecafShapes,
    typography = DecafTypography
) {
    LauncherRoot()
}
```

---

## 2. Motion 物理弹簧系统（Spring Tokens）

全面以物理弹簧（`dampingRatio` + `stiffness`）替代传统固定时长与三次贝塞尔曲线。

### 2.1 官方预设参数对照表

| 档位与物理语义 | Expressive 方案（默认） | Standard 方案（克制） | 物理特性 |
| :--- | :--- | :--- | :--- |
| **Fast Spatial** | `damping = 0.6f`, `stiffness = 800f` | `damping = 0.9f`, `stiffness = 1400f` | 高响应、轻微弹性过冲（小组件与微交互） |
| **Default Spatial** | `damping = 0.8f`, `stiffness = 380f` | `damping = 0.9f`, `stiffness = 700f` | 均衡跟手、柔和落位（中等尺寸面板与卡片） |
| **Slow Spatial** | `damping = 0.8f`, `stiffness = 200f` | `damping = 0.9f`, `stiffness = 300f` | 从容舒展、大跨度转场（整屏级切换） |
| **Fast Effects** | `damping = 1.0f`, `stiffness = 3800f` | `damping = 1.0f`, `stiffness = 3800f` | 临界阻尼、绝不过冲（微小色值与高亮变化） |
| **Default Effects** | `damping = 1.0f`, `stiffness = 1600f` | `damping = 1.0f`, `stiffness = 1600f` | 临界阻尼（常规透明渐变、主题色切换） |
| **Slow Effects** | `damping = 1.0f`, `stiffness = 800f` | `damping = 1.0f`, `stiffness = 800f` | 临界阻尼（全屏模糊蒙层、暗化 Scrim） |

### 2.2 桌面交互场景映射

- **`fastSpatialSpec()`**：桌面图标按压回弹、开关切换、Button Group 按压挤压、色圆选中态形变、整理托盘单项弹出、越界缩放手柄撞墙回弹。
- **`defaultSpatialSpec()`**：概览模式缩放入场/退场、桌面拖拽悬停缩放、定制器底部抽屉展开/收起、沉浸式文件夹打开/关闭、负一屏 FAB Menu 展开、快捷方式气泡弹出。
- **`slowSpatialSpec()`**：全局快速搜索浮层入场/退场、定制器大跨度预览卡片缩放、整页布局模式切换。
- **`fastEffectsSpec()`**：按钮态前景/容器色过渡、搜索匹配高亮切换。
- **`defaultEffectsSpec()`**：壁纸主色切换渐变、文件夹展开时主屏图标淡出、编辑态外扩框显隐。
- **`slowEffectsSpec()`**：副屏全景毛玻璃叠加、全屏暗化 Scrim（概览/搜索/FAB 菜单/负一屏）透明度过渡。

---

## 3. Shape 体系：圆角刻度、35 种几何图形与变形

### 3.1 10 级圆角刻度（Corner Radius Scale）

| Token | 圆角尺寸 | DecafLauncher 核心用途 |
| :--- | :--- | :--- |
| `None` | `0 dp` | 贴边全屏画布、视窗壁纸容器 |
| `Extra Small` | `4 dp` | 微型指示条、极紧凑内嵌徽章 |
| `Small` | `8 dp` | 按钮按压收窄态、紧凑筛选 Chip、文件夹缩略格内框 |
| `Medium` | `12 dp` | 快捷菜单项、常规弹出菜单、小部件空态卡 |
| `Large` | `16 dp` | 负一屏信息卡片、搜索历史网格项、便签卡片 |
| `Large Increased` | `20 dp` | 定制器预览卡片、悬浮工具条内嵌分组 |
| `Extra Large` | `28 dp` | 定制器底部抽屉、沉浸式文件夹容器、批量整理托盘顶角 |
| `Extra Large Increased` | `32 dp` | 大屏/折叠屏弹窗容器、沉浸式编辑面板 |
| `Extra Extra Large` | `48 dp` | 巨型强调卡片、视窗特写裁切展示框 |
| `Full` | 完全胶囊/正圆 | 悬浮胶囊工具栏（Floating Toolbar）、搜索框、FAB、配色圆点 |

### 3.2 35 种 `MaterialShapes` 几何图形库

基于 `androidx.graphics:graphics-shapes`（`RoundedPolygon`）提供原生无损缩放与插值支持：
- **基础几何（11 种）**：Circle、Square、Oval、Pill、Triangle、Diamond、Semicircle、Arch、Slanted、Fan、Arrow
- **柔和多边形（3 种）**：Pentagon、Gem、Clamshell
- **饼干与有机体（6 种）**：4-sided Cookie、6-sided Cookie、7-sided Cookie、9-sided Cookie、12-sided Cookie、Ghostish
- **四叶草与花瓣（5 种）**：4-leaf Clover、8-leaf Clover、Flower、Puffy、Puffy Diamond
- **爆发与动感（4 种）**：Burst、Soft Burst、Boom、Soft Boom
- **趣味图形（4 种）**：Pixel Circle、Pixel Triangle、Bun、Heart
- *(注：完整 `MaterialShapes` 共 35 个预设形状，可直接用于自适应图标统一遮罩、时钟表盘底形、定制器选中态与加载指示器)*

### 3.3 Shape Morphing（形状变形）交互规范

使用 `Morph(startPolygon, endPolygon)` 驱动 `Fast Spatial` 或 `Default Spatial` 过渡：
1. **按压形变（Pressed）**：Button Group（如定制器中的裁切模式切换、图标尺寸三档、搜索键盘切换）中，默认使用 `Full` 或 `Large`，按压瞬间圆角随 `fastSpatialSpec()` 收窄至 `Small (8dp)`，并微幅挤压相邻按钮宽度。
2. **选中形变（Selected / Toggled）**：配色圆点、壁纸选项、时钟样式项的选中不再仅靠描边或打勾，而是将容器形状从默认 `Circle` / `Square` 变形为 `9-Sided Cookie`、`4-Leaf Clover` 或 `Full` 胶囊。
3. **动态加载态**：天气刷新、壁纸生成或搜索索引构建时，优先使用基于 `Morph` 的多边形循环变形加载指示器（替代生硬圆环）。

---

## 4. Typography：30 级排版与 Roboto Flex 可变字体

### 4.1 30 级排版体系（15 Baseline + 15 Emphasized）

为经典的 5 个语义角色 × 3 档尺寸全部建立成对的 **Baseline** 与 **Emphasized** 样式，所有行高需结合语言脚本高度（支持 CJK 汉字与拉丁数字混排不粘连）：

| 角色与尺寸 | Size / LineHeight (sp) | Baseline 字重 | Emphasized 字重 | 桌面典型应用场景 |
| :--- | :--- | :--- | :--- | :--- |
| `Display Large` | `57 / 64` | `400` | `500` | 巨型时钟、特写数字展示 |
| `Display Medium` | `45 / 52` | `400` | `500` | 中大号时钟时间 |
| `Display Small` | `36 / 44` | `400` | `500` | 负一屏天气温度、欢迎主视觉 |
| `Headline Large` | `32 / 40` | `400` | `500` | 定制器页主标题 |
| `Headline Medium` | `28 / 36` | `400` | `500` | 沉浸式文件夹未编辑/编辑大标题 |
| `Headline Small` | `24 / 32` | `400` | `500` | 小组件选择器/设置页模块头 |
| `Title Large` | `22 / 28` | `400` | `500` | 弹窗主标题、负一屏问候语（大号） |
| `Title Medium` | `16 / 24` | `500` | `700` | 负一屏问候语（常规）、卡片分组头、设置项主标题 |
| `Title Small` | `14 / 20` | `500` | `700` | 搜索历史分组标题、便签卡片标题 |
| `Body Large` | `16 / 24` | `400` | `500` | 全局搜索输入文字、便签正文 |
| `Body Medium` | `14 / 20` | `400` | `500` | 搜索结果副标题、空态说明文案 |
| `Body Small` | `12 / 16` | `400` | `500` | 负一屏天气简报、辅助提示 |
| `Label Large` | `14 / 20` | `500` | `700` | 悬浮工具栏按钮、Button Group 选项、主操作按钮 |
| `Label Medium` | `12 / 16` | `500` | `500` | 主屏幕应用图标标签（视网格缩放适配至 `12–14 sp`）、整理托盘标签 |
| `Label Small` | `11 / 16` | `500` | `500` | 概览底栏微标签、页码/徽章角标 |

### 4.2 Roboto Flex 可变轴动态排印规范

打包引入开源授权的 **Roboto Flex** 可变字体（TTF），在 Compose 中通过 `FontVariation.Settings(...)` 动态控制 5 个核心轴（中文字符自动回落至系统思源黑体 / Noto Sans CJK）：

- **`wght`（100–1000）**：控制字重，用于构建桌面时钟的轻量极简感与强调数字的视觉锚点。
- **`wdth`（25–151）**：控制字宽，在竖排时钟、窄屏多列、大字号横排间无失真调节字形宽窄。
- **`opsz`（8–144）**：光学尺寸轴，根据实际渲染字号自动匹配，确保大时钟笔画精致、小标签字怀清晰。
- **`GRAD`（-200–150）**：笔画粗细微调而不改变排版占据宽度（零布局抖动）。用于：① 深色/高对比背景下微调补偿视觉消瘦（如深色壁纸适当提升 `GRAD`）；② 按压态文字微强调且绝不引起一行文字跳动换行。
- **`ROND`（0–100）**：控制笔画终端圆润度，与 `MaterialShapes` 的柔和几何语言呼应。

---

## 5. HCT 动态色彩系统（Material Color Utilities）

1. **取色管线**：对用户裁切确认后的视窗壁纸（缩略图采样）执行 `QuantizerCelebi.quantize(..., maxColors = 128)` 与 `Score.score(...)`，输出按视觉权重排序的候选种子色列表（默认每组展示 5 个，支持翻组切换）。
2. **三档可选色盘风格（Scheme Style）**：
   - `Tonal Spot`（默认均衡柔和，适合高留白桌面）
   - `Vibrant`（高饱和活力色板，强化底板与强调色撞色）
   - `Expressive`（更大胆的互补/邻近色偏移，凸显个性化）
3. **色彩角色映射**：
   - 视窗纯色底板：默认绑定生成色盘中的 `surfaceContainerLow` / `primaryContainer` 或用户点选的候选主色（同时自动重算配套 `onSurface` / 对比度安全的文字色）。
   - 桌面浮层（搜索卡片、定制器抽屉、负一屏卡片、FAB Menu）：严格消费 `MaterialTheme.colorScheme` 的 `surfaceContainerLow`、`surfaceContainerHigh`、`primaryContainer` 与 `onSurface` 语义色，彻底告别硬编码纯白 `#FAFAFA`。
   - 兜底色板：当图像无法量化出有效色板或冷启动异常时，回退至中性亮灰种子色生成安全 `ColorScheme`（兜底表面参考 `#FFE0E0E0` / `#FF202850`）。
