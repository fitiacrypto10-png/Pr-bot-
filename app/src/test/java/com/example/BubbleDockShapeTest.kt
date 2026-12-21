package com.example

import com.example.service.BubbleDockShape
import org.junit.Assert.assertEquals
import org.junit.Test

class BubbleDockShapeTest {

    private val screenW = 1080
    private val screenH = 2400
    private val sizePx = 156
    private val edgePx = 80
    private val cornerPx = 280

    @Test
    fun resolvesOrbInCenter() {
        assertEquals(
            BubbleDockShape.ORB,
            BubbleDockShape.resolve(460, 1000, screenW, screenH, sizePx, edgePx, cornerPx),
        )
    }

    @Test
    fun resolvesEdgePillsOnLeftAndRight() {
        assertEquals(
            BubbleDockShape.EDGE_LEFT,
            BubbleDockShape.resolve(0, 1000, screenW, screenH, sizePx, edgePx, cornerPx),
        )
        assertEquals(
            BubbleDockShape.EDGE_RIGHT,
            BubbleDockShape.resolve(screenW - sizePx, 1000, screenW, screenH, sizePx, edgePx, cornerPx),
        )
    }

    @Test
    fun resolvesAllFourCornerSquircles() {
        assertEquals(
            BubbleDockShape.CORNER_TL,
            BubbleDockShape.resolve(0, 80, screenW, screenH, sizePx, edgePx, cornerPx),
        )
        assertEquals(
            BubbleDockShape.CORNER_TR,
            BubbleDockShape.resolve(screenW - sizePx, 80, screenW, screenH, sizePx, edgePx, cornerPx),
        )
        assertEquals(
            BubbleDockShape.CORNER_BL,
            BubbleDockShape.resolve(0, screenH - sizePx - 60, screenW, screenH, sizePx, edgePx, cornerPx),
        )
        assertEquals(
            BubbleDockShape.CORNER_BR,
            BubbleDockShape.resolve(screenW - sizePx, screenH - sizePx - 60, screenW, screenH, sizePx, edgePx, cornerPx),
        )
    }
}
