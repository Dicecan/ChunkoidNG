package com.noches.chunkoidng.core.structure.mapper

import com.noches.chunkoidng.core.leveldb.BedrockBlockState
import com.noches.chunkoidng.core.structure.model.BedrockStructureVersion
import com.noches.chunkoidng.core.structure.model.UniversalBlock
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.net.URI
import java.util.concurrent.ConcurrentHashMap

data class MappingRule(
    val bedrockIdentifier: String,
    val states: Map<String, Any> = emptyMap(),
    val version: Int? = null
) {
    fun toBedrockState(defaultVersion: Int = BedrockStructureVersion.LATEST.blockVersionTag): BedrockBlockState {
        return BedrockBlockState(
            name = bedrockIdentifier,
            states = states,
            version = version ?: defaultVersion
        )
    }
}

enum class ModFilterMode {
    REPLACE_WITH_FALLBACK,
    REMOVE_TO_AIR,
    STRICT_VANILLA_ONLY
}

class ModFilterPolicy(
    val mode: ModFilterMode = ModFilterMode.REPLACE_WITH_FALLBACK,
    val allowedNamespaces: Set<String> = setOf("minecraft")
) {
    fun filter(block: UniversalBlock, fallbackBlock: BedrockBlockState): BedrockBlockState? {
        if (block.namespace in allowedNamespaces) {
            return null
        }
        return when (mode) {
            ModFilterMode.REMOVE_TO_AIR -> BedrockBlockState.AIR
            ModFilterMode.REPLACE_WITH_FALLBACK -> fallbackBlock
            ModFilterMode.STRICT_VANILLA_ONLY -> throw IllegalArgumentException(
                "Strict vanilla mode rejected modded block: ${block.toStateString()}"
            )
        }
    }

    companion object {
        val REPLACE_WITH_FALLBACK = ModFilterPolicy(ModFilterMode.REPLACE_WITH_FALLBACK)
        val REMOVE_TO_AIR = ModFilterPolicy(ModFilterMode.REMOVE_TO_AIR)
        val STRICT_VANILLA_ONLY = ModFilterPolicy(ModFilterMode.STRICT_VANILLA_ONLY)
    }
}

fun interface FallbackPolicy {
    fun resolve(block: UniversalBlock): BedrockBlockState

    companion object {
        val STONE = BedrockBlockState("minecraft:stone")

        val SMART = FallbackPolicy { block ->
            val id = block.id
            when {
                id.contains("air") -> BedrockBlockState.AIR
                id.contains("water") -> BedrockBlockState("minecraft:water", mapOf("liquid_depth" to 0))
                id.contains("lava") -> BedrockBlockState("minecraft:lava", mapOf("liquid_depth" to 0))
                id.contains("glass") -> BedrockBlockState("minecraft:glass")
                id.contains("leaves") -> BedrockBlockState("minecraft:oak_leaves")
                id.contains("planks") -> BedrockBlockState("minecraft:oak_planks")
                id.contains("log") || id.contains("wood") -> BedrockBlockState("minecraft:oak_log", mapOf("pillar_axis" to "y"))
                id.contains("wool") -> BedrockBlockState("minecraft:white_wool")
                id.contains("concrete") -> BedrockBlockState("minecraft:white_concrete")
                id.contains("terracotta") -> BedrockBlockState("minecraft:hardened_clay")
                id.contains("slab") -> BedrockBlockState("minecraft:stone_block_slab")
                id.contains("stairs") -> BedrockBlockState("minecraft:stone_stairs")
                id.contains("brick") -> BedrockBlockState("minecraft:brick_block")
                id.contains("sand") -> BedrockBlockState("minecraft:sand")
                id.contains("dirt") -> BedrockBlockState.DIRT
                id.contains("grass") -> BedrockBlockState.GRASS_BLOCK
                else -> STONE
            }
        }

        fun of(block: BedrockBlockState): FallbackPolicy = FallbackPolicy { block }
    }
}

object MappingDataLoader {

    @Volatile
    private var cachedDefaultJavaToBedrock: Map<String, MappingRule>? = null

    @Volatile
    private var cachedDefaultLegacyToJava: Map<String, String>? = null

