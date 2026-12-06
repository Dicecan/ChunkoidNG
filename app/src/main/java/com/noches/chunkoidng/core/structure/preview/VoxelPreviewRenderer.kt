package com.noches.chunkoidng.core.structure.preview

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import com.noches.chunkoidng.core.structure.model.SchematicData
import com.noches.chunkoidng.core.structure.model.UniversalBlock
import java.util.BitSet
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

enum class PreviewMode {
    ISOMETRIC_3D,
    TOP_DOWN_MAP
}

data class RenderStats(
    val width: Int,
    val height: Int,
    val length: Int,
    val totalBlocks: Long,
    val renderedBlocks: Int,
    val renderDurationMs: Long,
    val sampleStep: Int = 1
)

object BlockColorPalette {

    private val colorMap = HashMap<String, Int>().apply {
        put("air", Color.TRANSPARENT)
        put("cave_air", Color.TRANSPARENT)
        put("void_air", Color.TRANSPARENT)

        put("grass_block", Color.rgb(124, 180, 81))
        put("dirt", Color.rgb(134, 96, 67))
        put("coarse_dirt", Color.rgb(119, 85, 59))
        put("podzol", Color.rgb(90, 63, 28))
        put("mycelium", Color.rgb(111, 99, 105))
        put("stone", Color.rgb(125, 125, 125))
        put("cobblestone", Color.rgb(105, 105, 105))
        put("mossy_cobblestone", Color.rgb(90, 108, 90))
        put("stone_bricks", Color.rgb(120, 120, 120))
        put("cracked_stone_bricks", Color.rgb(110, 110, 110))
        put("mossy_stone_bricks", Color.rgb(100, 115, 95))
        put("chiseled_stone_bricks", Color.rgb(115, 115, 115))
        put("smooth_stone", Color.rgb(158, 158, 158))
        put("granite", Color.rgb(150, 103, 84))
        put("diorite", Color.rgb(180, 180, 185))
        put("andesite", Color.rgb(136, 136, 138))
        put("tuff", Color.rgb(108, 109, 102))
        put("polished_tuff", Color.rgb(98, 102, 99))
        put("tuff_bricks", Color.rgb(96, 100, 96))
        put("deepslate", Color.rgb(75, 75, 78))
        put("cobbled_deepslate", Color.rgb(65, 65, 68))
        put("polished_deepslate", Color.rgb(70, 70, 75))
        put("deepslate_bricks", Color.rgb(60, 60, 64))
        put("deepslate_tiles", Color.rgb(55, 55, 58))
        put("bedrock", Color.rgb(45, 45, 45))
        put("sand", Color.rgb(219, 207, 163))
        put("sandstone", Color.rgb(216, 203, 155))
        put("smooth_sandstone", Color.rgb(222, 210, 165))
        put("red_sand", Color.rgb(190, 103, 33))
        put("red_sandstone", Color.rgb(181, 97, 31))
        put("gravel", Color.rgb(136, 130, 130))
        put("clay", Color.rgb(160, 166, 179))
        put("mud", Color.rgb(60, 57, 63))
        put("mud_bricks", Color.rgb(137, 104, 79))
        put("packed_mud", Color.rgb(142, 109, 84))
        put("resin_bricks", Color.rgb(204, 90, 26))
        put("resin_block", Color.rgb(217, 102, 29))

        put("oak_log", Color.rgb(103, 82, 49))
        put("oak_planks", Color.rgb(162, 130, 78))
        put("oak_wood", Color.rgb(103, 82, 49))
        put("spruce_log", Color.rgb(59, 41, 24))
        put("spruce_planks", Color.rgb(114, 84, 48))
        put("spruce_wood", Color.rgb(59, 41, 24))
        put("birch_log", Color.rgb(215, 215, 215))
        put("birch_planks", Color.rgb(196, 176, 118))
        put("birch_wood", Color.rgb(215, 215, 215))
        put("jungle_log", Color.rgb(85, 67, 25))
        put("jungle_planks", Color.rgb(160, 115, 80))
        put("jungle_wood", Color.rgb(85, 67, 25))
        put("acacia_log", Color.rgb(103, 96, 86))
        put("acacia_planks", Color.rgb(168, 90, 50))
        put("acacia_wood", Color.rgb(103, 96, 86))
        put("dark_oak_log", Color.rgb(60, 47, 26))
        put("dark_oak_planks", Color.rgb(66, 43, 20))
        put("dark_oak_wood", Color.rgb(60, 47, 26))
        put("pale_oak_log", Color.rgb(92, 84, 82))
        put("pale_oak_planks", Color.rgb(227, 217, 216))
        put("pale_oak_leaves", Color.rgb(122, 132, 126))
        put("mangrove_log", Color.rgb(84, 37, 33))
        put("mangrove_planks", Color.rgb(118, 54, 49))
        put("mangrove_roots", Color.rgb(76, 61, 47))
        put("cherry_log", Color.rgb(53, 35, 41))
        put("cherry_planks", Color.rgb(226, 178, 174))
        put("cherry_leaves", Color.rgb(240, 185, 200))
        put("bamboo_block", Color.rgb(123, 147, 49))
        put("bamboo_planks", Color.rgb(194, 169, 84))
        put("bamboo_mosaic", Color.rgb(190, 163, 76))
        put("crimson_stem", Color.rgb(101, 28, 48))
        put("crimson_planks", Color.rgb(101, 48, 70))
        put("warped_stem", Color.rgb(43, 104, 99))
        put("warped_planks", Color.rgb(43, 104, 99))

        put("oak_leaves", Color.rgb(60, 140, 40))
        put("spruce_leaves", Color.rgb(45, 95, 45))
        put("birch_leaves", Color.rgb(80, 150, 50))
        put("jungle_leaves", Color.rgb(50, 145, 30))
        put("acacia_leaves", Color.rgb(75, 135, 35))
        put("dark_oak_leaves", Color.rgb(40, 100, 25))
        put("mangrove_leaves", Color.rgb(70, 130, 45))
        put("azalea_leaves", Color.rgb(90, 140, 50))
        put("flowering_azalea_leaves", Color.rgb(160, 120, 150))

        put("water", Color.argb(190, 44, 98, 209))
        put("flowing_water", Color.argb(190, 44, 98, 209))
        put("lava", Color.rgb(220, 95, 0))
        put("flowing_lava", Color.rgb(220, 95, 0))

        put("glass", Color.argb(120, 200, 230, 245))
        put("glass_pane", Color.argb(120, 200, 230, 245))
        put("tinted_glass", Color.argb(220, 40, 35, 45))
        put("ice", Color.argb(200, 145, 185, 245))
        put("packed_ice", Color.rgb(140, 180, 245))
        put("blue_ice", Color.rgb(115, 165, 250))

        put("netherrack", Color.rgb(111, 40, 40))
        put("nether_bricks", Color.rgb(44, 21, 26))
        put("red_nether_bricks", Color.rgb(69, 7, 9))
        put("soul_sand", Color.rgb(81, 62, 50))
        put("soul_soil", Color.rgb(75, 56, 45))
        put("glowstone", Color.rgb(230, 180, 100))
        put("basalt", Color.rgb(80, 80, 85))
        put("polished_basalt", Color.rgb(85, 85, 90))
        put("blackstone", Color.rgb(42, 38, 45))
        put("polished_blackstone", Color.rgb(50, 46, 55))
        put("polished_blackstone_bricks", Color.rgb(40, 36, 44))
        put("crying_obsidian", Color.rgb(35, 12, 65))
        put("obsidian", Color.rgb(20, 15, 30))
        put("end_stone", Color.rgb(222, 226, 163))
        put("end_stone_bricks", Color.rgb(225, 230, 165))
        put("purpur_block", Color.rgb(169, 125, 169))
        put("purpur_pillar", Color.rgb(171, 128, 171))

        put("coal_block", Color.rgb(20, 20, 20))
        put("iron_block", Color.rgb(220, 220, 220))
        put("gold_block", Color.rgb(245, 215, 55))
        put("diamond_block", Color.rgb(95, 235, 225))
        put("emerald_block", Color.rgb(30, 210, 95))
        put("lapis_block", Color.rgb(30, 70, 160))
        put("redstone_block", Color.rgb(200, 25, 15))
        put("copper_block", Color.rgb(192, 108, 80))
        put("oxidized_copper", Color.rgb(82, 162, 132))
        put("weathered_copper", Color.rgb(108, 153, 110))
        put("exposed_copper", Color.rgb(161, 125, 103))
        put("netherite_block", Color.rgb(68, 63, 65))
        put("amethyst_block", Color.rgb(133, 96, 196))
        put("quartz_block", Color.rgb(235, 230, 225))
        put("smooth_quartz", Color.rgb(238, 233, 228))

        val colors = listOf(
            "white" to Color.rgb(235, 235, 235),
            "orange" to Color.rgb(225, 115, 25),
            "magenta" to Color.rgb(185, 65, 175),
            "light_blue" to Color.rgb(85, 175, 220),
            "yellow" to Color.rgb(235, 195, 45),
            "lime" to Color.rgb(115, 185, 25),
            "pink" to Color.rgb(230, 140, 165),
            "gray" to Color.rgb(65, 70, 75),
            "light_gray" to Color.rgb(140, 140, 140),
            "cyan" to Color.rgb(22, 130, 140),
            "purple" to Color.rgb(120, 45, 165),
            "blue" to Color.rgb(45, 55, 155),
            "brown" to Color.rgb(105, 65, 38),
            "green" to Color.rgb(85, 115, 30),
            "red" to Color.rgb(165, 40, 35),
            "black" to Color.rgb(25, 25, 30)
        )
        for ((name, c) in colors) {
            put("${name}_wool", c)
            put("${name}_concrete", c)
            put("${name}_concrete_powder", c)
            put("${name}_stained_glass", Color.argb(140, Color.red(c), Color.green(c), Color.blue(c)))
            put(
                "${name}_terracotta",
                Color.rgb(
                    (Color.red(c) * 0.7f + 50).toInt().coerceIn(0, 255),
                    (Color.green(c) * 0.6f + 35).toInt().coerceIn(0, 255),
                    (Color.blue(c) * 0.6f + 30).toInt().coerceIn(0, 255)
                )
            )
        }

        put("bricks", Color.rgb(150, 70, 55))
        put("bookshelf", Color.rgb(162, 130, 78))
        put("tnt", Color.rgb(215, 50, 40))
        put("sponge", Color.rgb(195, 195, 60))
        put("wet_sponge", Color.rgb(160, 160, 50))
        put("prismarine", Color.rgb(95, 155, 150))
        put("prismarine_bricks", Color.rgb(90, 170, 160))
        put("dark_prismarine", Color.rgb(50, 85, 80))
        put("sea_lantern", Color.rgb(205, 230, 225))
        put("hay_block", Color.rgb(165, 145, 25))
        put("terracotta", Color.rgb(152, 94, 67))
        put("torch", Color.rgb(255, 215, 0))
        put("lantern", Color.rgb(240, 190, 90))
        put("sea_pickle", Color.rgb(110, 135, 50))
    }

