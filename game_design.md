# 《Meteos（陨石大作战）》复刻与《MeteoRush》主设计文档

> **文档定位**：本文档为复刻经典 NDS 益智动作游戏 **《Meteos》**（2005，Q Entertainment / 樱井政博游戏设计 / 水口哲也制作）以及打造 Android 原生单人精简版 **《MeteoRush》** 的**唯一规范与数值真相来源（Single Source of Truth）**。
> **核心裁切说明**：本项目**明确去除原版全部道具方块（Items）设定**，同时去除多人联机对战与复杂素材合成室，聚焦“列内拖拽 + 点火火箭发射 + 星球物理差异化”的核心单人手感与双模式体验。

---

## 1. 资料来源核验与信息提取摘要

在制定本设计文档前，已对参考资料中的所有网页链接进行了逐一访问核验：

| 资料链接 | 核验状态 | 实际提取到的核心数据 |
| :--- | :---: | :--- |
| **Metamo Ark Wikia - Meteos 主条目** (`metamo-ark.fandom.com`) | ✅ 正常访问 | 原版 6 大模式定义、32 星球体系、数值上限（分数上限 `9,999,995`、单局发射显示上限 `9,999`、时间上限 `99:59.99`）。 |
| **Metamo Ark Wikia - Scoring 得分系统** (`metamo-ark.fandom.com`) | ✅ 正常访问 | 完整 5 大计分维度：点火分 `N×100`、连击倍率最高 `10x`、Air Dock `+400`、发射出圈分（普通 `20` / 燃渣 `10` / 稀有 `10,000`）、连续发射阶梯奖（1~50 `+10`、51~120 `+20`、121+ `+30`）、`360+` 发射奖 `+5,000`、清屏 `列数×1000`、Star Trip 难度与续关奖惩。 |
| **GameSpot - Meteos Walkthrough** (`gamespot.com`) | ✅ 正常访问 | 32 颗星球 + Metamo Ark 彩蛋关的重力等级（None / Very Low / Low / Medium / High / Very High）、列宽、二次点火（整体推进 vs 裂变分离）、空中对接（Linked Fusions）、弹射（Flinging）操作与策略详解。 |
| **日文 Wikipedia - メテオス** (`ja.wikipedia.org`) | ✅ 正常访问 | **最高密度原版数值源**：全部 32 颗星球 + Metamo Ark 的日/英/美/欧四版本名称对照、列宽、纵/横点火力数值、10 种元素方块生成权重百分比、开局防消填充块、特殊物理机制（等速直线、3 秒缓升、零首推、瞬消与七贤化、加速键反转等）及燃渣还原/灭亡宽限期特征。 |
| **Newwise 任天堂掌机区讨论帖** (`bbs.newwise.com`) | ✅ 正常访问 | 中文常用译名（《陨石大作战》）、菜单结构对照、12×N 棋盘尺寸佐证及多颗星球的中文特性描述。 |
| **StrategyWiki / GameFAQs / atwiki / wikiwiki.jp** | ⚠️ 反爬拦截 | 触发 Cloudflare / Bot 人机验证（浏览器手动可打开），相关缺失细则已由上述 5 个可直连权威源交叉印证补齐（详见第 5 章全量 32 星表）。 |
| **IGN Guide / General FAQ** (`ign.com`) | 以实际核验为准 | 见交付说明中的实时核验结果；二次点火缓冲期与 Step Jump 机制已由 GameSpot 与日文 Wikipedia 交叉核实固化。 |

---

## 2. 核心玩法规则与操作约束

### 2.1 棋盘规格与基本元素
* **棋盘高度（大气圈红线）**：标准高度统一为 **12 行**（`row = 0` 为最底行地表，`row = 11` 为最顶行，顶部边界 `y = 12.0` 为**大气圈溢出红线 / Atmosphere Line**）。
  * *注：仅原版制作人表彩蛋关 Metamo Ark 为 23 行微型网格，常规 32 颗星球均为 12 行。*
* **棋盘宽度（Field Width）**：随当前星球实时动态变化，范围为 **7 ~ 11 列**（`7, 8, 9, 10, 11`）。
* **常规元素方块（10 种，不含道具方块）**：
  1. `AIR`（空气 — 浅蓝/云纹）
  2. `FIRE`（火炎 — 赤红/火焰纹）
  3. `WATER`（水源 — 深蓝/水滴纹）
  4. `SOIL`（大地 — 棕褐/岩层纹）
  5. `IRON`（钢铁 — 银灰/金属铆钉纹）
  6. `ZAP`（电气 — 明黄/闪电纹）
  7. `HERB`（植物 — 翠绿/叶片纹）
  8. `ZOO`（生物 — 粉紫/兽爪或细胞纹）
  9. `GLOW`（光 — 亮白金/星芒纹）
  10. `DARK`（闇 — 暗紫黑/漩涡纹）
  * **无障碍与色盲友好设计**：每种元素必须同时具备高对比色相 + 独特几何中心图标，确保高速移动下零误判。
* **烧焦方块 / 燃渣（`BURNT` / Incinerated Meteo）**：
  * **来源 1**：触发三消点火的方块自身立即碳化为暗灰裂纹的烧焦方块，作为该块体的火箭推进底座。
  * **来源 2**：系统按 `CPU LEVEL` 空投的“攻击灰块”，落地后直接作为烧焦方块压在堆叠顶面。
  * **特性**：烧焦方块**无法参与三消匹配**，只能依靠下方或邻列的新点火连带托举发射出大气圈，或等其**落地静止**一定时间后**还原（Reversion）**为当前星球可掉落的随机常规元素。
* **已移除要素**：本项目**不包含任何道具方块（Items）**（如 Bomb、Rocket、Eraser、Smart Bomb、Weight 等），也不包含稀有金属收集与合成室；原版稀有块（Soul/Time）不在 MeteoRush 中掉落。

### 2.2 拖拽操作约束（核心手感红线）
1. **严格列内垂直移动（Vertical-Only Drag）**：
   * 玩家按下并拖动任意一个**已着陆（`GROUNDED`）**或**处于空中块体内部（`IN_STACK`）**的方块时，**只能在同一列内向上或向下交换相邻方块**。
   * **绝对禁止左右横向拖拽**（任何水平方向手指偏移必须被锁定/忽略，防止手滑误换列）。
2. **禁止拖拽的状态**：
   * 正在从屏幕顶部自由下落的未落稳方块（`FALLING`）**不可被选中或拖拽**。
   * 不可将方块拖入空位（真空区）；若向上拖到当前堆叠或空中块体的最顶行之上，则停留在顶行（或达到高速阈值时触发可选的 `Flick` 向上弹射）。
3. **烧焦方块同样可拖拽**：
   * 玩家**可以**在同列内上下拖动 `BURNT` 烧焦方块，借此让出位置凑出横向/纵向三消，或把烧焦方块塞到块体底部充当推进基座。
