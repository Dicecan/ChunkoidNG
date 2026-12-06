package com.noches.chunkoidng.core.structure.writer

import br.com.gamemods.nbtmanipulator.*
import com.noches.chunkoidng.core.leveldb.BedrockBlockState
import com.noches.chunkoidng.core.leveldb.BitArray
import com.noches.chunkoidng.core.leveldb.SafeEnv
import com.noches.chunkoidng.core.structure.mapper.BlockStateMapper
import com.noches.chunkoidng.core.structure.mapper.FallbackPolicy
import com.noches.chunkoidng.core.structure.mapper.MappingDataLoader
import com.noches.chunkoidng.core.structure.model.*
import com.noches.chunkoidng.core.structure.parser.StructureParserFactory
import com.noches.chunkoidng.core.structure.terrain.CoordinateTransformer
import com.noches.chunkoidng.core.structure.terrain.WorldPlacementBounds
import com.noches.chunkoidng.core.structure.terrain.WorldTerrainGenerator
import com.noches.chunkoidng.maid.Maid
import org.iq80.leveldb.CompressionType
import org.iq80.leveldb.Options
import org.iq80.leveldb.impl.DbImpl
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

object StructureSubChunkCodec {

    const val SUBCHUNK_SIZE = 4096
    const val DEFAULT_STORAGE_VERSION: Byte = 8

    fun getLocalIndex(localX: Int, localY: Int, localZ: Int): Int =
        (localX shl 8) or (localZ shl 4) or localY

    fun encode(
        blocks: Array<BedrockBlockState>,
        storageVersion: Byte = DEFAULT_STORAGE_VERSION,
        subChunkIndex: Byte = 0
    ): ByteArray {
        require(blocks.size == SUBCHUNK_SIZE) {
            "SubChunk blocks array must have exactly $SUBCHUNK_SIZE elements, got ${blocks.size}"
        }

        val palette = mutableListOf<BedrockBlockState>()
        val paletteMap = HashMap<BedrockBlockState, Int>()
        for (b in blocks) {
            if (!paletteMap.containsKey(b)) {
                paletteMap[b] = palette.size
                palette.add(b)
            }
        }

        val bitsPerBlock = BitArray.getOptimalBitsPerBlock(palette.size)
        val bitArray = BitArray(bitsPerBlock, SUBCHUNK_SIZE)
        for (i in 0 until SUBCHUNK_SIZE) {
            bitArray[i] = paletteMap[blocks[i]] ?: 0
        }

        val baos = ByteArrayOutputStream(SUBCHUNK_SIZE + palette.size * 64)
        baos.write(storageVersion.toInt())
        baos.write(1) // layerCount = 1
        if (storageVersion.toInt() == 9) {
            baos.write(subChunkIndex.toInt())
        }

        val layerHeader = (bitsPerBlock shl 1) or 0
        baos.write(layerHeader)

        for (word in bitArray.words) {
            baos.write(word and 0xFF)
            baos.write((word ushr 8) and 0xFF)
            baos.write((word ushr 16) and 0xFF)
            baos.write((word ushr 24) and 0xFF)
        }

        val paletteSize = palette.size
        baos.write(paletteSize and 0xFF)
        baos.write((paletteSize ushr 8) and 0xFF)
        baos.write((paletteSize ushr 16) and 0xFF)
        baos.write((paletteSize ushr 24) and 0xFF)

        for (state in palette) {
            writeTagLE(state.toNbt(), baos)
        }

        return baos.toByteArray()
    }