    fun getBlockColor(block: UniversalBlock): Int {
        if (block.isAir) return Color.TRANSPARENT

        val baseId = block.id.removePrefix("minecraft:")
            .removeSuffix("_stairs")
            .removeSuffix("_slab")
            .removeSuffix("_wall")
            .removeSuffix("_fence")
            .removeSuffix("_fence_gate")
            .removeSuffix("_door")
            .removeSuffix("_trapdoor")
            .removeSuffix("_pressure_plate")
            .removeSuffix("_button")

        colorMap[baseId]?.let { return it }
        colorMap[block.id]?.let { return it }

        return when {
            baseId.contains("pale_oak") -> colorMap["pale_oak_planks"]!!
            baseId.contains("oak") -> colorMap["oak_planks"]!!
            baseId.contains("spruce") -> colorMap["spruce_planks"]!!
            baseId.contains("birch") -> colorMap["birch_planks"]!!
            baseId.contains("jungle") -> colorMap["jungle_planks"]!!
            baseId.contains("acacia") -> colorMap["acacia_planks"]!!
            baseId.contains("dark_oak") -> colorMap["dark_oak_planks"]!!
            baseId.contains("crimson") -> colorMap["crimson_planks"]!!
            baseId.contains("warped") -> colorMap["warped_planks"]!!
            baseId.contains("tuff") -> colorMap["tuff"]!!
            baseId.contains("resin") -> colorMap["resin_block"]!!
            baseId.contains("stone") || baseId.contains("rock") -> colorMap["stone"]!!
            baseId.contains("deepslate") -> colorMap["deepslate"]!!
            baseId.contains("oxidized_copper") -> colorMap["oxidized_copper"]!!
            baseId.contains("weathered_copper") -> colorMap["weathered_copper"]!!
            baseId.contains("copper") -> colorMap["copper_block"]!!
            baseId.contains("glass") -> Color.argb(130, 190, 220, 240)
            baseId.contains("water") -> colorMap["water"]!!
            baseId.contains("lava") || baseId.contains("fire") -> colorMap["lava"]!!
            baseId.contains("sand") -> colorMap["sand"]!!
            baseId.contains("dirt") || baseId.contains("soil") -> colorMap["dirt"]!!
            baseId.contains("leaves") -> colorMap["oak_leaves"]!!
            baseId.contains("brick") -> colorMap["bricks"]!!
            baseId.contains("iron") -> colorMap["iron_block"]!!
            baseId.contains("gold") -> colorMap["gold_block"]!!
            baseId.contains("diamond") -> colorMap["diamond_block"]!!
            baseId.contains("nether") -> colorMap["netherrack"]!!
            baseId.contains("end") -> colorMap["end_stone"]!!
            baseId.contains("wool") -> Color.rgb(200, 200, 200)
            baseId.contains("concrete") -> Color.rgb(180, 180, 180)
            baseId.contains("terracotta") -> colorMap["terracotta"]!!
            else -> generateHashColor(baseId)
        }
    }