4. **时间加速器（Time Accelerator / 加速键）**：
   * 屏幕底部设独立按住区域（对应原版 L/R 键），按住时**大幅加快新方块从顶部掉落的频率与速度**（约 `3.0x ~ 4.0x`），供玩家主动快速补充缺失颜色以维持连击；在特殊星球（如 Bavoom、Megadom、Meteo）还会按星球特性影响空中块体下落速度。

### 2.3 胜负与灭亡（Nova / Break）判定
* **危险警告（Redline Warning）**：当任意一列的**静止堆叠（或已下落压紧、不再上升的块体）**高度达到或超过 `12` 行（触及大气圈红线）时，该列进入危险闪烁状态，并启动**灭亡宽限期（Grace Timer）**。
* **宽限期机制**：宽限期基础值由 `DIFFICULTY` 与星球特性共同决定（标准 `1.5s ~ 3.5s`，Globin 开局可达 `8.0s`）。在宽限期归零前，只要玩家成功点火将该列顶起或消除使其脱离危险线，宽限期立刻解除并重置（可作为“绝境翻盘”体验埋点）。
* **星球灭亡（Nova / Game Over）**：若任一列宽限期倒计时归零，该列引爆发生 **Planet Nova**，判定本局失败。
* **开局防自带消除（Anti-Pre-Match）**：每局开始生成初始 3~4 行底部堆叠时，必须校验并消除任何初始横/纵 3 连，防止开局 0 秒自动点火。

---

## 3. 原版核心进阶手感机制

《Meteos》区别于普通三消游戏的灵魂，完全建立在以下五大机制的联动上：

### 3.1 首次点火与火箭升空（Primary Ignition & Launch）
* 当**同色常规方块**在横向或纵向形成 **≥ 3 连**时，立即触发点火：
  * **横向点火（Horizontal, 3+ 列）**：匹配行变为 `BURNT` 并充当推力底座，将**这 3+ 列中位于匹配行正上方的全部方块**打包为一个刚性连体结构——**空中块体（`FloatingStack` / カタマリ）**，整体向上推进。
  * **纵向点火（Vertical, 1 列 3+ 块）**：该列匹配块变为 `BURNT`，连同该列正上方所有方块打包为单列 `FloatingStack` 向上推进。多数星球纵向推力强于横向（如 Geolyte 纵 8 / 横 5、Forte 纵 ∞ / 横 2），但过度纵消易留下难以处理的“边列孤柱”。
* **出大气圈（Escape Atmosphere）**：当 `FloatingStack` 中的方块顶部/中心越过 `y = 12.0` 边界时，该方块从棋盘移除并计入**发射数与得分**；整个块体全部出圈后销毁块体对象。

### 3.2 二次点火与裂变（Secondary Ignition & Stack Splitting）
当一个 `FloatingStack` 上升减速并开始回落时（或刚刚落地、其底部燃渣尚未还原的 **1~3 秒缓冲期内**），玩家可继续对其内部或下方方块进行列内拖拽，再次凑出 ≥ 3 连：
* **情况 A：整体二次点火（Whole-Stack Boost）**：
  * 判定条件：新三消发生在**空中块体底部燃渣的紧邻上方（距离底层燃渣 ≤ 1 格）**，或发生在**刚落地的块体底部燃渣紧邻下方**（尚未还原前）。
  * 效果：不拆分块体，整个块体（含下方燃渣）获得**连击倍率加成**的强劲二次加速（`ignitionCount += 1`），继续携带着更重的整块冲向大气圈！
* **情况 B：块体裂变（Stack Split）**：
  * 判定条件：新三消发生在空中块体的**中上部**（下方与底座燃渣之间间隔 ≥ 2 格未烧焦方块）。
  * 效果：该块体在点火行处一分为二——点火行及其上方全部方块分离为新的上升 `FloatingStack`（继承并递增连击阶数），下方残留部分保持原有下落轨迹继续坠落。

### 3.3 空中对接（Air Dock / Linked Fusion）
* 当玩家在下方点燃一个新块体 `Stack_B`，使其上升过程中**顶部撞击到上方悬空/下落的块体 `Stack_A` 底面**（只要两块体在至少 1 个列坐标 `col` 上重叠且接触）：
  * 两个块体瞬间**焊合（Merge）**为一个更大的跨列统一 `FloatingStack`。
  * 合并后取较高连击阶数与叠加动量，直接奖励 **Air Dock `+400` 分**。
  * 合并后若形成覆盖整屏宽度的巨型块体，可彻底阻挡上方自由落体方块砸穿底盘，为“全屏清零（Screen Clear）”创造绝佳机会。

### 3.4 阶梯跳（Step Jump）
* 在空中块体 `Stack_A` 即将落回地面（或刚落地燃渣未还原）的瞬间，玩家提前在**相邻未起飞的列**排好同色方块，使 `Stack_A` 落下对准行高时自动与相邻列凑成横向 ≥ 3 连。
* 触发后，相邻列连同原块体一并被吸入同一个新上升块体，并享受**二次点火级别的推力与连击倍率**。在 Boggob、Suburbion 等抛物线重重力星球，阶梯跳是核心保命与高分手段。

### 3.5 向上弹射（Meteo Flick，可选高阶动作）
* 快速单指上划某列最顶部的方块（滑动速度超过阈值 `FLICK_VELOCITY_THRESHOLD`），可将该单个方块垂直抛向空中：
  * 若撞入上方下落 `FloatingStack` 的对应列空位，可补齐颜色促成空中二次点火，或为块体提供微弱上升冲量。
  * 若在空中恰好撞击到同色的自由落体方块（`FALLING`），两者直接空中湮灭并奖励 **`+400` 分（Flick Destruction）**。
  * *注：单个被弹射方块即使触顶 `y = 12.0` 也不会出圈，会直接回落。*

---

## 4. 参数化物理引擎公式

为了用**同一套通用物理引擎**高还原模拟全部 32 颗星球的迥异手感，采用基于固定时间步长 `dt = 1 / 60 s`（60Hz）的参数化动力学模型：

### 4.1 坐标与单位体系
* 逻辑坐标单位统一为 **格（Cell）**：
  * `col ∈ [0, gridWidth - 1]`（整数列索引，从左到右）。
  * `y ∈ [0.0, 12.0+]`（浮点垂直高度，`y = 0.0` 为地表底面，`y = 12.0` 为大气圈边界，向上为正）。
* 渲染层根据屏幕宽高与当前 `gridWidth` 自动计算 `cellSizePx = min(boardMaxWidth / gridWidth, boardMaxHeight / 12)`，彻底隔离逻辑物理与屏幕分辨率。

