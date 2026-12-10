# MeteoRush AI 分阶段编程提示词手册（Trae / Cherry Studio 专用）

> **使用说明**：本手册将 Android 原生游戏 **MeteoRush** 的开发拆分为 **Step 0（纯规划）+ M1 ~ M7（七大可验证里程碑）**。每次只向 AI 发送一个阶段的提示词，必须通过编译与自测后再进入下一阶段。
> **核心原则**：所有规则、数值、物理公式与 32 颗星球数据严格以项目根目录的 `game_design.md` 为唯一真相来源（Single Source of Truth）。

---

## 通用前置约束（每次对话开头附带）

```text
你是一名资深 Android 原生游戏工程师（Kotlin + SurfaceView/Canvas 2D）。
工作目录：E:\Android project\MeteoRush
当前工程配置：Kotlin, AGP 9.3.0, compileSdk = 37, minSdk = 29, package = com.example.meteorush。
开发前必须先完整阅读根目录的 `game_design.md` 和 `README.md`。
严禁引入重型游戏引擎（Unity/LibGDX/Godot），严禁编造原版道具方块（Items 已明确去除）。
核心游戏引擎（engine/ 包）必须保持 100% 纯 Kotlin，禁止 import android.*，以确保可直接运行 JUnit 单元测试。
```

---

## Step 0：只出架构与开发计划（严禁写代码）

```text
【阶段目标：Step 0 - 仅输出技术方案与计划，禁止修改或新建任何代码文件】
请先阅读项目根目录的 `game_design.md`、`README.md`、`app/build.gradle.kts` 和 `gradle/libs.versions.toml`。
然后输出一份详细的开发计划，包含：
1. 完整包结构与文件清单（精确到每个 .kt / .json / .xml 文件的职责）。
2. `engine/` 纯 Kotlin 核心层与 `render/` Canvas 渲染层之间的数据快照（RenderSnapshot）与输入指令（InputCommand）接口契约。
3. `assets/planets.json` 的 Schema 字段设计（需支持全量 32 颗星球数据，并用 enabledInMeteoRush 标记 15 颗启用星球）。
4. M1 ~ M7 每个里程碑的验收标准与 JUnit 测试点。

注意：本步骤【严禁】创建或修改任何源码文件，输出计划等待我审核确认后再进入 M1。
```

---

## M1：工程骨架、数据模型与星球配置表

```text
【阶段目标：M1 - 数据模型、星球 JSON 配置与本地存档仓库】
按照 Step 0 确认的方案开始 M1 实现：
1. 在 `com.example.meteorush.engine.model` 中创建所有核心数据结构（MeteoType, PhysicsMode, TimeAccelBehavior, PlanetConfig, MeteoBlock, FloatingStack, BoardState, GameConfig, GameMode, ScoreEvent）。
2. 在 `app/src/main/assets/planets.json` 中完整录入 `game_design.md` 第 5 章的全部 32 颗星球配置（含日/英/中名、gridWidth、gravity、纵横推力、chainCurve、massSensitivity、燃渣还原时间、spawnWeights、配色主题，并正确标记 5 颗初始星 + 9 颗特色解锁星 + Boss 星 Meteo 的 enabledInMeteoRush = true）。
3. 实现 `PlanetRepository`（解析 JSON 并校验权重与列宽合法性）与 `SaveRepository`（使用 SharedPreferences 持久化 unlockedPlanetIds、各模式/星球最高分、音效/震动开关）。
4. 编写 JUnit 单元测试：验证 32 颗星球 JSON 解析无报错、MeteoRush 启用星球正好 15 颗（含 5 初始 + 1 Boss）、所有 spawnWeights 非空且合法。

完成后运行 `./gradlew testDebugUnitTest` 并汇报结果。
```

---

## M2：核心棋盘、列内拖拽约束与基础物理引擎