    fun isOpaque(color: Int): Boolean = Color.alpha(color) >= 230

    private fun generateHashColor(id: String): Int {
        val h = id.hashCode()
        val r = (h and 0xFF0000 ushr 16) % 180 + 50
        val g = (h and 0x00FF00 ushr 8) % 180 + 50
        val b = (h and 0x0000FF) % 180 + 50
        return Color.rgb(r, g, b)
    }
}

/**
 * 无方块数量上限的体素预览渲染器：
 * - 彻底移除原先超过 200 万方块就跳过渲染的硬限制
 * - 修复旋转 90°/270° 时的非正方形坐标映射 Bug
 * - 使用一维 BitSet 替代三维对象数组进行遮挡剔除，大幅降低内存开销
 * - 超大结构自动按自适应步长/画布缩放完整居中显示，避免裁切与 OOM
 */
object VoxelPreviewRenderer {

    private const val MAX_BITMAP_DIM = 1600
    private const val TARGET_MAX_GRID_AXIS = 256

    fun renderIsometric(
        schematic: SchematicData,
        rotation: Int = 0,
        maxRenderY: Int = schematic.height - 1,
        targetResolution: Int = 960
    ): Pair<Bitmap, RenderStats> {
        val startTime = System.currentTimeMillis()
        val origW = schematic.width.coerceAtLeast(1)
        val origH = min(schematic.height, maxRenderY + 1).coerceAtLeast(1)
        val origL = schematic.length.coerceAtLeast(1)

        // 自适应采样步长：当单轴非常大时进行均匀步长采样，保证任意体量结构都能快速完整渲染而不 OOM
        val maxAxis = max(origW, max(origH, origL))
        val step = if (maxAxis > TARGET_MAX_GRID_AXIS) {
            ceil(maxAxis.toDouble() / TARGET_MAX_GRID_AXIS.toDouble()).toInt().coerceAtLeast(1)
        } else {
            1
        }

        val gridW = ceil(origW.toDouble() / step).toInt().coerceAtLeast(1)
        val gridH = ceil(origH.toDouble() / step).toInt().coerceAtLeast(1)
        val gridL = ceil(origL.toDouble() / step).toInt().coerceAtLeast(1)

        val normRot = ((rotation % 4) + 4) % 4
        val (effW, effL) = if (normRot == 1 || normRot == 3) Pair(gridL, gridW) else Pair(gridW, gridL)

        // 使用扁平一维 IntArray + BitSet（每方块仅 4 bytes + 1 bit，彻底告别三维对象数组内存爆炸）
        val gridSize = gridW * gridH * gridL
        val colorGrid = IntArray(gridSize)
        val opaqueBits = BitSet(gridSize)

        for (gy in 0 until gridH) {
            val sy = min(gy * step, origH - 1)
            val yOffset = gy * gridL * gridW
            for (gz in 0 until gridL) {
                val sz = min(gz * step, origL - 1)
                val zOffset = yOffset + gz * gridW
                for (gx in 0 until gridW) {
                    val sx = min(gx * step, origW - 1)
                    val c = sampleCellColor(schematic, sx, sy, sz, step, origW, origH, origL)
                    val idx = zOffset + gx
                    colorGrid[idx] = c
                    if (BlockColorPalette.isOpaque(c)) {
                        opaqueBits.set(idx)
                    }
                }
            }
        }

        // 动态计算 voxelSize 使整个结构完整落入画布内（不再裁切超大结构）
        val padding = 24f
        val availDim = (targetResolution.coerceIn(320, MAX_BITMAP_DIM) - padding * 2).coerceAtLeast(200f)
        val rawSpanW = (effW + effL).toFloat()
        val rawSpanH = (effW + effL) * 0.5f + gridH * 1.2f
        val voxelSize = min(
            24f,
            min(availDim / max(rawSpanW, 1f), availDim / max(rawSpanH, 1f))
        ).coerceAtLeast(0.75f)

        val tileWidthHalf = voxelSize
        val tileHeight = voxelSize
        val tileHeightHalf = voxelSize * 0.5f
        val voxelHeight = voxelSize * 1.2f

        val bmpWidth = ceil((effW + effL) * tileWidthHalf + padding * 2).toInt().coerceIn(240, MAX_BITMAP_DIM)
        val bmpHeight = ceil((effW + effL) * tileHeightHalf + gridH * voxelHeight + padding * 2).toInt().coerceIn(240, MAX_BITMAP_DIM)

        val bitmap = Bitmap.createBitmap(bmpWidth, bmpHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(if (voxelSize >= 2f) Paint.ANTI_ALIAS_FLAG else 0)
        val topPath = Path()
        val leftPath = Path()
        val rightPath = Path()

        val originX = effL * tileWidthHalf + padding
        val originY = gridH * voxelHeight + padding

        var renderedBlocksCount = 0

        fun gridIdx(x: Int, y: Int, z: Int): Int = (y * gridL + z) * gridW + x

        fun isOccluded(x: Int, y: Int, z: Int): Boolean {
            if (x <= 0 || x >= gridW - 1 || y <= 0 || y >= gridH - 1 || z <= 0 || z >= gridL - 1) return false
            return opaqueBits.get(gridIdx(x - 1, y, z)) &&
                opaqueBits.get(gridIdx(x + 1, y, z)) &&
                opaqueBits.get(gridIdx(x, y - 1, z)) &&
                opaqueBits.get(gridIdx(x, y + 1, z)) &&
                opaqueBits.get(gridIdx(x, y, z - 1)) &&
                opaqueBits.get(gridIdx(x, y, z + 1))
        }

        // Back-to-Front 画家算法 + 修复 90°/270° 旋转坐标映射
        for (sum in 0 until (effW + effL - 1)) {
            val rxStart = max(0, sum - (effL - 1))
            val rxEnd = min(effW - 1, sum)
            for (rx in rxStart..rxEnd) {
                val rz = sum - rx
                val origX: Int
                val origZ: Int
                when (normRot) {
                    1 -> {
                        origX = rz
                        origZ = gridL - 1 - rx
                    }
                    2 -> {
                        origX = gridW - 1 - rx
                        origZ = gridL - 1 - rz
                    }
                    3 -> {
                        origX = gridW - 1 - rz
                        origZ = rx
                    }
                    else -> {
                        origX = rx
                        origZ = rz
                    }
                }
                if (origX !in 0 until gridW || origZ !in 0 until gridL) continue

                for (ry in 0 until gridH) {
                    val idx = gridIdx(origX, ry, origZ)
                    val baseColor = colorGrid[idx]
                    if (Color.alpha(baseColor) == 0) continue
                    if (isOccluded(origX, ry, origZ)) continue

                    renderedBlocksCount++

                    val screenX = originX + (rx - rz) * tileWidthHalf
                    val screenY = originY + (rx + rz) * tileHeightHalf - ry * voxelHeight

                    topPath.reset()
                    topPath.moveTo(screenX, screenY - voxelHeight)
                    topPath.lineTo(screenX + tileWidthHalf, screenY - voxelHeight + tileHeightHalf)
                    topPath.lineTo(screenX, screenY - voxelHeight + tileHeight)
                    topPath.lineTo(screenX - tileWidthHalf, screenY - voxelHeight + tileHeightHalf)
                    topPath.close()
                    paint.color = baseColor
                    canvas.drawPath(topPath, paint)

                    leftPath.reset()
                    leftPath.moveTo(screenX - tileWidthHalf, screenY - voxelHeight + tileHeightHalf)
                    leftPath.lineTo(screenX, screenY - voxelHeight + tileHeight)
                    leftPath.lineTo(screenX, screenY + tileHeight)
                    leftPath.lineTo(screenX - tileWidthHalf, screenY + tileHeightHalf)
                    leftPath.close()
                    paint.color = applyShading(baseColor, 0.68f)
                    canvas.drawPath(leftPath, paint)

                    rightPath.reset()
                    rightPath.moveTo(screenX, screenY - voxelHeight + tileHeight)
                    rightPath.lineTo(screenX + tileWidthHalf, screenY - voxelHeight + tileHeightHalf)
                    rightPath.lineTo(screenX + tileWidthHalf, screenY + tileHeightHalf)
                    rightPath.lineTo(screenX, screenY + tileHeight)
                    rightPath.close()
                    paint.color = applyShading(baseColor, 0.84f)
                    canvas.drawPath(rightPath, paint)
                }
            }
        }

        val duration = System.currentTimeMillis() - startTime
        return Pair(
            bitmap,
            RenderStats(
                width = origW,
                height = schematic.height,
                length = origL,
                totalBlocks = schematic.totalBlocks,
                renderedBlocks = renderedBlocksCount,
                renderDurationMs = duration,
                sampleStep = step
            )
        )
    }

    fun renderTopDown(
        schematic: SchematicData,
        maxRenderY: Int = schematic.height - 1
    ): Pair<Bitmap, RenderStats> {
        val startTime = System.currentTimeMillis()
        val origW = schematic.width.coerceAtLeast(1)
        val origH = min(schematic.height, maxRenderY + 1).coerceAtLeast(1)
        val origL = schematic.length.coerceAtLeast(1)

        // 限制最大纹理边长 1600px，超大图自动均匀步长采样，避免 Bitmap OOM
        val maxSpan = max(origW, origL)
        val step = if (maxSpan > MAX_BITMAP_DIM) {
            ceil(maxSpan.toDouble() / MAX_BITMAP_DIM.toDouble()).toInt().coerceAtLeast(1)
        } else {
            1
        }

        val bmpW = ceil(origW.toDouble() / step).toInt().coerceAtLeast(1)
        val bmpL = ceil(origL.toDouble() / step).toInt().coerceAtLeast(1)

        val highestYGrid = IntArray(bmpW * bmpL) { -1 }
        val colorGrid = IntArray(bmpW * bmpL) { Color.TRANSPARENT }
        var renderedBlocksCount = 0

        for (bz in 0 until bmpL) {
            val sz = min(bz * step, origL - 1)
            for (bx in 0 until bmpW) {
                val sx = min(bx * step, origW - 1)
                for (y in origH - 1 downTo 0) {
                    val block = schematic.getBlock(sx, y, sz)
                    val c = BlockColorPalette.getBlockColor(block)
                    if (Color.alpha(c) > 0) {
                        val idx = bz * bmpW + bx
                        highestYGrid[idx] = y
                        colorGrid[idx] = c
                        renderedBlocksCount++
                        break
                    }
                }
            }
        }

        val pixels = IntArray(bmpW * bmpL)
        for (bz in 0 until bmpL) {
            for (bx in 0 until bmpW) {
                val idx = bz * bmpW + bx
                val baseColor = colorGrid[idx]
                if (Color.alpha(baseColor) == 0) continue
                val currentY = highestYGrid[idx]
                val northY = if (bz > 0) highestYGrid[(bz - 1) * bmpW + bx] else currentY
                val shadeFactor = when {
                    currentY > northY -> 1.15f
                    currentY < northY -> 0.85f
                    else -> 1.0f
                }
                pixels[idx] = applyShading(baseColor, shadeFactor)
            }
        }

        val bitmap = Bitmap.createBitmap(bmpW, bmpL, Bitmap.Config.ARGB_8888)
        bitmap.setPixels(pixels, 0, bmpW, 0, 0, bmpW, bmpL)

        val duration = System.currentTimeMillis() - startTime
        return Pair(
            bitmap,
            RenderStats(
                width = origW,
                height = schematic.height,
                length = origL,
                totalBlocks = schematic.totalBlocks,
                renderedBlocks = renderedBlocksCount,
                renderDurationMs = duration,
                sampleStep = step
            )
        )
    }

    private fun sampleCellColor(
        schematic: SchematicData,
        sx: Int,
        sy: Int,
        sz: Int,
        step: Int,
        w: Int,
        h: Int,
        l: Int
    ): Int {
        val primary = BlockColorPalette.getBlockColor(schematic.getBlock(sx, sy, sz))
        if (step <= 1 || Color.alpha(primary) > 0) return primary
        // 当 step > 1 且格点本身为空气时，探测同单元中心与顶部，避免薄墙体在降采样时消失
        val midX = min(sx + step / 2, w - 1)
        val midY = min(sy + step / 2, h - 1)
        val midZ = min(sz + step / 2, l - 1)
        val midColor = BlockColorPalette.getBlockColor(schematic.getBlock(midX, midY, midZ))
        if (Color.alpha(midColor) > 0) return midColor
        val topY = min(sy + step - 1, h - 1)
        return BlockColorPalette.getBlockColor(schematic.getBlock(midX, topY, midZ))
    }

    private fun applyShading(color: Int, factor: Float): Int {
        val a = Color.alpha(color)
        val r = (Color.red(color) * factor).toInt().coerceIn(0, 255)
        val g = (Color.green(color) * factor).toInt().coerceIn(0, 255)
        val b = (Color.blue(color) * factor).toInt().coerceIn(0, 255)
        return Color.argb(a, r, g, b)
    }
}
