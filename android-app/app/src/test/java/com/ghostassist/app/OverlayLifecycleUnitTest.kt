package com.ghostassist.app

import com.ghostassist.app.companion.overlay.GhostOverlayWindowManager
import com.ghostassist.app.data.SettingsRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class OverlayLifecycleUnitTest {

    @Test
    fun shouldAttachOverlay_matchesEnabledAndTucked() {
        assertTrue(GhostOverlayWindowManager.shouldAttachOverlay(overlayEnabled = true, tucked = false))
        assertFalse(GhostOverlayWindowManager.shouldAttachOverlay(overlayEnabled = true, tucked = true))
        assertFalse(GhostOverlayWindowManager.shouldAttachOverlay(overlayEnabled = false, tucked = false))
        assertFalse(GhostOverlayWindowManager.shouldAttachOverlay(overlayEnabled = false, tucked = true))
    }

    @Test
    fun tuckAndUntuck_preservesOverlayEnabled() = runTest {
        val dir = Files.createTempDirectory("ghost_overlay_lifecycle_test").toFile()
        try {
            val repo = SettingsRepository(dir)
            val initial = repo.load()
            assertTrue(initial.ghostPet.overlayEnabled)
            assertFalse(initial.ghostPet.tucked)

            val tucked = repo.updateGhostPet { it.copy(tucked = true) }
            assertTrue(tucked.ghostPet.overlayEnabled)
            assertTrue(tucked.ghostPet.tucked)
            assertFalse(
                GhostOverlayWindowManager.shouldAttachOverlay(
                    tucked.ghostPet.overlayEnabled,
                    tucked.ghostPet.tucked
                )
            )

            val untucked = repo.updateGhostPet { it.copy(tucked = false) }
            assertTrue(untucked.ghostPet.overlayEnabled)
            assertFalse(untucked.ghostPet.tucked)
            assertTrue(
                GhostOverlayWindowManager.shouldAttachOverlay(
                    untucked.ghostPet.overlayEnabled,
                    untucked.ghostPet.tucked
                )
            )

            val reloaded = SettingsRepository(dir).load()
            assertEquals(true, reloaded.ghostPet.overlayEnabled)
            assertEquals(false, reloaded.ghostPet.tucked)
        } finally {
            dir.deleteRecursively()
        }
    }
}
