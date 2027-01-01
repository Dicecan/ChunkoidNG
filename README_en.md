<div align="center">
  <h1>Chunkoid NG</h1>
  <p><strong>Minecraft World and Resource Pack Toolkit for Android</strong></p>

  <p>
    <a href="https://github.com/Dicecan/ChunkoidNG/releases"><img src="https://img.shields.io/github/v/release/Dicecan/ChunkoidNG?style=flat-square&color=2f7d63" alt="Release"></a>
    <img src="https://img.shields.io/badge/Platform-Android_8.0+-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Platform">
    <img src="https://img.shields.io/badge/Arch-arm64--v8a-blue?style=flat-square" alt="Arch">
    <a href="LICENSE"><img src="https://img.shields.io/badge/License-GPLv3-orange?style=flat-square" alt="License"></a>
  </p>

  <p>
    <a href="README_zh.md">简体中文</a> | <strong>English</strong>
  </p>
</div>

---

## Quick Navigation

- [Project Background](#project-background)
- [Features](#features)
- [System Requirements](#system-requirements)
- [Build Instructions](#build-instructions)
- [License and Acknowledgements](#license-and-acknowledgements)

---

## Project Background

**Chunkoid NG (Next-Generation)** is a modernized, rebuilt Android toolkit for Minecraft worlds and resource packs, maintained by **EncoreTeam**.

- **Origins and Transition**: The project originated from Chunkoid, independently created by **Dozener (DozenesStudio)**. Upon their transition to university, maintenance was handed over to **DICECAN (EncoreTeam)** to continue active development.
- **Open-Source License**: Strictly adheres to the original **[GNU General Public License v3.0 (GPLv3)](LICENSE)**.
- **Founder Attribution**: Founder attribution to Dozener is permanently retained across code repositories, documentation, and the application's About screen.

The latest public release is **1.0.0 Release** (featuring a unified Material 3 Expressive design system across all screens, the new Conversion History sheet with Shizuku one-click import for NetEase Chinese Edition & Java launchers, bundled Chunker CLI upgraded to `1.22.1` with Bedrock 1.26.70 / Java 26.4 support, automatic NetEase player speed fix on decryption, and the full Schematic & Structure Manager with 14,184 block mappings).

---

## Features

- **World Conversion (Chunker 1.22.1 in 1.0.0 Release)**: Bundled Chunker CLI upgraded to **1.22.1** (supporting up to Bedrock `1.26.70` and Java `26.4`, plus Bedrock LevelDB compaction toggle); bidirectional conversion between Java Edition and Bedrock Edition (BE) with automatic gamerule sync, version mapping, cross-version compatibility warnings, and foreground service persistence.
- **Conversion History & Cross-Tool Handoff (New in 1.0.0 Release)**: Edge-to-edge MD3E Conversion History overlay with record inspection, `.mcworld`/`.zip`/folder export, Shizuku one-click import to NetEase Chinese Edition and Java launchers (FCL / Zalith / Pojav), and direct cached-world handoff to Converter, Pruner, NBT Editor, Structure Manager, or Decryptor.
- **Schematic & Structure Manager**: Migrated and modernized from EncoreS2M; supports `.litematic` / `.schem` / `.schematic` / `.mcstructure` multi-structure assembly, creating/injecting `.mcworld` saves, and exporting `.mcstructure`; features **unlimited-block** isometric 3D / 2D top-down voxel preview with Y-axis slicing, Bedrock LevelDB structure template (`structuretemplate_*`) scanning & single/batch export, and 14,184 up-to-date Java → Bedrock block state mappings.
- **Smart Bi-directional Entity Migration**: Full entity migration pipeline supporting JE ↔ BE and same-platform cross-version conversion (including 1.26.70 / 26.4 entities such as `frostbite` and `ice_ball`); preserves villager trades (`Offers.Recipes`), enchanted books, hopper/chest minecart inventories, and cat/shulker/boat variants; fixes cross-chunk leashes, empty vehicle persistence, and equine movement/jump attributes, while automatically filtering modded entities.
- **MAID™ Security & Resource Governance**: Built-in **MAID™** (**M**anaged **A**rchitecture for **I**ntegrity & **D**efense) framework providing centralized Zip-Slip directory traversal blocking, multi-tier archive quotas, zip bomb circuit breaking, and binary magic number verification.
- **Gentle Truncation Strategy**: Oversized resource pack animation frames and extreme MIDI note counts are safely clamped to device hardware thresholds without interrupting the workflow, preventing out-of-memory crashes while recording audit logs.
- **MAID™ Inspection Dashboard & Live Audit**: A dedicated in-app dashboard accessible via Settings to monitor device compute score, ART heap watermarks, active quotas, and recent security events with one-click report export.
- **NBT & LevelDB Editor**: Parse and edit `.dat`, `.mca`, `level.dat`, LevelDB key-value entries, and full `.mcworld`/`.zip` archives; includes virtual paging for large arrays and semantic tags for common data fields.
- **2D Chunk Visualizer & Pruning**: Grid-based chunk inspection across dimensions (Overworld / Nether / The End), with unvisited 0-tick chunk pruning and dimension trimming to reduce world size.
- **Resource Pack Converter**: Bidirectional conversion between Java and Bedrock resource packs, resolving blockstates, models, and MCMETA texture strip stitching.
- **MIDI to Redstone Music**: Parse MIDI tracks to construct compact serpentine redstone noteblock contraptions, directly written into LevelDB flat worlds or injected into existing saves.
- **NetEase World Decryption**: XOR-based decryption and passive encryption for NetEase Bedrock saves, automatically fixing abnormal `minecraft:movement` player speed (`0.7` → `0.1`) upon decryption.
- **Sandbox Runtime & Performance Tuning**: Embedded OpenJDK 17 runtime with automatic device profiling and selectable memory profiles (Low Memory / Balanced / Aggressive / Custom) to avoid OOM crashes during large world processing.
- **Isolated Crash Handler**: Crash diagnosis running in an isolated `:crash` process to capture hardware snapshots, audit logs, and export stack traces safely.

---

## System Requirements

- **Operating System**: Android 8.0 (API 27) or higher
- **CPU Architecture**: 64-bit ARM only (`arm64-v8a`)
- **Recommended Memory**: 4GB+ RAM (6GB+ recommended for large Java world conversions)
- **Storage**: Minimum 100MB free space for unpacking the embedded OpenJDK runtime on first launch

---

## Build Instructions

Built with modern Android tooling:
- **Kotlin** 2.0+
- **Jetpack Compose** (Material Design 3)
- **LevelDB**: Pure-Java `leveldb-mcpe-java` engine with `SafeEnv` safety wrapper

Run the following command to assemble a Debug APK:

```bash
./gradlew assembleDebug
```

> **Note**: The first build will automatically download and unpack pre-built aarch64 OpenJDK and Chunker CLI binaries.

---

## License and Acknowledgements

- Licensed under the **GNU General Public License v3.0**, see [LICENSE](LICENSE).
- Core conversion engine powered by [Chunker CLI 1.22.1](https://github.com/HiveGamesOSS/Chunker) (The Hive, MIT License).
- Schematic conversion and voxel preview migrated from **EncoreS2M (`schem2mcworld`)** (EncoreTeam, GPLv3 / MIT), upgraded with full Chunker block state mappings.
- Core open-source dependencies: [NBT-Manipulator](https://github.com/PowerNukkit/NBT-Manipulator) (PowerNukkit, MIT), [leveldb-mcpe-java](https://github.com/HiveGamesOSS/leveldb-mcpe-java) (HiveGamesOSS, Apache 2.0), [Shizuku API](https://github.com/RikkaApps/Shizuku-API) (RikkaApps, Apache 2.0), [NetEaseDecryptorSDK](https://github.com/Dicecan/NetEaseDecryptorSDK) (Dicecan, GPLv3), [XOR-MC-Archive-Decrypt](https://github.com/HTMonkeyG/XOR-MC-Archive-Decrypt) (HTMonkeyG, GPLv3), [Google Guava](https://github.com/google/guava) (Apache 2.0), [OpenJDK 17](https://openjdk.org) (GPLv2 + CE), and [Jetpack Compose](https://developer.android.com/jetpack/compose) (Apache 2.0).
- Sincere thanks to founder **Dozener** for their exceptional foundation and open-source contributions.
- Special thanks to [**FreneticWind60**](https://github.com/FreneticWind60/) for their tremendous help and technical support across various aspects of the project, especially entity conversion.
- We consistently credit every upstream library, license, and contributor prominently in our README, website, and in-app About page — true open-source respect is practiced openly, not tucked away in an obscure corner.
