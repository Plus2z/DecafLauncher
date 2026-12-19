---
name: decaf-launcher-design
description: >-
  DecafLauncher（极简视窗桌面启动器）的净室架构与 Material 3 Expressive 设计规范指南。
  在为本项目设计界面、编写 Jetpack Compose 组件、实现壁纸视窗/毛玻璃动效、主屏网格与手势、
  原创可变字体时钟、定制器、负一屏卡片流、沉浸式文件夹或 T9 全局搜索，以及进行合规与性能审查时激活此技能。
---

# DecafLauncher 设计与净室工程规范

DecafLauncher 是一款面向现代 Android 设备的原创极简视窗桌面启动器。其核心视觉范式为「顶部留白画框视窗 + 下半区动态色彩底板 + 跨页全景毛玻璃」，并全面采用 **Material 3 Expressive** 物理弹簧动效、几何形变、可变字体排印与 HCT 动态取色体系构建。

---

## 1. 技术栈与工程红线

- **SDK 版本**：`compileSdk = 37`（匹配稳定版 Material 3 Expressive 1.5.0）、`targetSdk = 36`、`minSdk = 26`（若方案选择系统 ICU 拼音转换，则需设为 `minSdk = 29`）。
- **核心技术栈**：
  - Kotlin + Jetpack Compose
  - `androidx.compose.material3` 1.4+（启用 `MaterialExpressiveTheme` 与 `MotionScheme.expressive()`）
  - `androidx.graphics:graphics-shapes`（`RoundedPolygon`、`MaterialShapes`、`Morph`）
  - Material Color Utilities（`QuantizerCelebi` + `Score` + HCT 动态色盘）
  - Room（桌面网格布局、文件夹、便签与高频启动统计持久化）
- **性能与体积红线**：
  - **冷启动 TTID `< 400 ms`**：强制配置 Baseline Profiles、Page 0 骨架优先渲染、应用图标异步解码与内存 LRU 缓存。
  - **高刷零卡顿**：90Hz / 120Hz 横竖滑动与毛玻璃透明度插值热路径严禁内存分配（Zero GC）、配置反序列化、磁盘 I/O 或同步窗口查询。
  - **包体控制**：开启 R8 Full Mode 与资源压缩，预置壁纸采用轻量程序化矢量或渐变渲染，APK 体积控制在 `10 MB` 以内。

---

## 2. 核心架构铁律（不可违背的 6 条决策）

1. **壁纸以桌面自绘渲染层为主管线**
   - 桌面内部自绘壁纸与纯色底板作为主展示层，彻底规避不同系统对系统静态壁纸的二次放大裁切及动态色重载闪烁。
   - 仅保留用户可选的“同步设为系统 / 锁屏壁纸”动作，用于优化应用切换与锁屏过渡观感。
2. **动效一律采用 `MotionScheme.expressive()`**
   - 位移、缩放、尺寸与形状变形使用欠阻尼 **Spatial** 弹簧；透明度、颜色与遮罩淡入淡出使用临界阻尼 **Effects** 弹簧，严禁手写传统硬编码贝塞尔曲线或离散时长补间。
3. **应用数据严格基于 `LauncherApps` 与多 `UserHandle`**
   - 必须通过 `LauncherApps` 与 `LauncherApps.Callback` 遍历全部用户配置文件（主空间、工作资料 Work Profile、Android 15 私人空间 Private Space），支持 Pinned Shortcuts 与 App Shortcuts，单条目异常独立捕获。
   - 默认无抽屉模式下禁止“仅从桌面移除而不卸载”，并在冷启动及回调中校验并自动补录孤儿应用到末页空位。
4. **全局统一手势方向定义与安全区避让**
   - **手指向左滑**：进入右侧副屏（Page 1+），触发全景毛玻璃渐显。
   - **手指向右滑**：从主页（Page 0）进入左侧负一屏信息流（Page -1），不激活副屏毛玻璃。
   - **空白处上滑**：唤起全局快速搜索，起始判定区必须避开底部 `WindowInsets.systemGestures` 手势区。
