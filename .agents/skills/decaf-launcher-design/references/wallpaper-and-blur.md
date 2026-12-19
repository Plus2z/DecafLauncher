# 视窗壁纸合成、HCT 取色与动态毛玻璃引擎规范

本模块定义 DecafLauncher 标志性的「顶部视窗画框 + 下半区色彩底板」渲染管线、副屏动态毛玻璃以及亮暗环境自适应规则。

---

## 1. 自绘层为主的渲染架构与系统接缝处理

- **唯一主展示管线**：桌面主屏壁纸（视窗画框、竖屏全屏、底板纯色、64% 渐变/毛玻璃遮罩、副屏毛玻璃）均由桌面自身的 Compose `Canvas` / 图层直接渲染。
- **架构优势**：
  1. 彻底消除不同 ROM 通过 `WallpaperManager.setBitmap` 强行二次放大（10%–15% 边缘裁切）导致视窗分界线错位的问题，100% 保证选图、裁切、预览与主屏落地的**所见即所得**。
  2. 切换底板配色、构图比例或遮罩/模糊开关时 0 ms 即时响应。
  3. 无需读取系统壁纸或外部存储敏感权限。
- **无缝过渡同步策略**：
  - 在定制器保存时默认（可取消勾选）异步生成 1:1 匹配底图通过 `WallpaperManager.setBitmap(..., FLAG_SYSTEM / FLAG_LOCK)` 写入系统壁纸，消除从第三方应用返回桌面或锁屏切换时的过渡闪烁；
  - 在主 Launcher 的 `AndroidManifest.xml` 中隔离外部动态色配置变更（桌面主题色由内部 HCT 引擎主导而非系统 `dynamicColorScheme`），确保写入系统壁纸时 Activity **零重建、零黑屏**。
- **透明跟随系统壁纸模式（Pass-Through）**：供偏爱第三方动态壁纸的用户选用——开启后桌面自绘层透明透出系统动态壁纸，副屏模糊与底部 64% 遮罩自动降级为半透明 Tonal Scrim。

---

## 2. 壁纸构图模式与底部 64% 遮罩体系

DecafLauncher 支持 **3 种壁纸展示模式** 及 **1 个跨壁纸通用的独立遮罩选项**：

| 模式 / 选项 | 构图与渲染规则 | 适用场景与细节 |
| :--- | :--- | :--- |
| **模式 A：36% 视窗模式（Editorial Window）** | 顶部 36%（$H_w = \lfloor 0.36 \cdot H_s \rfloor$，支持 `3:2` / `4:3` / `16:10` / `36%` 预设）展示清晰照片；底部 64% 填充 HCT 动态底板色 | 提供两种可选边界风格：<br>1. **无界地平线（Edge-to-Edge Horizon，默认）**：左右贴边，可选叠加 `12 dp` 底缘微柔化过渡；<br>2. **美术馆装裱画框（Framed Gallery）**：顶部状态栏下留白 `16 dp` 内边距，将视窗装裱于 `Extra Large (28 dp)` / `Extra Extra Large (48 dp)` 大圆角画框中 |
| **模式 B：竖屏全屏壁纸模式（Portrait Full-Screen）** | 整屏居中裁剪铺满竖屏/全幅壁纸，在**底部 64% 区域（$y \in [0.36 H_s, H_s]$）叠加壁纸取色渐变遮罩** | 顶部 `0.36 H_s` 完全透明清晰透出壁纸主体，从 `0.36 H_s` 起向下经平滑羽化过渡带渐变至 HCT 萃取壁纸底板色（`TileMode.Clamp`），兼顾竖屏构图完整度与下方图标可读性 |
| **模式 C：透明跟随系统壁纸（Pass-Through）** | 自绘壁纸层全透明，直接透出系统壁纸或第三方动态壁纸 | 副屏模糊与底部遮罩自动降级为半透明 Tonal Scrim |
| **通用选项：固定 64% 毛玻璃渐变遮罩** | **无论用户选择何种壁纸来源或构图模式（视窗模式、竖屏壁纸模式、程序化壁纸）均可独立开启/固定生效** | 作用区域锁定屏幕底部 **64%**（$y \in [0.36 H_s, H_s]$）：从 `0.36 H_s` 向下经平滑 Alpha 羽化过渡带（`[0.36 H_s, 0.52 H_s]` 由 `0% → 100%`）渐变为高质感磨砂毛玻璃（预缓存 StackBlur 模糊位图 + 柔和 Tonal 染色 + 可选微细光学噪点） |

