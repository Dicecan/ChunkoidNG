package com.noches.chunkoidng.core.structure

import br.com.gamemods.nbtmanipulator.NbtCompound
import br.com.gamemods.nbtmanipulator.NbtInt
import br.com.gamemods.nbtmanipulator.NbtString
import com.noches.chunkoidng.core.leveldb.BedrockBlockState
import com.noches.chunkoidng.core.leveldb.SafeEnv
import com.noches.chunkoidng.core.structure.exporter.BedrockWorldStructureExtractor
import com.noches.chunkoidng.core.structure.mapper.BlockStateMapper
import com.noches.chunkoidng.core.structure.mapper.MappingDataLoader
import com.noches.chunkoidng.core.structure.model.*
import com.noches.chunkoidng.core.structure.parser.McStructureParser
import com.noches.chunkoidng.core.structure.parser.StructureParserFactory
import com.noches.chunkoidng.core.structure.writer.McStructureWriter
import com.noches.chunkoidng.core.structure.writer.McworldStructureWriter
import com.noches.chunkoidng.core.structure.writer.StructureSubChunkCodec
import org.iq80.leveldb.CompressionType
import org.iq80.leveldb.Options
import org.iq80.leveldb.impl.DbImpl
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.StandardCharsets
import java.util.zip.ZipFile

class StructureManagerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun testLatestMappingsLoadedAndContainsModernBlocks() {
        val rules = MappingDataLoader.loadDefaultJavaToBedrock()
        assertTrue("Expected > 10,000 updated mapping rules, got ${rules.size}", rules.size > 10_000)
        assertTrue(rules.containsKey("minecraft:pale_oak_planks"))
        assertTrue(rules.containsKey("minecraft:copper_bulb"))
        assertTrue(rules.containsKey("minecraft:stone"))

