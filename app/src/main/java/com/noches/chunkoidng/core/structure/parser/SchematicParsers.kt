package com.noches.chunkoidng.core.structure.parser

import br.com.gamemods.nbtmanipulator.*
import com.noches.chunkoidng.core.structure.mapper.MappingDataLoader
import com.noches.chunkoidng.core.structure.model.BlockEntity
import com.noches.chunkoidng.core.structure.model.SchematicData
import com.noches.chunkoidng.core.structure.model.SchematicFormat
import com.noches.chunkoidng.core.structure.model.UniversalBlock
import com.noches.chunkoidng.core.structure.model.Vector3i
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import kotlin.math.abs

interface SchematicParser {
    fun supports(format: SchematicFormat): Boolean
    fun parse(inputStream: InputStream): SchematicData
}

object VarIntUtil {
    fun readVarIntArray(bytes: ByteArray, expectedCount: Int): IntArray {
        val result = IntArray(expectedCount)
        var byteIndex = 0
        var outIndex = 0

        while (outIndex < expectedCount && byteIndex < bytes.size) {
            var value = 0
            var shift = 0
            while (byteIndex < bytes.size) {
                val b = bytes[byteIndex++].toInt() and 0xFF
                value = value or ((b and 0x7F) shl shift)
                if ((b and 0x80) == 0) break
                shift += 7
                if (shift > 35) {
                    throw IllegalArgumentException("VarInt too large at index $outIndex")
                }
            }
            result[outIndex++] = value
        }
        return result
    }
}

object NbtReadHelper {

    fun readBytes(inputStream: InputStream): ByteArray {
        val baos = ByteArrayOutputStream()
        inputStream.copyTo(baos)
        return baos.toByteArray()
    }

    fun isGzip(bytes: ByteArray): Boolean {
        return bytes.size >= 2 &&
            bytes[0] == 0x1F.toByte() &&
            bytes[1] == 0x8B.toByte()
    }

    fun readBigEndianCompound(bytes: ByteArray): NbtCompound {
        val compressed = isGzip(bytes)
        val nbtFile = NbtIO.readNbtFile(
            inputStream = ByteArrayInputStream(bytes),
            compressed = compressed,
            littleEndian = false,
            readHeaders = false
        )
        return nbtFile.tag as? NbtCompound
            ?: throw IllegalArgumentException("Root NBT tag is not a CompoundTag")
    }

    fun readLittleEndianCompound(bytes: ByteArray): NbtCompound {
        val compressed = isGzip(bytes)
        val nbtFile = NbtIO.readNbtFile(
            inputStream = ByteArrayInputStream(bytes),
            compressed = compressed,
            littleEndian = true,
            readHeaders = false
        )
        return nbtFile.tag as? NbtCompound
            ?: throw IllegalArgumentException("Root Little-Endian NBT tag is not a CompoundTag")
    }

    fun readDimensionInt(compound: NbtCompound, key: String): Int {
        val tag = compound[key] ?: throw IllegalArgumentException("Missing '$key' tag")
        val raw = when (tag) {
            is NbtShort -> tag.value.toInt() and 0xFFFF
            is NbtInt -> tag.value
            is NbtByte -> tag.signed.toInt() and 0xFF
            is NbtLong -> tag.value.toInt()
            else -> throw IllegalArgumentException("Unsupported numeric tag for '$key': ${tag.javaClass.simpleName}")
        }
        require(raw > 0) { "Dimension '$key' must be positive, got $raw" }
        return raw
    }

    fun readIntOrDefault(compound: NbtCompound, key: String, default: Int = 0): Int {
        return when (val tag = compound[key]) {
            is NbtInt -> tag.value
            is NbtShort -> tag.value.toInt()
            is NbtByte -> tag.signed.toInt()
            is NbtLong -> tag.value.toInt()
            else -> default
        }
    }

    fun readStringOrEmpty(compound: NbtCompound, key: String): String {
        return (compound[key] as? NbtString)?.value ?: ""
    }