5. **权限最小化与渠道分发感知**
   - 选图一律使用系统 Photo Picker（`PickVisualMedia`），零存储权限依赖；联系人、通知、精确提醒权限按需申请并在拒绝时优雅降级。
   - 双击熄屏锁屏与下滑展开通知栏通过可选轻量 `AccessibilityService` 实现；针对应用商店上架合规，需通过构建变体或独立开关明确隔离政策风险。
6. **100% 净室原创视觉识别与中性命名**
   - 全部代码、包名、资源、文案、内置时钟家族与默认渐变壁纸均为原创，所有尺寸遵循 4dp / 8dp 设计网格或动态视口比例，严禁任何第三方品牌标识或非功能性硬编码特征。

---

## 3. 按需参考文档（Progressive Disclosure）

在设计与实现具体模块前，按任务需要读取对应的详细规格文档：

- **视觉、动效、形状与排印基础**：[m3-expressive-tokens.md](./references/m3-expressive-tokens.md)
  `MaterialExpressiveTheme` 入口、`MotionScheme` 弹簧参数表、10 级圆角刻度、35 种 `MaterialShapes` 变形规范、30 级 Emphasized 字体层级、Roboto Flex 轴与 HCT 动态取色。
- **壁纸视窗、取色与动态模糊**：[wallpaper-and-blur.md](./references/wallpaper-and-blur.md)
  36% 视窗构图与全屏渐变构图、无损缓存策略、纯 Kotlin StackBlur 与 API 31+ `RenderEffect` 混合管线、WCAG `≥ 3.0` 亮暗自适应反色。
- **主屏网格、图标、手势与概览**：[home-grid-and-gestures.md](./references/home-grid-and-gestures.md)
  极简无抽屉 / 标准抽屉双布局、`LauncherApps` 多用户适配、Adaptive Icons 归一化、30°/60° 防误触手势、Predictive Back、悬浮胶囊概览工具栏与桌面设置。
- **卡片式定制器与原创时钟**：[customizer-and-clocks.md](./references/customizer-and-clocks.md)
  动态设备比例实时预览区、嵌套滚动可拖拽卡片抽屉、Shape Morphing 交互、6 套原创 Roboto Flex 动态时钟家族及安全刷新策略。
- **负一屏、文件夹、整理与搜索**：[feed-folder-and-search.md](./references/feed-folder-and-search.md)
  负一屏 FAB Menu 与 `AppWidgetHostView` 稳定池缩放、沉浸式横滑文件夹（含拖出回桌面状态机）、批量整理托盘与 T9 中文拼音全局搜索。

---

## 4. 分期实施路线

- **Phase 1（核心体验闭环）**：主屏网格 + `LauncherApps` 多用户数据层 + 自绘 36% 视窗壁纸与 HCT 取色 + 副屏动态毛玻璃 + 基础拖拽与沉浸式文件夹。
- **Phase 2（个性化与效率）**：M3 Expressive 卡片式定制器 + 原创 Roboto Flex 时钟家族 + 图标尺寸/形状遮罩/图标包 + 批量整理托盘 + T9 拼音全局搜索。
- **Phase 3（负一屏扩展）**：负一屏卡片流框架 + 便签与提醒 + 高频应用/联系人 + 可插拔天气 + 第三方 `AppWidget` 托管与无级缩放。

---

## 5. 每次变更验收检查清单

1. **合规与净室检查**：确认无任何外部商标、厂商命名、受版权保护位图/字体/码表，尺寸与动画均源于 M3 Expressive Token 或 4dp/8dp 响应式规范。
2. **动效物理审查**：检查交互均已绑定 `MaterialTheme.motionScheme` 对应 Spatial / Effects 弹簧，未在滚动热路径创建临时对象或执行 I/O。
3. **边到边与安全区验证**：确认已完整消费 `WindowInsets`（状态栏、挖孔区、手势导航区），并在小屏、大屏与折叠态下均无裁切或误触冲突。
4. **生命周期与性能验证**：确认支持 Android 14–16 预测性返回（Predictive Back）、`AppWidgetHostView` 无重组闪烁、冷启动配置有 Baseline Profile 且 TTID 达标。