### 2.1 通用 64% 毛玻璃遮罩的 120Hz 零开销合成与副屏衔接规范

- **Page 0 预合成单次绘制**：严禁在主屏每帧实时运行全屏 GPU 模糊。系统在后台将 4× 下采样 StackBlur 模糊位图与 `[0.36 H_s, 0.52 H_s] → [0.52 H_s, H_s]` 垂直渐隐 Alpha 蒙版预合成为单张缓存纹理，Page 0 静止与滚动时仅执行单次纹理绘制。
- **左滑副屏无缝补齐（禁止二次叠加）**：当“固定 64% 毛玻璃渐变遮罩”开启且用户从 Page 0 **手指向左滑向副屏（Page 1+）**时，副屏全屏模糊层**仅按滚动进度 $p$ 插值补齐尚未模糊的顶部 36%（及 `[0.36 H_s, 0.52 H_s]` 过渡区）**，使页面平滑过渡至 100% 全屏毛玻璃，彻底杜绝底部 64% 区域因二次叠加模糊产生的色偏、过暗或接缝闪烁。

### 2.2 参数规格与内置程序化壁纸

| 参数项 | 规范值 / 规则 | 说明 |
| :--- | :--- | :--- |
| 视窗高度异常兜底 | `0.36 × H_screen` | 当目标画幅推导的 $H_w \le 0$ 或 $H_w \ge H_s$ 时启用 |
| 构图比例判定容差 | `0.005`（`0.5%`） | 校验既有画布或缓存图是否匹配当前视口比例 |
| 单边解码像素上限 | `6144 px` | 防止超高像素原图触发 OOM |
| 裁切器最大缩放倍率 | `10.0×` | 选图裁切框手势缩放上限 |
| 选图接口 | `ActivityResultContracts.PickVisualMedia` | 零存储权限标准系统 Photo Picker |
| 本地持久化格式 | **无损 WebP 或 PNG**（仅存裁切后源图 + 遮罩/色值/构图 JSON） | 禁止使用 JPEG 有损压缩保存水平锐利分界线（避免 4:2:0 色度渗色与振铃伪影） |
| 默认预置壁纸库 | 6–8 套纯代码程序化壁纸（Compose Canvas / AGSL Shader，API 33+ 启用实时着色器） | 零内置版权位图，总代码 `< 20 KB`；叠加微细防色带胶片噪点（Dithering / Fine Grain）消除 8-bit 屏幕色带 |

### 2.3 数学模型：居中裁剪（Center-Crop）与安全下采样

1. **1:1 物理视口居中裁剪**（严禁强行按 `2 × W_screen` 横向展宽导致超宽图两侧丢失）：
   - 设目标视窗宽为 $W_s$、目标高为 $H_w$（竖屏全屏模式下 $H_w = H_s$），源图尺寸为 $(W_{\text{src}}, H_{\text{src}})$：
     $$s = \max\left(\frac{W_s}{W_{\text{src}}},\ \frac{H_w}{H_{\text{src}}}\right)$$
     $$W_{\text{crop}} = \min\left(\left\lfloor \frac{W_s}{s} \right\rfloor,\ W_{\text{src}}\right),\quad H_{\text{crop}} = \min\left(\left\lfloor \frac{H_w}{s} \right\rfloor,\ H_{\text{src}}\right)$$
     $$x_0 = \max\left(0,\ \left\lfloor \frac{W_{\text{src}} - W_{\text{crop}}}{2} \right\rfloor\right),\quad y_0 = \max\left(0,\ \left\lfloor \frac{H_{\text{src}} - H_{\text{crop}}}{2} \right\rfloor\right)$$
   - 若为用户在裁切器内自由平移缩放，则直接记录标准化矩形 $[u_0, v_0, u_1, v_1] \in [0, 1]^4$ 并渲染至目标区域。