### 4.2 块体有效质量（Effective Mass）
```text
M_eff = N_normal * 1.0 + N_burnt * burntWeightRatio
```
* `N_normal`：块体内常规元素方块数量。
* `N_burnt`：块体内烧焦方块数量。
* `burntWeightRatio`：默认 `0.33`（对应原版燃渣约为普通方块 1/3 重量的设定，在 Cavious 等重量敏感星球上快速制造燃渣可显著减轻重量）。
* 质量衰减系数：
  ```text
  massFactor = 1.0f / (1.0f + massSensitivity * max(0f, M_eff - 3.0f))
  ```
  * 当 `massSensitivity = 0.0f`（如 Grannest、Mekks、Gigagush）时，几乎不受方块数量影响。
  * 当 `massSensitivity` 较高（如 Dawndus、Vubble、Yooj、Cavious）时，背负方块越多，单次抬升高度越低。

### 4.3 推力与速度积分模型（按 `PhysicsMode` 分发）

每颗星球的上升/下落特性由 `PhysicsMode` 枚举驱动：

1. **`STANDARD`（标准重力抛物线型 — 适用于大多数星球）**
   * 点火瞬间计算增量速度 `v0`：
     ```text
     basePower = isHorizontal ? horizontalPower : verticalPower
     chainMult = chainCurve[min(ignitionCount - 1, chainCurve.lastIndex)]
     bottomBonus = (minRow == 0) ? bottomRowBonus : 1.0f
     sizeBonus = 1.0f + 0.15f * (matchedCount - 3)   // 4连/5连额外推力
     v0 = basePower * chainMult * bottomBonus * sizeBonus * massFactor
     vy = max(vy, 0f) + v0
     ```
   * 每帧更新：
     ```text
     vy -= gravity * dt
     effectiveMaxFall = resolveMaxFallSpeed(planet, isTimeAccelPressed)
     if (vy < -effectiveMaxFall) vy = -effectiveMaxFall
     baseY += vy * dt
     ```
2. **`INSTANT_CLEAR`（无重力瞬消型 — Hevendor 专属，及 Luna=Luna / Wuud 后期触发“七贤化”时）**
   * 点火后块体以超高速 `vy = 45.0 cells/s` 穿透上方下落方块瞬间清出大气圈；若单次块体极其庞大（`>= 40` 格），则仅削去上部，残留块体缓降且燃渣立即还原。
3. **`CONSTANT_VELOCITY`（等速直线运动型 — Mekks / Gigagush 专属）**
   * 完全忽略质量，每次点火后以恒定速度 `constRiseSpeed` 精确上升固定格数（**Mekks = 7.0 格**，**Gigagush = 9.0 格**）；达到目标上升高度后立即转为恒定下落速度砸回地面。
4. **`FIXED_DURATION_RISE`（恒定时间缓升型 — Brabbit / Wuud / Luna=Luna 专属）**
   * 点火后启动 `thrustTimer = 3.0f` 秒计时器，期间无论块体多重，均维持微弱向上的稳定缓升速度；计时器耗尽后才按重力回落。
5. **`ZERO_FIRST_IGNITION`（零首推超重型 — Gravitas 专属）**
   * 当 `ignitionCount == 1` 且匹配数 `< 5` 时，`v0 = 0`（原地碳化不离地）；当 `ignitionCount >= 2` 时，触发爆发倍率（等效推力 `8 ~ 10`），瞬间将整个堆叠送上太空。
6. **特殊 `TimeAccelBehavior` 修正**
   * `NORMAL`：按住加速键仅加快顶部新块生成与自由落体速度。
   * `SLOW_STACK_FALL`（**Bavoom**）：按住加速键时，空中块体的回落速度反而降为 `0.35x`。
   * `FAST_STACK_FALL`（**Megadom / Meteo / Starii**）：常态下落极慢，但按住加速键时空中块体下落速度激增至 `2.5x ~ 3.5x`。

### 4.4 燃渣还原时间公式（Reversion）
```text
revertTime(t) = max(minRevertSec, baseRevertSec * (1.0f - revertDecayRate * (t / 300.0f)))
```
* 仅当 `block.type == BURNT && block.state == GROUNDED` 时倒计时递减；浮空（`IN_STACK`）期间倒计时暂停。
* 随着对局时间 `t`（秒）推移，还原时间逐步缩短；特殊星球 **Starii** 对系统空投的攻击灰块落地即瞬间还原（`attackRevertSec = 0.05f`）。

---

## 5. 32 颗星球全量档案与机制参数表

下表完整收录原版《Meteos》**全部 32 颗可玩星球**（附制作人员表彩蛋关 **Metamo Ark**）。
* **`MeteoRush 定位` 说明**：标记 `★初始 (5)`、`★解锁 (9)`、`★Boss (1)` 的共 **15 颗星球**为 MeteoRush 首发启用阵容；其余 17 颗同样写入 `assets/planets.json`（`enabledInMeteoRush = false`），保持 100% 原版完整性与零成本扩展能力。
* **选星策略（为什么挑这 9 颗特色解锁星）**：围绕“列宽全覆盖（7/8/9/10/11）+ 物理机制差异最大化”，精选了 **Freaze**（7 列速还冰星）、**Hevendor**（11 列瞬消）、**Mekks**（7 列等速 7 格）、**Gigagush**（11 列等速 9 格）、**Layazero**（8 列纵消无限）、**Bavoom**（10 列加速键反转）、**Forte**（9 列横粘纵射）、**Gravitas**（10 列零首推超重）、**Luna=Luna**（9 列超低重 3 秒缓升+七贤化）。

### 5.1 32 颗星球名称、译名与核心机制总表

