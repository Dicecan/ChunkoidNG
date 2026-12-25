package com.noches.chunkoidng.ui.screens.history

import com.noches.chunkoidng.core.world.ConversionHistoryRecord
import com.noches.chunkoidng.core.world.Edition
import com.noches.chunkoidng.core.world.TaskKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 中国版存档能力矩阵：不能加密为网易版，也不能发送到存档转换。 */
class HistoryActionsTest {

    private fun record(target: Edition, exportedUri: String? = null): ConversionHistoryRecord =
        ConversionHistoryRecord(
            id = "r1",
            createdAt = 0L,
            finishedAt = 0L,
            worldName = "world",
            kind = TaskKind.CONVERT,
            sourceEdition = Edition.JAVA,
            targetEdition = target,
            targetVersion = null,
            durationMs = 0L,
            sizeBytes = 0L,
            iconPath = null,
            exportedUri = exportedUri,
            worldDir = null
        )

    @Test
    fun `bedrock can encrypt but not decrypt`() {
        val actions = HistoryActions.sendActions(record(Edition.BEDROCK), hasCache = true)
        assertTrue(actions.contains(HistorySendAction.ENCRYPT))
        assertFalse(actions.contains(HistorySendAction.DECRYPT))
        assertEquals(
            listOf(HistorySendAction.CONVERTER, HistorySendAction.PRUNER, HistorySendAction.NBT, HistorySendAction.STRUCTURE),
            actions.take(4)
        )
    }

    @Test
    fun `netease can only decrypt`() {
        val actions = HistoryActions.sendActions(record(Edition.NETEASE), hasCache = true)
        assertEquals(listOf(HistorySendAction.DECRYPT), actions)
    }

    @Test
    fun `java has no crypt or structure`() {
        val actions = HistoryActions.sendActions(record(Edition.JAVA), hasCache = true)
        assertEquals(
            listOf(HistorySendAction.CONVERTER, HistorySendAction.PRUNER, HistorySendAction.NBT),
            actions
        )
    }

    @Test
    fun `unknown edition has no send actions`() {
        assertTrue(HistoryActions.sendActions(record(Edition.UNKNOWN), hasCache = true).isEmpty())
    }

    @Test
    fun `missing cache disables everything`() {
        assertTrue(HistoryActions.exportActions(record(Edition.BEDROCK), hasCache = false).isEmpty())
        assertTrue(HistoryActions.sendActions(record(Edition.BEDROCK), hasCache = false).isEmpty())
    }

    @Test
    fun `bedrock export offers import game and mcworld`() {
        val exports = HistoryActions.exportActions(record(Edition.BEDROCK), hasCache = true)
        assertTrue(exports.contains(HistoryExportAction.ARCHIVE))
        assertTrue(exports.contains(HistoryExportAction.FOLDER))
        assertTrue(exports.contains(HistoryExportAction.IMPORT_GAME))
        assertFalse(exports.contains(HistoryExportAction.COPY_EXPORT_URI))
        assertTrue(HistoryActions.exportAsMcworld(record(Edition.BEDROCK)))
    }

    @Test
    fun `netease export is zip without import game`() {
        val exports = HistoryActions.exportActions(record(Edition.NETEASE), hasCache = true)
        assertTrue(exports.contains(HistoryExportAction.ARCHIVE))
        assertFalse(exports.contains(HistoryExportAction.IMPORT_GAME))
        assertFalse(HistoryActions.exportAsMcworld(record(Edition.NETEASE)))
        assertFalse(HistoryActions.exportAsMcworld(record(Edition.JAVA)))
    }

    @Test
    fun `copy export uri only when location exists`() {
        val exports = HistoryActions.exportActions(record(Edition.JAVA, exportedUri = "content://out"), hasCache = true)
        assertTrue(exports.contains(HistoryExportAction.COPY_EXPORT_URI))
    }
}