    fun loadJavaToBedrock(inputStream: InputStream): Map<String, MappingRule> {
        val text = inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        val root = JSONObject(text)
        val result = HashMap<String, MappingRule>(root.length() * 2)
        val keys = root.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val obj = root.optJSONObject(key) ?: continue
            val identifier = obj.optString("bedrock_identifier")
                .ifEmpty { obj.optString("bedrock_name") }
                .ifEmpty { obj.optString("bedrock_id") }
                .ifEmpty { obj.optString("name") }
                .ifEmpty { "minecraft:stone" }

            val statesObj = obj.optJSONObject("states") ?: obj.optJSONObject("bedrock_states")
            val statesMap: Map<String, Any> = if (statesObj != null && statesObj.length() > 0) {
                val map = HashMap<String, Any>(statesObj.length() * 2)
                val sKeys = statesObj.keys()
                while (sKeys.hasNext()) {
                    val sk = sKeys.next()
                    val sv = statesObj.get(sk)
                    when (sv) {
                        is Boolean -> map[sk] = sv
                        is Int -> map[sk] = sv
                        is Long -> map[sk] = sv.toInt()
                        is Number -> map[sk] = sv.toInt()
                        else -> map[sk] = sv.toString()
                    }
                }
                map
            } else {
                emptyMap()
            }

            val version = if (obj.has("version") && !obj.isNull("version")) obj.optInt("version") else null
            result[key] = MappingRule(identifier, statesMap, version)
        }
        return result
    }

    fun loadJavaToBedrock(file: File): Map<String, MappingRule> {
        return file.inputStream().use { loadJavaToBedrock(it) }
    }

    fun loadJavaToBedrockFromUrl(url: String): Map<String, MappingRule> {
        val uri = URI(url)
        val scheme = uri.scheme?.lowercase()
        require(scheme == "https" || scheme == "http") { "Unsupported mapping URL scheme: $scheme" }
        val conn = uri.toURL().openConnection().apply {
            connectTimeout = 10_000
            readTimeout = 20_000
            setRequestProperty("User-Agent", "ChunkoidNG")
        }
        return conn.getInputStream().use { loadJavaToBedrock(it) }
    }

    fun loadDefaultJavaToBedrock(): Map<String, MappingRule> {
        cachedDefaultJavaToBedrock?.let { return it }
        synchronized(this) {
            cachedDefaultJavaToBedrock?.let { return it }
            val stream = openResource("mappings/java_to_bedrock.json")
                ?: throw IllegalStateException("Resource mappings/java_to_bedrock.json not found")
            return stream.use { loadJavaToBedrock(it) }.also {
                cachedDefaultJavaToBedrock = it
            }
        }
    }

    fun mergeMappings(vararg mappingMaps: Map<String, MappingRule>): Map<String, MappingRule> {
        val merged = HashMap<String, MappingRule>()
        for (map in mappingMaps) {
            merged.putAll(map)
        }
        return merged
    }

    fun loadLegacyToJava(inputStream: InputStream): Map<String, String> {
        val text = inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        val root = JSONObject(text)
        val result = HashMap<String, String>(root.length() * 2)
        val keys = root.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            result[key] = root.optString(key)
        }
        return result
    }

    fun loadDefaultLegacyToJava(): Map<String, String> {
        cachedDefaultLegacyToJava?.let { return it }
        synchronized(this) {
            cachedDefaultLegacyToJava?.let { return it }
            val stream = openResource("mappings/legacy_to_java.json")
                ?: throw IllegalStateException("Resource mappings/legacy_to_java.json not found")
            return stream.use { loadLegacyToJava(it) }.also {
                cachedDefaultLegacyToJava = it
            }
        }
    }

    private fun openResource(path: String): InputStream? {
        return javaClass.getResourceAsStream("/$path")
            ?: javaClass.classLoader?.getResourceAsStream(path)
            ?: Thread.currentThread().contextClassLoader?.getResourceAsStream(path)
    }
}

class BlockStateMapper(
    private val rules: Map<String, MappingRule> = emptyMap(),
    val fallbackPolicy: FallbackPolicy = FallbackPolicy.SMART,
    val modFilterPolicy: ModFilterPolicy = ModFilterPolicy.REPLACE_WITH_FALLBACK
) {
    private val mappingCache = ConcurrentHashMap<String, BedrockBlockState>()
    private val unmappedBlocks = ConcurrentHashMap.newKeySet<String>()

    fun getUnmappedBlocks(): Set<String> = unmappedBlocks.toSet()

    fun map(
        block: UniversalBlock,
        targetVersion: BedrockStructureVersion = BedrockStructureVersion.LATEST
    ): BedrockBlockState {
        val stateString = block.toStateString()
        val cacheKey = "${targetVersion.ordinal}|$stateString"

        return mappingCache.computeIfAbsent(cacheKey) {
            val filtered = modFilterPolicy.filter(block, fallbackPolicy.resolve(block))
            if (filtered != null) {
                unmappedBlocks.add(stateString)
                return@computeIfAbsent filtered
            }

            if (block.isAir) {
                return@computeIfAbsent BedrockBlockState.AIR
            }

            rules[stateString]?.let {
                return@computeIfAbsent it.toBedrockState(targetVersion.blockVersionTag)
            }

            if (block.properties.containsKey("waterlogged")) {
                val strippedKey = block.withoutWaterlogged().toStateString()
                rules[strippedKey]?.let {
                    return@computeIfAbsent it.toBedrockState(targetVersion.blockVersionTag)
                }
            }

            rules[block.fullId]?.let {
                return@computeIfAbsent it.toBedrockState(targetVersion.blockVersionTag)
            }

            rules[block.id]?.let {
                return@computeIfAbsent it.toBedrockState(targetVersion.blockVersionTag)
            }

            unmappedBlocks.add(stateString)
            fallbackPolicy.resolve(block)
        }
    }

    companion object {
        @Volatile
        private var defaultInstance: BlockStateMapper? = null

        fun getDefault(): BlockStateMapper {
            return defaultInstance ?: synchronized(this) {
                defaultInstance ?: BlockStateMapper(
                    rules = MappingDataLoader.loadDefaultJavaToBedrock(),
                    fallbackPolicy = FallbackPolicy.SMART,
                    modFilterPolicy = ModFilterPolicy.REPLACE_WITH_FALLBACK
                ).also { defaultInstance = it }
            }
        }
    }
}
