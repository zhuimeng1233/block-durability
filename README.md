# [BD] Block Durability 方块耐久 (v2.2.1)

<p align="center">
  <img src="https://img.shields.io/badge/Minecraft-1.21.1%20%7C%201.20.1-brightgreen.svg" alt="Minecraft Version">
  <img src="https://img.shields.io/badge/Modloader-NeoForge%20%7C%20Forge-blue.svg" alt="Mod Loader">
  <img src="https://img.shields.io/badge/Addon%20For-TaCZ%201.2.0+-orange.svg" alt="TaCZ 1.2.0+">
  <img src="https://img.shields.io/badge/License-MIT-green.svg" alt="License">
</p>

<p align="center">
  <b>为 Minecraft 中的方块添加“耐久度”机制 —— 用枪械和爆炸逐层削减血量，直到方块崩解碎裂！</b><br>
  不再是简单的“能打/不能打”，破坏感与枪战沉浸感直接拉满。
</p>

---

## 🎬 效果演示 / Demo

<p align="center">
  <img src="assets/blockdurability_demo_10mb.gif" alt="Block Durability 射击与破坏演示" width="760">
  <br>
  <i>（使用 TaCZ 枪械射击末地石方块，裂痕逐步加深直至碎裂摧毁）</i>
</p>

<table align="center">
  <tr>
    <td width="50%" align="center">
      <img src="assets/block-durability-explosion.gif" alt="重型爆炸破坏演示" width="100%">
      <p align="center">开炮！</p>
    </td>
    <td width="50%" align="center">
      <img src="assets/block-durability-penetration-wallbang.gif" alt="隔墙穿透命中目标演示" width="100%">
      <p align="center">隔墙穿透打村民</p>
    </td>
  </tr>
  <tr>
    <td width="50%" align="center">
      <img src="assets/block-durability-explosion-spray.gif" alt="连续爆炸破坏演示" width="100%">
      <p align="center">《爆炸喷》</p>
    </td>
    <td width="50%" align="center">
      <img src="assets/block-durability-ricochet-cauldron.gif" alt="炼药锅跳弹火花演示" width="100%">
      <p align="center">炼药锅跳弹</p>
    </td>
  </tr>
</table>

---

## 🌟 核心特性 / Features

### 1. 🎛️ 4 标签页可视化方块管理中心（支持 `;` 快捷键与全方块模式）
从 `v2.2.0` 起，管理中心全面升级为 **4 分区标签页**（破坏白名单 / 跳弹白名单 / 核心与穿透 / 跳弹·爆炸·特效），游戏内按 **`;` 键**（可在原版按键设置中自定义）或输入 `/bd config` 即可呼出：

<p align="center">
  <img src="assets/blockdurability_v2.2_gui_4tabs.png" alt="Block Durability 4 标签页可视化管理中心界面" width="760">
  <br>
  <i>（游戏内 4 标签页可视化管理面板：支持手持/目视方块捕获、Tag 分类选择器、一键全方块模式与即时自动落盘）</i>
</p>
- ✋ **一键添加手持 / 目视方块**：主手拿着或准星对准任意方块，点一下直接加入破坏或跳弹白名单并即时落盘！
- 🔍 **方块 & 分类 Tag 双模式选择器**：弹窗内置「单个方块」与「方块分类 Tag（如 `tag:minecraft:planks`）」双标签检索，显示 3D 图标与 Tag 包含方块数。
- ⚡ **一键所有方块（`all` / `*`）**：支持在破坏或跳弹白名单开启 `all` 全局模式，一键接管所有可破坏方块（自动跳过空气、流体与基岩等不可破坏方块）。
- 💾 **即时自动保存 (Auto-Save)**：所有 29 项配置快照全流程自动写盘；老版本首次升级至 `v2.2.0` 时会自动备份原配置为 `.pre-v2.2.bak` 并一次性迁移默认开启真实子弹威力。

> ⚠️ **关于单方块独立血量修改的特别说明**：  
> 当前游戏内 GUI 重点用于**白名单方块的高效增删**与**全局硬度乘数、自愈时间、真实威力等核心开关的调节**。界面列表中展示的方块耐久是根据 `硬度 × 全局乘数` 公式自动计算生成的；**目前在 GUI 中暂不支持直接点击某个方块单独设定该方块的独立 HP**。  
> 如需为特定个别方块单独指定固定 HP（例如将黑曜石固定设为 50 HP，而不受全局公式影响），请直接在配置文件 `config/blockdurability-common.toml` 的 `blockHPOverrides` 中添加（例如 `"minecraft:obsidian=50"`）。单方块独立数值的界面编辑计划在后续版本加入。

