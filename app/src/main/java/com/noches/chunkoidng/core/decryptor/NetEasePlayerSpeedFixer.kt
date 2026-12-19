package com.noches.chunkoidng.core.decryptor

import br.com.gamemods.nbtmanipulator.NbtCompound
import br.com.gamemods.nbtmanipulator.NbtFloat
import br.com.gamemods.nbtmanipulator.NbtIO
import br.com.gamemods.nbtmanipulator.NbtList
import br.com.gamemods.nbtmanipulator.NbtString
import com.noches.chunkoidng.core.leveldb.SafeEnv
import org.iq80.leveldb.CompressionType
import org.iq80.leveldb.Options
import org.iq80.leveldb.impl.DbImpl
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets

data class SpeedFixResult(
    val fixedPlayers: Int = 0,
    val checkedPlayers: Int = 0
)

object NetEasePlayerSpeedFixer {

    private const val LOCAL_PLAYER_KEY = "~local_player"
    private const val SERVER_PLAYER_PREFIX = "player_server_"
    private const val MOVEMENT_ATTR_NAME = "minecraft:movement"
    const val NORMAL_MOVEMENT_SPEED = 0.1f
    private const val ABNORMAL_SPEED_THRESHOLD = 0.2f

    fun fixWorldDb(dbDir: File): SpeedFixResult {
        if (!dbDir.isDirectory) return SpeedFixResult()

        val options = Options().apply {
            createIfMissing(false)
            compressionType(CompressionType.ZLIB_RAW)
        }

        var checked = 0
        var fixed = 0

        val db = try {
            DbImpl(options, dbDir.absolutePath, SafeEnv())
        } catch (_: Exception) {
            return SpeedFixResult()
        }

        try {
            val targetKeys = LinkedHashSet<ByteArrayKey>()
            val localKeyBytes = LOCAL_PLAYER_KEY.toByteArray(StandardCharsets.UTF_8)
            if (db.get(localKeyBytes) != null) {
                targetKeys.add(ByteArrayKey(localKeyBytes))
            }

            val prefixBytes = SERVER_PLAYER_PREFIX.toByteArray(StandardCharsets.UTF_8)
            val iterator = db.iterator()
            try {
                iterator.seekToFirst()
                while (iterator.hasNext()) {
                    val entry = iterator.next()
                    val k = entry.key
                    if (startsWith(k, prefixBytes)) {
                        targetKeys.add(ByteArrayKey(k))
                    }
                }
            } finally {
                iterator.close()
            }

            for (keyWrapper in targetKeys) {
                val raw = db.get(keyWrapper.bytes) ?: continue
                checked++
                val updated = fixPlayerNbtBytes(raw)
                if (updated != null) {
                    db.put(keyWrapper.bytes, updated)
                    fixed++
                }
            }
        } finally {
            db.close()
        }

        return SpeedFixResult(fixedPlayers = fixed, checkedPlayers = checked)
    }

    fun fixPlayerNbtBytes(rawBytes: ByteArray): ByteArray? {
        val nbtFile = try {
            NbtIO.readNbtFile(
                inputStream = ByteArrayInputStream(rawBytes),
                compressed = false,
                littleEndian = true,
                readHeaders = false
            )
        } catch (_: Exception) {
            return null
        }

        val root = nbtFile.tag as? NbtCompound ?: return null
        val attributes = root["Attributes"] as? NbtList<*> ?: return null

        var modified = false
        for (item in attributes) {
            val compound = item as? NbtCompound ?: continue
            val name = (compound["Name"] as? NbtString)?.value ?: continue
            if (name != MOVEMENT_ATTR_NAME) continue

            val baseVal = (compound["Base"] as? NbtFloat)?.value
            val currentVal = (compound["Current"] as? NbtFloat)?.value

            val baseAbnormal = baseVal != null && baseVal > ABNORMAL_SPEED_THRESHOLD
            val currentAbnormal = currentVal != null && currentVal > ABNORMAL_SPEED_THRESHOLD

            if (baseAbnormal || currentAbnormal) {
                if (baseVal != null) {
                    compound["Base"] = NbtFloat(NORMAL_MOVEMENT_SPEED)
                }
                if (currentVal != null) {
                    compound["Current"] = NbtFloat(NORMAL_MOVEMENT_SPEED)
                }
                modified = true
            }
        }

        if (!modified) return null

        val baos = ByteArrayOutputStream(rawBytes.size)
        NbtIO.writeNbtFile(baos, nbtFile, compressed = false, littleEndian = true)
        return baos.toByteArray()
    }

    private fun startsWith(bytes: ByteArray, prefix: ByteArray): Boolean {
        if (bytes.size < prefix.size) return false
        for (i in prefix.indices) {
            if (bytes[i] != prefix[i]) return false
        }
        return true
    }

    private class ByteArrayKey(val bytes: ByteArray) {
        override fun equals(other: Any?): Boolean = other is ByteArrayKey && bytes.contentEquals(other.bytes)
        override fun hashCode(): Int = bytes.contentHashCode()
    }
}
