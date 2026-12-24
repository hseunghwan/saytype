package com.saytype.android.bubble

import com.saytype.android.core.settings.DockSide
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BubbleAreaTest {
    private val portrait = Box(0, 0, 1000, 2000)
    private val landscape = Box(0, 0, 2000, 1000)
    private val bars = Edges(0, 90, 0, 40)

    private fun area(screen: Box = portrait, edges: Edges = bars, keyboard: Box? = null) = BubbleArea.of(screen, edges, 10, keyboard)

    @Test
    fun snapsToTheNearerEdge() {
        assertEquals(DockSide.Left, area().nearestSide(499))
        assertEquals(DockSide.Right, area().nearestSide(501))
        assertEquals(10, area().dockedX(DockSide.Left, 160))
        assertEquals(830, area().dockedX(DockSide.Right, 160))
    }

    @Test
    fun dockingAvoidsASideCutout() {
        val area = area(landscape, Edges(130, 60, 0, 40))
        assertEquals(140, area.dockedX(DockSide.Left, 160))
        assertEquals(1830, area.dockedX(DockSide.Right, 160))
    }

    @Test
    fun heightFractionSpansTheSafeAreaAndRoundTrips() {
        assertEquals(100, area().yFor(0f, 120))
        assertEquals(1830, area().yFor(1f, 120))
        assertEquals(965, area().yFor(0.5f, 120))
        assertEquals(0.5f, area().fractionFor(965, 120), 0.001f)
    }

    @Test
    fun sameFractionKeepsTheRelativeHeightAfterRotation() {
        assertEquals(465, area(landscape).yFor(0.5f, 120))
        assertEquals(0.5f, area(landscape).fractionFor(465, 120), 0.001f)
    }

    @Test
    fun keyboardLiftsTheBubbleOnlyWhileItIsOpen() {
        val typing = area(keyboard = Box(0, 1200, 1000, 2000))
        assertEquals(1070, typing.yFor(0.9f, 120))
        assertEquals(1657, area().yFor(0.9f, 120))
        assertEquals(273, typing.yFor(0.1f, 120))
    }

    @Test
    fun floatingKeyboardDoesNotMoveTheBubble() {
        assertEquals(1657, area(keyboard = Box(200, 900, 800, 1500)).yFor(0.9f, 120))
    }

    @Test
    fun bubbleStaysBelowTheStatusBarWhenThereIsNoRoom() {
        assertEquals(100, area(keyboard = Box(0, 150, 1000, 2000)).yFor(0.9f, 120))
    }

    @Test
    fun draggingStaysInsideTheSafeArea() {
        val typing = area(keyboard = Box(0, 1200, 1000, 2000))
        assertEquals(10, typing.clampX(-300, 160))
        assertEquals(830, typing.clampX(5000, 160))
        assertEquals(100, typing.clampY(-300, 120))
        assertEquals(1070, typing.clampY(5000, 120))
    }

    @Test
    fun hideTargetSitsBottomCenterAboveTheKeyboard() {
        assertEquals(Box(300, 1850, 700, 1950), area().hideTarget(400, 100))
        assertEquals(Box(300, 1090, 700, 1190), area(keyboard = Box(0, 1200, 1000, 2000)).hideTarget(400, 100))
    }

    @Test
    fun hideTargetCapturesNearbyPointsOnly() {
        val zone = area().hideTarget(400, 100).grow(20)
        assertTrue(zone.contains(500, 1900))
        assertTrue(zone.contains(285, 1835))
        assertFalse(zone.contains(275, 1900))
        assertFalse(zone.contains(500, 1800))
    }
}