    fun tagToPlainString(tag: NbtTag): String {
        return when (tag) {
            is NbtString -> tag.value
            is NbtByte -> tag.signed.toString()
            is NbtShort -> tag.value.toString()
            is NbtInt -> tag.value.toString()
            is NbtLong -> tag.value.toString()
            is NbtFloat -> tag.value.toString()
            is NbtDouble -> tag.value.toString()
            else -> tag.stringValue
        }
    }

    fun validateBlockCount(width: Int, height: Int, length: Int): Int {
        val totalLong = width.toLong() * height.toLong() * length.toLong()
        require(totalLong in 1L..Int.MAX_VALUE.toLong()) {
            "Structure dimensions too large or invalid: ${width}x${height}x${length}"
        }
        return totalLong.toInt()
    }
}

class LegacySchematicParser(
    private val legacyMapping: Map<String, String> = MappingDataLoader.loadDefaultLegacyToJava()
) : SchematicParser {

    override fun supports(format: SchematicFormat): Boolean =
        format == SchematicFormat.LEGACY_SCHEMATIC

    override fun parse(inputStream: InputStream): SchematicData {
        val bytes = NbtReadHelper.readBytes(inputStream)
        val root = NbtReadHelper.readBigEndianCompound(bytes)

        val width = NbtReadHelper.readDimensionInt(root, "Width")
        val height = NbtReadHelper.readDimensionInt(root, "Height")
        val length = NbtReadHelper.readDimensionInt(root, "Length")
        val totalBlocks = NbtReadHelper.validateBlockCount(width, height, length)

        val blocksData = (root["Blocks"] as? NbtByteArray)?.value
            ?: throw IllegalArgumentException("Missing 'Blocks' byte array tag in .schematic")
        val metaData = (root["Data"] as? NbtByteArray)?.value ?: ByteArray(blocksData.size)
        val addBlocks = (root["AddBlocks"] as? NbtByteArray)?.value

        require(blocksData.size >= totalBlocks) {
            "Blocks data length (${blocksData.size}) < dimensions ($width x $height x $length = $totalBlocks)"
        }

        val blocks = Array(totalBlocks) { UniversalBlock.AIR }
        for (i in 0 until totalBlocks) {
            var blockId = blocksData[i].toInt() and 0xFF
            if (addBlocks != null) {
                val addIndex = i / 2
                if (addIndex < addBlocks.size) {
                    val addByte = addBlocks[addIndex].toInt() and 0xFF
                    val addNibble = if (i % 2 == 0) (addByte and 0x0F) else ((addByte ushr 4) and 0x0F)
                    blockId = blockId or (addNibble shl 8)
                }
            }
            val dataVal = if (i < metaData.size) (metaData[i].toInt() and 0x0F) else 0
            blocks[i] = resolveLegacyBlock(blockId, dataVal)
        }

        val blockEntities = mutableListOf<BlockEntity>()
        val tileEntitiesTag = (root["TileEntities"] as? NbtList<*>) ?: (root["BlockEntities"] as? NbtList<*>)
        if (tileEntitiesTag != null) {
            for (item in tileEntitiesTag) {
                if (item is NbtCompound) {
                    val x = NbtReadHelper.readIntOrDefault(item, "x")
                    val y = NbtReadHelper.readIntOrDefault(item, "y")
                    val z = NbtReadHelper.readIntOrDefault(item, "z")
                    val id = NbtReadHelper.readStringOrEmpty(item, "id")
                    if (id.isNotBlank()) {
                        blockEntities.add(BlockEntity(Vector3i(x, y, z), id, item))
                    }
                }
            }
        }

        val offset = Vector3i(
            NbtReadHelper.readIntOrDefault(root, "WEOffsetX"),
            NbtReadHelper.readIntOrDefault(root, "WEOffsetY"),
            NbtReadHelper.readIntOrDefault(root, "WEOffsetZ")
        )

        return SchematicData(width, height, length, blocks, blockEntities, offset)
    }

    private fun resolveLegacyBlock(blockId: Int, dataValue: Int): UniversalBlock {
        if (blockId == 0) return UniversalBlock.AIR
        legacyMapping["$blockId:$dataValue"]?.let { return UniversalBlock.fromStateString(it) }
        legacyMapping["$blockId"]?.let { return UniversalBlock.fromStateString(it) }
        return UniversalBlock(namespace = "minecraft", id = "legacy_block_$blockId")
    }
}

