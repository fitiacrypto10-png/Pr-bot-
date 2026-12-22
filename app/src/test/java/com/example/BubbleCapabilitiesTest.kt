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
    fun android7AlwaysUsesClassicBubbleAndNoBlur() {
        assertFalse(BubbleCapabilities.isAndroid10OrAbove)
        assertFalse(BubbleCapabilities.isAndroid12OrAbove)
        assertFalse(BubbleCapabilities.isAgslSupported)
        assertFalse(BubbleCapabilities.effectiveLiquidGlass(forceClassic = false))
        assertFalse(BubbleCapabilities.effectiveBackdropBlur(forceClassic = false))
        assertTrue(BubbleCapabilities.rendererBadgeLabel(forceClassic = false).contains("Classique"))
    }

    @Test
    @Config(sdk = [28])
    fun android9AlwaysUsesClassicBubbleAndNoBlur() {
        assertFalse(BubbleCapabilities.isAndroid10OrAbove)
        assertFalse(BubbleCapabilities.isAndroid12OrAbove)
        assertFalse(BubbleCapabilities.isAgslSupported)
        assertFalse(BubbleCapabilities.effectiveLiquidGlass(forceClassic = false))
        assertFalse(BubbleCapabilities.effectiveBackdropBlur(forceClassic = false))
        assertTrue(BubbleCapabilities.rendererBadgeLabel(forceClassic = false).contains("Classique"))
    }

    @Test
    @Config(sdk = [29])
    fun android10UsesGlslLiquidGlassWithoutBackdropBlur() {
        assertTrue(BubbleCapabilities.isAndroid10OrAbove)
        assertFalse(BubbleCapabilities.isAndroid12OrAbove)
        assertFalse(BubbleCapabilities.isAgslSupported)
        assertTrue(BubbleCapabilities.effectiveLiquidGlass(forceClassic = false))
        assertFalse(BubbleCapabilities.effectiveBackdropBlur(forceClassic = false))
        assertFalse(BubbleCapabilities.effectiveLiquidGlass(forceClassic = true))
        assertTrue(BubbleCapabilities.rendererBadgeLabel(forceClassic = false).contains("GLSL"))
    }

    @Test
    @Config(sdk = [30])
    fun android11UsesGlslLiquidGlassWithoutBackdropBlur() {
        assertTrue(BubbleCapabilities.isAndroid10OrAbove)
        assertFalse(BubbleCapabilities.isAndroid12OrAbove)
        assertFalse(BubbleCapabilities.isAgslSupported)
        assertTrue(BubbleCapabilities.effectiveLiquidGlass(forceClassic = false))
        assertFalse(BubbleCapabilities.effectiveBackdropBlur(forceClassic = false))
        assertTrue(BubbleCapabilities.rendererBadgeLabel(forceClassic = false).contains("GLSL"))
    }

    @Test
    @Config(sdk = [31])
    fun android12EnablesBackdropBlurUnlessClassicForced() {
        assertTrue(BubbleCapabilities.isAndroid10OrAbove)
        assertTrue(BubbleCapabilities.isAndroid12OrAbove)
        assertTrue(BubbleCapabilities.effectiveBackdropBlur(forceClassic = false))
        assertFalse(BubbleCapabilities.effectiveBackdropBlur(forceClassic = true))
    }

    @Test
    @Config(sdk = [34])
    fun android14UsesAgslLiquidGlassAndBlurByDefault() {
        assertTrue(BubbleCapabilities.isAndroid10OrAbove)
        assertTrue(BubbleCapabilities.isAndroid12OrAbove)
        assertTrue(BubbleCapabilities.isAgslSupported)
        assertTrue(BubbleCapabilities.effectiveLiquidGlass(forceClassic = false))
        assertTrue(BubbleCapabilities.effectiveBackdropBlur(forceClassic = false))
        assertTrue(BubbleCapabilities.rendererBadgeLabel(forceClassic = false).contains("AGSL"))
    }
}
