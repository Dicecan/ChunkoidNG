package com.noches.chunkoidng.ui.screens.history

import com.noches.chunkoidng.core.world.ConversionHistoryRecord
import com.noches.chunkoidng.core.world.Edition
import com.noches.chunkoidng.core.world.WorldHandoffTicket

/** 详情页"导出与分享"菜单项。 */
enum class HistoryExportAction {
    /** 基岩版为 `.mcworld`，其余为 `.zip`。 */
    ARCHIVE,
    FOLDER,
    /** 仅基岩版国际版。 */
    IMPORT_GAME,
    /** 仅中国版存档：Shizuku 替换进中国版游戏目录。 */
    IMPORT_CHINESE,
    /** 仅 Java 版存档：Shizuku / SAF 送进 Java 启动器。 */
    IMPORT_JAVA,
    /** 仅在已有导出位置时出现。 */
    COPY_EXPORT_URI
}

/** 详情页"发送到……"菜单项。 */
enum class HistorySendAction(val route: String, val hint: WorldHandoffTicket.Hint? = null) {
    CONVERTER("world_converter"),
    PRUNER("dimension_pruner"),
    NBT("nbt_editor"),
    STRUCTURE("structure_manager"),
    ENCRYPT("netease_crypt", WorldHandoffTicket.Hint.CRYPT_ENCRYPT),
    DECRYPT("netease_crypt", WorldHandoffTicket.Hint.CRYPT_DECRYPT)
}

/**
 * 转换记录可执行动作的纯函数矩阵，按**缓存存档的目标版本**判断。
 *
 * | 缓存存档 | 导出与分享 | 发送到…… |
 * | --- | --- | --- |
 * | Java 版 | 压缩包(.zip) / 文件夹 | 转换工作台、维度裁剪、NBT 编辑 |
 * | 基岩版国际版 | 压缩包(.mcworld) / 文件夹 / 导入游戏 | 转换工作台、维度裁剪、NBT 编辑、投影/结构管理、网易加密 |
 * | 中国版 | 压缩包(.zip) / 文件夹 | 仅网易解密 |
 *
 * 不支持的项不出现（而不是置灰）；缓存缺失时导出与发送都不提供。
 */
object HistoryActions {
    fun exportActions(record: ConversionHistoryRecord, hasCache: Boolean): List<HistoryExportAction> {
        if (!hasCache) return emptyList()
        return buildList {
            add(HistoryExportAction.ARCHIVE)
            add(HistoryExportAction.FOLDER)
            if (record.targetEdition == Edition.BEDROCK) add(HistoryExportAction.IMPORT_GAME)
            if (record.targetEdition == Edition.NETEASE) add(HistoryExportAction.IMPORT_CHINESE)
            if (record.targetEdition == Edition.JAVA) add(HistoryExportAction.IMPORT_JAVA)
            if (record.exportedUri != null) add(HistoryExportAction.COPY_EXPORT_URI)
        }
    }

    fun sendActions(record: ConversionHistoryRecord, hasCache: Boolean): List<HistorySendAction> {
        if (!hasCache) return emptyList()
        return when (record.targetEdition) {
            Edition.JAVA -> listOf(HistorySendAction.CONVERTER, HistorySendAction.PRUNER, HistorySendAction.NBT)
            Edition.BEDROCK -> listOf(
                HistorySendAction.CONVERTER,
                HistorySendAction.PRUNER,
                HistorySendAction.NBT,
                HistorySendAction.STRUCTURE,
                HistorySendAction.ENCRYPT
            )
            Edition.NETEASE -> listOf(HistorySendAction.DECRYPT)
            Edition.UNKNOWN -> emptyList()
        }
    }

    /** 导出为压缩包时是否使用基岩版 `.mcworld` 扩展名。 */
    fun exportAsMcworld(record: ConversionHistoryRecord): Boolean = record.targetEdition == Edition.BEDROCK
}
