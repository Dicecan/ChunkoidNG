package com.noches.chunkoidng.ui.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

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
        assertNull(ExternalIntentRouter.resolveRouteAlias("   "))
        assertNull(ExternalIntentRouter.resolveRouteAlias("unknown_tool"))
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
