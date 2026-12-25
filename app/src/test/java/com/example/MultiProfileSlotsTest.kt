package com.example

import androidx.webkit.Profile
import com.example.domain.BrowserProfileSlots
import com.example.domain.BrowserSlotSnapshot
import com.example.domain.MULTI_SLOT_COUNT
import com.example.domain.RelayScheduler
import com.example.service.BubbleOverlayCommand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MultiProfileSlotsTest {

    @Test
    fun definitions_haveThreeUniqueIsolatedProfiles() {
        val defs = BrowserProfileSlots.DEFINITIONS
        assertEquals(3, MULTI_SLOT_COUNT)
        assertEquals(MULTI_SLOT_COUNT, defs.size)
        assertEquals(listOf(1, 2, 3), defs.map { it.id })
        assertEquals(defs.size, defs.map { it.profileName }.toSet().size)
        assertEquals(defs.size, defs.map { it.shortCode }.toSet().size)
        // Slot 1 preserves the existing default WebView session
        assertEquals(Profile.DEFAULT_PROFILE_NAME, defs.first().profileName)
        assertEquals("pr_slot_2", defs[1].profileName)
        assertEquals("pr_slot_3", defs[2].profileName)
    }

    @Test
    fun serialization_roundTripsAllThreeSlotsIndependently() {
        val slots = listOf(
            BrowserSlotSnapshot(
                slotId = 1,
                customLabel = "Principal",
                prConfirmed = true,
                igConfirmed = true,
                igUsername = "compte_one",
                balance = 1.25,
                completedInSession = 12,
                cycleNumber = 2,
            ),
            BrowserSlotSnapshot(
                slotId = 2,
                customLabel = "Travail",
                prConfirmed = true,
                igConfirmed = false,
                balance = 0.42,
                completedInSession = 5,
            ),
            BrowserSlotSnapshot(
                slotId = 3,
                customLabel = "Perso",
                prConfirmed = true,
                igConfirmed = true,
                igUsername = "compte_three",
                completedInSession = 30,
                cycleNumber = 3,
                prLastUrl = "https://pr.social/tasks",
                igLastUrl = "https://www.instagram.com/compte_three/",
            ),
        )

        val json = BrowserProfileSlots.toJsonString(slots)
        val restored = BrowserProfileSlots.fromJsonString(json)

        assertEquals(3, restored.size)
        assertEquals("Principal", restored[0].displayName)
        assertEquals("compte_one", restored[0].igUsername)
        assertEquals(1.25, restored[0].balance ?: 0.0, 0.0001)
        assertEquals(12, restored[0].completedInSession)
        assertEquals(2, restored[0].cycleNumber)
        assertTrue(restored[0].isFullyConnected)

        assertEquals("Travail", restored[1].displayName)
        assertTrue(restored[1].prConfirmed)
        assertFalse(restored[1].igConfirmed)
        assertFalse(restored[1].isFullyConnected)

        assertEquals("Perso", restored[2].displayName)
        assertEquals("compte_three", restored[2].igUsername)
        assertEquals(30, restored[2].completedInSession)
        assertEquals("https://www.instagram.com/compte_three/", restored[2].igLastUrl)
    }

    @Test
    fun legacyFallback_migratesIntoSlotOneWithoutTouchingOtherSlots() {
        val migrated = BrowserProfileSlots.fromJsonString(
            raw = "",
            fallbackSlot1PrConfirmed = true,
            fallbackSlot1IgConfirmed = true,
            fallbackSlot1PauseAnalysisJson = """{"sampleCount":2}""",
        )
        assertEquals(3, migrated.size)
        assertTrue(migrated[0].isFullyConnected)
        assertEquals("""{"sampleCount":2}""", migrated[0].pauseAnalysisJson)
        assertEquals(0, migrated[1].connectedCount)
        assertEquals(0, migrated[2].connectedCount)
    }

    @Test
    fun sanitizeSlotId_clampsOutOfRangeValuesToSlotOne() {
        assertEquals(1, BrowserProfileSlots.sanitizeSlotId(0))
        assertEquals(1, BrowserProfileSlots.sanitizeSlotId(-3))
        assertEquals(1, BrowserProfileSlots.sanitizeSlotId(4))
        assertEquals(1, BrowserProfileSlots.sanitizeSlotId(99))
        assertEquals(3, BrowserProfileSlots.sanitizeSlotId(3))
    }

    @Test
    fun bubbleSelectSlotCommand_carriesTargetSlotId() {
        val cmd = BubbleOverlayCommand.SelectSlot(3)
        assertEquals(3, cmd.slotId)
    }

    @Test
    fun parseAndFormatActivatedSlotIds_sanitizesAndSortsWithinThreeSlots() {
        assertEquals(emptySet<Int>(), BrowserProfileSlots.parseActivatedSlotIds(""))
        assertEquals(emptySet<Int>(), BrowserProfileSlots.parseActivatedSlotIds(null))
        assertEquals(setOf(1, 3), BrowserProfileSlots.parseActivatedSlotIds("3, 1, 4, 9, 0, abc, 1"))
        assertEquals("1,2", BrowserProfileSlots.formatActivatedSlotIds(listOf(4, 2, 1, 2, 7, -1)))
    }

    @Test
    fun resolveActivatedIds_activatesOnlyFullyConnectedSlotsUpToThree() {
        fun makeSlots(readyIds: Set<Int>) = (1..3).map { id ->
            BrowserSlotSnapshot(
                slotId = id,
                prConfirmed = id in readyIds,
                igConfirmed = id in readyIds,
            )
        }

        // 0 ready -> 0 activated even if stale ids saved
        assertEquals(
            emptySet<Int>(),
            BrowserProfileSlots.resolveActivatedIds(makeSlots(emptySet()), savedActivatedIds = setOf(1, 2)),
        )

        // 2 ready (e.g., N1 & N3) -> only N1 & N3 activated
        assertEquals(
            setOf(1, 3),
            BrowserProfileSlots.resolveActivatedIds(makeSlots(setOf(1, 3))),
        )

        // 3 ready -> all 3 activated
        assertEquals(
            setOf(1, 2, 3),
            BrowserProfileSlots.resolveActivatedIds(makeSlots(setOf(1, 2, 3))),
        )

        // Partial slot (only PR connected) is never activated
        val partialSlots = listOf(
            BrowserSlotSnapshot(slotId = 1, prConfirmed = true, igConfirmed = true),
            BrowserSlotSnapshot(slotId = 2, prConfirmed = true, igConfirmed = false),
            BrowserSlotSnapshot(slotId = 3, prConfirmed = true, igConfirmed = true),
        )
        assertEquals(setOf(1, 3), BrowserProfileSlots.resolveActivatedIds(partialSlots))

        // Saved subset preserved when it intersects ready slots
        assertEquals(
            setOf(3),
            BrowserProfileSlots.resolveActivatedIds(partialSlots, savedActivatedIds = setOf(3, 4)),
        )
    }

    @Test
    fun formatSlotCodesList_formatsSortedShortCodes() {
        assertEquals("N1, N3", BrowserProfileSlots.formatSlotCodesList(listOf(3, 1, 4, 9)))
        assertEquals("N2, N3", BrowserProfileSlots.formatSlotCodesList(listOf(4, 2, 3)))
        assertEquals("", BrowserProfileSlots.formatSlotCodesList(emptyList()))
    }

    @Test
    fun relayScheduler_rotatesImmediatelyAndSkipsCooldownSlots() {
        val now = 10_000L

        assertNull(RelayScheduler.pickNextSlot(1, emptyList(), emptyMap(), now))

        // Round-robin across 3 ready slots: N1 -> N2 immediately (waitMs = 0)
        val pick1 = RelayScheduler.pickNextSlot(
            currentSlotId = 1,
            activatedIds = listOf(1, 2, 3),
            readyAtMsMap = mapOf(1 to now + 6_000L),
            nowMs = now,
        )
        assertNotNull(pick1)
        assertEquals(2, pick1!!.nextSlotId)
        assertEquals(0L, pick1.waitMs)

        // N2 cooling down for 25 min, N1 cooling down for 6s -> jumps straight to N3!
        val pick2 = RelayScheduler.pickNextSlot(
            currentSlotId = 1,
            activatedIds = listOf(1, 2, 3),
            readyAtMsMap = mapOf(1 to now + 6_000L, 2 to now + 1_500_000L),
            nowMs = now,
        )
        assertEquals(3, pick2!!.nextSlotId)
        assertEquals(0L, pick2.waitMs)

        // All 3 cooling down -> waits the SHORTEST remaining time (N2 unlocks in 2s)
        val pick3 = RelayScheduler.pickNextSlot(
            currentSlotId = 1,
            activatedIds = listOf(1, 2, 3),
            readyAtMsMap = mapOf(
                1 to now + 6_000L,
                2 to now + 2_000L,
                3 to now + 4_500L,
            ),
            nowMs = now,
        )
        assertEquals(2, pick3!!.nextSlotId)
        assertEquals(2_000L, pick3.waitMs)
    }

    @Test
    fun recommendedSlotsForRamGb_matchesPhoneMemoryTiers() {
        assertEquals(1, RelayScheduler.recommendedSlotsForRamGb(3.0))
        assertEquals(2, RelayScheduler.recommendedSlotsForRamGb(4.0))
        assertEquals(3, RelayScheduler.recommendedSlotsForRamGb(6.0))
        assertEquals(3, RelayScheduler.recommendedSlotsForRamGb(8.0))
        assertEquals(3, RelayScheduler.recommendedSlotsForRamGb(12.0))
    }
}
