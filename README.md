<div align="center">
  <h1>Chunkoid NG</h1>
  <p><strong>Android 端 Minecraft 世界与资源包工具箱</strong></p>

  <p>
    <a href="https://github.com/Dicecan/ChunkoidNG/releases"><img src="https://img.shields.io/github/v/release/Dicecan/ChunkoidNG?style=flat-square&color=2f7d63" alt="Release"></a>
    <img src="https://img.shields.io/badge/Platform-Android_8.0+-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Platform">
    <img src="https://img.shields.io/badge/Arch-arm64--v8a-blue?style=flat-square" alt="Arch">
    <a href="LICENSE"><img src="https://img.shields.io/badge/License-GPLv3-orange?style=flat-square" alt="License"></a>
  </p>

  <p>
    <strong>简体中文</strong> | <a href="README_en.md">English</a>
  </p>
</div>

---

## 快速导航

- [项目背景](#项目背景)
- [主要功能](#主要功能)
- [运行环境要求](#运行环境要求)
- [构建说明](#构建说明)
- [开源协议与致谢](#开源协议与致谢)

---

## 项目背景

**Chunkoid NG (Next-Generation)** 是由 **EncoreTeam** 接手并基于现代化架构重构的 Android 端 Minecraft 世界与资源包工具。

- **传承与交接**：项目源自 **Dozener (DozenesStudio)** 独立开发的 Chunkoid。在其进入大学后，为保证项目持续维护，由 **DICECAN (EncoreTeam)** 接手继续开发。
- **开源协议**：本项目沿用并严格遵守 **[GNU General Public License v3.0 (GPLv3)](LICENSE)** 开源协议。
- **致谢奠基人**：在所有代码库、文档和软件关于界面中永久保留原作者 Dozener 的署名与致谢。

当前公开发布版本为 **1.0.0 Release** 正式版（全面统一 Material 3 Expressive 视觉与动效体系、新增全局转换历史与 Shizuku 一键导入中国版/Java 启动器、内置 Chunker 内核升级至 `1.22.1` 并支持 Bedrock 1.26.70 / Java 26.4、网易版解密自动修复玩家移速异常、搭载完整「投影/结构管理」模块与 14,184 条最新方块映射规则）。

---

## 主要功能

- **世界存档双向转换（1.0.0 正式版内核升级）**：内置 Chunker CLI 升级至 **1.22.1**（支持至 Bedrock `1.26.70` 与 Java `26.4` 及基岩 LevelDB 压缩开关），提供游戏规则自动同步、版本映射、跨版本兼容性提示以及前台常驻服务保活，避免大世界转换被系统后台清理。
- **转换历史与跨工具流转（1.0.0 正式版新增）**：全新 Edge-to-Edge MD3E 转换历史底部面板，支持查看历史记录、导出 `.mcworld`/`.zip`/文件夹、通过 Shizuku 一键导入网易中国版与 Java 启动器（FCL / Zalith / Pojav），以及将缓存存档一键投递至转换/裁剪/NBT/结构/加解密等任意功能页。
- **投影/结构管理**：完整迁移并重构 EncoreS2M，支持 `.litematic` / `.schem` / `.schematic` / `.mcstructure` 多投影拼接、新建/注入 `.mcworld` 与导出 `.mcstructure`；提供**无方块数量上限**的 3D 等轴测 / 2D 俯视体素预览与 Y 轴剖切；支持扫描基岩版存档 LevelDB 结构模板（`structuretemplate_*`）并单个/批量无损导出；内置 14,184 条最新 Java → Bedrock 方块状态映射。
- **全量生物与实体智能迁移**：独创全量生物与实体迁移流水线，支持 JE ↔ BE 双向及同平台跨版本迁移（覆盖至 1.26.70 / 26.4 新增实体如 `frostbite` / `ice_ball`）；完整保留村民交易表（`Offers.Recipes`）、附魔书、漏斗/箱子矿车物品与猫/潜影贝/船木种变体，修复跨区块拴绳、空载具持久化、马匹属性及载具挂接脱节，并自动过滤模组实体。
- **MAID™ 安全防御与资源治理**：全架构完整性与安全防御系统 **MAID™**（**M**anaged **A**rchitecture for **I**ntegrity & **D**efense，拟人化代称「女仆™」），统筹路径穿越（Zip-Slip）绝对阻断、归档解压多级配额、压缩炸弹熔断与二进制越界拦截。
- **资源超标温和截断（Gentle Truncation）**：首创温和截断策略，对超大材质动画展开帧与海量 MIDI 音符自动修剪至设备安全承载上限，防止 OOM 内存溢出并记录审计日志。
- **女仆™ 巡检看板与实时审计**：在偏好设置中提供一键式女仆™看板弹窗，直观呈现设备硬件算力评分、ART 堆内存水位、生效运行配额与 100 条定长无锁环形审计事件流，支持一键导出完整诊断报告。
- **NBT 与 LevelDB 可视化编辑器**：支持解析 `.dat`、`.mca`、`level.dat`、LevelDB 数据库记录与整包存档；支持大数组分页浏览与数据字段语义标注。
- **2D 区块视图与存档瘦身**：网格化平移缩放查看区块分布，支持按维度（主世界/下界/末地）裁剪或清理未驻留废弃区块以压缩存档体积。
- **材质包双向转换**：支持 Java 版与基岩版材质包互转，自动处理模型、贴图映射及 MCMETA 动画纹理拼接。
- **MIDI 转红石音乐**：解析 MIDI 音轨并生成紧凑蛇形回路红石音符盒机械，支持直接导出超平坦世界或注入现有存档。
- **网易版存档支持**：基于 LevelDB 异或算法的存档解密与被动加密流转，解密时自动修复 `~local_player` 的 `minecraft:movement` 移速异常（0.7 → 0.1）。
- **沙箱环境与硬件性能调优**：内置 OpenJDK 17 运行沙箱；提供自适应调优（低内存 / 均衡 / 激进 / 自定义），动态钳制 JVM 堆内存与并发数，防止大型世界解析时发生 OOM。
- **独立崩溃诊断**：独立 `:crash` 进程接管致命异常，自动抓取设备信息、安全审计记录与调用栈，支持日志安全导出与快速重启。

---

## 运行环境要求

- **操作系统**：Android 8.0（API 27）或更高版本
- **处理器架构**：仅支持 64 位 ARM（`arm64-v8a`）
- **推荐内存**：建议 4GB 及以上物理运存（大型 Java 世界转换建议 6GB+）
- **存储空间**：首次解压需预留约 100MB 空间用于内置 OpenJDK 运行时

---

## 构建说明

本项目使用现代 Android 技术栈：
- **Kotlin** 2.0+
- **Jetpack Compose** (Material Design 3)
- **LevelDB**：纯 Java `leveldb-mcpe-java` 引擎与 `SafeEnv` 安全封装

在终端中执行以下命令构建 Debug 安装包：

```bash
./gradlew assembleDebug
```

> **注意**：首次编译将自动下载并解压预编译的 aarch64 OpenJDK 与 Chunker CLI 二进制环境。

---

## 开源协议与致谢

- 本项目采用 **GNU General Public License v3.0** 开源，详情请参见 [LICENSE](LICENSE)。
- 转换核心基于 [Chunker CLI 1.22.1](https://github.com/HiveGamesOSS/Chunker)（The Hive，基于 MIT 协议开源）。
- 投影转换与体素预览迁移自 **EncoreS2M (`schem2mcworld`)**（EncoreTeam，GPLv3 / MIT），并结合 Chunker 升级至全量最新映射表。
- 底层数据存储、权限桥接与解析依赖：[NBT-Manipulator](https://github.com/PowerNukkit/NBT-Manipulator)（PowerNukkit，MIT）、[leveldb-mcpe-java](https://github.com/HiveGamesOSS/leveldb-mcpe-java)（HiveGamesOSS，Apache 2.0）、[Shizuku API](https://github.com/RikkaApps/Shizuku-API)（RikkaApps，Apache 2.0）、[NetEaseDecryptorSDK](https://github.com/Dicecan/NetEaseDecryptorSDK)（Dicecan，GPLv3）、[XOR-MC-Archive-Decrypt](https://github.com/HTMonkeyG/XOR-MC-Archive-Decrypt)（HTMonkeyG，GPLv3）、[Google Guava](https://github.com/google/guava)（Apache 2.0）、[OpenJDK 17](https://openjdk.org)（GPLv2 + CE）与 [Jetpack Compose](https://developer.android.com/jetpack/compose)（Apache 2.0）。
- 衷心感谢原作者 [**Dozener**](https://github.com/DozenesStudio) 为本项目做出的卓越奠基与无私开源精神。
- 特别感谢 [**FreneticWind60**](https://github.com/FreneticWind60/) 在项目各方面以及实体转换方面提供的巨大帮助与技术支持。
- 我们始终坚持将所有引用组件、协议与原作者署名坦诚列于 README、官网及软件关于页的醒目位置——开源精神贵在推己及人，而非只写在角落的文件里。
