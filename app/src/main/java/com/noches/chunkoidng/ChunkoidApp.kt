package com.noches.chunkoidng

import android.app.Application
import com.noches.chunkoidng.core.chunker.ChunkerUpdateManager
import com.noches.chunkoidng.core.crash.CrashHandler
import com.noches.chunkoidng.core.world.HistoryManager
import com.noches.chunkoidng.maid.Maid

class ChunkoidApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Maid.init(this)
        CrashHandler.init(this)
        ChunkerUpdateManager.init(this)
        HistoryManager.init(this)
    }
}