2. **安全解码下采样**：
   - 先以 `inJustDecodeBounds = true` 读取 $(W_{\text{out}}, H_{\text{out}})$；初始 `inSampleSize = 1`。
   - 当 $(\lfloor H_{\text{out}} / 2 \rfloor / k > H_{\text{req}} \text{ 且 } \lfloor W_{\text{out}} / 2 \rfloor / k > W_{\text{req}})$ 或任一半边除以 $k$ 大于 `6144 px` 时，令 $k \leftarrow 2k$。

3. **异常图片保护**：
   - URI 失效、解码返回 `null` 或宽高 `< 1` 时立即中止事务并提示用户，严禁覆盖既有本地缓存文件或颜色配置。

---

## 3. HCT 动态取色与安全护栏管线

避免直接取 RGB 最高占比色铺底导致荧光刺眼、脏灰或前景不可读，采用 Material Color Utilities 的 **HCT（Hue / Chroma / Tone）** 四步调色管线：

1. **边缘加权采样**：
   - 对 36% 视窗底部 `30%` 贴近分界线的像素区域（或在竖屏全屏壁纸 `0.36 H_s` 附近的过渡带）赋予 `2×` 采样权重，随后运行 `QuantizerCelebi` + `Score` 输出 `5` 组候选种子色（支持循环翻组），使底板/渐变色自然从画面边缘“流淌”衔接。
2. **HCT 明度与彩度安全护栏（强制避开中间明度死区 `Tone ∈ [45, 65]`）**：
   - **纸感浅色底（Light Paper，默认浅色态）**：保留壁纸色相 `Hue`，`Chroma ∈ [8, 26]`、`Tone ∈ [90, 96]`，呈温润微染色美术纸质感。
   - **深邃墨色底（Dark Ink，默认深色态，可联动系统深浅模式）**：`Chroma ∈ [8, 24]`、`Tone ∈ [10, 18]`，呈带壁纸呼吸感的深炭色而非死黑。
   - **浓郁撞色底（Expressive Bold）**：`Chroma ∈ [32, 54]`，明度钳位于高对比安全区（`Tone ∈ [24, 38]` 配浅字，或 `Tone ∈ [78, 86]` 配深字）。
3. **全局语义色联动**：同一套 HCT 种子色 + 色盘风格（`Tonal Spot` / `Vibrant` / `Expressive`）统一生成底板色、毛玻璃混合底色、时钟强调色以及文件夹/搜索/负一屏的 `surfaceContainer` 阶梯色。
4. **前景对比保障**：底部文字与图标前景直接由 HCT `Tone >= 60`（深色前景）与 `< 60`（浅色前景）结合第 5 节 WCAG `≥ 3.0` 独立区域校验双重锁定。

---

## 4. 副屏全景动态毛玻璃引擎

### 4.1 跨页滑动状态流转

- **Page 0（主页）**：按当前壁纸模式渲染（若未开启“固定 64% 毛玻璃渐变遮罩”，且滚动进度 $p \le 0.001$，跳过副屏模糊层绘制，实现 Zero Overdraw）。
- **手指向左滑 → 右侧副屏（Page 1+）**：实时插值模糊层不透明度：
  $$p = \operatorname{clamp}\left(\frac{X_{\text{scroll}} - X_{\text{home}}}{\Delta X},\ 0.0,\ 1.0\right),\qquad \alpha = \operatorname{clamp}(\lfloor 255 \cdot p \rfloor,\ 0,\ 255)$$
  其中 $\Delta X = X_{\text{page1}} - X_{\text{home}}$（若未就绪回退为容器宽度 $W_s$）。模糊图层视口严格 1:1 锁定屏幕，不随横向滚动发生内容错位。当“固定 64% 毛玻璃渐变遮罩”已生效时，由补齐纹理负责顶部 36% 渐显。
- **手指向右滑 → 左侧负一屏（Page -1）**：此时 $X_{\text{scroll}} < X_{\text{home}}$，公式输出 $p = 0.0$，副屏毛玻璃保持关闭，避免与负一屏自有背景暗化 Scrim 冲突。

### 4.2 双层模糊管线（兼容性与画质兼顾）