| # | 美版名 (NA) | 日版名 (JP) | 欧版名 (EU) | 中文译名 | MeteoRush 定位 | 列宽 | 重力等级 | 纵/横推力 | 物理模式 | 燃渣还原 | 核心机制与独特怪癖 |
| :-: | :--- | :--- | :--- | :--- | :---: | :-: | :---: | :---: | :---: | :---: | :--- |
| 1 | **Geolyte** | ジオライト | Geolitia | 地质星 / 地球星 | `★初始` | 9 | Low | 8 / 5 | STANDARD | 慢 | 全面均衡的新手基准星；连击增幅平稳，块体下落与还原均较慢。 |
| 2 | **Firim** | ファイアム | Ignius | 烈焰星 / 火炎星 | `★初始` | 7 | Low | 9 / 6 | STANDARD | 中 | 7 列窄盘高爆发，上升加速迅猛，纵消威力极大；后期加速曲线陡峭。 |
| 3 | **Oleana** | オレアナ | Oleana | 海洋星 / 欧莱安娜 | `★初始` | 9 | Low | 4 / 6 | STANDARD | 慢 | 粘滞海洋手感：初推弱、下落极慢，但连续二次点火后加速度越叠越强。 |
| 4 | **Anasaze** | アナサジ | Anasaze | 荒漠星 / 阿纳萨济 | `★初始` | 9 | Medium | 8 / 7 | STANDARD | 慢 | 波动推力：首次点火强，**二次点火反而变弱**，三次以后才再增强；最底行点火优待。 |
| 5 | **Grannest** | グランネスト | Smogor | 机械星 / 格兰内斯特 | `★初始` | 9 | Medium | 6 / 7 | STANDARD | 中 | 恒定稳健型：几乎不受质量影响，连击变化与随时间难度偏移极小。 |
| 6 | **Freaze** | フリーザム | Polaria | 极寒星 / 冰冻星 | `★解锁` | 7 | Medium | 7 / 6 | STANDARD | 快 | 7 列紧凑空间，燃渣落地还原极快；原版防御力第一（受垃圾灰块干扰减免 30%）。 |
| 7 | **Boggob** | ジャゴンボ | Perilia | 丛林星 / 贾贡博 | — | 9 | High | 5 / 4 | STANDARD | 前极慢/后极快 | 强重力抛物线，抬起即迅速回落；前期燃渣还原全星最慢，极易靠落地二次点火与阶梯跳爆发，后期还原骤减。 |
| 8 | **Hevendor** | ヘブンズドア | Hevendor | 天堂之门 / 赫文多 | `★解锁` | 11 | None | 10 / 10 | INSTANT_CLEAR | 瞬 | **无重力瞬消星**：任意三消超高速穿透下落块直接飞出，无法二次点火，拼手速拉 4/5 连（超巨块例外）。 |
| 9 | **Dawndus** | ダウナス | Insomnis | 晨昏星 / 道纳斯 | — | 8 | Medium | 5 / 5 | STANDARD | 慢 | 极度重量敏感：块越轻飞越高，堆高则难抬起，需靠空中不断小消减重；原版最易冲满分星。 |
| 10 | **Megadom** | メガドーム | Megadom | 浮岛星 / 巨穹星 | — | 9 | Low | 7 / 6 | STANDARD | 慢 | 全星最慢块体下落（按加速键变快）；**首次点火最强，后续连击推力反而逐次衰减**。 |
| 11 | **Mekks** | メックス | Mekks | 机甲星 / 梅克斯 | `★解锁` | 7 | High | 定 7 格 | CONSTANT_VEL | 中 | **等速直线上升**：无视重量固定等速升 7 格后直接等速砸落；7 列极易留孤柱，容错低。 |
| 12 | **Gigagush** | ギガントガッシュ | Vortinia | 巨漩星 / 奇加古什 | `★解锁` | 11 | High | 定 9 格 | CONSTANT_VEL | 快 | 11 列超宽+等速直线运动，无视重量固定等速升 9 格；燃渣还原快，节奏紧凑。 |
| 13 | **Layazero** | レイヤーゼロ | Holozero | 零层星 / 全息星 | `★解锁` | 8 | Medium | ∞ / 5 | STANDARD | 快 | 电子全息星：**纵向点火瞬间冲天（∞）**，横向适中；块体下落与还原均极快，高爆发速攻。 |
| 14 | **Bavoom** | ビュウブーム | Bavoom | 暴风星 / 巴布姆 | `★解锁` | 10 | High | 2 / 3 | STANDARD | 中 | **加速键反转**：常规下落极快，但**按住加速键时空中块体下落骤慢**；最底行点火优待。 |
| 15 | **Forte** | フォルテ | Forte | 裂谷星 / 弗尔特 | `★解锁` | 9 | Very Low | ∞ / 2 | STANDARD | 中 | **极端纵横分化**：横向仅微抬用于连接全列，**纵向推力无限（∞）**一击清盘！“横粘纵射”教科书。 |
| 16 | **Jeljel** | ゲルゲル | Magmor | 熔胶星 / 杰尔杰尔 | — | 9 | Low | 1 / 3 | STANDARD | 较快 | 高粘性岩浆星：前 6 次点火几乎抬不动，持续连击到**第 7 次点火起迎来猛烈爆发加速**。 |
| 17 | **Gravitas** | グラビトール | Gravitas | 超重星 / 格拉维塔 | `★解锁` | 10 | Very High | 0 / 0 | ZERO_FIRST | 前慢/后极快 | **零首推超重力星**：首次点火原地碳化不离地（推力 0），**二次点火起纵/横推力暴涨至 8~10** 破空！ |
| 18 | **Brabbit** | ブビット | Aetheria | 迷雾星 / 气雾星 | — | 9 | Low | 6* / 6* | FIXED_DUR | 极快 | 极缓推进但**保证持续上升 3 秒**；极适合按加速键长时间托举囤积全屏大发射，忌落地（落地即还原）。 |
| 19 | **Wiral** | ワイヤロン | Neuralis | 神经星 / 线网星 | — | 9 | Low | 3 / 3 | STANDARD | 中 | 慢热叠层星：首推极弱，越点越快，约第 6 次点火具备全清推力；对局 5 分钟后难度骤升。 |
| 20 | **Luna=Luna** | ルナ=ルナ | Luna=Luna | 双月星 / 露娜双月 | `★解锁` | 9 | Very Low | 6 / 6 | FIXED_DUR | 极快 | 极低重力双月，下落极慢且持续上升近 3 秒、越点越强；**后期触发“七贤化”（推力升满 10 瞬消）**，还原极快。 |
| 21 | **Yooj** | ヒュージィ | Gigantis | 巨云星 / 尤吉 | — | 11 | Low | 6 / 6 | STANDARD | 较快 | 11 列云海星，纵横均衡，重量敏感（越轻越飞）；开局燃渣还原即偏快。 |
| 22 | **Hotted** | ヒートヘッズ | Pyros | 白热星 / 炽热头 | — | 10 | High | 7 / 2 | STANDARD | 中 | **二段尖峰星**：首消横推仅抬 3~4 格，**仅第二次点火纵/横暴增至 8~10**，第三次起推力断崖暴跌。 |
| 23 | **Vubble** | サボン | Sferia | 泡泡星 / 萨邦 | — | 8 | Very Low | 0 / 8 | STANDARD | 慢 | **禁纵消星**：纵向首推为 0（空中二次纵消仅 0.5），横向高达 7~9；高度畏重，严防孤立边列。 |
| 24 | **Lastar** | ラスタル | Candelor | 晶光星 / 拉スタル | — | 10 | Low | 2 / 7 | STANDARD | 慢 | **纵横反转星**：首次点火横强纵弱；**二次点火以后反转为纵强横弱**；块体下落偏慢。 |
| 25 | **Globin** | アーニマ | Globin | 活体星 / 阿尼玛 | — | 10 | Low | 4 / 6 | STANDARD | 前慢/后极快 | **速攻衰退星**：开局**灭亡宽限期长达 8 秒**且抗冲击极强，但随对局时间推进全属性不断弱化。 |
| 26 | **Florias** | フロリアス | Florias | 繁花星 / 弗洛里亚 | — | 10 | Low | 1 / 7 | STANDARD | 中 | 横推强劲、纵推近乎失效；最底行点火额外加成，整体温和偏横向经营。 |
| 27 | **Thirnova** | サードノヴァ | Trinova | 三新星 / 萨德诺瓦 | — | 11 | Low | 9 / 7 | STANDARD | 中 | 横向初速极高但瞬间失速（后期失速前即可冲出）；纵向存在延迟蓄力后如 Forte 般猛然爆射。 |
| 28 | **Cavious** | ケイビオス | Cavernis | 碧洞星 / 凯维奥斯 | — | 11 | Low | 6 / 6 | STANDARD | 中 | 11 列标准均衡星；重量敏感，但燃渣仅普通块 1/3 重，快速碳化减重即可轻松起飞。 |
| 29 | **Wuud** | ウドー | Arborea | 古树星 / 乌多 | — | 10 | Low | 6* / 6* | FIXED_DUR | 中 | 同 Brabbit 保证 **3 秒稳定上升**，极易联排全列防御；**后期同样拥有“七贤化”（推力升满 10）**。 |
| 30 | **Suburbion** | コロニオン | Suburbion | 卫星城 / 殖民星 | — | 9 | Medium | 5 / 4 | STANDARD | 中 | 抛物线速降类似 Boggob（无视加速键均速落），但**阶梯跳（Step Jump）推力极强**，主打邻列联动。 |
| 31 | **Starii** | スターリア | Stellis | 星辰星 / 斯塔利亚 | — | 9 | Low | 7 / 7 | STANDARD | 极快 | 纵横均衡且多次点火推力恒定，底行点火极强；**攻击灰块落地瞬间立刻还原**；按加速键块体速落。 |
| 32 | **Meteo** | メテオス | Meteo | 陨石母星 / 梅特奥斯 | `★Boss` | 11 | Low | 8 / 7 | STANDARD | 慢 | **最终 Boss 星**：6 种高混杂元素，类似 Anasaze 手感并在第 5 次点火起急剧增强；常态极缓落，按加速键极速砸落。 |
| 彩蛋 | **Metamo Ark** | メタモアーク | Metamo Ark | 变形方舟（制作人表） | 彩蛋参考 | 11 | Very Low | ∞ / 3 | STANDARD | 慢 | 原版通关演职员表限定关：网格 **11×23**（微型方块），纵消极强。 |

