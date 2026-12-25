package com.example.service

import com.example.browser.AutoRunnerState
import com.example.domain.BubbleSlotSummary
import com.example.domain.SiteTarget
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

data class BubbleOverlaySnapshot(
    val runner: AutoRunnerState = AutoRunnerState(),
    val activeSite: SiteTarget = SiteTarget.PR_SOCIAL,
    val hasBlockedAlert: Boolean = false,
    val forceClassic: Boolean = false,
    val isAppInForeground: Boolean = false,
    val activeSlotId: Int = 1,
    val activeSlotShortCode: String = "N1",
    val activeSlotLabel: String = "Navigateur 1",
    val multiProfileSupported: Boolean = false,
    val activatedCount: Int = 0,
    val relayModeEnabled: Boolean = true,
    val slots: List<BubbleSlotSummary> = emptyList(),
)

sealed interface BubbleOverlayCommand {
    data object StartRunner : BubbleOverlayCommand
    data object TogglePauseRunner : BubbleOverlayCommand
    data object StopRunner : BubbleOverlayCommand
    data object HideOverlay : BubbleOverlayCommand
    data class SelectSlot(val slotId: Int) : BubbleOverlayCommand
    data class SwitchSite(val site: SiteTarget) : BubbleOverlayCommand
    data object OpenHome : BubbleOverlayCommand
}

object CreatorLinks {
    const val CREATOR_PAGE_NAME = "PR SRY Soutenir le créateur"
    const val FACEBOOK_URL = "https://www.facebook.com/profile.php?id=61597578556501"
    const val COPYRIGHT_NOTICE =
        "Cette application est protégée par les droits de son créateur (PR SRY). " +
            "Pour en savoir plus, veuillez le contacter sur Facebook."
}

/**
 * In-process state bridge between MainViewModel and the system-wide WindowManager overlay
 * hosted inside AutoRunnerForegroundService.
 */
object BubbleOverlayStateHub {
    private val _state = MutableStateFlow(BubbleOverlaySnapshot())
    val state: StateFlow<BubbleOverlaySnapshot> = _state.asStateFlow()

    private val _commands = MutableSharedFlow<BubbleOverlayCommand>(extraBufferCapacity = 8)
    val commands: SharedFlow<BubbleOverlayCommand> = _commands.asSharedFlow()

    fun update(snapshot: BubbleOverlaySnapshot) {
        _state.value = snapshot
    }

    fun send(command: BubbleOverlayCommand) {
        _commands.tryEmit(command)
    }
}