```text
【阶段目标：M2 - 纯 Kotlin 核心棋盘与基础物理引擎】
在 `com.example.meteorush.engine` 中实现核心逻辑（禁止 import android.*）：
1. 方块生成器：按星球 `spawnWeights` 权重随机生成元素，开局生成 3~4 行铺底方块并保证【无开局自带三消】（Anti-Pre-Match）。
2. 自由落体物理：新方块从顶部按 `DIFFICULTY` 速率落下，未落稳前标记为 `FALLING`（禁止拖拽）；落到地面或空中块体顶部后切换状态。
3. 拖拽引擎：严格执行【仅允许同一列内上下交换】，拒绝任何跨列移动、拒绝拖动 FALLING 方块、拒绝拖入真空区。
4. 基础三消与首次点火：检测横向/纵向 `>= 3` 连消；将匹配方块转为 `BURNT`（烧焦方块），连同正上方所有方块打包为 `FloatingStack`，按 `game_design.md` 第 4 章的 5 种 `PhysicsMode`（STANDARD / INSTANT_CLEAR / CONSTANT_VELOCITY / FIXED_DURATION_RISE / ZERO_FIRST_IGNITION）计算初速度与每帧位移（60Hz 固定步长 `dt = 1f/60f`）。
5. 出大气圈移除：块体中任一方块 `y >= 12.0f` 时移除并抛出 `LaunchedEvent`。
6. 编写 JUnit 单元测试覆盖：列内拖拽合法/非法拦截、横纵三消打包、Hevendor 瞬消、Gravitas 零首推、Mekks 等速 7 格上升。

完成后运行 `./gradlew testDebugUnitTest` 确认全部通过。
```

---

## M3：高阶手感机制（二次点火、空中对接、阶梯跳、还原、计分与 Nova）

```text
【阶段目标：M3 - 原版核心手感机制、计分系统与胜负判定】
在 M2 引擎基础上补齐《Meteos》最核心的爽感机制：
1. 二次点火（Secondary Ignition）：支持在空中块体内部、以及块体落地后燃渣未还原的缓冲期内再次触发三消；严格实现【整体推进 vs 裂变分离】（距离底部燃渣 <= 1 格整体加速，>= 2 格裂变出新块体）。
2. 空中对接（Air Dock）：下方上升块体撞击上方浮空块体底面时合并为一个统一 `FloatingStack`，传递动量并触发 `+400` 分事件。
3. 阶梯跳（Step Jump）：支持空中块体落地瞬间与相邻列形成横向三消并合并起飞。
4. 燃渣还原（Reversion）：仅对 `GROUNDED` 状态的 `BURNT` 方块倒计时，归零后随机还原为当前星球合法元素；还原时间随对局时间按公式衰减。
5. 计分系统：严格按 `game_design.md` 第 6 章实现（点火 `N×100×min(chain,10)`、Air Dock `+400`、普通出圈 `+20`、燃渣出圈 `+10`、连续发射 1~50 / 51~120 / 121+ 阶梯奖、360+ 奖励 `+5000`、Screen Clear `W×1000`、分数上限 `9,999,995`）。
6. 大气圈红线与 Nova 判定：某列非上升堆叠 `>= 12` 行时启动宽限期倒计时，归零触发 Game Over；若及时压回安全线则重置宽限期并抛出 `DangerRecoveredEvent`。
7. 补充 JUnit 单元测试覆盖二次点火、裂变、空中对接合并、燃渣还原、计分倍率上限与 Nova 触发。

完成后运行 `./gradlew testDebugUnitTest` 验证。
```

---

## M4：60FPS Canvas 渲染层与移动端精准触控

