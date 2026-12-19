package com.noches.chunkoidng

import br.com.gamemods.nbtmanipulator.NbtCompound
import br.com.gamemods.nbtmanipulator.NbtFile
import br.com.gamemods.nbtmanipulator.NbtFloat
import br.com.gamemods.nbtmanipulator.NbtIO
import br.com.gamemods.nbtmanipulator.NbtList
import br.com.gamemods.nbtmanipulator.NbtString
import com.noches.chunkoidng.core.decryptor.NetEasePlayerSpeedFixer
import com.noches.chunkoidng.core.leveldb.SafeEnv
import org.iq80.leveldb.CompressionType
import org.iq80.leveldb.Options
import org.iq80.leveldb.impl.DbImpl
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets

class NetEasePlayerSpeedFixerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun buildPlayerNbt(movementBase: Float, movementCurrent: Float): ByteArray {
        val healthAttr = NbtCompound().apply {
            this["Name"] = NbtString("minecraft:health")
            this["Base"] = NbtFloat(20f)
            this["Current"] = NbtFloat(20f)
        }
        val moveAttr = NbtCompound().apply {
            this["Name"] = NbtString("minecraft:movement")
            this["Base"] = NbtFloat(movementBase)
            this["Current"] = NbtFloat(movementCurrent)
            this["DefaultMax"] = NbtFloat(Float.MAX_VALUE)
            this["DefaultMin"] = NbtFloat(0f)
            this["Max"] = NbtFloat(Float.MAX_VALUE)
            this["Min"] = NbtFloat(0f)
        }
        val root = NbtCompound().apply {
            this["Attributes"] = NbtList(listOf(healthAttr, moveAttr))
        }
        val baos = ByteArrayOutputStream()
        NbtIO.writeNbtFile(baos, NbtFile("", root), compressed = false, littleEndian = true)
        return baos.toByteArray()
    }

    private fun readMovementAttr(bytes: ByteArray): Pair<Float, Float> {
        val nbtFile = NbtIO.readNbtFile(ByteArrayInputStream(bytes), compressed = false, littleEndian = true)
        val root = nbtFile.tag as NbtCompound
        val attrs = root["Attributes"] as NbtList<*>
        val move = attrs.map { it as NbtCompound }.first { (it["Name"] as NbtString).value == "minecraft:movement" }
        return Pair((move["Base"] as NbtFloat).value, (move["Current"] as NbtFloat).value)
    }

    @Test
    fun testFixAbnormalMovementSpeedInLevelDb() {
        val dbDir = File(tempFolder.root, "db").apply { mkdirs() }
        val options = Options().apply {
            createIfMissing(true)
            compressionType(CompressionType.ZLIB_RAW)
        }

        val db = DbImpl(options, dbDir.absolutePath, SafeEnv())
        try {
            db.put("~local_player".toByteArray(StandardCharsets.UTF_8), buildPlayerNbt(0.7f, 0.7f))
            db.put("player_server_abc".toByteArray(StandardCharsets.UTF_8), buildPlayerNbt(0.7f, 0.7f))
            db.put("player_server_normal".toByteArray(StandardCharsets.UTF_8), buildPlayerNbt(0.1f, 0.13f))
        } finally {
            db.close()
        }

        val result = NetEasePlayerSpeedFixer.fixWorldDb(dbDir)
        assertEquals(3, result.checkedPlayers)
        assertEquals(2, result.fixedPlayers)

        val verifyDb = DbImpl(Options().apply { createIfMissing(false); compressionType(CompressionType.ZLIB_RAW) }, dbDir.absolutePath, SafeEnv())
        try {
            val local = readMovementAttr(verifyDb.get("~local_player".toByteArray(StandardCharsets.UTF_8)))
            assertEquals(0.1f, local.first, 0.0001f)
            assertEquals(0.1f, local.second, 0.0001f)

            val serverFixed = readMovementAttr(verifyDb.get("player_server_abc".toByteArray(StandardCharsets.UTF_8)))
            assertEquals(0.1f, serverFixed.first, 0.0001f)
            assertEquals(0.1f, serverFixed.second, 0.0001f)

            val serverNormal = readMovementAttr(verifyDb.get("player_server_normal".toByteArray(StandardCharsets.UTF_8)))
            assertEquals(0.1f, serverNormal.first, 0.0001f)
            assertEquals(0.13f, serverNormal.second, 0.0001f)
        } finally {
            verifyDb.close()
        }
    }
}