    /**
     * 解码基岩版 SubChunk（完整兼容 storageVersion 8 与 9！）
     */
    fun decode(bytes: ByteArray): Array<BedrockBlockState>? {
        if (bytes.size < 3) return null
        return try {
            var offset = 0
            val storageVersion = bytes[offset++].toInt() and 0xFF
            val layerCount = bytes[offset++].toInt() and 0xFF
            if (layerCount <= 0) return null

            // 修复 Bug：基岩版 1.18+ storageVersion 9 在 layerCount 后多 1 字节 subChunkIndex
            if (storageVersion == 9) {
                if (offset >= bytes.size) return null
                offset++
            }

            if (offset >= bytes.size) return null
            val layerHeader = bytes[offset++].toInt() and 0xFF
            val bitsPerBlock = layerHeader ushr 1

            if (bitsPerBlock == 0) {
                if (offset >= bytes.size) return Array(SUBCHUNK_SIZE) { BedrockBlockState.AIR }
                // 0-bit palette 可能有或没有 4 字节 paletteSize，安全探测 NBT 起始字节 0x0A
                val bais = if (bytes[offset] == 0x0A.toByte()) {
                    ByteArrayInputStream(bytes, offset, bytes.size - offset)
                } else {
                    if (offset + 4 > bytes.size) return null
                    offset += 4
                    ByteArrayInputStream(bytes, offset, bytes.size - offset)
                }
                val rootTag = readTagLE(bais) ?: return Array(SUBCHUNK_SIZE) { BedrockBlockState.AIR }
                val singleState = nbtToBedrockState(rootTag)
                return Array(SUBCHUNK_SIZE) { singleState }
            }

            if (bitsPerBlock !in BitArray.VALID_BITS_PER_BLOCK) return null

            val wordsCount = BitArray.calculateWordCount(bitsPerBlock, SUBCHUNK_SIZE)
            if (offset + wordsCount * 4 + 4 > bytes.size) return null

            val words = IntArray(wordsCount)
            for (w in 0 until wordsCount) {
                words[w] = (bytes[offset].toInt() and 0xFF) or
                    ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
                    ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
                    ((bytes[offset + 3].toInt() and 0xFF) shl 24)
                offset += 4
            }

            val paletteSize = (bytes[offset].toInt() and 0xFF) or
                ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
                ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
                ((bytes[offset + 3].toInt() and 0xFF) shl 24)
            offset += 4
            if (paletteSize <= 0 || paletteSize > 65536) return null

            val palette = ArrayList<BedrockBlockState>(paletteSize)
            val bais = ByteArrayInputStream(bytes, offset, bytes.size - offset)
            for (p in 0 until paletteSize) {
                val tag = readTagLE(bais) ?: break
                palette.add(nbtToBedrockState(tag))
            }
            if (palette.isEmpty()) palette.add(BedrockBlockState.AIR)

            val bitArray = BitArray(bitsPerBlock, SUBCHUNK_SIZE, words)
            Array(SUBCHUNK_SIZE) { i ->
                palette.getOrElse(bitArray[i]) { BedrockBlockState.AIR }
            }
        } catch (_: Exception) {
            null
        }
    }

    fun writeTagLE(compound: NbtCompound, output: OutputStream) {
        val file = NbtFile("", compound)
        NbtIO.writeNbtFile(output, file, compressed = false, littleEndian = true)
    }

    fun readTagLE(input: InputStream): NbtCompound? {
        return try {
            val file = NbtIO.readNbtFile(input, compressed = false, littleEndian = true, readHeaders = false)
            file.tag as? NbtCompound
        } catch (_: Exception) {
            null
        }
    }

    private fun nbtToBedrockState(tag: NbtCompound): BedrockBlockState {
        val name = (tag["name"] as? NbtString)?.value?.ifEmpty { "minecraft:air" } ?: "minecraft:air"
        val version = (tag["version"] as? NbtInt)?.value?.takeIf { it != 0 }
            ?: BedrockStructureVersion.LATEST.blockVersionTag
        val statesMap = LinkedHashMap<String, Any>()
        val statesComp = tag["states"] as? NbtCompound
        if (statesComp != null) {
            for ((k, v) in statesComp) {
                when (v) {
                    is NbtByte -> statesMap[k] = (v.signed != 0.toByte())
                    is NbtInt -> statesMap[k] = v.value
                    is NbtShort -> statesMap[k] = v.value.toInt()
                    is NbtString -> statesMap[k] = v.value
                    else -> statesMap[k] = v.stringValue
                }
            }
        }
        return BedrockBlockState(name, statesMap, version)
    }
}

object LevelDbKeyUtil {
    const val TAG_SUBCHUNK_PREFIX: Byte = 0x2F
    const val TAG_DATA_2D: Byte = 0x2D
    const val TAG_VERSION: Byte = 0x76
    const val TAG_BLOCK_ENTITY: Byte = 0x31
    const val OVERWORLD_VERSION_VALUE: Byte = 40