### 2. 🔫 真实子弹威力、穿透保活与阶梯式裂纹
- **真实威力模式（默认开启）**：按 TaCZ 子弹的实体伤害倍率削减方块血量（反器材重狙穿墙碎石、手枪逐步磨血）。
- **固定点射模式**：关闭真实威力后，每发子弹固定扣除指定耐久值，适合对战防守平衡。
- **子弹穿透保活**：高伤害子弹击碎方块后，按溢出伤害保留率（默认 `70%`）与速度保留率（默认 `85%`）保活原子弹继续穿透后续方块（最多 `10` 块，并自动补偿 `1 tick` 防短寿命子弹提前回收）。
- **软方块智能穿行（v2.2.1）**：移除 TaCZ 原版对树叶、栅栏、栅栏门的强制忽略——在白名单内可正常击碎，不在白名单（或系统关闭）时自动无伤零减速穿行，还原原版枪械手感。
- **O(1) 缓存与网络优化（v2.2.1）**：新增 Block 级热路径结果缓存与裂纹阶段去重发包，大幅降低高频扫射与爆炸射线检测开销。
- **阶段性裂痕**：伴随受损进度同步呈现原版 0~9 级递进破坏裂纹与粒子音效。

### 3. 🔫 物理跳弹机制（白名单制）
- **白名单跳弹**：默认仅 `tag:minecraft:cauldrons`（炼药锅）触发跳弹，可在 GUI 独立管理跳弹白名单（如添加铁块、铁砧、黑曜石或开启 `all`）。
- **拟真反射与衰减**：当子弹以不大于最大掠射角（默认 `55°`）命中表面，且衰减后伤害（默认保留 `70%` ≥ `1.0`）与速度（默认保留 `70%` ≥ `50.0 m/s`）达标时，将保活原子弹镜面反射（附带 `3°` 随机散射），触发火花粒子与铁砧清脆音效。

### 4. 💥 爆炸耐久联动
- **TaCZ 爆炸武器**：RPG、高爆榴弹对爆炸范围内的白名单方块按距离产生真实耐久波及衰减（默认最大扫描半径 `24` 格）。
- **原版及模组爆炸**：平滑兼容 TNT、苦力怕爆炸。未被瞬间秒杀的方块将继续受到耐久冲击波伤害。
- **防隔墙穿透**：爆炸与方块之间的实心障碍体会有效遮挡伤害，掩体更真实。

### 5. 🧠 智能硬度公式 & 全模组标签 (Tag) 兼容
方块耐久默认按原版破坏硬度自动计算，无须手动配置繁琐数值：
```text
方块 HP = max(最低血量, 方块硬度 × 硬度乘数)
```
- 原生支持 `tag:minecraft:planks`、`tag:c:glass_blocks` 等标签匹配，亦支持精确 ID、通配符（`minecraft:*glass*`）及全局关键字 `all` / `*`！
- 黑曜石（硬度 50）在乘数 3.0 下 HP 达到 150，需要数十发炮弹或重型狙击枪连续射击方可击穿！

### 6. ⏳ 超时自愈与内存安全
- 受损未碎的方块在设定的闲置时间（默认 180 秒）后会自动清除裂纹、自愈回满血量并回收内存。
- 管理员可在游戏内通过原版指令随时动态调整：
  ```text
  /gamerule blockDurabilityHealSeconds <秒数>
  ```
  *(设为 `0` 则彻底关闭自愈机制，`-1` 为跟随配置文件)*

---

## 🎮 游戏内指令 / Commands

| 指令 / 快捷键 | 权限 | 说明 |
| :--- | :--- | :--- |
| `;` 键（可在按键设置自定义） | 所有人 | 游戏内快捷打开方块耐久可视化管理中心 |
| `/bd config` 或 `/blockdurability config` | 所有人 | 打开游戏内方块耐久可视化管理中心 |
| `/bd` 或 `/blockdurability` | 所有人 | 快捷打开管理中心 |
| `/gamerule blockDurabilityHealSeconds <秒数>` | 管理员 (OP) | 调整受损方块的自愈倒计时（默认 `-1` 跟随配置 `180` 秒） |

---

## 📦 兼容版本与分支 / Compatibility