### 5.2 32 颗星球元素方块生成权重表（`spawnWeights`）

数据源自原版日文设定比例（相对权重，运行时除以该星权重总和得到抽样概率；`—` 表示不自然生成）：

| # | 星球 (NA) | Air 空气 | Fire 火炎 | Water 水 | Soil 大地 | Iron 钢铁 | Zap 电气 | Herb 植物 | Zoo 生物 | Glow 光 | Dark 闇 | 开局防消填充 |
| :-: | :--- | :-: | :-: | :-: | :-: | :-: | :-: | :-: | :-: | :-: | :-: | :--- |
| 1 | Geolyte | 100 | 100 | 100 | 100 | — | — | — | 60 | — | — | Glow |
| 2 | Firim | 30 | 100 | — | 30 | 30 | 60 | — | — | — | — | Dark |
| 3 | Oleana | 60 | 60 | 100 | — | — | 60 | 60 | — | — | — | Glow |
| 4 | Anasaze | 50 | 50 | — | 100 | 50 | — | — | 30 | — | — | Dark |
| 5 | Grannest | 60 | 60 | 60 | — | 100 | 60 | — | — | — | — | Soil |
| 6 | Freaze | 50 | — | 100 | 50 | 50 | 50 | — | — | — | — | — |
| 7 | Boggob | 20 | — | 20 | 20 | — | — | 100 | 20 | — | — | Glow |
| 8 | Hevendor | 100 | 100 | 100 | 100 | 70 | 70 | 60 | 60 | — | — | Glow & Dark |
| 9 | Dawndus | 100 | 100 | — | 100 | — | — | 100 | 100 | — | — | — |
| 10 | Megadom | 100 | — | — | 70 | 100 | 100 | 70 | — | — | — | Water |
| 11 | Mekks | 60 | 60 | 60 | — | 100 | 90 | — | — | — | — | — |
| 12 | Gigagush | 60 | 60 | — | — | 60 | 60 | 60 | 100 | — | — | Dark |
| 13 | Layazero | 60 | 60 | 60 | — | 60 | 100 | — | — | — | — | — |
| 14 | Bavoom | 100 | 80 | 80 | 80 | 80 | — | — | — | — | — | — |
| 15 | Forte | 10 | 20 | — | 100 | 20 | — | — | 20 | — | — | Dark |
| 16 | Jeljel | 50 | 100 | 50 | — | 50 | 50 | — | — | — | — | — |
| 17 | Gravitas | 50 | — | — | 100 | 60 | 60 | — | 50 | — | — | Dark |
| 18 | Brabbit | 100 | 55 | 55 | 55 | — | 55 | — | — | — | — | — |
| 19 | Wiral | — | — | 65 | — | 65 | 100 | 65 | — | — | 55 | — |
| 20 | Luna=Luna | — | 100 | — | 100 | 100 | 100 | 100 | — | — | 80 | — |
| 21 | Yooj | 100 | 75 | 75 | — | — | — | 75 | 75 | 45 | — | — |
| 22 | Hotted | 20 | 100 | 20 | — | 40 | 10 | — | — | — | 10 | — |
| 23 | Vubble | 70 | — | 100 | — | 70 | 70 | — | — | 60 | — | — |
| 24 | Lastar | — | 100 | 100 | — | 100 | 100 | — | — | 100 | — | — |
| 25 | Globin | 60 | 60 | 60 | — | — | — | 60 | 100 | — | 30 | — |
| 26 | Florias | 70 | 60 | 70 | — | — | — | 100 | 95 | — | 40 | — |
| 27 | Thirnova | — | 100 | — | — | 80 | 100 | — | 80 | 80 | — | Water |
| 28 | Cavious | — | 50 | — | 100 | 50 | 50 | 50 | — | — | — | Air/Water/Zoo/Glow/Dark |
| 29 | Wuud | 20 | 20 | 20 | 20 | — | — | 100 | — | — | — | Zap & Iron |
| 30 | Suburbion | — | — | — | — | 100 | 100 | 60 | 60 | — | 80 | Fire/Water/Soil/Glow |
| 31 | Starii | 40 | — | 60 | 40 | — | — | 30 | 100 | 40 | — | — |
| 32 | Meteo | — | 100 | — | — | — | 100 | 100 | 100 | 100 | 100 | — |
| 彩蛋 | Metamo Ark | — | — | — | 30 | 30 | 55 | 55 | 55 | 100 | 100 | — |

---

## 6. 计分系统与数值表

