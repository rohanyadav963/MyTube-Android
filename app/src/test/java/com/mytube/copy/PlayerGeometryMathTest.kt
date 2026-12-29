package com.mytube.copy

import com.mytube.copy.ui.player.PlayerGeometryMath
import com.mytube.copy.ui.player.VerticalSwipeAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerGeometryMathTest {

    @Test
    fun computeAdaptivePortraitHeight_fits16by9And4by3Cleanly() {
        val h169 = PlayerGeometryMath.computeAdaptivePortraitHeight(1080f, 2400f, 16f / 9f)
        assertEquals(607.5f, h169, 1f)

        val h43 = PlayerGeometryMath.computeAdaptivePortraitHeight(1080f, 2400f, 4f / 3f)
        assertEquals(810f, h43, 1f)

        // Very tall/vertical clip clamps cleanly under 45% of screen height
        val hTall = PlayerGeometryMath.computeAdaptivePortraitHeight(1080f, 1800f, 9f / 16f)
        assertTrue(hTall <= 1800f * 0.45f + 0.1f)
    }

    @Test
    fun pinchZoomScale_andPanClamp_stayWithinBounds() {
        assertEquals(1.0f, PlayerGeometryMath.computePinchZoomScale(1.0f, 0.5f), 0.001f)
        assertEquals(2.0f, PlayerGeometryMath.computePinchZoomScale(1.0f, 2.0f), 0.001f)
        assertEquals(3.0f, PlayerGeometryMath.computePinchZoomScale(2.0f, 2.5f), 0.001f)

        assertEquals(0f, PlayerGeometryMath.clampZoomPan(200f, 1000f, 1.0f), 0.001f)
        assertEquals(500f, PlayerGeometryMath.clampZoomPan(800f, 1000f, 2.0f), 0.001f)
        assertEquals(-500f, PlayerGeometryMath.clampZoomPan(-800f, 1000f, 2.0f), 0.001f)
    }

    @Test
    fun classifyVerticalSwipe_handlesPortraitAndFullscreen() {
        assertEquals(
            VerticalSwipeAction.ENTER_FULLSCREEN,
            PlayerGeometryMath.classifyVerticalSwipe(-140f, isFullscreen = false)
        )
        assertEquals(
            VerticalSwipeAction.MINIMIZE_TO_MINI,
            PlayerGeometryMath.classifyVerticalSwipe(140f, isFullscreen = false)
        )
        assertEquals(
            VerticalSwipeAction.EXIT_FULLSCREEN,
            PlayerGeometryMath.classifyVerticalSwipe(140f, isFullscreen = true)
        )
        assertEquals(
            VerticalSwipeAction.NONE,
            PlayerGeometryMath.classifyVerticalSwipe(-140f, isFullscreen = true)
        )
        assertEquals(
            VerticalSwipeAction.NONE,
            PlayerGeometryMath.classifyVerticalSwipe(30f, isFullscreen = false)
        )
    }

    @Test
    fun snapMiniPlayerCornerX_snapsToNearestHorizontalEdge() {
        val left = PlayerGeometryMath.snapMiniPlayerCornerX(
            currentX = 80f, cardWidthPx = 400f, screenWidthPx = 1080f, marginPx = 32f
        )
        val right = PlayerGeometryMath.snapMiniPlayerCornerX(
            currentX = 500f, cardWidthPx = 400f, screenWidthPx = 1080f, marginPx = 32f
        )
        assertEquals(32f, left, 0.1f)
        assertEquals(648f, right, 0.1f)
    }

    @Test
    fun formatZoomPillLabel_matchesThresholdStrings() {
        assertEquals("100%", PlayerGeometryMath.formatZoomPillLabel(1.0f))
        assertEquals("Zoomed to fill", PlayerGeometryMath.formatZoomPillLabel(1.25f))
        assertEquals("2.2x", PlayerGeometryMath.formatZoomPillLabel(2.2f))
    }
}