| 分支 / 分发 | Minecraft 版本 | 模组加载器 | 兼容 TaCZ 状态 | 定位 |
| :--- | :--- | :--- | :--- | :--- |
| `master` | **1.21.1** | **NeoForge** (21.1.80+) | **TaCZ 1.2.0 官方正式版** 及以上 | 主开发分支 / 最新特性 |
| `forge-1.20.1` | **1.20.1** | **MinecraftForge** (47.3.0+) | **TaCZ 1.0.2+（含 1.2.0 官方正式版）** | 长期稳定维护分支 |

> 💡 **提示**：TaCZ 为可选依赖，未安装 TaCZ 时本模组依然可以独立接管原版 TNT/苦力怕的爆炸耐久机制！

---

## ⚙️ 配置文件说明 (`blockdurability-common.toml`)

文件位于客户端/服务端的 `config/blockdurability-common.toml`，在游戏中通过可视化面板修改会自动实时同步更新：

```toml
[general]
    configVersion = 2                 # 内部迁移标志词（v2.2 为 2）
    enabled = true                    # 启用方块耐久系统
    useBulletDamage = true            # 是否启用真实子弹威力（true: 按枪械真实威力; false: 固定点射伤害）
    damagePerHit = 1.0                # 固定模式下每枪造成的伤害
    bulletDamageMultiplier = 1.0      # 真实威力模式下的全局伤害乘数
    healTimeoutSeconds = 180          # 自愈闲置时间（秒），设为 0 关闭

[hp_calculation]
    hardnessMultiplier = 1.5          # 硬度乘数：HP = 硬度 * 该倍率
    minBlockHP = 1.0                  # 方块最低血量兜底
    # 单独指定特定方块的固定 HP（优先级高于硬度公式，格式："modid:block_id=血量"，支持通配符）
    blockHPOverrides = [
        "minecraft:obsidian=50.0",
        "minecraft:*glass*=1.0"
    ]

[penetration]
    enabled = true                    # 启用子弹击碎方块后的穿透保活
    maxBlocks = 10                    # 单发子弹最多穿透后续方块数
    damageRetention = 0.7             # 溢出伤害保留率
    velocityRetention = 0.85          # 穿透后速度保留率
    minOverflowDamage = 0.5           # 继续穿透所需最小溢出伤害
    allowShotgun = false              # 是否允许霰弹多弹丸穿透

[ricochet]
    enabled = true                    # 启用白名单方块跳弹
    ricochetWhitelist = ["tag:minecraft:cauldrons"]
    maxAngleDegrees = 55.0            # 最大掠射角（度）
    damageRetention = 0.7             # 跳弹伤害保留率
    velocityRetention = 0.7           # 跳弹速度保留率
    minDamage = 1.0                   # 最小跳弹伤害阈值
    minSpeedMps = 50.0                # 最小跳弹速度阈值（m/s）
    spreadDegrees = 3.0               # 随机散射角（度）

[explosion]
    enabled = true                    # 启用爆炸耐久波及机制
    damageMultiplier = 1.0            # 爆炸伤害乘数
    maxRadius = 24.0                  # 最大扫描半径（安全限制）
    handleVanillaExplosions = true    # 是否接管原版 TNT、苦力怕等爆炸

[effects]
    spawnBreakParticles = true        # 生成碎裂与跳弹火花粒子
    playBreakSound = true             # 播放打击、碎裂与跳弹音效
    dropItems = false                 # 破坏时是否掉落物品

[whitelist]
    # 破坏白名单（支持 tag:、精确 ID、通配符与全局关键字 all）
    blockWhitelist = [
        "tag:c:glass_blocks",
        "tag:c:glass_panes",
        "tag:minecraft:planks",
        "tag:minecraft:logs",
        "tag:minecraft:leaves",
        "tag:minecraft:wooden_doors",
        "tag:minecraft:wooden_trapdoors",
        "tag:minecraft:fences",
        "tag:minecraft:fence_gates",
        "tag:minecraft:wooden_stairs",
        "tag:minecraft:wooden_slabs",
        "tag:minecraft:wooden_buttons",
        "tag:minecraft:wooden_pressure_plates",
        "tag:minecraft:standing_signs",
        "tag:minecraft:wall_signs",
        "tag:minecraft:ceiling_hanging_signs",
        "tag:minecraft:wall_hanging_signs"
    ]
```

---

## 📄 开源许可 / License
本项目采用 [MIT 许可证](LICENSE) 开源，欢迎在整合包中随意免费使用与传播！