class SpongeSchematicParser : SchematicParser {

    override fun supports(format: SchematicFormat): Boolean =
        format == SchematicFormat.SPONGE_SCHEMATIC

    override fun parse(inputStream: InputStream): SchematicData {
        val bytes = NbtReadHelper.readBytes(inputStream)
        var root = NbtReadHelper.readBigEndianCompound(bytes)

        (root["Schematic"] as? NbtCompound)?.let { root = it }

        val width = NbtReadHelper.readDimensionInt(root, "Width")
        val height = NbtReadHelper.readDimensionInt(root, "Height")
        val length = NbtReadHelper.readDimensionInt(root, "Length")
        val totalBlocks = NbtReadHelper.validateBlockCount(width, height, length)

        val blocksCompound = root["Blocks"] as? NbtCompound
        val paletteTag = (blocksCompound?.get("Palette") as? NbtCompound)
            ?: (root["Palette"] as? NbtCompound)
            ?: throw IllegalArgumentException("Missing 'Palette' tag in .schem")

        val paletteMap = HashMap<Int, UniversalBlock>(paletteTag.size * 2)
        for ((stateString, tag) in paletteTag) {
            val paletteIndex = when (tag) {
                is NbtInt -> tag.value
                is NbtShort -> tag.value.toInt()
                is NbtByte -> tag.signed.toInt()
                is NbtLong -> tag.value.toInt()
                else -> continue
            }
            paletteMap[paletteIndex] = UniversalBlock.fromStateString(stateString)
        }

        val blockDataBytes = (blocksCompound?.get("Data") as? NbtByteArray)?.value
            ?: (root["BlockData"] as? NbtByteArray)?.value
            ?: (root["Blocks"] as? NbtByteArray)?.value
            ?: throw IllegalArgumentException("Missing 'BlockData' / 'Data' tag in .schem")

        val blockIndices = VarIntUtil.readVarIntArray(blockDataBytes, totalBlocks)
        val blocks = Array(totalBlocks) { i ->
            paletteMap[blockIndices[i]] ?: UniversalBlock.AIR
        }

        val blockEntities = mutableListOf<BlockEntity>()
        val blockEntitiesTag = (blocksCompound?.get("BlockEntities") as? NbtList<*>)
            ?: (root["BlockEntities"] as? NbtList<*>)
            ?: (root["TileEntities"] as? NbtList<*>)

        if (blockEntitiesTag != null) {
            for (item in blockEntitiesTag) {
                if (item is NbtCompound) {
                    val posTag = (item["Pos"] as? NbtIntArray)?.value
                    val x = posTag?.getOrNull(0) ?: NbtReadHelper.readIntOrDefault(item, "x")
                    val y = posTag?.getOrNull(1) ?: NbtReadHelper.readIntOrDefault(item, "y")
                    val z = posTag?.getOrNull(2) ?: NbtReadHelper.readIntOrDefault(item, "z")
                    val id = NbtReadHelper.readStringOrEmpty(item, "Id")
                        .ifBlank { NbtReadHelper.readStringOrEmpty(item, "id") }
                    val data = (item["Data"] as? NbtCompound) ?: item
                    if (id.isNotBlank()) {
                        blockEntities.add(BlockEntity(Vector3i(x, y, z), id, data))
                    }
                }
            }
        }

        val offsetTag = (root["Offset"] as? NbtIntArray)?.value
            ?: ((root["Metadata"] as? NbtCompound)?.get("WEOffset") as? NbtIntArray)?.value
        val offset = if (offsetTag != null && offsetTag.size >= 3) {
            Vector3i(offsetTag[0], offsetTag[1], offsetTag[2])
        } else {
            Vector3i.ZERO
        }

        return SchematicData(width, height, length, blocks, blockEntities, offset)
    }
}

class LitematicaSchematicParser : SchematicParser {

