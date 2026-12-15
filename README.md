# MeteoRush

**MeteoRush** 是一款面向 Android 平台的原生休闲益智游戏，灵感并核心复刻自 2005 年 NDS 经典名作 **《Meteos（陨石大作战）》**（樱井政博游戏设计 / 水口哲也制作）。

本项目为大学生 Android 原生开发课程期末大作业，使用 **Kotlin + Android 原生 SurfaceView / Canvas 2D** 构建，聚焦于高还原度的“列内上下拖拽 + 三消火箭发射 + 物理星球差异化”核心手感。

- **当前版本**：`v0.2.0`
- **当前阶段**：M1 ~ M7 全部里程碑已完成，并完成了物理数值、保底升力与重力速度曲线专项优化（33 项本地单元测试全部通过）

---

## 文档索引

| 文档 | 说明 |
| :--- | :--- |
| [`game_design.md`](./game_design.md) | **主设计文档**：包含原版《Meteos》完整玩法规则、操作约束、二次点火/空中对接/阶梯跳机制、参数化物理公式、全部 32 颗星球中/日/英档案与权重数值、计分表、双轴难度曲线、Kotlin 数据结构与埋点规范。 |
| [`ai_coding_prompt.md`](./ai_coding_prompt.md) | **AI 编程分阶段提示词**：Step 0 + M1 ~ M7 渐进式开发提示词、接口契约与排雷清单。 |

---

## 版本进度与现阶段成果（v0.2.0）

### 1. 已完成里程碑（M1 ~ M7）

| 里程碑 | 核心交付内容 |
| :--- | :--- |
| **M1 数据模型与配置** | 完成 `engine/model` 纯 Kotlin 核心契约、32 颗星球配置表（`assets/planets.json`，首发启用 15 颗特色星）、`PlanetJsonParser` / `PlanetRepository` 与 `SaveRepository` 本地存档。 |
| **M2 物理与点火核心** | 实现 60Hz 固定步长 `PhysicsEngine`、5 种星球物理模式（标准、等速直线、定时推进、瞬消、混合切换）、`IgnitionResolver` 推力解算与 `StackMerger` 空中对接/合并/裂变。 |
| **M3 规则、计分与生成** | 实现 `MatchDetector`（横/纵 3~5 消）、`ReversionSystem`（燃渣还原）、`ScoreEngine`（连击/空中二次点火计分）、`NovaJudge`（顶线红线判定）与 `BlockSpawner` / `GarbageSpawner`。 |
| **M4 渲染与触控交互** | 实现 `GameSurfaceView` 60FPS 独立渲染循环、`BoardViewport` 自适应布局、`BoardRenderer` 棋盘绘制、`ParticleSystem` 粒子系统与 `TouchController` 列内上下拖拽手势。 |
| **M5 模式与页面流程** | 实现 `StoryModeController` / `StoryRouteGenerator`（5 关故事路线 + Boss 星 `Meteo`）、`EndlessController` 无尽模式，及主菜单、开局配置、游戏 HUD、星球图鉴等完整 Fragment 导航。 |
| **M6 音效、震动与埋点** | 实现 `SoundWaveGenerator` 程序化波形合成、`AudioManager` 连击音阶反馈、`HapticManager` 震动反馈与 `AnalyticsLogger` 本地 JSONL 体验埋点。 |
| **M7 压力测试与稳定性** | 完成 UI 触控与引擎循环并发压力测试（`StressTestM7`）及全模块单元测试回归。 |

### 2. v0.2.0 物理数值与手感专项优化

在 M1 ~ M7 功能闭环基础上，针对实机试玩反馈对物理引擎进行了专项调优，核心原则为**“统一基准量 + 保留星球差异化体验”**：

1. **升力“基准量 + 上下浮动 + 保底上升 6 格”模型**（`IgnitionResolver.kt`）：
   * 标准模式下以 `BASE_THRUST_VELOCITY = 7.2f`、`BASE_POWER_RATING = 6.0f` 为基准，按星球纵/横推力评分上下浮动（步进 `0.80f`），并结合连击倍率、底行加成、消块数量与负重系数计算初速度。
   * **保底上升 6 格**：当升力低于重力但处于有效触发区间（`rawVelocity >= 0.50f * gravity`）时，初速度保底不低于 `sqrt(2 * gravity * 6.0)`，解决升力略低于重力时抬不动以及临界点速度断崖问题；当处于高重力星首消（如 `Bavoom`）或重压堆叠（如 12 块）导致升力低于阈值时不触发保底，完整保留星球与负重差异。
   * **首燃高度约束**：常规三消首燃上限与 6 格保底对齐（`MAX_FIRST_IGNITION_RISE_RATIO = 0.50f`），4/5 消及空中二次点火可突破上限冲出大气圈。