严格采用 Metamo Ark Wikia 整理的原版官方计分公式（已移除道具方块相关分项）：

### 6.1 点火与连击得分（Ignitions）
| 计分项 | 触发条件 | 公式 / 分值 |
| :--- | :--- | :--- |
| **基础点火分** | 任意一次 ≥ 3 连点火 | `点火方块数 × 100` |
| **连击倍率（Chain Ignition）** | 同一块体连续二次/三次…点火，或单次移动引发的连续点火 | `基础点火分 × min(连击阶数, 10)`（计分倍率封顶 `10x`，UI 显示封顶 `x99`） |
| **空中对接（Air Dock）** | 下方块体上升撞击并焊合上方悬空块体 | `+400` 分 / 次 |

> 计算示例：第 3 次连续点火同时匹配 4 个方块，得分为 `4 × 100 × 3 = 1,200` 分。

### 6.2 发射出大气圈得分（Meteo Launching）
| 计分项 | 触发条件 | 分值 |
| :--- | :--- | :--- |
| **普通方块出圈** | 每个常规元素方块越过 `y >= 12.0` | `+20` 分 / 块 |
| **烧焦方块出圈** | 每个 `BURNT` 烧焦方块越过 `y >= 12.0` | `+10` 分 / 块 |
| **连续发射阶梯奖（1 ~ 50）** | 本波连续发射计数在第 1 ~ 50 块区间 | 每块额外 `+10` 分 |
| **连续发射阶梯奖（51 ~ 120）** | 本波连续发射计数在第 51 ~ 120 块区间 | 每块额外 `+20` 分 |
| **连续发射阶梯奖（121 ~ ∞）** | 本波连续发射计数超过第 120 块 | 每块额外 `+30` 分 |
| **360+ 超级发射奖** | 不间断发射总数 `> 360` 块 | 额外 `+5,000` 分 |

### 6.3 特殊技巧与故事模式奖励（Special & Story Bonuses）
| 计分项 | 触发条件 | 分值 |
| :--- | :--- | :--- |
| **全屏清零（Screen Clear）** | 棋盘上已落地与浮空方块全部被发射清空 | `当前星球列宽 W × 1,000` 分 |
| **弹射湮灭（Flick Destruction）** | 向上弹射方块撞碎同色自由落体方块 | `+400` 分 |
| **故事模式不续关连胜奖** | 连续通关无续关 | `已通关数 × 10,000` 分 |
| **故事模式 Boss 通关奖** | 击败第 5 关 Boss 星 **Meteo** | Lv1 `50,000` / Lv2 `100,000` / Lv3 `150,000` / Lv4 `300,000` / Lv5 `500,000` |
| **续关惩罚（Continue Penalty）** | 故事模式 Nova 后选择续关 | `score = floor(score / 2) + 1`，连胜计数清零 |
| **数值封顶保护** | 防止溢出 | 局内分数上限 `9,999,995`（结算显示 `9,999,999`）；单局发射显示上限 `9,999` |

---

## 7. 双轴难度曲线与游戏模式规则

MeteoRush 摒弃敌方棋盘与对战血条，将挑战维度拆分为两条完全独立的正交轴：

### 7.1 `DIFFICULTY`（环境压力 1 ~ 5 级）
控制常规方块的生成频率、自由落体速度、时间加速斜率与默认灭亡宽限期：

| 等级 | 初始生成间隔 (s/块) | 自由落体初速 (格/s) | 每 60s 加速幅度 | 基础宽限期 (s) | 体验定位 |
| :-: | :-: | :-: | :-: | :-: | :--- |
| **Lv 1** | `1.10` | `2.8` | 间隔 `-8%` / 速度 `+6%` | `3.5` | 新手上手、轻松解压 |
| **Lv 2** | `0.85` | `3.6` | 间隔 `-10%` / 速度 `+8%` | `3.0` | 标准推荐（默认） |
| **Lv 3** | `0.65` | `4.5` | 间隔 `-12%` / 速度 `+10%` | `2.5` | 进阶玩家 |
| **Lv 4** | `0.48` | `5.6` | 间隔 `-15%` / 速度 `+12%` | `2.0` | 高压速攻 |
| **Lv 5** | `0.35` | `7.0` | 间隔 `-18%` / 速度 `+15%` | `1.5` | 硬核生存 |

* **移动端操作下限保护**：无论对局进行多久，生成间隔最低锁定 `0.12 s/块`，自由落体速度上限锁定 `14.0 格/s`。

### 7.2 `CPU LEVEL`（垃圾灰块干扰 1 ~ 5 级）
模拟原版对手空投攻击灰块（落地直接为 `BURNT` 惰性块，需靠正常点火连带清理）：

| 等级 | 空投周期 (s) | 单波灰块数量 | 顶部预警时长 (s) | 说明 |
| :-: | :-: | :-: | :-: | :--- |
| **Lv 1** | `∞`（完全关闭） | `0` | — | **零干扰纯享环境**，绝不掉落任何攻击灰块 |
| **Lv 2** | `18 ~ 24` | `3 ~ 5` 块 | `2.5` | 轻度空投，引导玩家学会借助灰块起飞 |
| **Lv 3** | `12 ~ 17` | `6 ~ 10` 块 | `2.0` | 中度干扰，考验空中对接与二次点火清灰 |
| **Lv 4** | `8 ~ 12` | `10 ~ 16` 块 | `1.5` | 高压空投，压迫棋盘高度 |
| **Lv 5** | `5 ~ 9` | `15 ~ 24` 块 | `1.2` | 极限灰块暴雨，强迫全屏联动清盘 |

* *星球特性联动*：在 **Freaze** 作战时单波灰块数量减免 `30%`（向上取整至少 `1`）；在 **Starii** 作战时系统空投灰块落地瞬间自动还原为常规方块。

### 7.3 双模式关卡流程
1. **故事模式（Story Mode — 5 关直行路线）**：
   * 战前选择 **母星（Home Planet）**、`DIFFICULTY (1~5)`、`CPU LEVEL (1~5)`。母星唯一规则效果是**不会出现在本次 5 关路线中**。
   * **第 1 关**：从剩余 4 颗未选作母星的初始星中随机抽取 1 颗。
   * **第 2 ~ 4 关**：抽取 3 颗不重复星球，其中**至少 2 颗必须是当前未解锁的特色星**（若剩余未解锁特色星不足 2 颗，则先全部选入，再从未重复的已解锁池随机补足）。
   * **第 5 关（Boss 关）**：固定为反派母星 **Meteo**。
   * **单关过关目标**：采用清晰的“发射目标数量制”（如第 1 关 `80` 块 → 第 2 关 `100` 块 → 第 3 关 `120` 块 → 第 4 关 `140` 块 → Boss 关 `180` 块，随 `DIFFICULTY` 适度浮动），让玩家拥有明确进度条和冲刺爽感。
   * **解锁奖励**：通关第 5 关后，路线中遭遇的所有未解锁星球全部永久解锁；**首次通关必解锁 Boss 星 Meteo**。
