package com.personal.saavnplayer

import com.personal.saavnplayer.playback.PlaybackUiState
import com.personal.saavnplayer.ui.BackStep
import com.personal.saavnplayer.ui.backStep
import com.personal.saavnplayer.ui.components.MainTab
import com.personal.saavnplayer.ui.selectTab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class PlayerNavigationTest {
    private val home = listOf(MainTab.HOME)

    @Test fun dismissPlayerThenDetailThenPreviousTabBeforeSystemBack() {
        val tabs = selectTab(home, MainTab.SEARCH)
        assertEquals(BackStep.PLAYER, backStep(true, true, tabs))
        assertEquals(BackStep.DETAIL, backStep(false, true, tabs))
        assertEquals(BackStep.TAB, backStep(false, false, tabs))
        assertEquals(BackStep.SYSTEM, backStep(false, false, tabs.dropLast(1)))
        assertEquals(BackStep.PLAYER, backStep(true, false, home))
    }

    @Test fun visitsAreBoundedAndHomeResetsTheStack() {
        var stack = home
        repeat(20) {
            stack = selectTab(stack, MainTab.SEARCH)
            stack = selectTab(stack, MainTab.LIBRARY)
            stack = selectTab(stack, MainTab.SETTINGS)
            stack = selectTab(stack, MainTab.SETTINGS)
        }
        assertEquals(listOf(MainTab.HOME, MainTab.SEARCH, MainTab.LIBRARY, MainTab.SETTINGS), stack)
        assertEquals(MainTab.LIBRARY, stack.dropLast(1).last())
        assertEquals(home, selectTab(stack, MainTab.HOME))
    }

    @Test fun progressAloneDoesNotChangeTabOrMiniPlayerState() {
        val start = PlaybackUiState()
        assertEquals(start.summary(), start.copy(positionMs = 1600, durationMs = 25000).summary())
        assertNotEquals(start.summary(), start.copy(isPlaying = true).summary())
        assertNotEquals(start.summary(), start.copy(isBuffering = true).summary())
    }
}