2. **浮空降速“基准量 + 上下浮动”模型**（`PhysicsEngine.kt`）：
   * 以 `BASE_STACK_FALL_SPEED = 0.95f` 为基准，综合星球重力（基准 `9.5f`）与下落评级（基准 `6.0f`）在 `[0.45, 1.95]` 格/秒范围内浮动，显著慢于正常下落方块，为玩家留出充足的空中二次点火与对接操作窗口。
3. **重力环境速度曲线**（`PhysicsEngine.kt`、`BlockSpawner.kt`、`GarbageSpawner.kt`）：
   * 使用梯形积分（Velocity Verlet）保证位移平滑。
   * 上升接近顶点时加入微滞空（Apex Hang）与平滑过顶切入下落；下落阶段引入二次空气阻力曲线与超速指数阻尼制动。
   * 正常下落方块与垃圾方块分别从 `25%` / `35%` 目标初速按重力曲线自然加速至当前难度终端速度。
   * 特殊星球保留专属手感：等速直线星顶部最后 `1.2` 格平滑缓出；定时推进星采用面积归一化的缓入-巡航-缓出推力包络。
4. **开发期全星球解锁**（`SaveRepository.kt`）：
   * 当前开发版本开启 `DEV_UNLOCK_ALL_PLANETS = true`，可直接体验全部 15 颗首发启用星球。
5. **全星物理模拟测试**（`PhysicsSimulationTest.kt`）：
   * 覆盖 15 颗启用星球的起飞高度、重压堆叠、保底上升、顶点与下落速度曲线平滑性断言，确保后续调参有量化回归依据。

---

## 核心设计思路

1. **反重力三消核心机制**：将传统三消转化为“火箭点火推进”，被点燃的方块托举上方堆叠冲出大气圈，配合空中二次点火、空中对接（Air Dock）与阶梯跳（Step Jump）形成高密度操作节奏。
2. **移动端单手竖屏适配**：还原 NDS 触控笔“单列上下滑动”直觉操作，去除道具方块与复杂合成室/联机对战，聚焦单人高爽感闭环。
3. **配置驱动的星球差异化**：首发启用 15 颗特色星球（底层保留全 32 星配置），通过列宽 `7~11`、重力、纵/横推力、连击曲线与 5 种物理模式组合出截然不同的通关策略。
4. **双模式与双轴难度**：故事模式（5 关路线 + Boss 星 `Meteo`）+ 自定义无尽模式；`DIFFICULTY (1~5)` 控制掉落压力，`CPU LEVEL (1~5)` 控制垃圾灰块空投干扰（Lv1 为零干扰模式）。
5. **课程大作业量化分析支持**：内置 `AnalyticsLogger` 采集二次点火率、有效拖拽转化率、绝境红线翻盘次数与单局时长等本地指标，支撑答辩数据分析。

---

## 技术选型与工程环境

基于当前项目配置（`app/build.gradle.kts`）：

* **开发语言**：Kotlin（JVM 11 目标字节码）
* **构建环境**：Gradle 9.5 / Android Gradle Plugin `9.3.0` / `compileSdk = 37` / `targetSdk = 37` / `minSdk = 29`（Android 10+）
* **渲染方案**：Android 原生 `SurfaceView` + 独立 60FPS `Canvas` 2D 渲染线程（零外部游戏引擎依赖，物理帧步长可控、触控低延迟）
* **音频与反馈**：程序化波形生成（`SoundWaveGenerator`）+ Android `SoundPool`（连击音阶爬升）+ `Vibrator` 触觉反馈
* **数据与持久化**：`Gson` 解析 `assets/planets.json` + `SharedPreferences` 轻量存档 + 本地 JSONL 埋点日志
* **测试框架**：JUnit 4（核心 `engine/` 层纯 Kotlin，无 `android.*` 依赖，可在 JVM 上毫秒级运行完整物理与规则回归测试）

---

## 当前工程结构