    fun createSubChunkKey(chunkX: Int, chunkZ: Int, subChunkY: Int): ByteArray {
        val key = ByteArray(10)
        writeIntLE(key, 0, chunkX)
        writeIntLE(key, 4, chunkZ)
        key[8] = TAG_SUBCHUNK_PREFIX
        key[9] = subChunkY.toByte()
        return key
    }

    fun createChunkVersionKey(chunkX: Int, chunkZ: Int): ByteArray {
        val key = ByteArray(9)
        writeIntLE(key, 0, chunkX)
        writeIntLE(key, 4, chunkZ)
        key[8] = TAG_VERSION
        return key
    }

    fun create2DDataKey(chunkX: Int, chunkZ: Int): ByteArray {
        val key = ByteArray(9)
        writeIntLE(key, 0, chunkX)
        writeIntLE(key, 4, chunkZ)
        key[8] = TAG_DATA_2D
        return key
    }

    fun createBlockEntityKey(chunkX: Int, chunkZ: Int): ByteArray {
        val key = ByteArray(9)
        writeIntLE(key, 0, chunkX)
        writeIntLE(key, 4, chunkZ)
        key[8] = TAG_BLOCK_ENTITY
        return key
    }

    fun createDefault2DData(surfaceHeight: Short = 64): ByteArray {
        val data = ByteArray(512 + 256)
        for (i in 0 until 256) {
            data[i * 2] = (surfaceHeight.toInt() and 0xFF).toByte()
            data[i * 2 + 1] = ((surfaceHeight.toInt() ushr 8) and 0xFF).toByte()
        }
        for (i in 512 until 768) {
            data[i] = 1
        }
        return data
    }

    fun serializeBlockEntities(entities: List<NbtCompound>): ByteArray {
        if (entities.isEmpty()) return ByteArray(0)
        val baos = ByteArrayOutputStream()
        for (entity in entities) {
            StructureSubChunkCodec.writeTagLE(entity, baos)
        }
        return baos.toByteArray()
    }

    private fun writeIntLE(array: ByteArray, offset: Int, value: Int) {
        array[offset] = (value and 0xFF).toByte()
        array[offset + 1] = ((value ushr 8) and 0xFF).toByte()
        array[offset + 2] = ((value ushr 16) and 0xFF).toByte()
        array[offset + 3] = ((value ushr 24) and 0xFF).toByte()
    }
}

class WorldTemplateManager {

    fun createLevelDatCompound(
        worldName: String,
        spawnX: Int = 0,
        spawnY: Int = 64,
        spawnZ: Int = 0,
        terrain: WorldTerrainGenerator,
        targetVersion: BedrockStructureVersion = BedrockStructureVersion.LATEST
    ): NbtCompound {
        val root = NbtCompound()
        root["LevelName"] = NbtString(worldName)
        root["StorageVersion"] = NbtInt(if (targetVersion == BedrockStructureVersion.LEGACY_1_12_TO_1_17) 8 else 10)
        root["NetworkVersion"] = NbtInt(0)
        root["Platform"] = NbtInt(2)
        root["PlatformBroadcastIntent"] = NbtInt(3)

        val generatorType = terrain.terrainType.generatorId
        root["Generator"] = NbtInt(generatorType)

        if (terrain.terrainType == WorldTerrainType.OLD_LIMITED) {
            root["LimitedWorldWidth"] = NbtInt(256)
            root["LimitedWorldDepth"] = NbtInt(256)
            root["LimitedWorldOriginX"] = NbtInt(0)
            root["LimitedWorldOriginY"] = NbtInt(0)
            root["LimitedWorldOriginZ"] = NbtInt(0)
        }

        root["GameType"] = NbtInt(1)
        root["Difficulty"] = NbtInt(1)
        root["SpawnX"] = NbtInt(spawnX)
        root["SpawnY"] = NbtInt(spawnY)
        root["SpawnZ"] = NbtInt(spawnZ)
        root["RandomSeed"] = NbtLong(123456789L)
        root["Time"] = NbtLong(1000L)
        root["DayCycleStopTime"] = NbtLong(-1L)
        root["LastPlayed"] = NbtLong(System.currentTimeMillis() / 1000L)
        root["commandsEnabled"] = NbtByte(1)
        root["hasBeenLoadedInCreative"] = NbtByte(1)
        root["immutableWorld"] = NbtByte(0)
        root["MultiplayerGame"] = NbtByte(1)
        root["LANBroadcast"] = NbtByte(1)
        root["XBLBroadcastIntent"] = NbtInt(3)

        if (generatorType == 2) {
            root["FlatWorldLayers"] = NbtString(buildFlatWorldLayersJson(terrain, targetVersion))
        }

        val experimentsTag = NbtCompound()
        experimentsTag["experiments_ever_used"] = NbtByte(0)
        experimentsTag["saved_with_toggled_experiments"] = NbtByte(0)
        root["experiments"] = experimentsTag
        return root
    }

