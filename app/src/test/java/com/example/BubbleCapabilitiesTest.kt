package com.example

import com.example.ui.components.BubbleCapabilities
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
class BubbleCapabilitiesTest {

    @Test
    @Config(sdk = [24])
    fun android7AlwaysUsesClassicBubble() {
        assertFalse(BubbleCapabilities.isAndroid10OrAbove)
        assertFalse(BubbleCapabilities.isAgslSupported)
        assertFalse(BubbleCapabilities.effectiveLiquidGlass(forceClassic = false))
        assertTrue(BubbleCapabilities.rendererBadgeLabel(forceClassic = false).contains("Classique"))
    }

    @Test
    @Config(sdk = [28])
    fun android9AlwaysUsesClassicBubble() {
        assertFalse(BubbleCapabilities.isAndroid10OrAbove)
        assertFalse(BubbleCapabilities.isAgslSupported)
        assertFalse(BubbleCapabilities.effectiveLiquidGlass(forceClassic = false))
        assertTrue(BubbleCapabilities.rendererBadgeLabel(forceClassic = false).contains("Classique"))
    }

    @Test
    @Config(sdk = [29])
    fun android10UsesGlslLiquidGlassShaderByDefault() {
        assertTrue(BubbleCapabilities.isAndroid10OrAbove)
        assertFalse(BubbleCapabilities.isAgslSupported)
        assertTrue(BubbleCapabilities.effectiveLiquidGlass(forceClassic = false))
        assertFalse(BubbleCapabilities.effectiveLiquidGlass(forceClassic = true))
        assertTrue(BubbleCapabilities.rendererBadgeLabel(forceClassic = false).contains("GLSL"))
    }

    @Test
    @Config(sdk = [30])
    fun android11UsesGlslLiquidGlassShaderByDefault() {
        assertTrue(BubbleCapabilities.isAndroid10OrAbove)
        assertFalse(BubbleCapabilities.isAgslSupported)
        assertTrue(BubbleCapabilities.effectiveLiquidGlass(forceClassic = false))
        assertTrue(BubbleCapabilities.rendererBadgeLabel(forceClassic = false).contains("GLSL"))
    }

    @Test
    @Config(sdk = [34])
    fun android14UsesAgslLiquidGlassByDefault() {
        assertTrue(BubbleCapabilities.isAndroid10OrAbove)
        assertTrue(BubbleCapabilities.isAgslSupported)
        assertTrue(BubbleCapabilities.effectiveLiquidGlass(forceClassic = false))
        assertTrue(BubbleCapabilities.rendererBadgeLabel(forceClassic = false).contains("AGSL"))
    }
}
