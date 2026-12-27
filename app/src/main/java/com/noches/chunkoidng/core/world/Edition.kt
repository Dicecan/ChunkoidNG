package com.noches.chunkoidng.core.world

import androidx.annotation.StringRes
import com.noches.chunkoidng.R

/**
 * 存档版本类型（edition）。
 *
 * - [JAVA]     Java 版存档（`region/` / `dimensions/`）。
 * - [BEDROCK]  基岩版国际版存档，LevelDB `db/` 为明文。
 * - [NETEASE]  中国版基岩版存档，LevelDB 文件带网易 XOR 头（见 [com.noches.chunkoidng.core.decryptor.NetEaseCryptor.MAGIC_HEADER]）。
 * - [UNKNOWN]  目录结构无法判定。
 *
 * "基岩版"在本枚举中一律指国际版；中国版单列，功能页按 [Edition] 决定能否接收。
 */
enum class Edition(@StringRes val nameRes: Int) {
    JAVA(R.string.edition_java),
    BEDROCK(R.string.edition_bedrock),
    NETEASE(R.string.edition_netease),
    UNKNOWN(R.string.edition_unknown);

    /** 对应的底层平台；[UNKNOWN] 没有可靠的平台归属。 */
    val platform: Platform?
        get() = when (this) {
            JAVA -> Platform.JAVA
            BEDROCK, NETEASE -> Platform.BEDROCK
            UNKNOWN -> null
        }

    /** 该版本类型是否是基岩家族（国际版或中国版）。 */
    val isBedrockFamily: Boolean
        get() = this == BEDROCK || this == NETEASE

    companion object {
        fun fromPlatform(platform: Platform): Edition =
            if (platform.isJava) JAVA else BEDROCK
    }
}