    fun writeLevelDat(
        file: File,
        worldName: String,
        spawnX: Int = 0,
        spawnY: Int = 64,
        spawnZ: Int = 0,
        terrain: WorldTerrainGenerator,
        targetVersion: BedrockStructureVersion = BedrockStructureVersion.LATEST
    ) {
        val compound = createLevelDatCompound(worldName, spawnX, spawnY, spawnZ, terrain, targetVersion)
        val storageVer = if (targetVersion == BedrockStructureVersion.LEGACY_1_12_TO_1_17) 8 else 10
        val nbtFile = NbtFile("", compound).apply { version = storageVer }
        NbtIO.writeNbtFile(file, nbtFile, compressed = false, littleEndian = true, writeHeaders = true)
    }

    fun writeLevelName(file: File, worldName: String) {
        file.writeText(worldName, Charsets.UTF_8)
    }

    fun writeWorldIcon(file: File) {
        val minimalJpeg = byteArrayOf(
            0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xDB.toByte(), 0x00, 0x43, 0x00, 0x08,
            0x06, 0x06, 0x07, 0x06, 0x05, 0x08, 0x07, 0x07, 0x07, 0x09, 0x09, 0x08,
            0x0A, 0x0C, 0x14, 0x0D, 0x0C, 0x0B, 0x0B, 0x0C, 0x19, 0x12, 0x13, 0x0F,
            0x14, 0x1D, 0x1A, 0x1F, 0x1E, 0x1D, 0x1A, 0x1C, 0x1C, 0x20, 0x24, 0x2E,
            0x27, 0x20, 0x22, 0x2C, 0x23, 0x1C, 0x1C, 0x28, 0x37, 0x29, 0x2C, 0x30,
            0x31, 0x34, 0x34, 0x34, 0x1F, 0x27, 0x39, 0x3D, 0x38, 0x32, 0x3C, 0x2E,
            0x33, 0x34, 0x32, 0xFF.toByte(), 0xC0.toByte(), 0x00, 0x0B, 0x08, 0x00, 0x01, 0x00,
            0x01, 0x01, 0x01, 0x11, 0x00, 0xFF.toByte(), 0xC4.toByte(), 0x00, 0x1F, 0x00, 0x00,
            0x01, 0x05, 0x01, 0x01, 0x01, 0x01, 0x01, 0x01, 0x00, 0x00, 0x00, 0x00,
            0x00, 0x00, 0x00, 0x00, 0x01, 0x02, 0x03, 0x04, 0x05, 0x06, 0x07, 0x08,
            0x09, 0x0A, 0x0B, 0xFF.toByte(), 0xDA.toByte(), 0x00, 0x08, 0x01, 0x01, 0x00, 0x00,
            0x3F, 0x00, 0xBF.toByte(), 0x00, 0xFF.toByte(), 0xD9.toByte()
        )
        file.writeBytes(minimalJpeg)
    }

    private fun buildFlatWorldLayersJson(terrain: WorldTerrainGenerator, targetVersion: BedrockStructureVersion): String {
        val layers = terrain.effectiveLayers
        val blockLayers = JSONArray()
        if (layers.isEmpty()) {
            blockLayers.put(JSONObject().put("block_name", "minecraft:air").put("count", 1))
        } else {
            for (layer in layers) {
                blockLayers.put(JSONObject().put("block_name", layer.block.name).put("count", layer.count))
            }
        }
        val obj = JSONObject()
            .put("biome_id", 1)
            .put("block_layers", blockLayers)
            .put("encoding_version", 6)
            .put("structure_options", JSONObject.NULL)
        if (targetVersion.isExtendedHeight) {
            obj.put("world_version", "version.post_1_18")
        }
        return obj.toString()
    }
}