2. **自定义无尽模式（Custom Endless Mode）**：
   * 任选已解锁星球全程作战，自由搭配 `DIFFICULTY` 与 `CPU LEVEL`，在持续加速与灰块干扰下挑战单局最高分与存活时长；按 `(planetId, difficulty)` 分开存档最高纪录。

---

## 8. Android 客户端架构分层

严格遵循**五层解耦架构**，确保 `engine/` 纯 Kotlin 无任何 `android.*` 引用，可脱离真机直接跑高频 JUnit 物理与规则测试：

```text
com.example.meteorush
├── engine/              # [纯 Kotlin 核心层，禁止 import android.*]
│   ├── model/           # PlanetConfig, MeteoBlock, FloatingStack, BoardState, GameEvent
│   ├── physics/         # PhysicsEngine, StackMerger(AirDock), IgnitionResolver
│   ├── rules/           # MatchDetector, ReversionSystem, NovaJudge, GarbageSpawner, ScoreEngine
│   └── mode/            # StoryRouteGenerator, EndlessController
├── data/                # [数据与存档层]
│   ├── PlanetRepository.kt   # 读取 assets/planets.json 并校验配置
│   └── SaveRepository.kt     # SharedPreferences 持久化 unlockedPlanetIds & 最高分
├── render/              # [60FPS 2D 渲染与触控层]
│   ├── GameSurfaceView.kt    # 独立游戏线程（Fixed Timestep 60Hz + 插值渲染）
│   ├── BoardRenderer.kt      # 自适应 7~11 列绘制、元素几何纹、火焰尾迹、红线警报
│   ├── ParticleSystem.kt     # 预分配对象池，杜绝渲染期 GC
│   └── TouchController.kt    # 单列锁定上下交换、防误触死区、Flick 判定
├── audio/               # [音频与触觉层] SoundPool 连击音阶爬升 + Vibrator
├── analytics/           # [体验埋点层] 本地 JSONL 埋点记录与统计导出
└── ui/                  # [界面层] MainActivity、菜单、星球图鉴卡片、HUD、暂停与结算弹窗
```

---

## 9. 核心数据结构定义（Kotlin）

```kotlin
enum class MeteoType {
    AIR, FIRE, WATER, SOIL, IRON, ZAP, HERB, ZOO, GLOW, DARK, BURNT
}

enum class PhysicsMode {
    STANDARD,
    INSTANT_CLEAR,      // Hevendor / 七贤化满级
    CONSTANT_VELOCITY,  // Mekks (7格), Gigagush (9格)
    FIXED_DURATION_RISE,// Brabbit, Wuud, Luna=Luna (3秒缓升)
    ZERO_FIRST_IGNITION // Gravitas (首推0, 二次爆发)
}

enum class TimeAccelBehavior {
    NORMAL,
    SLOW_STACK_FALL,    // Bavoom：按住加速时空中块体下落骤减
    FAST_STACK_FALL     // Megadom / Meteo / Starii：按住加速时空中块体极速砸落
}

data class PlanetConfig(
    val id: String,
    val nameEn: String,
    val nameJp: String,
    val nameZh: String,
    val isStarter: Boolean,
    val isBoss: Boolean,
    val enabledInMeteoRush: Boolean,
    val gridWidth: Int,                 // 7..11
    val gridHeight: Int = 12,
    val physicsMode: PhysicsMode,
    val timeAccelBehavior: TimeAccelBehavior = TimeAccelBehavior.NORMAL,
    val gravity: Float,
    val maxFallSpeed: Float,
    val verticalPower: Float,
    val horizontalPower: Float,
    val chainCurve: List<Float>,
    val massSensitivity: Float,
    val burntWeightRatio: Float = 0.33f,
    val bottomRowBonus: Float = 1.0f,
    val fixedRiseCells: Float = 0f,
    val fixedRiseSeconds: Float = 0f,
    val baseRevertSec: Float,
    val minRevertSec: Float,
    val revertDecayRate: Float,
    val garbageDefenseFactor: Float = 1.0f, // Freaze = 0.7f
    val instantGarbageRevert: Boolean = false, // Starii = true
    val baseGraceSec: Float = 3.0f,         // Globin = 8.0f
    val enableSageModeAtSec: Float? = null, // Luna=Luna / Wuud 后期七贤化
    val spawnWeights: Map<MeteoType, Int>,
    val themePrimaryHex: String,
    val themeAccentHex: String
)

enum class BlockState {
    FALLING,            // 顶部自由落体（禁止拖拽）
    GROUNDED,           // 落地静止（允许列内拖拽）
    IN_STACK,           // 空中块体内部（允许列内拖拽）
    FLICKED             // 向上弹射飞行中
}

data class MeteoBlock(
    val uid: Long,
    var type: MeteoType,
    var col: Int,
    var y: Float,                   // 浮点行坐标，0f = 地表底面，12f = 大气圈红线
    var vy: Float = 0f,
    var state: BlockState,
    var stackId: Long? = null,
    var isGarbageOrigin: Boolean = false,
    var revertTimer: Float = 0f
)

data class FloatingStack(
    val stackId: Long,
    var baseY: Float,
    var vy: Float,
    var ignitionCount: Int,
    var thrustTimer: Float = 0f,
    var risenDistance: Float = 0f,
    var isRising: Boolean = true,
    val columns: MutableMap<Int, MutableList<MeteoBlock>>
)
```

---

## 10. 核心算法伪代码与状态机

### 10.1 固定步长主循环（60Hz Fixed Timestep）
```kotlin
fun tick(dt: Float, isTimeAccelPressed: Boolean) {
    elapsedTime += dt

    // 0. 消费来自触摸线程的安全输入指令队列（避免并发修改集合）
    drainInputCommands()

    // 1. 按 DIFFICULTY 与 CPU LEVEL 生成常规方块和垃圾灰块波次
    val spawnMult = if (isTimeAccelPressed) 3.5f else 1.0f
    spawnRegularMeteosIfNeeded(dt * spawnMult)
    spawnGarbageWaveIfNeeded(dt)

    // 2. 更新顶部自由落体方块与向上弹射方块
    updateFallingAndFlickedBlocks(dt, spawnMult)

    // 3. 按当前星球 PhysicsMode 步进所有空中块体，并判定出大气圈得分
    for (stack in activeStacks.toList()) {
        stepStackPhysics(stack, dt, isTimeAccelPressed)
        removeEscapedBlocksAndScore(stack) // y >= 12.0f -> 移除并计分
    }

    // 4. 碰撞解算：空中对接（Air Dock）与触地回落（Landing）
    resolveAirDockCollisions()   // 下方上升块体撞上上方块体 -> 合并 + 400分
    resolveStackLandings()       // baseY <= groundTopY -> 落回地面并吸附整数行

    // 5. 燃渣还原倒计时（严格仅对 GROUNDED 的 BURNT 方块生效）
    updateBurntReversion(dt)

    // 6. 全盘三消检测（地面 + 空中块体内部 + 落地缓冲期二次点火/阶梯跳）
    val matches = detectAllMatches()
    if (matches.isNotEmpty()) {
        resolveIgnitions(matches)
    }

    // 7. 清屏奖励、过关目标检查与灭亡红线宽限期更新
    checkScreenClearBonus()
    checkStageClearCondition()
    updateNovaGraceTimers(dt)
}
```

