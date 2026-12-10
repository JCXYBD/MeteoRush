# MeteoRush

**MeteoRush** 是一款面向 Android 平台的原生休闲益智游戏，灵感并核心复刻自 2005 年 NDS 经典名作 **《Meteos（陨石大作战）》**（樱井政博游戏设计 / 水口哲也制作）。

本项目为大学生 Android 原生开发课程期末大作业，使用 **Kotlin + Android 原生 SurfaceView / Canvas 2D** 构建，聚焦于高还原度的“列内上下拖拽 + 三消火箭发射 + 物理星球差异化”核心手感。

---

## 文档索引

| 文档 | 说明 |
| :--- | :--- |
| [`game_design.md`](./game_design.md) | **主设计文档**：包含原版《Meteos》完整玩法规则、操作约束、二次点火/空中对接/阶梯跳机制、参数化物理公式、**全部 32 颗星球中/日/英档案与权重数值**、计分表、双轴难度曲线、Kotlin 数据结构、伪代码与埋点规范。 |
| [`ai_coding_prompt.md`](./ai_coding_prompt.md) | **AI 编程分阶段提示词**：供 Trae / Cherry Studio 使用的 Step 0 + M1~M7 渐进式开发提示词，附“AI 最容易犯的 10 个错误”与开发禁区清单。 |

---

## 核心设计思路

1. **为什么选择《Meteos》作为复刻标的（选品理由）**：
   * **独特的“反重力三消”机制**：区别于传统消除游戏“匹配即消失”，《Meteos》将三消转化为**火箭点火推进**，被点燃的方块托举上方所有方块冲出大气圈，结合二次点火、空中对接与阶梯跳，爽点密集且极具物理节奏感。
   * **天然契合手机竖屏触控**：原版为 NDS 触控笔设计，“单列上下滑动”在现代智能手机单手拇指操作下依然直观精准。
   * **配置驱动的高复用关卡设计**：每颗星球本质上是一套独立的物理与掉率配置（列宽 `7~11`、重力、纵/横推力、特殊运动模型），无需为每关写死脚本即可呈现截然不同的关卡体验。
2. **面向移动端的精简与聚焦**：
   * **去除道具方块与复杂合成室/联机对战**，提纯单人核心体验。
   * **双游戏模式**：**故事模式**（5 关直行路线，动态切换星球物理并解锁新星，终关挑战 Boss 星 `Meteo`）+ **自定义无尽模式**（自选母星冲刺高分）。
   * **双轴独立难度**：`DIFFICULTY (1~5)` 控制环境掉落压力，`CPU LEVEL (1~5)` 控制垃圾灰块空投干扰（Lv1 为零干扰纯享模式）。
   * **精选 15 颗星球首发（底层内置全 32 星数据）**：5 颗初始星（Geolyte / Firim / Oleana / Anasaze / Grannest）+ 9 颗机制差异极大的特色星（如零首推超重星 Gravitas、瞬消星 Hevendor、纵消无限星 Forte、等速星 Mekks 等）+ 最终 Boss 星 Meteo。
3. **课程大作业专项支持**：
   * 内置轻量级本地体验埋点（`AnalyticsLogger`），采集二次点火率、有效拖拽转化率、绝境红线翻盘次数与单局时长，直接支撑答辩 PPT 中的“用户体验与量化指标”分析。

---

## 技术选型与当前工程环境

基于已初始化的 Android Studio 工程（已核验 `app/build.gradle.kts` 与 `gradle/libs.versions.toml`）：

* **开发语言**：Kotlin（JVM 11 目标字节码）
* **构建环境**：Gradle 9.5 / Android Gradle Plugin `9.3.0` / `compileSdk = 37` / `minSdk = 29`（Android 10+）
* **渲染方案**：Android 原生 `SurfaceView` + 独立 60FPS `Canvas` 2D 渲染线程（轻量零外部引擎依赖，完全可控的物理帧步长与低延迟触控）
* **音频与反馈**：Android `SoundPool`（支持连击音阶 `rate` 动态爬升）+ `Vibrator` 触觉反馈
* **数据与持久化**：`assets/planets.json` 配置表驱动 + `SharedPreferences` 轻量本地存档 + 本地 JSONL 埋点日志
* **测试框架**：JUnit 4（核心 `engine/` 层纯 Kotlin，脱离 Android 设备即可毫秒级运行物理与规则回归测试）

---

## 规划工程结构

```text
MeteoRush/
├── README.md                                 # 项目说明与文档索引
├── game_design.md                            # 《Meteos》全量复刻主设计文档（32 星数据与物理规格）
├── ai_coding_prompt.md                       # AI 分阶段开发提示词与排雷清单
└── app/src/main/
    ├── assets/
    │   └── planets.json                      # 32 颗星球配置表（标记 MeteoRush 15 颗启用星）
    ├── java/com/example/meteorush/
    │   ├── MainActivity.kt                   # 主入口与页面导航
    │   ├── engine/                           # [纯 Kotlin，无 android.* 依赖]
    │   │   ├── model/                        # PlanetConfig, MeteoBlock, FloatingStack, BoardState
    │   │   ├── physics/                      # 60Hz 物理引擎、5 种 PhysicsMode、Air Dock 合并与裂变
    │   │   ├── rules/                        # 三消检测、燃渣还原、计分表、Nova 判定、垃圾块生成
    │   │   └── mode/                         # 故事模式 5 关选星器、无尽模式控制器
    │   ├── data/                             # PlanetRepository, SaveRepository
    │   ├── render/                           # GameSurfaceView, BoardRenderer, ParticleSystem, TouchController
    │   ├── audio/                            # SoundPool 连击音阶音效与震动反馈
    │   ├── analytics/                        # 本地用户体验埋点采集与导出
    │   └── ui/                               # 主菜单、星球选择与图鉴、HUD、暂停与结算界面
    └── res/                                  # 主题配色、布局与字符串资源
```

---

## 下一步（Next Steps）

1. **初始化 Git 版本管理**：在 `E:\Android project\MeteoRush` 执行 `git init` 并关联 GitHub / Gitee 远程仓库，按里程碑建立分支规范（`main` + `feat/m1-models`、`feat/m2-physics` 等），顺带沉淀课程答辩所需的“版本管理”页面素材。
2. **执行 Step 0 规划审核**：打开 `ai_coding_prompt.md`，将 **Step 0** 提示词发给 Trae / Cherry Studio，确认文件清单与接口契约。
3. **按 M1 → M7 逐阶段实现并验证**：每完成一个里程碑，运行 `./gradlew testDebugUnitTest` / `./gradlew assembleDebug` 验证并做一次清晰的 `git commit`。
4. **记录 Token 消耗与答辩数据**：在各里程碑开发过程中同步记录所用 AI 模型与 Token/费用开销，并在 M6 完成后收集实机试玩埋点数据，用于期末答辩 PPT。