class McworldStructureWriter(
    private val templateManager: WorldTemplateManager = WorldTemplateManager()
) {
    private data class LoadedPlacement(
        val data: SchematicData,
        val bounds: WorldPlacementBounds,
        val pasteAir: Boolean
    )

    fun write(
        schematic: SchematicData?,
        options: StructureConversionOptions,
        destinationFile: File,
        onProgress: ((Float, String) -> Unit)? = null
    ): StructureConversionResult {
        destinationFile.parentFile?.mkdirs()
        val tempOutput = File.createTempFile("mcworld_dest_", ".tmp", destinationFile.parentFile)
        try {
            val result = tempOutput.outputStream().buffered().use { fos ->
                writeToStream(schematic, options, fos, onProgress = onProgress)
            }
            tempOutput.copyTo(destinationFile, overwrite = true)
            return result.copy(outputSizeBytes = destinationFile.length())
        } finally {
            tempOutput.delete()
        }
    }

    fun writeToStream(
        schematic: SchematicData?,
        options: StructureConversionOptions,
        outputStream: OutputStream,
        knownFileSize: Long = 0,
        onProgress: ((Float, String) -> Unit)? = null
    ): StructureConversionResult {
        val startTime = System.currentTimeMillis()
        val terrain = WorldTerrainGenerator(
            terrainType = options.terrainType,
            customLayers = options.customLayers,
            targetVersion = options.targetVersion
        )

        val rawPlacements = if (options.placements.isNotEmpty()) {
            options.placements
        } else if (schematic != null) {
            listOf(SchematicPlacement(schematic, options.targetPosition, options.alignment, options.pasteAir))
        } else {
            emptyList()
        }

        val loadedPlacements = mutableListOf<LoadedPlacement>()
        var totalBlocksSum = 0L

        for (p in rawPlacements) {
            val sData: SchematicData = when (val src = p.source) {
                is SchematicData -> src
                is File -> StructureParserFactory.parse(src)
                is InputStream -> StructureParserFactory.parse(src)
                else -> throw IllegalArgumentException("Unsupported schematic source: ${src.javaClass.name}")
            }
            val bounds = CoordinateTransformer.calculatePlacement(
                schematic = sData,
                targetPosition = p.position,
                alignment = p.alignment,
                terrain = terrain,
                targetVersion = options.targetVersion
            )
            loadedPlacements.add(LoadedPlacement(sData, bounds, p.pasteAir))
            totalBlocksSum += sData.totalBlocks
        }

        val mapper = options.customMapper ?: run {
            val fallback = if (options.fallbackBlock.name != "minecraft:stone") {
                FallbackPolicy.of(options.fallbackBlock)
            } else {
                FallbackPolicy.SMART
            }
            BlockStateMapper(
                rules = MappingDataLoader.loadDefaultJavaToBedrock(),
                fallbackPolicy = fallback,
                modFilterPolicy = options.modFilterPolicy
            )
        }

        val tempDir = File(System.getProperty("java.io.tmpdir"), "chunkoid_mcworld_${System.nanoTime()}")
        tempDir.mkdirs()
        var chunksCount = 0
        var subChunksCount = 0

        try {
            val baseWorld = options.baseWorld
            if (baseWorld != null && baseWorld.exists()) {
                if (baseWorld.isFile) {
                    unzipSafely(baseWorld, tempDir)
                } else if (baseWorld.isDirectory) {
                    baseWorld.copyRecursively(tempDir, overwrite = true)
                }
            }

            // 支持基岩版 zip 内套一层根目录的场景
            val worldRoot = resolveWorldRoot(tempDir)
            val dbDir = File(worldRoot, "db")
            dbDir.mkdirs()

            val dbOptions = Options().apply {
                createIfMissing(true)
                compressionType(CompressionType.ZLIB_RAW)
            }
            val db = DbImpl(dbOptions, dbDir.absolutePath, SafeEnv())

            try {
                val chunkCoords = LinkedHashSet<Pair<Int, Int>>()
                for (pl in loadedPlacements) {
                    for (cx in pl.bounds.minChunkX..pl.bounds.maxChunkX) {
                        for (cz in pl.bounds.minChunkZ..pl.bounds.maxChunkZ) {
                            chunkCoords.add(Pair(cx, cz))
                        }
                    }
                }

                // 修复 Bug：将方块实体坐标转为世界绝对坐标，并与现有区块方块实体合并而非覆盖
                val blockEntityMap = HashMap<Pair<Int, Int>, MutableList<NbtCompound>>()
                for (pl in loadedPlacements) {
                    for (be in pl.data.blockEntities) {
                        val absPos = pl.bounds.origin + be.position
                        val chunkKey = Pair(absPos.x shr 4, absPos.z shr 4)
                        val cloned = NbtCompound(be.data)
                        cloned["x"] = NbtInt(absPos.x)
                        cloned["y"] = NbtInt(absPos.y)
                        cloned["z"] = NbtInt(absPos.z)
                        if (!cloned.containsKey("id") && be.id.isNotBlank()) {
                            cloned["id"] = NbtString(be.id)
                        }
                        blockEntityMap.computeIfAbsent(chunkKey) { mutableListOf() }.add(cloned)
                    }
                }

                val totalChunks = chunkCoords.size.coerceAtLeast(1)
                for ((chunkX, chunkZ) in chunkCoords) {
                    chunksCount++
                    onProgress?.invoke(0.2f + 0.65f * (chunksCount.toFloat() / totalChunks), "Chunk ($chunkX, $chunkZ)")

                    val vKey = LevelDbKeyUtil.createChunkVersionKey(chunkX, chunkZ)
                    if (db.get(vKey) == null) {
                        db.put(vKey, byteArrayOf(LevelDbKeyUtil.OVERWORLD_VERSION_VALUE))
                    }

                    val d2Key = LevelDbKeyUtil.create2DDataKey(chunkX, chunkZ)
                    if (db.get(d2Key) == null) {
                        db.put(d2Key, LevelDbKeyUtil.createDefault2DData(terrain.surfaceY.toShort()))
                    }

                    val newEntities = blockEntityMap[Pair(chunkX, chunkZ)]
                    if (!newEntities.isNullOrEmpty()) {
                        val beKey = LevelDbKeyUtil.createBlockEntityKey(chunkX, chunkZ)
                        val existingBeBytes = db.get(beKey)
                        val mergedBytes = if (existingBeBytes != null && existingBeBytes.isNotEmpty()) {
                            existingBeBytes + LevelDbKeyUtil.serializeBlockEntities(newEntities)
                        } else {
                            LevelDbKeyUtil.serializeBlockEntities(newEntities)
                        }
                        db.put(beKey, mergedBytes)
                    }

                    val relevantPlacements = loadedPlacements.filter {
                        chunkX in it.bounds.minChunkX..it.bounds.maxChunkX &&
                            chunkZ in it.bounds.minChunkZ..it.bounds.maxChunkZ
                    }
                    val minSubY = if (relevantPlacements.isNotEmpty()) {
                        relevantPlacements.minOf { it.bounds.minSubChunkY }
                    } else options.targetVersion.minSubChunkY
                    val maxSubY = if (relevantPlacements.isNotEmpty()) {
                        relevantPlacements.maxOf { it.bounds.maxSubChunkY }
                    } else options.targetVersion.maxSubChunkY

                    for (subChunkY in minSubY..maxSubY) {
                        val subChunkKey = LevelDbKeyUtil.createSubChunkKey(chunkX, chunkZ, subChunkY)
                        val existingBytes = db.get(subChunkKey)
                        val subBlocks: Array<BedrockBlockState> = if (existingBytes != null) {
                            StructureSubChunkCodec.decode(existingBytes)
                                ?: Array(StructureSubChunkCodec.SUBCHUNK_SIZE) { BedrockBlockState.AIR }
                        } else {
                            val arr = Array(StructureSubChunkCodec.SUBCHUNK_SIZE) { BedrockBlockState.AIR }
                            if (baseWorld == null && terrain.effectiveLayers.isNotEmpty()) {
                                for (lx in 0 until 16) {
                                    for (lz in 0 until 16) {
                                        for (ly in 0 until 16) {
                                            val worldY = (subChunkY shl 4) + ly
                                            val tBlock = terrain.getBlockAtY(worldY)
                                            if (tBlock != null) {
                                                arr[StructureSubChunkCodec.getLocalIndex(lx, ly, lz)] = tBlock
                                            }
                                        }
                                    }
                                }
                            }
                            arr
                        }

                        var hasModified = false
                        for (pl in relevantPlacements) {
                            val sData = pl.data
                            val bounds = pl.bounds
                            for (lx in 0 until 16) {
                                val worldX = (chunkX shl 4) + lx
                                if (worldX !in bounds.minX..bounds.maxX) continue
                                for (lz in 0 until 16) {
                                    val worldZ = (chunkZ shl 4) + lz
                                    if (worldZ !in bounds.minZ..bounds.maxZ) continue
                                    for (ly in 0 until 16) {
                                        val worldY = (subChunkY shl 4) + ly
                                        if (worldY !in bounds.minY..bounds.maxY) continue
                                        val local = bounds.toLocalPos(worldX, worldY, worldZ)
                                        val uBlock = sData.getBlock(local.x, local.y, local.z)
                                        val subIndex = StructureSubChunkCodec.getLocalIndex(lx, ly, lz)
                                        if (!uBlock.isAir) {
                                            subBlocks[subIndex] = mapper.map(uBlock, options.targetVersion)
                                            hasModified = true
                                        } else if (pl.pasteAir) {
                                            subBlocks[subIndex] = BedrockBlockState.AIR
                                            hasModified = true
                                        }
                                    }
                                }
                            }
                        }

                        if (hasModified || existingBytes != null || (baseWorld == null && terrain.subChunkIntersectsTerrain(subChunkY))) {
                            val encoded = StructureSubChunkCodec.encode(
                                blocks = subBlocks,
                                storageVersion = options.targetVersion.storageVersion,
                                subChunkIndex = subChunkY.toByte()
                            )
                            db.put(subChunkKey, encoded)
                            subChunksCount++
                        }
                    }
                }
            } finally {
                db.close()
            }

            if (baseWorld == null) {
                val spawnX = if (loadedPlacements.isNotEmpty()) loadedPlacements[0].bounds.origin.x + loadedPlacements[0].data.width / 2 else 0
                val spawnY = if (loadedPlacements.isNotEmpty()) loadedPlacements[0].bounds.origin.y + loadedPlacements[0].data.height else 64
                val spawnZ = if (loadedPlacements.isNotEmpty()) loadedPlacements[0].bounds.origin.z + loadedPlacements[0].data.length / 2 else 0

                templateManager.writeLevelDat(
                    file = File(worldRoot, "level.dat"),
                    worldName = options.worldName,
                    spawnX = spawnX,
                    spawnY = spawnY,
                    spawnZ = spawnZ,
                    terrain = terrain,
                    targetVersion = options.targetVersion
                )
                templateManager.writeLevelName(File(worldRoot, "levelname.txt"), options.worldName)
                templateManager.writeWorldIcon(File(worldRoot, "world_icon.jpeg"))
            }

            onProgress?.invoke(0.92f, "Packaging .mcworld")
            zipDirectory(worldRoot, outputStream)
        } finally {
            tempDir.deleteRecursively()
        }

        val durationMs = System.currentTimeMillis() - startTime
        return StructureConversionResult(
            success = true,
            worldName = options.worldName,
            totalBlocksConverted = totalBlocksSum,
            chunksGenerated = chunksCount,
            subChunksWritten = subChunksCount,
            durationMs = durationMs,
            unmappedBlocks = mapper.getUnmappedBlocks(),
            outputSizeBytes = knownFileSize
        )
    }

    private fun resolveWorldRoot(dir: File): File {
        if (File(dir, "db").isDirectory || File(dir, "level.dat").isFile) return dir
        val subDirs = dir.listFiles()?.filter { it.isDirectory } ?: emptyList()
        for (sub in subDirs) {
            if (File(sub, "db").isDirectory || File(sub, "level.dat").isFile) return sub
        }
        return dir
    }

    private fun unzipSafely(zipFile: File, destDir: File) {
        ZipFile(zipFile).use { zip ->
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                val entryDest = Maid.defense.pathSanitizer.resolveUnderBase(
                    baseDir = destDir,
                    entryPath = entry.name,
                    module = "McworldStructureWriter"
                )
                if (entry.isDirectory) {
                    entryDest.mkdirs()
                } else {
                    entryDest.parentFile?.mkdirs()
                    zip.getInputStream(entry).use { input ->
                        entryDest.outputStream().buffered().use { output ->
                            input.copyTo(output)
                        }
                    }
                }
            }
        }
    }

    private fun zipDirectory(sourceDir: File, outputStream: OutputStream) {
        val zipOut = ZipOutputStream(outputStream)
        val sourcePath = sourceDir.toPath()
        sourceDir.walkTopDown().filter { it.isFile }.forEach { file ->
            val relativePath = sourcePath.relativize(file.toPath()).toString().replace('\\', '/')
            zipOut.putNextEntry(ZipEntry(relativePath))
            FileInputStream(file).buffered().use { it.copyTo(zipOut) }
            zipOut.closeEntry()
        }
        zipOut.finish()
    }
}

