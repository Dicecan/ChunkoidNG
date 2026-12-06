package com.noches.chunkoidng.core.structure.model

import br.com.gamemods.nbtmanipulator.NbtCompound
import com.noches.chunkoidng.core.leveldb.BedrockBlockState
import com.noches.chunkoidng.core.structure.mapper.BlockStateMapper
import com.noches.chunkoidng.core.structure.mapper.ModFilterMode
import com.noches.chunkoidng.core.structure.mapper.ModFilterPolicy
import java.io.File

data class Vector3i(
    val x: Int,
    val y: Int,
    val z: Int
) {
    operator fun plus(other: Vector3i): Vector3i = Vector3i(x + other.x, y + other.y, z + other.z)
    operator fun minus(other: Vector3i): Vector3i = Vector3i(x - other.x, y - other.y, z - other.z)

    companion object {
        val ZERO = Vector3i(0, 0, 0)
    }
}

data class UniversalBlock(
    val namespace: String = "minecraft",
    val id: String,
    val properties: Map<String, String> = emptyMap()
) {
    val fullId: String
        get() = "$namespace:$id"

    val isVanilla: Boolean
        get() = namespace == "minecraft"

    val isAir: Boolean
        get() = namespace == "minecraft" && (id == "air" || id == "cave_air" || id == "void_air")

    fun toStateString(): String {
        if (properties.isEmpty()) return fullId
        val sortedProps = properties.entries
            .sortedBy { it.key }
            .joinToString(",") { "${it.key}=${it.value}" }
        return "$fullId[$sortedProps]"
    }

    fun withoutWaterlogged(): UniversalBlock {
        if (!properties.containsKey("waterlogged")) return this
        val filtered = properties.filterKeys { it != "waterlogged" }
        return copy(properties = filtered)
    }

    companion object {
        val AIR = UniversalBlock("minecraft", "air")

        fun fromStateString(stateString: String): UniversalBlock {
            val trimmed = stateString.trim()
            if (trimmed.isEmpty()) return AIR

            val bracketStart = trimmed.indexOf('[')
            val idPart = if (bracketStart >= 0) trimmed.substring(0, bracketStart) else trimmed
            val propsPart = if (bracketStart >= 0 && trimmed.endsWith("]")) {
                trimmed.substring(bracketStart + 1, trimmed.length - 1)
            } else {
                ""
            }

            val colonIndex = idPart.indexOf(':')
            val namespace = if (colonIndex >= 0) idPart.substring(0, colonIndex).lowercase() else "minecraft"
            val id = if (colonIndex >= 0) idPart.substring(colonIndex + 1).lowercase() else idPart.lowercase()

            val properties = mutableMapOf<String, String>()
            if (propsPart.isNotEmpty()) {
                for (pair in propsPart.split(',')) {
                    val eqIndex = pair.indexOf('=')
                    if (eqIndex > 0) {
                        val key = pair.substring(0, eqIndex).trim()
                        val value = pair.substring(eqIndex + 1).trim()
                        properties[key] = value
                    }
                }
            }

            return UniversalBlock(namespace, id, properties)
        }
    }
}

data class BlockEntity(
    val position: Vector3i,
    val id: String,
    val data: NbtCompound
)

data class SchematicData(
    val width: Int,
    val height: Int,
    val length: Int,
    val blocks: Array<UniversalBlock>,
    val blockEntities: List<BlockEntity> = emptyList(),
    val offset: Vector3i = Vector3i.ZERO
) {
    val totalBlocks: Long
        get() = width.toLong() * height.toLong() * length.toLong()

    fun getBlock(x: Int, y: Int, z: Int): UniversalBlock {
        if (x !in 0 until width || y !in 0 until height || z !in 0 until length) {
            return UniversalBlock.AIR
        }
        val index = (y * length + z) * width + x
        return if (index in blocks.indices) blocks[index] else UniversalBlock.AIR
    }

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is SchematicData) return false
        return width == other.width && height == other.height && length == other.length &&
            offset == other.offset && blocks.contentEquals(other.blocks) && blockEntities == other.blockEntities
    }

    override fun hashCode(): Int {
        var result = width
        result = 31 * result + height
        result = 31 * result + length
        result = 31 * result + blocks.contentHashCode()
        result = 31 * result + blockEntities.hashCode()
        result = 31 * result + offset.hashCode()
        return result
    }
}

