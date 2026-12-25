# ChunkoidNG 外部 Intent 与 Deep Link 调用指南

本文档说明第三方应用、启动器、文件管理器、自动化工具或 ADB 如何通过 **Deep Link (`chunkoidng://`)**、**自定义 Action (`com.noches.chunkoidng.action.OPEN_TOOL`)** 以及系统标准 **打开方式 (`ACTION_VIEW`) / 分享 (`ACTION_SEND`)** 调用 ChunkoidNG。

> 实现参考：[ExternalIntentParser.kt](../app/src/main/java/com/noches/chunkoidng/ui/navigation/ExternalIntentParser.kt)、[AndroidManifest.xml](../app/src/main/AndroidManifest.xml)

---

## 1. Deep Link 调用（`chunkoidng://`）

ChunkoidNG 的 `MainActivity` 注册了 `chunkoidng` Scheme（`ACTION_VIEW` + `DEFAULT` + `BROWSABLE`）。

### 1.1 基本格式

```text
chunkoidng://<route_or_alias>?uri=<encoded_uri>&path=<encoded_path>&mode=<encrypt|decrypt>
```

### 1.2 支持的路由与别名

| 目标页面 | 可用 Host / 别名（不区分大小写） | 说明 |
| :--- | :--- | :--- |
| 世界转换器 | `world_converter`、`converter`、`world` | Java ↔ 基岩版世界转换 |
| 维度裁剪 | `dimension_pruner`、`pruner` | 维度与无用区块裁剪 |
| 网易加解密 | `netease_crypt`、`crypt`、`decrypt`、`decryptor` | 网易版存档解密 / 被动加密 |
| NBT 编辑器 | `nbt_editor`、`nbt` | NBT / LevelDB 树形编辑；接收存档时默认打开 `level.dat`（基岩版打开 `db/`） |
| 资源包转换 | `pack_converter`、`pack` | Java ↔ 基岩版资源包 / 附加包转换 |
| MIDI 转换器 | `midi_converter`、`midi` | MIDI 转红石音乐 |
| 投影 / 结构管理 | `structure_manager`、`structure`、`schematic` | 投影文件互转；接收**基岩版**存档时作为"注入已有存档"的基底 |
| 沙盒终端 | `console`、`terminal` | OpenJDK 17 / Chunker CLI 终端 |
| 转换历史 | `history`、`conversion_history` | 回到功能主页并弹出历史记录底部面板（不再是独立页面） |
| 功能主页 | `features` | 主工具库页面 |
| 教程 | `tutorial` | 文档与 FAQ |
| 设置 | `settings` | 应用设置与性能配置 |
| 关于 | `about` | 版本与开源致谢 |

> 若未识别到已知别名，将默认跳转至 `features`（功能主页）。

### 1.3 Query 参数

| 参数 | 适用页面 | 说明 |
| :--- | :--- | :--- |
| `uri` | 世界转换 / 维度裁剪 / 网易加解密 / NBT / 结构管理 / 资源包 / MIDI | URL 编码后的 `content://` 或 `file://` 文件 URI，进入页面后自动加载 |
| `path` | 所有"存档接收页"（世界转换 / 维度裁剪 / 网易加解密 / NBT / 结构管理） | 本地存档目录路径（如已解包的世界目录），以目录形式直接交接 |
| `mode` | `netease_crypt` | 传入 `encrypt` 进入被动加密模式，其余值进入解密模式 |

### 1.3.1 存档交接（World Handoff）语义

世界转换、维度裁剪、网易加解密、NBT 编辑器、投影 / 结构管理这五个页面实现了统一的存档接收接口（`WorldIntakeReceiver`）。
凡是通过 `path`（目录）、`uri`（SAF 目录树或 `.mcworld` / `.mctemplate` / `.zip` 压缩包）投递到这些页面的内容，都会被当作**一份完整存档**处理：

1. 应用先登记一张存档票据，再跳转到目标页；
2. 目标页把存档落地到自己的工作区（解压 / 复制，带进度），并识别其版本类型（Java 版 / 基岩版 / 网易版）；
3. 版本类型不被该页接受时（例如把 Java 版目录交给结构管理、把网易版交给 NBT 编辑器），页面会提示"该功能无法接收 xx 存档"而不会继续。

| 页面 | 接受的存档类型 | 落地后的默认行为 |
| :--- | :--- | :--- |
| 世界转换 | Java 版、基岩版 | 直接进入已选档状态（网易版请先解密） |
| 维度裁剪 | Java 版、基岩版 | 直接进入已选档状态（网易版请先解密） |
| 网易加解密 | 基岩版（加密）、网易版（解密） | 按 `mode` 或存档类型选择加密 / 解密 |
| NBT 编辑器 | Java 版、基岩版 | Java 版打开 `level.dat`，基岩版打开 `db/` LevelDB |
| 投影 / 结构管理 | 基岩版 | 打成临时 `.mcworld` 作为"注入已有存档"的基底；**例外**：直接以文件形式传入的 `.mcworld` 仍进入"导出结构"扫描页 |

> 应用内的历史记录面板也使用同一机制：面板中的"发送到转换器 / 维度裁剪 / 结构管理 / 加密 / 解密"就是把缓存的存档目录作为票据投递给目标页。

### 1.4 Deep Link 示例

**Kotlin：**

```kotlin
val uri = Uri.parse("chunkoidng://world_converter")
val intent = Intent(Intent.ACTION_VIEW, uri).apply {
    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}
context.startActivity(intent)
```

**携带文件 URI 调用 NBT 编辑器：**