/**
 * 将任意 SchematicData 导出为基岩版标准 .mcstructure 文件（Little-Endian NBT）
 */
object McStructureWriter {

    fun write(
        schematic: SchematicData,
        destinationFile: File,
        mapper: BlockStateMapper = BlockStateMapper.getDefault(),
        targetVersion: BedrockStructureVersion = BedrockStructureVersion.LATEST
    ): File {
        destinationFile.parentFile?.mkdirs()
        val compound = buildMcStructureCompound(schematic, mapper, targetVersion)
        destinationFile.outputStream().buffered().use { out ->
            StructureSubChunkCodec.writeTagLE(compound, out)
        }
        return destinationFile
    }

    fun buildMcStructureCompound(
        schematic: SchematicData,
        mapper: BlockStateMapper = BlockStateMapper.getDefault(),
        targetVersion: BedrockStructureVersion = BedrockStructureVersion.LATEST
    ): NbtCompound {
        val w = schematic.width
        val h = schematic.height
        val l = schematic.length
        val total = w * h * l

        val palette = mutableListOf<BedrockBlockState>()
        val paletteIndexMap = HashMap<BedrockBlockState, Int>()
        val primaryIndices = ArrayList<NbtInt>(total)
        val secondaryIndices = ArrayList<NbtInt>(total)

        // Bedrock .mcstructure 索引顺序: X * (H * L) + Y * L + Z
        for (x in 0 until w) {
            for (y in 0 until h) {
                for (z in 0 until l) {
                    val uBlock = schematic.getBlock(x, y, z)
                    if (uBlock.isAir) {
                        primaryIndices.add(NbtInt(-1))
                    } else {
                        val bState = mapper.map(uBlock, targetVersion)
                        val pIdx = paletteIndexMap.getOrPut(bState) {
                            palette.add(bState)
                            palette.size - 1
                        }
                        primaryIndices.add(NbtInt(pIdx))
                    }
                    secondaryIndices.add(NbtInt(-1))
                }
            }
        }

        val blockPaletteList = NbtList<NbtCompound>()
        for (state in palette) {
            blockPaletteList.add(state.toNbt())
        }

        val blockPositionData = NbtCompound()
        for (be in schematic.blockEntities) {
            val pos = be.position
            if (pos.x in 0 until w && pos.y in 0 until h && pos.z in 0 until l) {
                val flatIdx = pos.x * (h * l) + pos.y * l + pos.z
                val beCopy = NbtCompound(be.data)
                beCopy["x"] = NbtInt(pos.x)
                beCopy["y"] = NbtInt(pos.y)
                beCopy["z"] = NbtInt(pos.z)
                val entry = NbtCompound()
                entry["block_entity_data"] = beCopy
                blockPositionData[flatIdx.toString()] = entry
            }
        }

        val defaultPalette = NbtCompound()
        defaultPalette["block_palette"] = blockPaletteList
        defaultPalette["block_position_data"] = blockPositionData

        val paletteRoot = NbtCompound()
        paletteRoot["default"] = defaultPalette

        val blockIndicesOuter = NbtList<NbtList<NbtInt>>()
        blockIndicesOuter.add(NbtList(primaryIndices))
        blockIndicesOuter.add(NbtList(secondaryIndices))

        val structureTag = NbtCompound()
        structureTag["block_indices"] = blockIndicesOuter
        structureTag["entities"] = NbtList<NbtCompound>()
        structureTag["palette"] = paletteRoot

        val root = NbtCompound()
        root["format_version"] = NbtInt(1)
        root["size"] = NbtList(listOf(NbtInt(w), NbtInt(h), NbtInt(l)))
        root["structure"] = structureTag
        root["structure_world_origin"] = NbtList(listOf(NbtInt(0), NbtInt(0), NbtInt(0)))
        return root
    }
}
