package com.noches.chunkoidng.core.structure.terrain

import com.noches.chunkoidng.core.leveldb.BedrockBlockState
import com.noches.chunkoidng.core.structure.model.AlignmentMode
import com.noches.chunkoidng.core.structure.model.BedrockStructureVersion
import com.noches.chunkoidng.core.structure.model.SchematicData
import com.noches.chunkoidng.core.structure.model.Vector3i
import com.noches.chunkoidng.core.structure.model.WorldLayer
import com.noches.chunkoidng.core.structure.model.WorldTerrainType
import kotlin.math.floor

data class WorldPlacementBounds(
    val origin: Vector3i,
    val minX: Int,
    val maxX: Int,
    val minY: Int,
    val maxY: Int,
    val minZ: Int,
    val maxZ: Int,
    val minChunkX: Int,
    val maxChunkX: Int,
    val minChunkZ: Int,
    val maxChunkZ: Int,
    val minSubChunkY: Int,
    val maxSubChunkY: Int
) {
    fun contains(x: Int, y: Int, z: Int): Boolean =
        x in minX..maxX && y in minY..maxY && z in minZ..maxZ

    fun toLocalPos(x: Int, y: Int, z: Int): Vector3i =
        Vector3i(x - origin.x, y - origin.y, z - origin.z)
}

class WorldTerrainGenerator(
    val terrainType: WorldTerrainType = WorldTerrainType.SUPERFLAT,
    val customLayers: List<WorldLayer> = emptyList(),
    val targetVersion: BedrockStructureVersion = BedrockStructureVersion.LATEST,
    val bottomY: Int = targetVersion.defaultFlatBottomY
) {
    val effectiveLayers: List<WorldLayer> = when (terrainType) {
        WorldTerrainType.VOID,
        WorldTerrainType.INFINITE,
        WorldTerrainType.OLD_LIMITED -> emptyList()
        WorldTerrainType.SUPERFLAT -> listOf(
            WorldLayer(BedrockBlockState.BEDROCK, 1),
            WorldLayer(BedrockBlockState.DIRT, 2),
            WorldLayer(BedrockBlockState.GRASS_BLOCK, 1)
        )
        WorldTerrainType.SUPERFLAT_OCEAN -> listOf(
            WorldLayer(BedrockBlockState.BEDROCK, 1),
            WorldLayer(BedrockBlockState("minecraft:stone"), 10),
            WorldLayer(BedrockBlockState("minecraft:sand"), 5),
            WorldLayer(BedrockBlockState("minecraft:water", mapOf("liquid_depth" to 0)), 20)
        )
        WorldTerrainType.CUSTOM -> customLayers
    }

    val totalHeight: Int = effectiveLayers.sumOf { it.count }

    val surfaceY: Int = when (terrainType) {
        WorldTerrainType.VOID,
        WorldTerrainType.INFINITE,
        WorldTerrainType.OLD_LIMITED -> 64
        WorldTerrainType.SUPERFLAT,
        WorldTerrainType.SUPERFLAT_OCEAN,
        WorldTerrainType.CUSTOM -> if (effectiveLayers.isEmpty()) 64 else bottomY + totalHeight
    }

    fun getBlockAtY(worldY: Int): BedrockBlockState? {
        if (worldY < bottomY || worldY >= bottomY + totalHeight) return null
        var currentY = bottomY
        for (layer in effectiveLayers) {
            val nextY = currentY + layer.count
            if (worldY in currentY until nextY) {
                return layer.block
            }
            currentY = nextY
        }
        return null
    }

    fun subChunkIntersectsTerrain(subChunkY: Int): Boolean {
        if (effectiveLayers.isEmpty()) return false
        val subMinY = subChunkY * 16
        val subMaxY = subMinY + 15
        val terrainMinY = bottomY
        val terrainMaxY = bottomY + totalHeight - 1
        return subMaxY >= terrainMinY && subMinY <= terrainMaxY
    }
}

object CoordinateTransformer {

    fun calculatePlacement(
        schematic: SchematicData,
        targetPosition: Vector3i,
        alignment: AlignmentMode,
        terrain: WorldTerrainGenerator,
        targetVersion: BedrockStructureVersion = BedrockStructureVersion.LATEST
    ): WorldPlacementBounds {
        val originX: Int
        val originY: Int
        val originZ: Int

        when (alignment) {
            AlignmentMode.ABSOLUTE -> {
                originX = targetPosition.x
                originY = targetPosition.y
                originZ = targetPosition.z
            }
            AlignmentMode.GROUND_ALIGNED -> {
                originX = targetPosition.x
                originY = terrain.surfaceY + targetPosition.y
                originZ = targetPosition.z
            }
            AlignmentMode.CENTERED -> {
                originX = targetPosition.x - (schematic.width / 2)
                originY = if (terrain.effectiveLayers.isNotEmpty()) {
                    terrain.surfaceY + targetPosition.y
                } else {
                    targetPosition.y
                }
                originZ = targetPosition.z - (schematic.length / 2)
            }
        }

        val minX = originX
        val maxX = originX + schematic.width - 1
        val minY = originY
        val maxY = originY + schematic.height - 1
        val minZ = originZ
        val maxZ = originZ + schematic.length - 1

        val minChunkX = floor(minX / 16.0).toInt()
        val maxChunkX = floor(maxX / 16.0).toInt()
        val minChunkZ = floor(minZ / 16.0).toInt()
        val maxChunkZ = floor(maxZ / 16.0).toInt()

        val effectiveMinY = if (terrain.effectiveLayers.isNotEmpty()) minOf(minY, terrain.bottomY) else minY
        val effectiveMaxY = if (terrain.effectiveLayers.isNotEmpty()) maxOf(maxY, terrain.bottomY + terrain.totalHeight - 1) else maxY

        val minSubChunkY = floor(effectiveMinY / 16.0).toInt().coerceIn(targetVersion.minSubChunkY, targetVersion.maxSubChunkY)
        val maxSubChunkY = floor(effectiveMaxY / 16.0).toInt().coerceIn(targetVersion.minSubChunkY, targetVersion.maxSubChunkY)

        return WorldPlacementBounds(
            origin = Vector3i(originX, originY, originZ),
            minX = minX, maxX = maxX,
            minY = minY, maxY = maxY,
            minZ = minZ, maxZ = maxZ,
            minChunkX = minChunkX, maxChunkX = maxChunkX,
            minChunkZ = minChunkZ, maxChunkZ = maxChunkZ,
            minSubChunkY = minSubChunkY, maxSubChunkY = maxSubChunkY
        )
    }
}