    override fun supports(format: SchematicFormat): Boolean =
        format == SchematicFormat.LITEMATICA_SCHEMATIC

    override fun parse(inputStream: InputStream): SchematicData {
        val bytes = NbtReadHelper.readBytes(inputStream)
        val root = NbtReadHelper.readBigEndianCompound(bytes)
        val regionsTag = root["Regions"] as? NbtCompound
            ?: throw IllegalArgumentException("Invalid .litematic format: Missing 'Regions' tag")

        if (regionsTag.isEmpty()) {
            throw IllegalArgumentException("Invalid .litematic format: 'Regions' is empty")
        }

        val parsedRegions = mutableListOf<ParsedRegion>()

        for ((regionName, regionRaw) in regionsTag) {
            val region = regionRaw as? NbtCompound ?: continue
            val posTag = region["Position"] as? NbtCompound ?: NbtCompound()
            val sizeTag = region["Size"] as? NbtCompound ?: NbtCompound()

            val posX = NbtReadHelper.readIntOrDefault(posTag, "x")
            val posY = NbtReadHelper.readIntOrDefault(posTag, "y")
            val posZ = NbtReadHelper.readIntOrDefault(posTag, "z")

            val rawSizeX = NbtReadHelper.readIntOrDefault(sizeTag, "x")
            val rawSizeY = NbtReadHelper.readIntOrDefault(sizeTag, "y")
            val rawSizeZ = NbtReadHelper.readIntOrDefault(sizeTag, "z")

            val absSizeX = abs(rawSizeX)
            val absSizeY = abs(rawSizeY)
            val absSizeZ = abs(rawSizeZ)
            if (absSizeX == 0 || absSizeY == 0 || absSizeZ == 0) continue

            val totalBlocks = NbtReadHelper.validateBlockCount(absSizeX, absSizeY, absSizeZ)

            val minX = if (rawSizeX < 0) posX + rawSizeX + 1 else posX
            val minY = if (rawSizeY < 0) posY + rawSizeY + 1 else posY
            val minZ = if (rawSizeZ < 0) posZ + rawSizeZ + 1 else posZ

            val palette = mutableListOf<UniversalBlock>()
            val paletteTag = region["BlockStatePalette"] as? NbtList<*>
            if (paletteTag != null) {
                for (tag in paletteTag) {
                    val comp = tag as? NbtCompound ?: continue
                    val name = NbtReadHelper.readStringOrEmpty(comp, "Name")
                    val propsComp = comp["Properties"] as? NbtCompound
                    val props = mutableMapOf<String, String>()
                    if (propsComp != null) {
                        for ((k, v) in propsComp) {
                            props[k] = NbtReadHelper.tagToPlainString(v)
                        }
                    }
                    val parts = name.split(":", limit = 2)
                    val ns = if (parts.size == 2) parts[0] else "minecraft"
                    val id = if (parts.size == 2) parts[1] else parts[0]
                    palette.add(UniversalBlock(namespace = ns, id = id, properties = props))
                }
            }
            if (palette.isEmpty()) palette.add(UniversalBlock.AIR)

            val blockStatesLongs = (region["BlockStates"] as? NbtLongArray)?.value
            val regionBlocks = Array(totalBlocks) { UniversalBlock.AIR }

            if (blockStatesLongs != null && blockStatesLongs.isNotEmpty()) {
                var bits = 2
                while ((1 shl bits) < palette.size) bits++
                val maxMask = (1L shl bits) - 1L

                for (i in 0 until totalBlocks) {
                    val startBit = i.toLong() * bits
                    val startLong = (startBit / 64).toInt()
                    val endLong = ((startBit + bits - 1) / 64).toInt()
                    val startBitInLong = (startBit % 64).toInt()

                    val paletteIndex = if (startLong == endLong) {
                        if (startLong < blockStatesLongs.size) {
                            ((blockStatesLongs[startLong] ushr startBitInLong) and maxMask).toInt()
                        } else 0
                    } else {
                        val endBitInLong = 64 - startBitInLong
                        val part1 = if (startLong < blockStatesLongs.size) blockStatesLongs[startLong] ushr startBitInLong else 0L
                        val part2 = if (endLong < blockStatesLongs.size) blockStatesLongs[endLong] shl endBitInLong else 0L
                        ((part1 or part2) and maxMask).toInt()
                    }
                    regionBlocks[i] = palette.getOrElse(paletteIndex) { palette[0] }
                }
            } else {
                val defaultBlock = palette[0]
                for (i in 0 until totalBlocks) regionBlocks[i] = defaultBlock
            }

            val blockEntities = mutableListOf<BlockEntity>()
            val beList = (region["TileEntities"] as? NbtList<*>) ?: (region["BlockEntities"] as? NbtList<*>)
            if (beList != null) {
                for (beTag in beList) {
                    val beComp = beTag as? NbtCompound ?: continue
                    val xVal = NbtReadHelper.readIntOrDefault(beComp, "x")
                    val yVal = NbtReadHelper.readIntOrDefault(beComp, "y")
                    val zVal = NbtReadHelper.readIntOrDefault(beComp, "z")
                    val id = NbtReadHelper.readStringOrEmpty(beComp, "id")
                        .ifEmpty { NbtReadHelper.readStringOrEmpty(beComp, "Id") }

                    val beX = if (xVal in 0 until absSizeX) minX + xVal else xVal
                    val beY = if (yVal in 0 until absSizeY) minY + yVal else yVal
                    val beZ = if (zVal in 0 until absSizeZ) minZ + zVal else zVal
                    blockEntities.add(BlockEntity(Vector3i(beX, beY, beZ), id, beComp))
                }
            }

            parsedRegions.add(
                ParsedRegion(
                    name = regionName,
                    minX = minX, minY = minY, minZ = minZ,
                    maxX = minX + absSizeX - 1, maxY = minY + absSizeY - 1, maxZ = minZ + absSizeZ - 1,
                    sizeX = absSizeX, sizeY = absSizeY, sizeZ = absSizeZ,
                    blocks = regionBlocks,
                    blockEntities = blockEntities
                )
            )
        }

        if (parsedRegions.isEmpty()) {
            throw IllegalArgumentException("Invalid .litematic: No non-empty regions found")
        }

        val globalMinX = parsedRegions.minOf { it.minX }
        val globalMinY = parsedRegions.minOf { it.minY }
        val globalMinZ = parsedRegions.minOf { it.minZ }
        val globalMaxX = parsedRegions.maxOf { it.maxX }
        val globalMaxY = parsedRegions.maxOf { it.maxY }
        val globalMaxZ = parsedRegions.maxOf { it.maxZ }

        val totalWidth = globalMaxX - globalMinX + 1
        val totalHeight = globalMaxY - globalMinY + 1
        val totalLength = globalMaxZ - globalMinZ + 1
        val mergedCount = NbtReadHelper.validateBlockCount(totalWidth, totalHeight, totalLength)

        val finalBlocks = Array(mergedCount) { UniversalBlock.AIR }
        val finalBlockEntities = mutableListOf<BlockEntity>()

        for (region in parsedRegions) {
            for (ry in 0 until region.sizeY) {
                for (rz in 0 until region.sizeZ) {
                    for (rx in 0 until region.sizeX) {
                        val localIndex = (ry * region.sizeZ + rz) * region.sizeX + rx
                        val block = region.blocks[localIndex]
                        if (!block.isAir) {
                            val gx = (region.minX + rx) - globalMinX
                            val gy = (region.minY + ry) - globalMinY
                            val gz = (region.minZ + rz) - globalMinZ
                            val targetIndex = (gy * totalLength + gz) * totalWidth + gx
                            if (targetIndex in finalBlocks.indices) {
                                finalBlocks[targetIndex] = block
                            }
                        }
                    }
                }
            }
            for (be in region.blockEntities) {
                val relPos = Vector3i(be.position.x - globalMinX, be.position.y - globalMinY, be.position.z - globalMinZ)
                finalBlockEntities.add(BlockEntity(relPos, be.id, be.data))
            }
        }

        return SchematicData(totalWidth, totalHeight, totalLength, finalBlocks, finalBlockEntities, Vector3i(globalMinX, globalMinY, globalMinZ))
    }

