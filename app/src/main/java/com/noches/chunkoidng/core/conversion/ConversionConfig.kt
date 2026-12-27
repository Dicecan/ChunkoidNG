package com.noches.chunkoidng.core.conversion

import org.json.JSONObject
import java.io.File
import java.util.UUID

enum class PruningProfile(val displayName: String, val subtitle: String) {
    FULL("Full Dimension Retention", "Keep Overworld, Nether, and The End"),
    OVERWORLD_ONLY("Overworld Only", "Prune Nether and The End (Recommended)"),
    SPEED("Speed Build Mode", "Retain Overworld core only"),
    CUSTOM("Custom Dimensions", "Select dimensions manually")
}

data class ConversionConfig(
    val taskId: String = UUID.randomUUID().toString(),
    val inputDir: File,
    val outputDir: File,
    val targetFormat: ChunkerFormat,
    val keepOriginalNbt: Boolean = false,
    val lowMemoryMode: Boolean = false,
    val maxMemoryMB: Int = 2048,
    val parallelism: Int? = null,
    val useSerialGc: Boolean? = null,
    val customJvmOptions: List<String> = emptyList(),

    val pruningProfile: PruningProfile = PruningProfile.FULL,
    val includeOverworld: Boolean = true,
    val includeNether: Boolean = true,
    val includeTheEnd: Boolean = true,

    val overrideWorldName: String? = null,
    val overrideGameMode: String? = null,
    val overrideDifficulty: String? = null,
    val convertEntities: Boolean = true,

    /**
     * LevelDB compaction of the output world (Bedrock side). Null follows the
     * Chunker CLI default (enabled). Compacting shrinks the world and speeds
     * up in-game loading but adds minutes of conversion time on large worlds.
     */
    val compactOutput: Boolean? = null
) {

    fun buildPruningJson(): String? {
        val exclusions = mutableListOf<String>()
        if (!includeOverworld) exclusions.add("\"OVERWORLD\": {\"include\": false}")
        if (!includeNether) exclusions.add("\"NETHER\": {\"include\": false}")
        if (!includeTheEnd) exclusions.add("\"THE_END\": {\"include\": false}")

        return if (exclusions.isNotEmpty()) {
            "{${exclusions.joinToString(", ")}}"
        } else null
    }

    fun buildWorldSettingsJson(): String? {
        val pairs = mutableListOf<String>()
        if (!overrideWorldName.isNullOrBlank()) {
            pairs.add("\"world_name\": ${JSONObject.quote(overrideWorldName)}")
        }
        if (!overrideGameMode.isNullOrBlank() && overrideGameMode != "DEFAULT") {
            pairs.add("\"game_mode\": ${JSONObject.quote(overrideGameMode)}")
        }
        if (!overrideDifficulty.isNullOrBlank() && overrideDifficulty != "DEFAULT") {
            pairs.add("\"difficulty\": ${JSONObject.quote(overrideDifficulty)}")
        }
        return if (pairs.isNotEmpty()) {
            "{${pairs.joinToString(", ")}}"
        } else null
    }

    /**
     * JSON for the Chunker CLI `-c` (converterSettings) argument. Chunker's
     * built-in default for enableCompact is true, so we only emit the key when
     * the user made an explicit choice.
     */
    fun buildConverterSettingsJson(): String? {
        val compact = compactOutput ?: return null
        return "{\"enableCompact\": $compact}"
    }
}