```text
MeteoRush/
├── README.md                                 # 项目说明、当前版本进度与构建指南
├── game_design.md                            # 《Meteos》全量复刻主设计文档（32 星数据与物理规格）
├── ai_coding_prompt.md                       # AI 分阶段开发提示词与排雷清单
└── app/src/
    ├── main/
    │   ├── assets/
    │   │   └── planets.json                  # 32 颗星球配置表（标记 15 颗启用星）
    │   ├── java/com/example/meteorush/
    │   │   ├── MainActivity.kt               # 主入口与导航宿主
    │   │   ├── engine/                       # [纯 Kotlin，无 android.* 依赖]
    │   │   │   ├── GameEngine.kt             # 核心游戏循环与状态调度
    │   │   │   ├── model/                    # PlanetConfig, BoardModels, MeteoTypes, ScoreState, GameContract
    │   │   │   ├── physics/                  # PhysicsEngine, IgnitionResolver, StackMerger
    │   │   │   ├── rules/                    # MatchDetector, ReversionSystem, ScoreEngine, NovaJudge, BlockSpawner, GarbageSpawner
    │   │   │   └── mode/                     # StoryModeController, StoryRouteGenerator, EndlessController, StageObjective
    │   │   ├── data/                         # PlanetJsonParser, PlanetRepository, SaveRepository
    │   │   ├── render/                       # GameSurfaceView, BoardViewport, BoardRenderer, ParticleSystem, TouchController
    │   │   ├── audio/                        # AudioManager, SoundWaveGenerator, HapticManager
    │   │   ├── analytics/                    # AnalyticsLogger
    │   │   └── ui/                           # AppHost, MenuFragment, SetupFragment, GameFragment, PlanetCodexFragment
    │   └── res/                              # 布局（activity_main / fragment_*）、主题配色与字符串资源
    └── test/java/com/example/meteorush/      # JUnit 4 单元测试（共 33 项）
        ├── PlanetCatalogTest.kt              # 星球配置表校验
        ├── SaveRepositoryTest.kt             # 存档与解锁逻辑测试
        ├── EngineM2Test.kt                   # M2 物理与点火测试
        ├── EngineM3Test.kt                   # M3 消除、燃渣与计分测试
        ├── RenderViewportTest.kt             # M4 视口与坐标换算测试
        ├── EngineM5Test.kt                   # M5 故事/无尽模式测试
        ├── AnalyticsM6Test.kt                # M6 埋点采集测试
        ├── StressTestM7.kt                   # M7 并发压力测试
        └── PhysicsSimulationTest.kt          # 15 星物理起飞模拟与速度曲线回归测试
```

---

## 构建与测试

在项目根目录（Windows PowerShell）执行：

```powershell
# 运行全部本地单元测试（含 15 星物理模拟与并发压测）
.\gradlew.bat :app:testDebugUnitTest --rerun-tasks

# 构建 Debug APK
.\gradlew.bat :app:assembleDebug
```

---

## 核心数值调参速查

如需在后续试玩中微调物理手感，可直接调整以下核心常量，修改后运行 `PhysicsSimulationTest` 查看 15 星模拟报表：

| 调参目标 | 文件位置 | 关键常量 |
| :--- | :--- | :--- |
| 升力基准量与浮动幅度 | `engine/physics/IgnitionResolver.kt` | `BASE_THRUST_VELOCITY = 7.2f`、`POWER_FLUCTUATION_STEP = 0.80f` |
| 保底上升触发阈值与格数 | `engine/physics/IgnitionResolver.kt` | `MIN_GUARANTEED_RISE_LIFT_RATIO = 0.50f`、`GUARANTEED_MIN_RISE_CELLS = 6.0f` |
| 首燃最大上升比例 | `engine/physics/IgnitionResolver.kt` | `MAX_FIRST_IGNITION_RISE_RATIO = 0.50f` |
| 浮空块体基准降速与浮动 | `engine/physics/PhysicsEngine.kt` | `BASE_STACK_FALL_SPEED = 0.95f`、`STACK_FALL_FLUCTUATION_RANGE = 0.55f` |

---

## 后续计划（Roadmap）

1. **真机手感微调**：结合实机试玩反馈，按需微调保底触发阈值、速度曲线与双轴难度节奏。
2. **美术与视觉升级**：当前方块、背景与特效由 `BoardRenderer.kt` 与 `ParticleSystem.kt` 程序化绘制，后续可替换为定制贴图、星球主题视觉与更丰富的发射特效。
3. **实机埋点与答辩材料**：采集多局实机 JSONL 埋点数据，整理用户体验量化指标用于课程答辩。
4. **正式版收尾**：发布前关闭 `SaveRepository.kt` 中的 `DEV_UNLOCK_ALL_PLANETS` 开发解锁开关，并同步更新 `app/build.gradle.kts` 的 `versionName`。