```kotlin
val fileUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", nbtFile)
val deepLink = Uri.Builder()
    .scheme("chunkoidng")
    .authority("nbt_editor")
    .appendQueryParameter("uri", fileUri.toString())
    .build()

val intent = Intent(Intent.ACTION_VIEW, deepLink).apply {
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
}
context.startActivity(intent)
```

> **注意**：通过 `chunkoidng://...?uri=...` 传递 `FileProvider` 的 `content://` URI 时，Android 系统不会自动把 Query 参数里的 URI 授权给目标应用，需提前对 `com.noches.chunkoidng` 调用 `context.grantUriPermission(...)`，或改用下方的 **Intent `setData` / `EXTRA_STREAM` + `FLAG_GRANT_READ_URI_PERMISSION`** 方式。

**ADB 命令行测试：**

```bash
adb shell am start -a android.intent.action.VIEW -d "chunkoidng://console"
adb shell am start -a android.intent.action.VIEW -d "chunkoidng://netease_crypt?mode=decrypt"
```

---

## 2. 自定义 Action 调用（`OPEN_TOOL`）

适合第三方应用以显式或隐式 `Intent` 直接拉起指定工具并附带文件 URI 或目录路径。

### 2.1 Action 与 Extras 定义

- **Action**：`com.noches.chunkoidng.action.OPEN_TOOL`
- **Extras**：

| Extra Key | 类型 | 说明 |
| :--- | :--- | :--- |
| `com.noches.chunkoidng.extra.TARGET_ROUTE` | `String` | 目标路由或别名（优先级最高） |
| `route` / `tool` | `String` | 目标路由或别名的简写 Key |
| `handoff_dir` / `world_path` | `String` | 本地存档目录路径，对 §1.3.1 中的所有存档接收页生效（未指定路由时默认打开 `world_converter`） |
| `mode` | `String` | `netease_crypt` 模式：`encrypt` 或 `decrypt` |
| `uri` | `Uri` 或 `String` | 传入文件 URI（也可直接通过 `intent.setData(uri)` 或 `Intent.EXTRA_STREAM` 传递） |

### 2.2 调用示例

**Kotlin（推荐，可自动传递临时读权限）：**

```kotlin
val intent = Intent("com.noches.chunkoidng.action.OPEN_TOOL").apply {
    setPackage("com.noches.chunkoidng")
    putExtra("route", "pack_converter")
    setDataAndType(packContentUri, "application/zip")
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
}
context.startActivity(intent)
```

**ADB 测试：**

```bash
adb shell am start -a com.noches.chunkoidng.action.OPEN_TOOL --es route midi_converter
```

---

## 3. 系统“用其他应用打开”与“分享”集成

ChunkoidNG 已在 `AndroidManifest.xml` 中为 `MainActivity`（`launchMode="singleTop"`）注册了系统入口：

1. **用其他应用打开（`ACTION_VIEW`）**
   - 支持 `content://` 与 `file://`
   - 支持常见 MIME 类型：`application/zip`、`application/x-zip-compressed`、`application/octet-stream`、`application/x-gzip`、`audio/midi`、`audio/x-midi`、`application/x-midi`
   - 支持文件后缀匹配（`*/*`）：`.mcworld`、`.mctemplate`、`.mcpack`、`.mcaddon`、`.mcstructure`、`.nbt`、`.dat`、`.dat_old`、`.mca`、`.mid`、`.midi`、`.zip`
2. **系统分享（`ACTION_SEND`）**
   - 支持接收 `EXTRA_STREAM` / `ClipData` / `data` 中的文件 URI

### 3.1 自动分流规则

当通过 `ACTION_VIEW` 或 `ACTION_SEND` 传入文件时，ChunkoidNG 会根据文件名后缀与 MIME 类型自动路由：

| 文件后缀 / MIME | 行为 | 目标页面 |
| :--- | :--- | :--- |
| `.mcworld`、`.mctemplate` | 直接打开并加载 | 世界转换器 (`world_converter`) |
| `.mcpack`、`.mcaddon` | 直接打开并加载 | 资源包转换 (`pack_converter`) |
| `.dat`、`.dat_old`、`.nbt`、`.mca`、`.mcstructure` | 直接打开并加载 | NBT 编辑器 (`nbt_editor`) |
| `.mid`、`.midi`、`audio/midi`、`audio/x-midi`、`application/x-midi` | 直接打开并加载 | MIDI 转换器 (`midi_converter`) |
| `.litematic`、`.schem`、`.schematic` | 直接打开并加载 | 投影 / 结构管理 (`structure_manager`) |
| `.zip` 或无法识别后缀/MIME | 弹出工具选择对话框 | 可选：世界转换 / 资源包转换 / 网易加解密 / 维度裁剪 / NBT 编辑器 |

在工具选择对话框中把 `.zip` 选到"世界转换 / 网易加解密 / 维度裁剪 / NBT 编辑器"时，该压缩包按存档交接（§1.3.1）解压并加载；选到"资源包转换"时按普通文件处理。

---

## 4. 注意事项

1. **URI 临时权限**：通过 `ACTION_VIEW`、`ACTION_SEND` 或 `OPEN_TOOL` 传入 `content://` URI 时，调用方务必加上 `Intent.FLAG_GRANT_READ_URI_PERMISSION`。ChunkoidNG 会直接通过 `ContentResolver.openInputStream` 读取并缓存到内部工作区，不依赖持久化的 URI 权限（`takePersistableUriPermission`）。
2. **`singleTop` 热复用**：`MainActivity` 使用 `android:launchMode="singleTop"` 并重写了 `onNewIntent`，应用已在后台运行时再次收到外部 Intent 不会重复创建 Activity 实例，会直接在当前实例中响应跳转。