        val legacy = MappingDataLoader.loadDefaultLegacyToJava()
        assertTrue("Expected legacy mappings to load", legacy.isNotEmpty())
    }

    @Test
    fun testBlockStateMapperVersionCacheIsolationAndWaterloggedFallback() {
        val mapper = BlockStateMapper.getDefault()
        val stone = UniversalBlock("minecraft", "stone")

        val v17 = mapper.map(stone, BedrockStructureVersion.LEGACY_1_12_TO_1_17)
        val v21 = mapper.map(stone, BedrockStructureVersion.V1_21)
        assertEquals(BedrockStructureVersion.LEGACY_1_12_TO_1_17.blockVersionTag, v17.version)
        assertEquals(BedrockStructureVersion.V1_21.blockVersionTag, v21.version)

        val waterloggedStairs = UniversalBlock.fromStateString("minecraft:oak_stairs[facing=north,half=bottom,shape=straight,waterlogged=true]")
        val mapped = mapper.map(waterloggedStairs, BedrockStructureVersion.V1_21)
        assertEquals("minecraft:oak_stairs", mapped.name)
    }

    @Test
    fun testSubChunkCodecSupportsVersion8AndVersion9() {
        val blocks = Array(StructureSubChunkCodec.SUBCHUNK_SIZE) { i ->
            if (i % 2 == 0) BedrockBlockState("minecraft:stone") else BedrockBlockState("minecraft:oak_planks")
        }

        val v8Bytes = StructureSubChunkCodec.encode(blocks, storageVersion = 8)
        val v8Decoded = StructureSubChunkCodec.decode(v8Bytes)
        assertNotNull(v8Decoded)
        assertEquals("minecraft:stone", v8Decoded!![0].name)
        assertEquals("minecraft:oak_planks", v8Decoded[1].name)

        val v9Bytes = StructureSubChunkCodec.encode(blocks, storageVersion = 9, subChunkIndex = 3)
        val v9Decoded = StructureSubChunkCodec.decode(v9Bytes)
        assertNotNull("storageVersion 9 must decode cleanly", v9Decoded)
        assertEquals("minecraft:stone", v9Decoded!![0].name)
        assertEquals("minecraft:oak_planks", v9Decoded[1].name)
    }

    @Test
    fun testMcStructureRoundTripWriteAndParse() {
        val blocks = Array(2 * 2 * 2) { UniversalBlock.AIR }
        blocks[(0 * 2 + 0) * 2 + 0] = UniversalBlock("minecraft", "stone")
        blocks[(1 * 2 + 1) * 2 + 1] = UniversalBlock("minecraft", "gold_block")
        val schem = SchematicData(width = 2, height = 2, length = 2, blocks = blocks)

        val outFile = File(tempFolder.root, "sample.mcstructure")
        McStructureWriter.write(schem, outFile)
        assertTrue(outFile.exists() && outFile.length() > 0)

        val parsed = StructureParserFactory.parse(outFile)
        assertEquals(2, parsed.width)
        assertEquals(2, parsed.height)
        assertEquals(2, parsed.length)
        assertEquals("stone", parsed.getBlock(0, 0, 0).id)
        assertEquals("gold_block", parsed.getBlock(1, 1, 1).id)
        assertTrue(parsed.getBlock(1, 0, 0).isAir)
    }

    @Test
    fun testMcworldGenerationAndBedrockStructureExport() {
        // 1. 生成一个包含方块的测试 .mcworld
        val blocks = Array(2 * 2 * 2) { UniversalBlock("minecraft", "diamond_block") }
        val schem = SchematicData(2, 2, 2, blocks)
        val mcworldFile = File(tempFolder.root, "generated.mcworld")

        val options = StructureConversionOptions(
            worldName = "TestStructureWorld",
            terrainType = WorldTerrainType.SUPERFLAT,
            targetVersion = BedrockStructureVersion.V1_21
        )
        val writer = McworldStructureWriter()
        val result = writer.write(schem, options, mcworldFile)
        assertTrue(result.success)
        assertTrue(mcworldFile.exists() && mcworldFile.length() > 0)
        assertTrue(result.chunksGenerated >= 1)

        // 2. 创建一个含 structuretemplate_mystructure:house 的基岩版目录，验证扫描与导出
        val worldDir = tempFolder.newFolder("bedrock_with_struct")
        File(worldDir, "levelname.txt").writeText("StructWorld", Charsets.UTF_8)
        val dbDir = File(worldDir, "db").apply { mkdirs() }

        val compound = McStructureWriter.buildMcStructureCompound(schem)
        val rawStructBytes = ByteArrayOutputStream().use { baos ->
            StructureSubChunkCodec.writeTagLE(compound, baos)
            baos.toByteArray()
        }

        val dbOptions = Options().apply {
            createIfMissing(true)
            compressionType(CompressionType.ZLIB_RAW)
        }
        val db = DbImpl(dbOptions, dbDir.absolutePath, SafeEnv())
        try {
            db.put("structuretemplate_mystructure:house".toByteArray(StandardCharsets.UTF_8), rawStructBytes)
            db.put("structuretemplate_mystructure:tower".toByteArray(StandardCharsets.UTF_8), rawStructBytes)
        } finally {
            db.close()
        }

        val session = BedrockWorldStructureExtractor.scanWorld(worldDir)
        assertEquals("StructWorld", session.worldName)
        assertEquals(2, session.structures.size)
        assertEquals("mystructure:house", session.structures[0].displayName)
        assertEquals(2, session.structures[0].width)

        val loaded = BedrockWorldStructureExtractor.loadSchematicData(session.worldDir, session.structures[0].keyName)
        assertEquals(8L, loaded.totalBlocks)
        assertEquals("diamond_block", loaded.getBlock(0, 0, 0).id)

        val singleOut = File(tempFolder.root, "house.mcstructure")
        BedrockWorldStructureExtractor.exportSingle(session.worldDir, session.structures[0].keyName, singleOut)
        assertArrayEquals(rawStructBytes, singleOut.readBytes())

        val batchZip = File(tempFolder.root, "all_structures.zip")
        val count = BedrockWorldStructureExtractor.exportBatchToZip(session.worldDir, session.structures, batchZip)
        assertEquals(2, count)
        ZipFile(batchZip).use { zip ->
            assertNotNull(zip.getEntry("mystructure_house.mcstructure"))
            assertNotNull(zip.getEntry("mystructure_tower.mcstructure"))
        }
    }
}