    private data class ParsedRegion(
        val name: String,
        val minX: Int, val minY: Int, val minZ: Int,
        val maxX: Int, val maxY: Int, val maxZ: Int,
        val sizeX: Int, val sizeY: Int, val sizeZ: Int,
        val blocks: Array<UniversalBlock>,
        val blockEntities: List<BlockEntity>
    )
}

/**
 * 解析基岩版 .mcstructure 文件（Little-Endian NBT）
 */
class McStructureParser : SchematicParser {

    override fun supports(format: SchematicFormat): Boolean =
        format == SchematicFormat.BEDROCK_MCSTRUCTURE

    override fun parse(inputStream: InputStream): SchematicData {
        val bytes = NbtReadHelper.readBytes(inputStream)
        return parseFromCompound(NbtReadHelper.readLittleEndianCompound(bytes))
    }

    fun parseFromCompound(root: NbtCompound): SchematicData {
        val sizeList = root["size"] as? NbtList<*>
            ?: throw IllegalArgumentException("Invalid .mcstructure: Missing 'size' list")
        require(sizeList.size >= 3) { "Invalid .mcstructure: 'size' must have 3 elements" }

        val width = (sizeList[0] as? NbtInt)?.value ?: throw IllegalArgumentException("Invalid size[0]")
        val height = (sizeList[1] as? NbtInt)?.value ?: throw IllegalArgumentException("Invalid size[1]")
        val length = (sizeList[2] as? NbtInt)?.value ?: throw IllegalArgumentException("Invalid size[2]")
        val totalBlocks = NbtReadHelper.validateBlockCount(width, height, length)

        val structure = root["structure"] as? NbtCompound
            ?: throw IllegalArgumentException("Invalid .mcstructure: Missing 'structure' compound")
        val blockIndicesOuter = structure["block_indices"] as? NbtList<*>
            ?: throw IllegalArgumentException("Invalid .mcstructure: Missing 'block_indices'")
        val primaryLayer = blockIndicesOuter.firstOrNull() as? NbtList<*>
            ?: throw IllegalArgumentException("Invalid .mcstructure: Missing primary layer in 'block_indices'")

        val paletteCompound = structure["palette"] as? NbtCompound
        val defaultPalette = (paletteCompound?.get("default") as? NbtCompound)
            ?: paletteCompound?.values?.firstOrNull { it is NbtCompound } as? NbtCompound
        val blockPaletteList = defaultPalette?.get("block_palette") as? NbtList<*>

        val palette = mutableListOf<UniversalBlock>()
        if (blockPaletteList != null) {
            for (entry in blockPaletteList) {
                val comp = entry as? NbtCompound ?: continue
                val name = NbtReadHelper.readStringOrEmpty(comp, "name").ifEmpty { "minecraft:air" }
                val statesComp = comp["states"] as? NbtCompound
                val props = mutableMapOf<String, String>()
                if (statesComp != null) {
                    for ((k, v) in statesComp) {
                        props[k] = NbtReadHelper.tagToPlainString(v)
                    }
                }
                val parts = name.split(":", limit = 2)
                val ns = if (parts.size == 2) parts[0] else "minecraft"
                val id = if (parts.size == 2) parts[1] else parts[0]
                palette.add(UniversalBlock(ns, id, props))
            }
        }
        if (palette.isEmpty()) palette.add(UniversalBlock.AIR)

        // Bedrock .mcstructure 索引顺序为 X * (H * L) + Y * L + Z
        // 转换为内部统一顺序 (Y * L + Z) * W + X
        val blocks = Array(totalBlocks) { UniversalBlock.AIR }
        var idx = 0
        for (x in 0 until width) {
            for (y in 0 until height) {
                for (z in 0 until length) {
                    if (idx < primaryLayer.size) {
                        val pIdx = (primaryLayer[idx] as? NbtInt)?.value ?: -1
                        if (pIdx in palette.indices) {
                            val outIndex = (y * length + z) * width + x
                            blocks[outIndex] = palette[pIdx]
                        }
                    }
                    idx++
                }
            }
        }

        val blockEntities = mutableListOf<BlockEntity>()
        val blockPosData = defaultPalette?.get("block_position_data") as? NbtCompound
        if (blockPosData != null) {
            for ((indexStr, entryRaw) in blockPosData) {
                val entryComp = entryRaw as? NbtCompound ?: continue
                val beData = entryComp["block_entity_data"] as? NbtCompound ?: continue
                val flatIdx = indexStr.toIntOrNull() ?: continue
                val x = flatIdx / (height * length)
                val rem = flatIdx % (height * length)
                val y = rem / length
                val z = rem % length
                val id = NbtReadHelper.readStringOrEmpty(beData, "id")
                if (id.isNotBlank()) {
                    blockEntities.add(BlockEntity(Vector3i(x, y, z), id, beData))
                }
            }
        }

        val originList = root["structure_world_origin"] as? NbtList<*>
        val offset = if (originList != null && originList.size >= 3) {
            Vector3i(
                (originList[0] as? NbtInt)?.value ?: 0,
                (originList[1] as? NbtInt)?.value ?: 0,
                (originList[2] as? NbtInt)?.value ?: 0
            )
        } else {
            Vector3i.ZERO
        }

        return SchematicData(width, height, length, blocks, blockEntities, offset)
    }
}