```text
【阶段目标：M4 - SurfaceView 独立线程渲染与列内精准触控】
在 `com.example.meteorush.render` 中实现渲染与交互：
1. `GameSurfaceView`：独立游戏主循环线程（Fixed Timestep 60Hz 物理更新 + 插值渲染），处理好 `surfaceCreated` / `surfaceDestroyed` 与 Activity 生命周期暂停恢复，杜绝线程泄漏与 ANR。
2. `BoardRenderer`：根据星球列宽 `7~11` 自适应计算格子像素尺寸并居中绘制；绘制星球主题渐变背景、10 种元素色盲友好几何纹理、烧焦方块裂纹质感、上升块体火焰尾迹粒子、顶部大气圈红线与危险列红光闪烁预警、连击 `xN` 与飘字得分。
3. `TouchController`：实现丝滑的列内上下拖拽——手指按下锁定目标 `col` 与目标方块 `uid`，手指上下移动超过阈值即逐格平滑交换（严禁横向跨列）；被拖方块轻微放大并高亮所在列轨道，避免手指遮挡视野；提供按住式 Time Accelerator 加速区。
4. 先在 `MainActivity` 中直接挂载一个可试玩的 Geolyte 测试局，确保运行后即可在手机/模拟器上流畅拖拽、点火、发射。

完成后运行 `./gradlew assembleDebug` 验证构建通过。
```

---

## M5：双游戏模式、双轴干扰系统与解锁进度

```text
【阶段目标：M5 - 故事模式、无尽模式与 DIFFICULTY / CPU LEVEL 双轴系统】
1. 实现 `GarbageSpawner`：按 `CPU LEVEL (1~5)` 周期性发出顶部空投预警并向随机列投放攻击灰块（Lv1 完全关闭，不掉落任何灰块）。
2. 实现 `StoryRouteGenerator`（故事模式 5 关）：
   - 战前所选母星不出现在本局 5 关中；
   - 第 1 关从其余 4 颗初始星中随机抽 1 颗；
   - 第 2~4 关抽 3 颗，且至少包含 2 颗当前未解锁特色星；
   - 第 5 关固定 Boss 星 Meteo；
   - 每一关实时切换棋盘的 `PlanetConfig`；通关后解锁途中遇到的未解锁星球，首次通关必解锁 Meteo。
3. 实现 `EndlessController`（自定义无尽模式）：全程使用所选母星物理规则，支持自由调节 `DIFFICULTY 1~5` 与 `CPU LEVEL 1~5`，按星球+难度记录最高分。
4. 补充单元测试验证故事模式 5 关选星约束（母星回避、至少 2 颗未解锁星、第 5 关必为 Meteo）与解锁持久化逻辑。
```

---

## M6：完整 UI 页面、音效触觉与课程埋点统计

```text
【阶段目标：M6 - 菜单/图鉴/结算 UI、连击音阶音效、触觉反馈与埋点采集】
1. 完善 UI 页面流：主菜单 -> 模式选择（故事/无尽）-> 星球选择与参数预览卡片（展示列宽、重力、纵/横推力条、解锁状态）-> 难度/干扰滑块 -> 战斗 HUD -> 暂停弹窗 -> 过关/结算与新星球解锁动画。
2. 实现 `AudioManager`：使用 `SoundPool` 播放点击、拖拽、点火、出圈、空中对接、警报音效；连击点火时按连击阶数动态提升 `rate`（音阶攀升）；配合轻量 `Vibrator` 触觉反馈（支持设置关闭）。
3. 实现 `AnalyticsLogger`：按 `game_design.md` 第 11.3 节记录关键用户体验事件（`session_start`, `ignition_triggered`, `batch_launched`, `drag_gesture`, `danger_recovered`, `session_end`）到本地 JSONL 文件，并在设置页提供“查看统计摘要/导出埋点日志”入口，方便课程答辩制作数据图表。
```

---

## M7：星球手感调优、压力测试与 APK 打包交付