1. **跨页背景主模糊（纯 Kotlin 二维可分离 StackBlur 预缓存）**
   - 对 4× 下采样后的当前主屏合成视图（宽 `max(270, W_s / 4)`、高 `max(600, H_s / 4)`）执行半径 $r = 14$ 的水平 + 垂直滑窗堆叠加权平均：
     - 窗口直径 $D = 2r + 1 = 29$，单趟三角权重总和 $S = (r + 1)^2 = 225$；
     - 预计算整数除法查表数组 `dv[i] = i / 225`（长度 `256 × 225 = 57,600`），单次生成耗时约 `3–4 ms`。
   - **色彩融合**：先以不透明混合底色 $C_{\text{blend}}$（取当前 HCT 底板色或深色兜底 `#FF202850`）铺底，再以不透明度 `~95%`（`242 / 255`）叠绘模糊位图。
   - **缓存与退避**：生成结果常驻内存 `ImageBitmap` 并以版本化文件名异步写入私有缓存目录（WebP/PNG）；若异常失败，记录时间戳并启用 `30,000 ms` 退避冷却，收到用户更换壁纸/主色调事件时立即清除冷却。
2. **浮层局部实时模糊（API 分级降级）**
   - 沉浸式文件夹、全局搜索、弹窗与整理托盘等静态或半静态浮层背景：
     - **Android 12（API 31）及以上**：优先结合硬件加速 `Modifier.blur()` / `RenderEffect.createBlurEffect()` 实现实时背景/内容模糊；
     - **Android 8–11（API 26–30）**：自动降级为复用 StackBlur 缓存图层或 M3 Expressive 高对比半透明 Tonal Scrim。
3. **热路径零分配红线**：90Hz / 120Hz 滑动过程中仅读取 `StateFlow` / Compose `State` 中已就绪的 `ImageBitmap`、模糊开关与进度值，严禁在 `DrawScope` 或 `Layout` 阶段执行文件读写、对象分配或窗口尺寸查询。

---

## 5. 亮暗环境自适应反色引擎

为保证极亮（纯白）或极暗（纯黑）壁纸下状态栏、内置时钟、底部页码指示器与图标标签的清晰度，对壁纸关键区域执行独立明暗分析：

| 采样区域 | 范围 | 触发后的视觉联动 |
| :--- | :--- | :--- |
| **顶部状态栏区** | `[0, H_statusBar]` | 动态控制 `WindowInsetsControllerCompat.isAppearanceLightStatusBars`；同步调整内置时钟轮廓柔和阴影与 Roboto Flex `GRAD` 轴 |
| **底部导航与指示区** | `[0.75 × H_s, H_s]` | 控制 `isAppearanceLightNavigationBars`、页码指示器深浅色及底栏辅助对比蒙层 |

- **WCAG 可读性判定算法**：
  1. 提取采样区域全量色板（保留纯白与纯黑像素，不过滤极端亮度）。
  2. 测试前景色 $F$（测极亮取 `#FFFFFFFF`，测极暗取 `#FF000000`），采用更严格的 **WCAG 对比度阈值 `≥ 3.0`** 累计可读与不可读像素权重：
     $$P_{\text{legible}} = \sum_{\text{contrast}(F, S_i) \ge 3.0} S_i.\text{pop},\qquad P_{\text{illegible}} = \sum_{\text{contrast}(F, S_i) < 3.0} S_i.\text{pop}$$
  3. 当 $P_{\text{legible}} \le P_{\text{illegible}}$ 时判定该前景色不可读：
     - 白色不可读 $\Rightarrow$ **极亮区域**：启用深色系统栏图标、深灰指示器（如 `onSurfaceVariant`）、加强桌面图标标签投影并下调 Roboto Flex `GRAD` 或切深色文字；
     - 黑色不可读 $\Rightarrow$ **极暗区域**：维持浅色系统栏图标与高亮纯白文字。
- **底部辅助蒙层色（可选微调）**：极亮环境 `#1E8A8A8A`（Alpha ~12%）、极暗环境 `#2DFFFFFF`（Alpha ~18%）、常规环境 `#3FFFFFFF`（Alpha ~25%）。