object StructureParserFactory {

    private val parsers: List<SchematicParser> by lazy {
        listOf(
            SpongeSchematicParser(),
            LitematicaSchematicParser(),
            LegacySchematicParser(),
            McStructureParser()
        )
    }

    fun getParser(format: SchematicFormat): SchematicParser {
        return parsers.find { it.supports(format) }
            ?: throw IllegalArgumentException("No parser registered for format: $format")
    }

    fun parse(file: File): SchematicData {
        val format = SchematicFormat.fromFileName(file.name)
        return if (format != null) {
            file.inputStream().buffered().use { parse(it, format) }
        } else {
            file.inputStream().buffered().use { parseAutoDetect(it) }
        }
    }

    fun parse(inputStream: InputStream, format: SchematicFormat? = null): SchematicData {
        if (format != null) {
            return getParser(format).parse(inputStream)
        }
        return parseAutoDetect(inputStream)
    }

    fun parseAutoDetect(inputStream: InputStream): SchematicData {
        val bytes = NbtReadHelper.readBytes(inputStream)
        val detectedFormat = detectFormat(bytes)
        return getParser(detectedFormat).parse(ByteArrayInputStream(bytes))
    }

    private fun detectFormat(bytes: ByteArray): SchematicFormat {
        // 优先尝试 Big-Endian NBT (.litematic / .schem / .schematic)
        try {
            val root = NbtReadHelper.readBigEndianCompound(bytes)
            if (root.containsKey("Regions") && root.containsKey("MinecraftDataVersion")) {
                return SchematicFormat.LITEMATICA_SCHEMATIC
            }
            if (root.containsKey("Regions")) {
                return SchematicFormat.LITEMATICA_SCHEMATIC
            }
            val effective = (root["Schematic"] as? NbtCompound) ?: root
            val blocksComp = effective["Blocks"] as? NbtCompound
            if (effective.containsKey("Palette") || blocksComp?.containsKey("Palette") == true) {
                return SchematicFormat.SPONGE_SCHEMATIC
            }
            if (effective.containsKey("Blocks") && effective.containsKey("Data")) {
                return SchematicFormat.LEGACY_SCHEMATIC
            }
        } catch (_: Exception) {
            // Fall through to Little-Endian (.mcstructure) detection
        }

        // 尝试 Little-Endian NBT (.mcstructure)
        try {
            val leRoot = NbtReadHelper.readLittleEndianCompound(bytes)
            if (leRoot.containsKey("structure") && leRoot.containsKey("size")) {
                return SchematicFormat.BEDROCK_MCSTRUCTURE
            }
        } catch (_: Exception) {
        }

        throw IllegalArgumentException("Unsupported or corrupted structure/schematic file format")
    }
}