enum class SchematicFormat(val extensions: List<String>) {
    LEGACY_SCHEMATIC(listOf("schematic")),
    SPONGE_SCHEMATIC(listOf("schem")),
    LITEMATICA_SCHEMATIC(listOf("litematic")),
    BEDROCK_MCSTRUCTURE(listOf("mcstructure"));

    companion object {
        fun fromFileName(fileName: String): SchematicFormat? {
            val ext = fileName.substringAfterLast('.', "").lowercase()
            return entries.find { ext in it.extensions }
        }
    }
}

enum class BedrockStructureVersion(
    val displayName: String,
    val blockVersionTag: Int,
    val storageVersion: Byte,
    val minY: Int,
    val maxY: Int,
    val minSubChunkY: Int,
    val maxSubChunkY: Int,
    val defaultFlatBottomY: Int
) {
    LEGACY_1_12_TO_1_17(
        displayName = "1.12 - 1.17 (0..255)",
        blockVersionTag = 17825806,
        storageVersion = 8,
        minY = 0,
        maxY = 255,
        minSubChunkY = 0,
        maxSubChunkY = 15,
        defaultFlatBottomY = 0
    ),
    V1_18(
        displayName = "1.18 - 1.19 (-64..319)",
        blockVersionTag = 17959425,
        storageVersion = 8,
        minY = -64,
        maxY = 319,
        minSubChunkY = -4,
        maxSubChunkY = 19,
        defaultFlatBottomY = -64
    ),
    V1_20(
        displayName = "1.20 (-64..319)",
        blockVersionTag = 17959425,
        storageVersion = 8,
        minY = -64,
        maxY = 319,
        minSubChunkY = -4,
        maxSubChunkY = 19,
        defaultFlatBottomY = -64
    ),
    V1_21(
        displayName = "1.21+ (-64..319)",
        blockVersionTag = 18153475,
        storageVersion = 8,
        minY = -64,
        maxY = 319,
        minSubChunkY = -4,
        maxSubChunkY = 19,
        defaultFlatBottomY = -64
    );

    val isExtendedHeight: Boolean get() = minY < 0

    companion object {
        val LATEST = V1_21
    }
}

enum class AlignmentMode {
    ABSOLUTE,
    GROUND_ALIGNED,
    CENTERED
}

enum class WorldTerrainType(val generatorId: Int) {
    VOID(2),
    SUPERFLAT(2),
    SUPERFLAT_OCEAN(2),
    CUSTOM(2),
    INFINITE(1),
    OLD_LIMITED(0)
}

data class WorldLayer(
    val block: BedrockBlockState,
    val count: Int = 1
) {
    init {
        require(count > 0) { "WorldLayer count must be positive, got $count" }
    }
}

data class SchematicPlacement(
    val source: Any,
    val position: Vector3i = Vector3i.ZERO,
    val alignment: AlignmentMode = AlignmentMode.GROUND_ALIGNED,
    val pasteAir: Boolean = false
)

data class StructureConversionOptions(
    val worldName: String = "Converted Structure World",
    val targetPosition: Vector3i = Vector3i.ZERO,
    val alignment: AlignmentMode = AlignmentMode.GROUND_ALIGNED,
    val terrainType: WorldTerrainType = WorldTerrainType.SUPERFLAT,
    val customLayers: List<WorldLayer> = emptyList(),
    val baseWorld: File? = null,
    val placements: List<SchematicPlacement> = emptyList(),
    val targetVersion: BedrockStructureVersion = BedrockStructureVersion.LATEST,
    val pasteAir: Boolean = false,
    val modFilterPolicy: ModFilterPolicy = ModFilterPolicy.REPLACE_WITH_FALLBACK,
    val modFilterMode: ModFilterMode = ModFilterMode.REPLACE_WITH_FALLBACK,
    val fallbackBlock: BedrockBlockState = BedrockBlockState("minecraft:stone"),
    val customMapper: BlockStateMapper? = null
)

data class StructureConversionResult(
    val success: Boolean,
    val worldName: String,
    val totalBlocksConverted: Long,
    val chunksGenerated: Int,
    val subChunksWritten: Int,
    val durationMs: Long,
    val unmappedBlocks: Set<String> = emptySet(),
    val outputSizeBytes: Long = 0L
)

data class BedrockStructureInfo(
    val keyName: String,
    val displayName: String,
    val width: Int,
    val height: Int,
    val length: Int,
    val paletteSize: Int,
    val rawBytesSize: Int,
    val entityCount: Int = 0
) {
    val totalBlocks: Long
        get() = width.toLong() * height.toLong() * length.toLong()
}