### 10.2 二次点火与裂变判定伪代码
```kotlin
fun applySecondaryIgnition(
    stack: FloatingStack,
    matchedBlocks: Set<MeteoBlock>,
    isHorizontal: Boolean
) {
    val minRelRow = matchedBlocks.minOf { getRelativeRow(stack, it) }
    val burntFloorRow = findHighestBurntRowAtOrBelow(stack, minRelRow)

    // 匹配块立即碳化为燃渣
    matchedBlocks.forEach {
        it.type = MeteoType.BURNT
        it.revertTimer = computeCurrentRevertTime(planet, elapsedTime)
    }

    if (minRelRow - burntFloorRow <= 1) {
        // 紧贴底座燃渣：整块二次点火，继承并累加连击阶数
        stack.ignitionCount += 1
        val boost = computeThrustVelocity(planet, stack, matchedBlocks.size, isHorizontal)
        stack.vy = maxOf(stack.vy, 0f) + boost
        stack.isRising = true
        awardIgnitionScore(matchedBlocks.size, stack.ignitionCount)
    } else {
        // 块体中上部点火：裂变分离出上半块体独立加速
        val upperStack = splitStackFromRow(stack, minRelRow)
        upperStack.ignitionCount = stack.ignitionCount + 1
        upperStack.vy = computeThrustVelocity(planet, upperStack, matchedBlocks.size, isHorizontal)
        upperStack.isRising = true
        activeStacks.add(upperStack)
        awardIgnitionScore(matchedBlocks.size, upperStack.ignitionCount)
    }
}
```

### 10.3 状态机流转

#### 游戏全局状态机
```text
[MAIN_MENU] -> [MODE_SETUP (选母星 / DIFFICULTY / CPU LEVEL)] -> [STAGE_INTRO (1.5s 星球档案卡)]
     ^                                                                       |
     |                                                                       v
[RESULT / UNLOCK] <---(通关 / Nova 失败)--- [PLAYING] <===> [PAUSED]
     |                                         |
     +-----(故事模式第1~4关胜利，切下一星球)----+
```

#### 单个方块状态机
```text
[SPAWNED] -> [FALLING (禁止拖拽)] --(触底/触块)--> [GROUNDED (允许列内上下拖)]
                                                        |
                                            (被匹配或位于匹配正上方)
                                                        v
[ESCAPED (y >= 12.0 出圈计分销毁)] <--- [IN_STACK (浮空允许列内上下拖)]
                                                        |
                                                   (回落触地)
                                                        v
             [GROUNDED (若为 BURNT 则启动还原倒计时 -> 还原为星球合法元素)]
```

---

## 11. UI / 视觉 / 音效与课程体验埋点规范

### 11.1 美术情感与竖屏界面布局
* **美术情感表达**：主打**“宇宙危机下的清脆霓虹科幻与星际救援感”**。每颗星球通过配色方案、背景星空粒子速度、地平线剪影与元素高光纹理塑造截然不同的情绪氛围——例如 `Geolyte` 的清澈蔚蓝希望感、`Firim` 的炙热高压紧迫感、`Oleana` 的深海舒缓失重感、`Layazero` 的赛博矢量脉冲感、`Meteo` 的黑紫混沌终焉压迫感。
* **手机竖屏黄金分区**：
  * **顶部 HUD（12%）**：当前星球徽章、总分、连击 `xN` 跳动徽标、进度条（故事模式发射目标 / 无尽模式存活计时）、暂停键。
  * **中部棋盘（76%）**：等比居中渲染 `7 ~ 11` 列棋盘，顶部绘制发光虚线大气圈警戒线；某列触危时整列边缘红光脉冲闪烁并显示宽限期倒计时环。
  * **底部操控区（12%）**：宽大防误触的 **HOLD TO SPEED UP（时间加速器）** 按压条 + 下一波垃圾灰块空投倒计时预警条。
* **移动端防遮挡微交互**：手指按住拖拽时，目标方块轻微缩放 `1.08x` 并点亮当前列半透明垂直导轨，让拇指清晰感知目标块所处行位。

### 11.2 音效与触觉反馈（核心爽点放大器）
* **连击音阶攀升**：使用 Android `SoundPool` 预加载轻量化音效，随着同一块体连击阶数递增，动态拉升点火音效播放速率 `rate`（`1.00 → 1.06 → 1.12 → 1.20 → 1.33 → 1.50`），营造极强的节奏攀升正反馈；块体冲破大气圈时叠加火箭尾焰呼啸与清脆连爆声。
* **分级震动反馈**：单次点火轻震（`15ms`）、二次点火/空中对接中震（`30ms`）、全屏清零/危险警报节奏震动（可在设置中一键关闭）。

### 11.3 用户体验埋点规范（课程大作业量化分析）
客户端通过 `AnalyticsLogger` 将本地游玩事件追加写入应用私有目录的 JSONL 日志，并在设置页提供“查看统计摘要 / 导出日志”，直接支撑答辩 PPT 中的用户体验量化论证：

| 事件名 | 核心字段 | 对应用户体验量化指标 |
| :--- | :--- | :--- |
| `session_start` | `mode`, `planet_id`, `difficulty`, `cpu_level` | 星球偏好分布、双轴难度选择热力图 |
| `ignition_triggered` | `planet_id`, `chain_count`, `is_horizontal`, `is_air_dock`, `is_step_jump` | **核心爽点指标**：二次点火转化率、平均/最高连击深度、Air Dock 与 Step Jump 触发率 |
| `batch_launched` | `count`, `burnt_count`, `is_screen_clear` | 单波发射吞吐量、全屏清零达成频次 |
| `drag_gesture` | `col`, `rows_moved`, `led_to_match` | **触控手感指标**：有效拖拽转化率（验证列宽 `7~11` 在手机屏幕上的防误触与精准度） |
| `danger_recovered` | `planet_id`, `min_grace_left_ms` | **心流/惊险度指标**：红线绝境翻盘次数（衡量“险胜爽感”） |
| `session_end` | `result` (`win`/`nova`/`quit`), `duration_s`, `score`, `max_chain`, `total_launched` | 平均单局时长、重开留存率、15 颗星球分难度通关率与平衡性曲线 |