```text
【阶段目标：M7 - 边界压测、手感微调与 Release/Debug APK 验证】
1. 对 15 颗启用星球逐一做自动化模拟测试（各模拟 300 秒高频操作与垃圾块轰炸），排查：方块重叠穿模、空中对接死循环、列表并发修改异常（ConcurrentModificationException）、内存泄漏。
2. 检查帧率稳定性：确保在渲染循环中零对象频繁分配（预分配 `Paint`、`RectF`、粒子对象池），稳定 60FPS。
3. 执行完整 `./gradlew testDebugUnitTest assembleDebug`，确认零编译错误、零测试失败，输出 APK 路径与自测报告。
```

---

## AI 最容易犯的 10 个错误（排雷清单）

1. **把《Meteos》写成《开心消消乐》或《俄罗斯方块》**：允许左右横向拖拽方块，或者三消后直接原地销毁消失而不向上发射——这是最致命的跑偏，**必须严格限制列内上下拖拽 + 顶起上方所有方块形成物理块体**。
2. **物理更新与渲染帧率耦合**：直接用 `System.currentTimeMillis()` 的不固定 `deltaTime` 积分位置，导致低帧率卡顿时块体瞬间穿透大气圈或跳过空中对接碰撞判定。必须使用 **固定时间步长（Fixed Timestep `dt = 1/60s`）**。
3. **UI 线程与 SurfaceView 渲染线程竞争同一份可变集合**：`onTouchEvent` 在主线程直接修改 `blocks` / `activeStacks`，导致渲染线程抛出 `ConcurrentModificationException` 闪退。必须通过**线程安全输入队列（`ConcurrentLinkedQueue<InputCommand>`）**在逻辑帧开头统一消费。
4. **在 `onDraw()` 中频繁 `new Paint()` / `new RectF()` / `String.format()`**：每帧 60 次分配对象会迅速触发 Android GC 掉帧卡顿。所有绘制对象必须提前复用或池化。
5. **忽略“空中块体与地面高度对齐”的浮点精度误差**：导致块体落地时出现 0.01 格抖动、永远无法判定 `GROUNDED`，或两块体擦肩而过无法触发 `Air Dock`。必须使用明确的容差阈值（`EPSILON = 0.05f`）并在落地时吸附对齐整数行。
6. **二次点火写死成“所有连消都推整块”或“所有连消都裂变”**：忘记区分“紧贴燃渣底座（整体加速）”与“块体中上部（裂变分离）”，导致原版最具策略性的控块手感丧失。
7. **烧焦方块在空中就开始倒计时还原**：原版规则明确要求**烧焦方块仅在落地静止后才开始还原倒计时**，浮空期间必须保持烧焦状态作为推进底座。
8. **开局铺底直接触发连锁三消**：忘记做 Anti-Pre-Match 校验，玩家还没碰屏幕，开局 0 秒就自己起飞一堆方块。
9. **把所有星球做成“只换背景图不换物理参数”的换皮**：只改了 `gravity` 却没实现 `PhysicsMode`（如 Gravitas 首推为 0、Hevendor 瞬消、Forte 纵消无限、Mekks 等速 7 格），导致 15 颗星球玩起来完全一样。
10. **偷偷加回道具方块或写死单列宽度 9**：无视“去除道具方块”的要求，或把渲染坐标写死为 `9` 列，导致切换到 Firim（7 列）、Bavoom（10 列）、Meteo（11 列）时越界崩溃或画面裁切。

---

## 开发禁区清单（Do Not Cross）

* ❌ **严禁**在 `engine/` 包中引入任何 `android.*` 依赖。
* ❌ **严禁**实现任何道具方块（Bomb、Rocket、Eraser 等）或多人联机网络代码。
* ❌ **严禁**允许玩家左右横向拖动方块，或拖动正在顶部自由落体的方块。
* ❌ **严禁**跳过 Step 0 直接大规模生成全套代码，或在一个里程碑里同时魔改不相关模块。
* ❌ **严禁**在未运行 `./gradlew testDebugUnitTest` / `assembleDebug` 验证的情况下宣称“代码已完成”。
* ❌ **严禁**硬编码星球数值散落在 `if/else` 中；所有星球参数必须由 `assets/planets.json` 驱动。
