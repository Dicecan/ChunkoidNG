package com.noches.chunkoidng.ui.navigation

import com.noches.chunkoidng.core.world.HandoffOrigin
import com.noches.chunkoidng.core.world.WorldHandoffTicket
import com.noches.chunkoidng.core.world.WorldSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

class ExternalIntentRouterTest {
    @Test
    fun `resolveRouteAlias maps common deep-link and extra aliases`() {
        assertEquals("world_converter", ExternalIntentRouter.resolveRouteAlias("converter"))
        assertEquals("world_converter", ExternalIntentRouter.resolveRouteAlias("world_converter"))
        assertEquals("dimension_pruner", ExternalIntentRouter.resolveRouteAlias("pruner"))
        assertEquals("netease_crypt", ExternalIntentRouter.resolveRouteAlias("decrypt"))
        assertEquals("nbt_editor", ExternalIntentRouter.resolveRouteAlias("nbt"))
        assertEquals("pack_converter", ExternalIntentRouter.resolveRouteAlias("pack"))
        assertEquals("midi_converter", ExternalIntentRouter.resolveRouteAlias("midi"))
        assertEquals("console", ExternalIntentRouter.resolveRouteAlias("terminal"))
        assertEquals("conversion_history", ExternalIntentRouter.resolveRouteAlias("history"))
        assertEquals("structure_manager", ExternalIntentRouter.resolveRouteAlias("schematic"))
        assertEquals("structure_manager", ExternalIntentRouter.resolveRouteAlias("STRUCTURE"))
        assertNull(ExternalIntentRouter.resolveRouteAlias("   "))
        assertNull(ExternalIntentRouter.resolveRouteAlias("unknown_tool"))
    }

    @Test
    fun `hintFromMode only recognises crypt modes`() {
        assertEquals(WorldHandoffTicket.Hint.CRYPT_ENCRYPT, ExternalIntentRouter.hintFromMode("Encrypt"))
        assertEquals(WorldHandoffTicket.Hint.CRYPT_DECRYPT, ExternalIntentRouter.hintFromMode(" decrypt "))
        assertNull(ExternalIntentRouter.hintFromMode(null))
        assertNull(ExternalIntentRouter.hintFromMode("prune"))
    }

    @Test
    fun `directory handoff becomes a ticket only for world intake routes`() {
        val launch = PendingExternalLaunch(
            requestId = 7L,
            worldSource = WorldSource.Directory(File("/tmp/world")),
            fileName = "world"
        )
        val ticket = ExternalIntentRouter.toHandoffTicket(launch, "dimension_pruner")
        assertEquals(
            WorldHandoffTicket(
                requestId = 7L,
                source = WorldSource.Directory(File("/tmp/world")),
                origin = HandoffOrigin.EXTERNAL_INTENT,
                displayName = "world"
            ),
            ticket
        )
        // 非存档接收页：不能把目录当成文件载荷，也不生成票据
        assertNull(ExternalIntentRouter.resolveWorldSource(launch, "pack_converter"))
        assertNull(ExternalIntentRouter.resolveWorldSource(launch, null))
        // 没有文件也没有目录：不是存档交接
        assertNull(
            ExternalIntentRouter.resolveWorldSource(
                PendingExternalLaunch(fileName = "a.zip"),
                "world_converter"
            )
        )
    }

    @Test
    fun `resolveToolForFile routes unambiguous extensions directly and zip to chooser`() {
        assertEquals(
            FileRouteDecision.Direct("world_converter"),
            ExternalIntentRouter.resolveToolForFile("my_world.mcworld", "application/octet-stream")
        )
        assertEquals(
            FileRouteDecision.Direct("world_converter"),
            ExternalIntentRouter.resolveToolForFile("template.mctemplate", null)
        )
        assertEquals(
            FileRouteDecision.Direct("pack_converter"),
            ExternalIntentRouter.resolveToolForFile("shaders.mcpack", "application/zip")
        )
        assertEquals(
            FileRouteDecision.Direct("pack_converter"),
            ExternalIntentRouter.resolveToolForFile("addon.mcaddon", null)
        )
        assertEquals(
            FileRouteDecision.Direct("nbt_editor"),
            ExternalIntentRouter.resolveToolForFile("level.dat", "application/octet-stream")
        )
        assertEquals(
            FileRouteDecision.Direct("nbt_editor"),
            ExternalIntentRouter.resolveToolForFile("build.mcstructure", null)
        )
        assertEquals(
            FileRouteDecision.Direct("midi_converter"),
            ExternalIntentRouter.resolveToolForFile("song.mid", "audio/midi")
        )
        assertEquals(
            FileRouteDecision.Direct("midi_converter"),
            ExternalIntentRouter.resolveToolForFile("unknown_name", "audio/x-midi")
        )
        assertEquals(
            FileRouteDecision.Chooser,
            ExternalIntentRouter.resolveToolForFile("archive.zip", "application/zip")
        )
        assertEquals(
            FileRouteDecision.Chooser,
            ExternalIntentRouter.resolveToolForFile("shared_file", "application/octet-stream")
        )
    }
}
